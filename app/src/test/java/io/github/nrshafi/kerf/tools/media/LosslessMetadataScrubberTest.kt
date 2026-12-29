package io.github.nrshafi.kerf.tools.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LosslessMetadataScrubberTest {

    @Test
    fun jpegStripsPrivacyMetadataPreservesOrientationAndIccAndDropsTrailer() {
        val iccPayload = "ICC_PROFILE\u0000\u0001\u0001FAKEICC".toByteArray(Charsets.ISO_8859_1)
        val xmpPayload = "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta/>".toByteArray(Charsets.ISO_8859_1)
        val iptcPayload = "Photoshop 3.0\u00008BIM".toByteArray(Charsets.ISO_8859_1)
        val comPayload = "secret camera comment".toByteArray(Charsets.ISO_8859_1)
        val adobePayload = "Adobe\u0000d\u0000\u0000\u0000\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
        val trailing = "MOTION_PHOTO_BYTES".toByteArray(Charsets.ISO_8859_1)

        val jpeg = buildJpeg(
            segments = listOf(
                0xE0 to "JFIF\u0000\u0001\u0002\u0000\u0000\u0001\u0000\u0001\u0000\u0000".toByteArray(Charsets.ISO_8859_1),
                0xE1 to buildExifApp1(orientation = 6, includeIfd1Thumb = true),
                0xE1 to xmpPayload,
                0xE2 to iccPayload,
                0xED to iptcPayload,
                0xEE to adobePayload,
                0xFE to comPayload,
            ),
            scanChunks = listOf(
                byteArrayOf(0x00, 0x03, 0x01, 0x11, 0x00, 0x00, 0x3F, 0x00) to byteArrayOf(0x11, 0x22, 0xFF.toByte(), 0x00, 0x33),
            ),
            trailingBytes = trailing,
        )

        val report = LosslessMetadataScrubber.inspect(jpeg)
        assertEquals(ImageContainerFormat.JPEG, report.format)
        assertTrue(report.hasExif)
        assertTrue(report.hasXmp)
        assertTrue(report.hasIptc)
        assertTrue(report.hasIccProfile)
        assertTrue(report.hasEmbeddedThumbnail)
        assertTrue(report.hasCommentOrText)
        assertTrue(report.hasTrailingData)
        assertEquals(6, report.orientation)

        // Strip while keeping ICC
        val (keepResult, keepOut) = LosslessMetadataScrubber.stripLossless(jpeg, stripIccProfile = false)
        assertTrue(keepResult is LosslessStripResult.Stripped)
        assertNotNull(keepOut)
        val keepBytes = requireNotNull(keepOut)
        assertEquals(6, (keepResult as LosslessStripResult.Stripped).preservedOrientation)

        val afterKeep = LosslessMetadataScrubber.inspect(keepBytes)
        assertFalse(afterKeep.hasXmp)
        assertFalse(afterKeep.hasIptc)
        assertFalse(afterKeep.hasEmbeddedThumbnail)
        assertFalse(afterKeep.hasCommentOrText)
        assertFalse(afterKeep.hasTrailingData)
        assertTrue(afterKeep.hasIccProfile)
        assertEquals(6, afterKeep.orientation)
        // Ensure APP14 Adobe marker survived
        assertTrue(containsMarker(keepBytes, 0xEE))

        // Strip ICC as well
        val (dropResult, dropOut) = LosslessMetadataScrubber.stripLossless(jpeg, stripIccProfile = true)
        assertTrue(dropResult is LosslessStripResult.Stripped)
        val afterDrop = LosslessMetadataScrubber.inspect(requireNotNull(dropOut))
        assertFalse(afterDrop.hasIccProfile)
        assertEquals(6, afterDrop.orientation)
        assertTrue(containsMarker(dropOut, 0xEE))
    }

    @Test
    fun jpegOrientationOneEmitsNoApp1AndPreservesMultiScanProgressive() {
        val jpeg = buildJpeg(
            segments = listOf(
                0xE0 to "JFIF\u0000\u0001\u0001\u0000\u0000\u0001\u0000\u0001\u0000\u0000".toByteArray(Charsets.ISO_8859_1),
                0xE1 to buildExifApp1(orientation = 1, includeIfd1Thumb = false),
            ),
            scanChunks = listOf(
                byteArrayOf(0x00, 0x03, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00) to byteArrayOf(0x10, 0x20, 0x30),
                byteArrayOf(0x00, 0x01, 0x01, 0x00, 0x01, 0x3F, 0x00) to byteArrayOf(0x40, 0x50, 0x60),
            ),
            trailingBytes = ByteArray(0),
        )

        val (result, cleaned) = LosslessMetadataScrubber.stripLossless(jpeg, stripIccProfile = true)
        assertTrue(result is LosslessStripResult.Stripped)
        val out = requireNotNull(cleaned)
        assertFalse(containsMarker(out, 0xE1))
        val report = LosslessMetadataScrubber.inspect(out)
        assertFalse(report.hasExif)
        // Both scan payloads should remain intact inside the cleaned progressive JPEG
        val asText = String(out, Charsets.ISO_8859_1)
        assertTrue(asText.contains(String(byteArrayOf(0x10, 0x20, 0x30), Charsets.ISO_8859_1)))
        assertTrue(asText.contains(String(byteArrayOf(0x40, 0x50, 0x60), Charsets.ISO_8859_1)))
    }

    @Test
    fun pngStripsMetadataChunksKeepsSafeAncillaryAndOptionalIccp() {
        val ihdr = byteArrayOf(0, 0, 0, 1, 0, 0, 0, 1, 8, 2, 0, 0, 0)
        val idat = byteArrayOf(0x78, 0x9C.toByte(), 0x63, 0x00, 0x00, 0x00, 0x02, 0x00, 0x01)
        val png = buildPng(
            chunks = listOf(
                "IHDR" to ihdr,
                "tRNS" to byteArrayOf(0x00, 0x00),
                "iCCP" to "sRGB\u0000\u0000fake".toByteArray(Charsets.ISO_8859_1),
                "eXIf" to "MM\u0000*\u0000\u0000\u0000\u0008".toByteArray(Charsets.ISO_8859_1),
                "tEXt" to "Author\u0000Alice".toByteArray(Charsets.ISO_8859_1),
                "zTXt" to "Comment\u0000\u0000zlib".toByteArray(Charsets.ISO_8859_1),
                "iTXt" to "XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000<xmp/>".toByteArray(Charsets.ISO_8859_1),
                "tIME" to byteArrayOf(0x07, 0xEA.toByte(), 12, 28, 10, 0, 0),
                "IDAT" to idat,
                "IEND" to ByteArray(0),
            ),
            trailingBytes = "TRAILING".toByteArray(Charsets.ISO_8859_1),
        )

        val report = LosslessMetadataScrubber.inspect(png)
        assertEquals(ImageContainerFormat.PNG, report.format)
        assertTrue(report.hasExif)
        assertTrue(report.hasXmp)
        assertTrue(report.hasCommentOrText)
        assertTrue(report.hasIccProfile)
        assertTrue(report.hasTrailingData)

        // Keep ICC
        val (_, keepOut) = LosslessMetadataScrubber.stripLossless(png, stripIccProfile = false)
        val keepChunks = parsePngChunkTypes(requireNotNull(keepOut))
        assertEquals(listOf("IHDR", "tRNS", "iCCP", "IDAT", "IEND"), keepChunks)
        assertFalse(LosslessMetadataScrubber.inspect(keepOut).hasTrailingData)

        // Strip ICC
        val (_, dropOut) = LosslessMetadataScrubber.stripLossless(png, stripIccProfile = true)
        val dropChunks = parsePngChunkTypes(requireNotNull(dropOut))
        assertEquals(listOf("IHDR", "tRNS", "IDAT", "IEND"), dropChunks)
    }

    @Test
    fun webpClearsVp8xFlagsUpdatesRiffSizeAndDowngradesToSimpleWebp() {
        val vp8Payload = byteArrayOf(0x01, 0x02, 0x03) // odd length -> tests padding
        val vp8xFlags = 0x20 or 0x08 or 0x04 // ICC | EXIF | XMP
        val vp8xPayload = ByteArray(10).also { it[0] = vp8xFlags.toByte() }
        val webp = buildWebp(
            chunks = listOf(
                "VP8X" to vp8xPayload,
                "ICCP" to byteArrayOf(1, 2, 3, 4),
                "EXIF" to byteArrayOf(5, 6, 7),
                "XMP " to "<xmp/>".toByteArray(Charsets.ISO_8859_1),
                "VP8 " to vp8Payload,
            ),
            trailingBytes = byteArrayOf(0xDE.toByte(), 0xAD.toByte()),
        )

        val report = LosslessMetadataScrubber.inspect(webp)
        assertEquals(ImageContainerFormat.WEBP, report.format)
        assertTrue(report.hasIccProfile)
        assertTrue(report.hasExif)
        assertTrue(report.hasXmp)
        assertTrue(report.hasTrailingData)

        // Keep ICC: VP8X remains with only ICC flag (0x20), EXIF/XMP dropped
        val (_, keepOut) = LosslessMetadataScrubber.stripLossless(webp, stripIccProfile = false)
        val keepBytes = requireNotNull(keepOut)
        assertRiffSizeMatches(keepBytes)
        val keepChunks = parseWebpChunks(keepBytes)
        assertEquals(listOf("VP8X", "ICCP", "VP8 "), keepChunks.map { it.first })
        assertEquals(0x20, keepChunks[0].second[0].toInt() and 0xFF)
        assertArrayEquals(vp8Payload, keepChunks[2].second)

        // Strip ICC: VP8X has flags == 0 and single VP8 chunk -> downgrades to Simple WebP
        val (_, dropOut) = LosslessMetadataScrubber.stripLossless(webp, stripIccProfile = true)
        val dropBytes = requireNotNull(dropOut)
        assertRiffSizeMatches(dropBytes)
        val dropChunks = parseWebpChunks(dropBytes)
        assertEquals(listOf("VP8 "), dropChunks.map { it.first })
        assertArrayEquals(vp8Payload, dropChunks[0].second)
    }

    @Test
    fun hostileZeroByteAndTruncatedHeadersReturnUnsupportedWithoutThrowing() {
        val cases = listOf(
            ByteArray(0),
            byteArrayOf(0xFF.toByte()),
            byteArrayOf(0xFF.toByte(), 0xD8.toByte()), // JPEG SOI only, no EOI
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0x00), // truncated length
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47), // truncated PNG signature
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00), // truncated PNG chunk hdr
            "RIFF\u0004\u0000\u0000\u0000WEB".toByteArray(Charsets.ISO_8859_1), // 11-byte WebP
            "RIFF\u0004\u0000\u0000\u0000WEBP".toByteArray(Charsets.ISO_8859_1), // WebP with 0 chunks
        )
        for (input in cases) {
            LosslessMetadataScrubber.inspect(input)
            val (result, out) = LosslessMetadataScrubber.stripLossless(input)
            assertEquals(LosslessStripResult.UnsupportedContainer, result)
            assertEquals(null, out)
        }
    }

    @Test
    fun hostileMalformedAndOversizedLengthFieldsDoNotOomOrThrow() {
        // 1. JPEG with segment length < 2 (0x0001)
        val jpegBadLen = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE1.toByte(), 0x00, 0x01,
            0xFF.toByte(), 0xD9.toByte(),
        )
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(jpegBadLen).first)

        // 2. JPEG with segment length claiming 65535 bytes on a tiny payload
        val jpegOversizedLen = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE1.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x01, 0x02,
        )
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(jpegOversizedLen).first)

        // 3. PNG with fake 0x7FFFFFFF (2 GiB) chunk length
        val pngHugeLen = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            write(byteArrayOf(0x7F, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
            write("tEXt".toByteArray(Charsets.ISO_8859_1))
            write(byteArrayOf(1, 2, 3, 4))
        }.toByteArray()
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(pngHugeLen).first)

        // 4. PNG with high-bit set (0xFFFFFFFF) invalid chunk length
        val pngNegLen = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            write(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
            write("IDAT".toByteArray(Charsets.ISO_8859_1))
        }.toByteArray()
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(pngNegLen).first)

        // 5. WebP with oversized fake RIFF size (0xFFFFFFFF) and oversized chunk length
        val webpHugeRiff = ByteArrayOutputStream().apply {
            write("RIFF".toByteArray(Charsets.ISO_8859_1))
            write(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
            write("WEBP".toByteArray(Charsets.ISO_8859_1))
            write("VP8 ".toByteArray(Charsets.ISO_8859_1))
            write(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F))
            write(byteArrayOf(0x01, 0x02))
        }.toByteArray()
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(webpHugeRiff).first)
    }

    @Test
    fun hostileCorruptVp8xFlagsAndInvalidVp8xSizeAreRejected() {
        // Corrupt VP8X reserved bits set (bit 7 = 0x80, bit 0 = 0x01)
        val corruptFlagsPayload = ByteArray(10).also { it[0] = 0x81.toByte() }
        val corruptFlagsWebp = buildWebp(
            chunks = listOf(
                "VP8X" to corruptFlagsPayload,
                "VP8 " to byteArrayOf(1, 2, 3, 4),
            ),
            trailingBytes = ByteArray(0),
        )
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(corruptFlagsWebp).first)

        // Wrong VP8X payload size (8 bytes instead of 10)
        val badSizeWebp = buildWebp(
            chunks = listOf(
                "VP8X" to ByteArray(8),
                "VP8 " to byteArrayOf(1, 2, 3, 4),
            ),
            trailingBytes = ByteArray(0),
        )
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(badSizeWebp).first)
    }

    @Test
    fun fileStreamingBatchHandlesMixedValidAndHostileInputsWithoutCorruptingOriginals() {
        val tempDir = java.nio.file.Files.createTempDirectory("kerf_stream_batch_test").toFile()
        try {
            val validJpeg = buildJpeg(
                segments = listOf(
                    0xE0 to "JFIF\u0000\u0001\u0002\u0000\u0000\u0001\u0000\u0001\u0000\u0000".toByteArray(Charsets.ISO_8859_1),
                    0xE1 to buildExifApp1(orientation = 8, includeIfd1Thumb = true),
                ),
                scanChunks = listOf(
                    byteArrayOf(0x00, 0x03, 0x01, 0x11, 0x00, 0x00, 0x3F, 0x00) to ByteArray(32 * 1024) { 0x42 },
                ),
                trailingBytes = "TRAILER".toByteArray(Charsets.ISO_8859_1),
            )
            val validWebp = buildWebp(
                chunks = listOf(
                    "VP8X" to ByteArray(10).also { it[0] = (0x20 or 0x08).toByte() },
                    "ICCP" to byteArrayOf(1, 2, 3, 4),
                    "EXIF" to byteArrayOf(9, 8, 7),
                    "VP8L" to ByteArray(24 * 1024) { 0x11 },
                ),
                trailingBytes = byteArrayOf(0xCA.toByte(), 0xFE.toByte()),
            )
            val hostileBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0x00, 0x99.toByte())

            val jpegIn = java.io.File(tempDir, "in.jpg").apply { writeBytes(validJpeg) }
            val webpIn = java.io.File(tempDir, "in.webp").apply { writeBytes(validWebp) }
            val badIn = java.io.File(tempDir, "bad.jpg").apply { writeBytes(hostileBytes) }

            val jpegOut = java.io.File(tempDir, "out.jpg")
            val webpOut = java.io.File(tempDir, "out.webp")
            val badOut = java.io.File(tempDir, "out_bad.jpg")

            val r1 = LosslessMetadataScrubber.stripLossless(jpegIn, jpegOut, stripIccProfile = false)
            val r2 = LosslessMetadataScrubber.stripLossless(webpIn, webpOut, stripIccProfile = true)
            val r3 = LosslessMetadataScrubber.stripLossless(badIn, badOut, stripIccProfile = false)

            assertTrue(r1 is LosslessStripResult.Stripped)
            assertEquals(8, (r1 as LosslessStripResult.Stripped).preservedOrientation)
            assertTrue(r2 is LosslessStripResult.Stripped)
            assertEquals(LosslessStripResult.UnsupportedContainer, r3)

            // Verify streamed WebP downgraded to Simple WebP with accurate RIFF size
            val webpOutBytes = webpOut.readBytes()
            assertRiffSizeMatches(webpOutBytes)
            assertEquals(listOf("VP8L"), parseWebpChunks(webpOutBytes).map { it.first })

            // Verify originals were never mutated
            assertArrayEquals(validJpeg, jpegIn.readBytes())
            assertArrayEquals(validWebp, webpIn.readBytes())
            assertArrayEquals(hostileBytes, badIn.readBytes())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // --- Synthetic container builders ---

    private fun buildExifApp1(orientation: Int, includeIfd1Thumb: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1))
        val tiff = ByteBuffer.allocate(if (includeIfd1Thumb) 64 else 32).order(ByteOrder.LITTLE_ENDIAN)
        tiff.put('I'.code.toByte())
        tiff.put('I'.code.toByte())
        tiff.putShort(42)
        tiff.putInt(8) // IFD0 offset
        // IFD0: 1 entry (Orientation tag 0x0112)
        tiff.putShort(1)
        tiff.putShort(0x0112)
        tiff.putShort(3) // SHORT
        tiff.putInt(1)
        tiff.putShort(orientation.toShort())
        tiff.putShort(0)
        // Next IFD offset
        tiff.putInt(if (includeIfd1Thumb) 26 else 0)
        if (includeIfd1Thumb) {
            tiff.putShort(1)
            tiff.putShort(0x0201) // JPEGInterchangeFormat
            tiff.putShort(4)
            tiff.putInt(1)
            tiff.putInt(44)
            tiff.putInt(0)
        }
        val tiffBytes = ByteArray(tiff.position())
        tiff.flip()
        tiff.get(tiffBytes)
        out.write(tiffBytes)
        return out.toByteArray()
    }

    private fun buildJpeg(
        segments: List<Pair<Int, ByteArray>>,
        scanChunks: List<Pair<ByteArray, ByteArray>>,
        trailingBytes: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xD8)
        for ((marker, payload) in segments) {
            val len = payload.size + 2
            out.write(0xFF)
            out.write(marker)
            out.write((len shr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(payload)
        }
        for ((header, data) in scanChunks) {
            val len = header.size + 2
            out.write(0xFF)
            out.write(0xDA)
            out.write((len shr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(header)
            out.write(data)
        }
        out.write(0xFF)
        out.write(0xD9)
        out.write(trailingBytes)
        return out.toByteArray()
    }

    private fun containsMarker(bytes: ByteArray, targetMarker: Int): Boolean {
        var pos = 2
        while (pos + 1 < bytes.size) {
            if ((bytes[pos].toInt() and 0xFF) != 0xFF) return false
            val marker = bytes[pos + 1].toInt() and 0xFF
            pos += 2
            if (marker == 0xDA || marker == 0xD9) return false
            if (marker == targetMarker) return true
            if (pos + 1 >= bytes.size) return false
            val len = ((bytes[pos].toInt() and 0xFF) shl 8) or (bytes[pos + 1].toInt() and 0xFF)
            pos += len
        }
        return false
    }

    private fun buildPng(
        chunks: List<Pair<String, ByteArray>>,
        trailingBytes: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        for ((type, payload) in chunks) {
            val buf = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size)
            out.write(buf.array())
            out.write(type.toByteArray(Charsets.ISO_8859_1))
            out.write(payload)
            // Dummy CRC (4 bytes)
            out.write(byteArrayOf(0, 0, 0, 0))
        }
        out.write(trailingBytes)
        return out.toByteArray()
    }

    private fun parsePngChunkTypes(bytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        var pos = 8
        while (pos + 8 <= bytes.size) {
            val len = ByteBuffer.wrap(bytes, pos, 4).order(ByteOrder.BIG_ENDIAN).int
            val type = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
            result.add(type)
            pos += 12 + len
            if (type == "IEND") break
        }
        return result
    }

    private fun buildWebp(
        chunks: List<Pair<String, ByteArray>>,
        trailingBytes: ByteArray,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        body.write("WEBP".toByteArray(Charsets.ISO_8859_1))
        for ((fourCc, payload) in chunks) {
            body.write(fourCc.toByteArray(Charsets.ISO_8859_1))
            val lenBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.size)
            body.write(lenBuf.array())
            body.write(payload)
            if (payload.size % 2 == 1) body.write(0)
        }
        val bodyBytes = body.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.ISO_8859_1))
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(bodyBytes.size).array())
        out.write(bodyBytes)
        out.write(trailingBytes)
        return out.toByteArray()
    }

    private fun parseWebpChunks(bytes: ByteArray): List<Pair<String, ByteArray>> {
        val result = mutableListOf<Pair<String, ByteArray>>()
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val fourCc = String(bytes, pos, 4, Charsets.ISO_8859_1)
            val len = ByteBuffer.wrap(bytes, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val payload = bytes.copyOfRange(pos + 8, pos + 8 + len)
            result.add(fourCc to payload)
            pos += 8 + len + (len and 1)
        }
        return result
    }

    private fun assertRiffSizeMatches(bytes: ByteArray) {
        val declared = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(bytes.size - 8, declared)
    }
}
