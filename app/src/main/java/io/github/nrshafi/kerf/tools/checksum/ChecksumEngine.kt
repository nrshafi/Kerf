package io.github.nrshafi.kerf.tools.checksum

import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

object ChecksumEngine {
    private const val BUFFER_BYTES = 64 * 1024
    private const val HEADER_BYTES = 64
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    suspend fun computeReport(
        inputStream: InputStream,
        fileName: String,
        expectedSizeBytes: Long,
        onProgress: (Float) -> Unit = {},
    ): ChecksumReport {
        val sha256 = MessageDigest.getInstance("SHA-256")
        val sha512 = MessageDigest.getInstance("SHA-512")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val md5 = MessageDigest.getInstance("MD5")
        val crc = CRC32()
        val header = ByteArray(HEADER_BYTES)
        var headerLen = 0
        var totalRead = 0L
        val buffer = ByteArray(BUFFER_BYTES)

        inputStream.use { stream ->
            while (true) {
                coroutineContext.ensureActive()
                val read = stream.read(buffer)
                if (read <= 0) break
                if (headerLen < HEADER_BYTES) {
                    val copy = (HEADER_BYTES - headerLen).coerceAtMost(read)
                    System.arraycopy(buffer, 0, header, headerLen, copy)
                    headerLen += copy
                }
                sha256.update(buffer, 0, read)
                sha512.update(buffer, 0, read)
                sha1.update(buffer, 0, read)
                md5.update(buffer, 0, read)
                crc.update(buffer, 0, read)
                totalRead += read
                if (expectedSizeBytes > 0L) {
                    onProgress((totalRead.toFloat() / expectedSizeBytes.toFloat()).coerceIn(0f, 1f))
                }
            }
        }
        onProgress(1f)
        val trimmedHeader = header.copyOf(headerLen)
        val magicMatch = MagicByteDetector.detect(trimmedHeader, fileName)
        return ChecksumReport(
            fileName = fileName,
            sizeBytes = totalRead,
            sha256 = toHex(sha256.digest()),
            sha512 = toHex(sha512.digest()),
            sha1 = toHex(sha1.digest()),
            md5 = toHex(md5.digest()),
            crc32 = String.format(Locale.ROOT, "%08x", crc.value),
            magicMatch = magicMatch,
        )
    }

    fun verifyExpectedHash(expectedRaw: String, report: ChecksumReport): HashVerificationState {
        val cleaned = expectedRaw
            .trim()
            .replace(Regex("[\\s:-]+"), "")
            .lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return HashVerificationState.None
        return when (cleaned) {
            report.sha256 -> HashVerificationState.Match("SHA-256")
            report.sha512 -> HashVerificationState.Match("SHA-512")
            report.sha1 -> HashVerificationState.Match("SHA-1")
            report.md5 -> HashVerificationState.Match("MD5")
            report.crc32 -> HashVerificationState.Match("CRC-32")
            else -> HashVerificationState.Mismatch
        }
    }

    private fun toHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }
}
