package io.github.nrshafi.kerf.tools.vault

import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class VaultException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Pure Kotlin streaming chunked AES-256-GCM file encryption engine using JDK standard JCA APIs.
 *
 * Format (`.kerfvault` v1):
 * - Preamble (42 bytes):
 *   - Magic `"KERFVLT1"` (8B)
 *   - Version `0x01` (1B)
 *   - KDF ID `0x01` (`PBKDF2WithHmacSHA256`, 1B)
 *   - Iterations uint32 BE (4B, default 210,000)
 *   - Chunk plaintext size uint32 BE (4B, default 65,536)
 *   - Salt (16B)
 *   - Base nonce prefix (8B)
 * - Chunk 0 (encrypted metadata JSON): `uint32_be(ctLen)` + AES-GCM ciphertext+tag
 * - Chunks 1..N (data chunks): `uint32_be(ctLen)` + `isFinal (0x00|0x01)` + AES-GCM ciphertext+tag
 *
 * Nonce = `baseNonce (8B) || uint32_be(chunkIndex)`.
 * AAD = `preamble (42B) || uint32_be(chunkIndex) || isFinal`.
 * Zero Android dependencies and zero third-party crypto libraries.
 */
object VaultCryptoEngine {
    const val VAULT_EXTENSION = ".kerfvault"
    const val DEFAULT_ITERATIONS = 210_000
    const val DEFAULT_CHUNK_SIZE = 65_536

    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val MIN_CHUNK_SIZE = 4_096
    private const val MAX_CHUNK_SIZE = 1_048_576
    private const val MAX_METADATA_CT_LEN = 64 * 1024 + 16
    private const val GCM_TAG_BYTES = 16
    private const val GCM_TAG_BITS = 128
    private const val SALT_BYTES = 16
    private const val BASE_NONCE_BYTES = 8
    private const val PREAMBLE_BYTES = 8 + 1 + 1 + 4 + 4 + SALT_BYTES + BASE_NONCE_BYTES // 42 bytes
    private const val VERSION_V1: Byte = 0x01
    private const val KDF_PBKDF2_SHA256: Byte = 0x01
    private const val MAX_CHUNK_INDEX = 0xFFFFFFFEL

    private val MAGIC = "KERFVLT1".toByteArray(Charsets.US_ASCII)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val secureRandom = SecureRandom()

    fun buildVaultFileName(originalName: String): String {
        val base = originalName.trim().ifBlank { "locked_file" }
        val sanitized = base.replace(Regex("""[^a-zA-Z0-9._ -]"""), "_").trim().ifBlank { "locked_file" }
        return if (sanitized.lowercase().endsWith(VAULT_EXTENSION)) {
            sanitized
        } else {
            "$sanitized$VAULT_EXTENSION"
        }
    }

    fun verifyPreamble(input: InputStream): Boolean {
        return try {
            val preamble = readExactOrNull(input, PREAMBLE_BYTES) ?: return false
            parsePreamble(preamble) != null
        } catch (_: IOException) {
            false
        }
    }

    fun encrypt(
        input: InputStream,
        output: OutputStream,
        passphrase: CharArray,
        metadata: VaultFileMetadata,
        iterations: Int = DEFAULT_ITERATIONS,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): Long {
        if (passphrase.isEmpty()) {
            throw VaultException("Passphrase cannot be empty")
        }
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw VaultException("Invalid KDF iteration count")
        }
        if (chunkSize !in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) {
            throw VaultException("Invalid chunk size")
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val baseNonce = ByteArray(BASE_NONCE_BYTES).also { secureRandom.nextBytes(it) }
        val preamble = buildPreamble(iterations, chunkSize, salt, baseNonce)
        val passCopy = passphrase.copyOf()
        val keyBytes = deriveKeyBytes(passCopy, salt, iterations)
        val secretKey = SecretKeySpec(keyBytes, "AES")
        var totalWritten = 0L

        try {
            output.write(preamble)
            totalWritten += preamble.size.toLong()

            // Chunk 0: encrypted metadata header
            val metaPlaintext = json.encodeToString(VaultFileMetadata.serializer(), metadata)
                .toByteArray(Charsets.UTF_8)
            if (metaPlaintext.size + GCM_TAG_BYTES > MAX_METADATA_CT_LEN) {
                throw VaultException("File metadata exceeds maximum supported header size")
            }
            val metaCiphertext = gcmCrypt(
                mode = Cipher.ENCRYPT_MODE,
                key = secretKey,
                baseNonce = baseNonce,
                preamble = preamble,
                chunkIndex = 0L,
                isFinalByte = 0,
                data = metaPlaintext,
                length = metaPlaintext.size,
            )
            val u32 = ByteArray(4)
            writeU32BE(u32, metaCiphertext.size.toLong())
            output.write(u32)
            output.write(metaCiphertext)
            totalWritten += 4L + metaCiphertext.size.toLong()

            // Chunks 1..N: data chunks with 1-byte lookahead to tag exact final chunk
            val buffer = ByteArray(chunkSize)
            var chunkIndex = 1L
            var carriedByte = -1

            while (true) {
                if (chunkIndex > MAX_CHUNK_INDEX) {
                    throw VaultException("File exceeds maximum chunk count")
                }
                var filled = 0
                if (carriedByte >= 0) {
                    buffer[0] = carriedByte.toByte()
                    filled = 1
                    carriedByte = -1
                }
                while (filled < chunkSize) {
                    val read = input.read(buffer, filled, chunkSize - filled)
                    if (read < 0) break
                    filled += read
                }

                val nextByte = if (filled == chunkSize) input.read() else -1
                val isFinal = nextByte < 0
                val isFinalByte: Byte = if (isFinal) 1 else 0

                val ciphertext = gcmCrypt(
                    mode = Cipher.ENCRYPT_MODE,
                    key = secretKey,
                    baseNonce = baseNonce,
                    preamble = preamble,
                    chunkIndex = chunkIndex,
                    isFinalByte = isFinalByte,
                    data = buffer,
                    length = filled,
                )
                writeU32BE(u32, ciphertext.size.toLong())
                output.write(u32)
                output.write(isFinalByte.toInt())
                output.write(ciphertext)
                totalWritten += 5L + ciphertext.size.toLong()

                if (isFinal) break
                carriedByte = nextByte
                chunkIndex++
            }
            output.flush()
            return totalWritten
        } catch (ex: VaultException) {
            throw ex
        } catch (ex: GeneralSecurityException) {
            throw VaultException("Encryption failed: ${ex.message ?: "crypto error"}", ex)
        } finally {
            Arrays.fill(passCopy, '\u0000')
            Arrays.fill(keyBytes, 0)
        }
    }

    fun decrypt(
        input: InputStream,
        output: OutputStream,
        passphrase: CharArray,
    ): VaultFileMetadata {
        if (passphrase.isEmpty()) {
            throw VaultException("Passphrase cannot be empty")
        }
        val preambleBytes = readExactOrNull(input, PREAMBLE_BYTES)
            ?: throw VaultException("Not a valid Kerf vault file (header too short)")
        val preamble = parsePreamble(preambleBytes)
            ?: throw VaultException("Not a valid or supported Kerf vault file")

        val passCopy = passphrase.copyOf()
        val keyBytes = deriveKeyBytes(passCopy, preamble.salt, preamble.iterations)
        val secretKey = SecretKeySpec(keyBytes, "AES")

        try {
            // Chunk 0: metadata header
            val metaLenBytes = readExactOrNull(input, 4)
                ?: throw VaultException("Vault file is truncated")
            val metaCtLen = readU32BE(metaLenBytes)
            if (metaCtLen !in GCM_TAG_BYTES.toLong()..MAX_METADATA_CT_LEN.toLong()) {
                throw VaultException("Vault header length is invalid")
            }
            val metaCt = readExactOrNull(input, metaCtLen.toInt())
                ?: throw VaultException("Vault file is truncated")
            val metaPlaintext = gcmCrypt(
                mode = Cipher.DECRYPT_MODE,
                key = secretKey,
                baseNonce = preamble.baseNonce,
                preamble = preambleBytes,
                chunkIndex = 0L,
                isFinalByte = 0,
                data = metaCt,
                length = metaCt.size,
            )
            val metadata = try {
                json.decodeFromString(
                    VaultFileMetadata.serializer(),
                    String(metaPlaintext, Charsets.UTF_8),
                )
            } catch (ex: Exception) {
                throw VaultException("Vault metadata is corrupted", ex)
            }

            // Chunks 1..N
            val maxCtLen = (preamble.chunkSize + GCM_TAG_BYTES).toLong()
            var chunkIndex = 1L
            while (true) {
                if (chunkIndex > MAX_CHUNK_INDEX) {
                    throw VaultException("Vault chunk index overflow")
                }
                val header5 = readExactOrNull(input, 5)
                    ?: throw VaultException("Vault file is truncated")
                val ctLen = readU32BE(header5)
                val isFinalByte = header5[4]
                if (isFinalByte != 0.toByte() && isFinalByte != 1.toByte()) {
                    throw VaultException("Vault chunk marker is invalid")
                }
                if (ctLen !in GCM_TAG_BYTES.toLong()..maxCtLen) {
                    throw VaultException("Vault chunk length is invalid")
                }
                val ct = readExactOrNull(input, ctLen.toInt())
                    ?: throw VaultException("Vault file is truncated")
                val plaintext = gcmCrypt(
                    mode = Cipher.DECRYPT_MODE,
                    key = secretKey,
                    baseNonce = preamble.baseNonce,
                    preamble = preambleBytes,
                    chunkIndex = chunkIndex,
                    isFinalByte = isFinalByte,
                    data = ct,
                    length = ct.size,
                )
                if (plaintext.isNotEmpty()) {
                    output.write(plaintext)
                }
                if (isFinalByte == 1.toByte()) {
                    val trailing = input.read()
                    if (trailing != -1) {
                        throw VaultException("Unexpected trailing data after end of vault file")
                    }
                    break
                }
                chunkIndex++
            }
            output.flush()
            return metadata
        } catch (ex: AEADBadTagException) {
            throw VaultException("Wrong passphrase or file was tampered with", ex)
        } catch (ex: VaultException) {
            throw ex
        } catch (ex: GeneralSecurityException) {
            throw VaultException("Decryption failed: ${ex.message ?: "crypto error"}", ex)
        } finally {
            Arrays.fill(passCopy, '\u0000')
            Arrays.fill(keyBytes, 0)
        }
    }

    private data class ParsedPreamble(
        val iterations: Int,
        val chunkSize: Int,
        val salt: ByteArray,
        val baseNonce: ByteArray,
    )

    private fun buildPreamble(
        iterations: Int,
        chunkSize: Int,
        salt: ByteArray,
        baseNonce: ByteArray,
    ): ByteArray {
        val buf = ByteBuffer.allocate(PREAMBLE_BYTES).order(ByteOrder.BIG_ENDIAN)
        buf.put(MAGIC)
        buf.put(VERSION_V1)
        buf.put(KDF_PBKDF2_SHA256)
        buf.putInt(iterations)
        buf.putInt(chunkSize)
        buf.put(salt)
        buf.put(baseNonce)
        return buf.array()
    }

    private fun parsePreamble(bytes: ByteArray): ParsedPreamble? {
        if (bytes.size != PREAMBLE_BYTES) return null
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return null
        }
        if (bytes[8] != VERSION_V1) return null
        if (bytes[9] != KDF_PBKDF2_SHA256) return null
        val buf = ByteBuffer.wrap(bytes, 10, 8).order(ByteOrder.BIG_ENDIAN)
        val iterationsLong = buf.int.toLong() and 0xFFFFFFFFL
        val chunkSizeLong = buf.int.toLong() and 0xFFFFFFFFL
        if (iterationsLong !in MIN_ITERATIONS.toLong()..MAX_ITERATIONS.toLong()) return null
        if (chunkSizeLong !in MIN_CHUNK_SIZE.toLong()..MAX_CHUNK_SIZE.toLong()) return null
        val salt = bytes.copyOfRange(18, 18 + SALT_BYTES)
        val baseNonce = bytes.copyOfRange(18 + SALT_BYTES, PREAMBLE_BYTES)
        return ParsedPreamble(
            iterations = iterationsLong.toInt(),
            chunkSize = chunkSizeLong.toInt(),
            salt = salt,
            baseNonce = baseNonce,
        )
    }

    private fun deriveKeyBytes(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun gcmCrypt(
        mode: Int,
        key: SecretKeySpec,
        baseNonce: ByteArray,
        preamble: ByteArray,
        chunkIndex: Long,
        isFinalByte: Byte,
        data: ByteArray,
        length: Int,
    ): ByteArray {
        val nonce = ByteArray(12)
        System.arraycopy(baseNonce, 0, nonce, 0, BASE_NONCE_BYTES)
        nonce[8] = ((chunkIndex ushr 24) and 0xFFL).toByte()
        nonce[9] = ((chunkIndex ushr 16) and 0xFFL).toByte()
        nonce[10] = ((chunkIndex ushr 8) and 0xFFL).toByte()
        nonce[11] = (chunkIndex and 0xFFL).toByte()

        val aad = ByteArray(preamble.size + 5)
        System.arraycopy(preamble, 0, aad, 0, preamble.size)
        aad[preamble.size] = nonce[8]
        aad[preamble.size + 1] = nonce[9]
        aad[preamble.size + 2] = nonce[10]
        aad[preamble.size + 3] = nonce[11]
        aad[preamble.size + 4] = isFinalByte

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(data, 0, length)
    }

    private fun writeU32BE(dest: ByteArray, value: Long) {
        dest[0] = ((value ushr 24) and 0xFFL).toByte()
        dest[1] = ((value ushr 16) and 0xFFL).toByte()
        dest[2] = ((value ushr 8) and 0xFFL).toByte()
        dest[3] = (value and 0xFFL).toByte()
    }

    private fun readU32BE(src: ByteArray): Long =
        ((src[0].toLong() and 0xFFL) shl 24) or
            ((src[1].toLong() and 0xFFL) shl 16) or
            ((src[2].toLong() and 0xFFL) shl 8) or
            (src[3].toLong() and 0xFFL)

    private fun readExactOrNull(input: InputStream, count: Int): ByteArray? {
        val out = ByteArray(count)
        var total = 0
        while (total < count) {
            val read = input.read(out, total, count - total)
            if (read < 0) return null
            total += read
        }
        return out
    }
}
