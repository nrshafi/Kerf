package io.github.nrshafi.kerf.tools.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random

class VaultCryptoEngineTest {

    private fun testMeta(name: String, size: Long) = VaultFileMetadata(
        originalName = name,
        mimeType = "application/pdf",
        originalSizeBytes = size,
        lockedAtEpochMs = 1_767_000_000_000L,
    )

    private fun encryptBytes(
        plaintext: ByteArray,
        pass: String = "correct horse battery staple",
        meta: VaultFileMetadata = testMeta("passport.pdf", plaintext.size.toLong()),
        iterations: Int = 10_000,
        chunkSize: Int = 16_384,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val written = VaultCryptoEngine.encrypt(
            input = ByteArrayInputStream(plaintext),
            output = out,
            passphrase = pass.toCharArray(),
            metadata = meta,
            iterations = iterations,
            chunkSize = chunkSize,
        )
        val bytes = out.toByteArray()
        assertEquals(bytes.size.toLong(), written)
        return bytes
    }

    private fun expectVaultFailure(encrypted: ByteArray, pass: String = "correct horse battery staple") {
        val out = ByteArrayOutputStream()
        try {
            VaultCryptoEngine.decrypt(
                input = ByteArrayInputStream(encrypted),
                output = out,
                passphrase = pass.toCharArray(),
            )
            fail("Expected VaultException to be thrown")
        } catch (_: VaultException) {
            // Expected.
        }
    }

    @Test
    fun roundTripsEmptySmallExactBoundaryAndMultiChunkPayloads() {
        val rng = Random(42L)
        val cases = listOf(
            "empty.bin" to ByteArray(0),
            "small.txt" to "Salam! Secret note 123.".toByteArray(Charsets.UTF_8),
            "exact_chunk.bin" to ByteArray(16_384).also { rng.nextBytes(it) },
            "multi_chunk.bin" to ByteArray(160_123).also { rng.nextBytes(it) },
        )
        for ((name, payload) in cases) {
            val meta = testMeta(name, payload.size.toLong())
            val encrypted = encryptBytes(payload, meta = meta, iterations = 10_000, chunkSize = 16_384)
            assertTrue(VaultCryptoEngine.verifyPreamble(ByteArrayInputStream(encrypted)))

            val out = ByteArrayOutputStream()
            val decodedMeta = VaultCryptoEngine.decrypt(
                input = ByteArrayInputStream(encrypted),
                output = out,
                passphrase = "correct horse battery staple".toCharArray(),
            )
            assertEquals(meta, decodedMeta)
            assertArrayEquals("Payload mismatch for $name", payload, out.toByteArray())
        }
    }

    @Test
    fun wrongPassphraseFailsCleanly() {
        val encrypted = encryptBytes("Top secret PDF bytes".toByteArray())
        expectVaultFailure(encrypted, pass = "wrong passphrase")
    }

    @Test
    fun detectsSingleBitTamperingAcrossPreambleHeaderCiphertextTagAndIsFinal() {
        val rng = Random(99L)
        val payload = ByteArray(40_000).also { rng.nextBytes(it) }
        val encrypted = encryptBytes(payload, chunkSize = 16_384)

        // Preamble is 42B (0..41): magic(8) + ver(1) + kdf(1) + iter(4) + chunkSize(4) + salt(16) + baseNonce(8)
        val metaLen = ByteBuffer.wrap(encrypted, 42, 4).order(ByteOrder.BIG_ENDIAN).int
        val chunk1Start = 42 + 4 + metaLen
        val chunk1CtLen = ByteBuffer.wrap(encrypted, chunk1Start, 4).order(ByteOrder.BIG_ENDIAN).int

        val tamperOffsets = listOf(
            13,                                 // iterations byte in preamble
            20,                                 // salt byte in preamble
            35,                                 // baseNonce byte in preamble
            46 + 2,                             // chunk-0 metadata ciphertext
            chunk1Start + 4,                    // isFinal byte of chunk 1
            chunk1Start + 5 + 10,               // chunk-1 ciphertext byte
            chunk1Start + 5 + chunk1CtLen - 1,  // chunk-1 GCM tag byte
        )
        for (offset in tamperOffsets) {
            val mutated = encrypted.copyOf()
            mutated[offset] = (mutated[offset].toInt() xor 0x01).toByte()
            expectVaultFailure(mutated)
        }
    }

    @Test
    fun rejectsTruncationTrailingBytesSwappedChunksAndHostileIterationCounts() {
        val rng = Random(7L)
        val payload = ByteArray(40_000).also { rng.nextBytes(it) }
        val encrypted = encryptBytes(payload, chunkSize = 16_384)

        // 1. Truncated stream
        expectVaultFailure(encrypted.copyOf(encrypted.size - 1))

        // 2. Trailing garbage byte after final chunk
        val withTrailing = encrypted + byteArrayOf(0x42)
        expectVaultFailure(withTrailing)

        // 3. Swap data chunks 1 and 2
        val metaLen = ByteBuffer.wrap(encrypted, 42, 4).order(ByteOrder.BIG_ENDIAN).int
        val c1Start = 42 + 4 + metaLen
        val c1Len = ByteBuffer.wrap(encrypted, c1Start, 4).order(ByteOrder.BIG_ENDIAN).int
        val c1End = c1Start + 5 + c1Len
        val c2Start = c1End
        val c2Len = ByteBuffer.wrap(encrypted, c2Start, 4).order(ByteOrder.BIG_ENDIAN).int
        val c2End = c2Start + 5 + c2Len
        val swapped = ByteArrayOutputStream().apply {
            write(encrypted, 0, c1Start)
            write(encrypted, c2Start, c2End - c2Start)
            write(encrypted, c1Start, c1End - c1Start)
            write(encrypted, c2End, encrypted.size - c2End)
        }.toByteArray()
        expectVaultFailure(swapped)

        // 4. Hostile iteration counts (500 and 50,000,000)
        for (badIter in listOf(500, 50_000_000)) {
            val bad = encrypted.copyOf()
            ByteBuffer.wrap(bad, 10, 4).order(ByteOrder.BIG_ENDIAN).putInt(badIter)
            assertFalse(VaultCryptoEngine.verifyPreamble(ByteArrayInputStream(bad)))
            expectVaultFailure(bad)
        }
    }

    @Test
    fun verifyPreambleAndBuildVaultFileNameHandleEdgeCases() {
        assertFalse(VaultCryptoEngine.verifyPreamble(ByteArrayInputStream(ByteArray(0))))
        assertFalse(VaultCryptoEngine.verifyPreamble(ByteArrayInputStream("NOTAVAULT".toByteArray())))

        assertEquals("passport_copy.pdf.kerfvault", VaultCryptoEngine.buildVaultFileName("passport/copy.pdf"))
        assertEquals("already.kerfvault", VaultCryptoEngine.buildVaultFileName("already.kerfvault"))
        assertEquals("locked_file.kerfvault", VaultCryptoEngine.buildVaultFileName("   "))
    }
}
