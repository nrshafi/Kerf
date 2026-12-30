package io.github.nrshafi.kerf.tools.checksum

import java.io.ByteArrayInputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecksumAndMagicByteTest {
    @Test
    fun matchesKnownDigestVectorsForEmptyAndAbc() = runTest {
        val empty = ChecksumEngine.computeReport(ByteArrayInputStream(ByteArray(0)), "empty.bin", 0L)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", empty.sha256)
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", empty.md5)
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", empty.sha1)
        assertEquals("00000000", empty.crc32)

        val abc = ChecksumEngine.computeReport(ByteArrayInputStream("abc".toByteArray()), "abc.txt", 3L)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", abc.sha256)
        assertEquals("352441c2", abc.crc32)
        assertEquals(
            HashVerificationState.Match("SHA-256"),
            ChecksumEngine.verifyExpectedHash("  BA78 16BF:8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD ", abc),
        )
        assertEquals(HashVerificationState.Mismatch, ChecksumEngine.verifyExpectedHash("deadbeef", abc))
        assertEquals(HashVerificationState.None, ChecksumEngine.verifyExpectedHash("   ", abc))
    }

    @Test
    fun detectsMagicBytesAndFlagsExtensionMismatch() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        val okPng = MagicByteDetector.detect(pngHeader, "shot.png")
        assertEquals("PNG image", okPng.detectedType)
        assertEquals(true, okPng.extensionMatches)

        val spoofed = MagicByteDetector.detect(pngHeader, "invoice.pdf")
        assertEquals("PNG image", spoofed.detectedType)
        assertFalse(spoofed.extensionMatches ?: true)

        val pdf = MagicByteDetector.detect("%PDF-1.7\n".toByteArray(), "doc.pdf")
        assertEquals("PDF document", pdf.detectedType)
        assertTrue(pdf.extensionMatches == true)

        val vault = MagicByteDetector.detect("KERFVLT1xxxx".toByteArray(), "secret.kerfvault")
        assertEquals("Kerf encrypted vault", vault.detectedType)

        val heic = MagicByteDetector.detect(byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray(), "photo.heic")
        assertTrue(heic.detectedType.contains("HEIC"))
        assertEquals(true, heic.extensionMatches)

        val dex = MagicByteDetector.detect("dex\n039\u0000".toByteArray(), "classes.dex")
        assertTrue(dex.detectedType.contains("DEX"))
    }
}
