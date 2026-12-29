package io.github.nrshafi.kerf.tools.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class IsoBmffMetadataScrubberTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun mp4ScrubsPrivacyBoxesAndTimestampsWithoutShiftingOffsets() {
        val mdatPayload = byteArrayOf(0x00, 0x00, 0x00, 0x02, 0x67, 0x42, 0xC0.toByte(), 0x1E, 0xDE.toByte(), 0xAD.toByte())
        val stcoOffsetValue = 0x00000456
        val mvhdV0 = fullBox("mvhd", version = 0, flags = 0, body = concat(
            u32(0xDEADBEEF.toInt()), // creation_time
            u32(0xCAFEBABE.toInt()), // modification_time
            u32(1000),               // timescale
            u32(5000),               // duration
            ByteArray(76),
        ))
        val tkhdV1 = fullBox("tkhd", version = 1, flags = 3, body = concat(
            u64(0x1122334455667788L), // creation_time
            u64(0x0102030405060708L), // modification_time
            u32(1),                   // track_ID
            u32(0),                   // reserved
            u64(5000L),               // duration
            ByteArray(60),
        ))
        val mdhdV0 = fullBox("mdhd", version = 0, flags = 0, body = concat(
            u32(123456),
            u32(654321),
            u32(48000),
            u32(240000),
            ByteArray(4),
        ))
        val stco = fullBox("stco", version = 0, flags = 0, body = concat(u32(1), u32(stcoOffsetValue)))
        val stbl = box("stbl", stco)
        val minf = box("minf", stbl)
        val mdia = box("mdia", concat(mdhdV0, minf))
        val udta = box("udta", concat(
            box(String(byteArrayOf(0xA9.toByte(), 'x'.code.toByte(), 'y'.code.toByte(), 'z'.code.toByte()), Charsets.ISO_8859_1), "+23.8103+090.4125/".toByteArray(Charsets.ISO_8859_1)),
            box(String(byteArrayOf(0xA9.toByte(), 'm'.code.toByte(), 'a'.code.toByte(), 'k'.code.toByte()), Charsets.ISO_8859_1), "AcmePhone".toByteArray(Charsets.ISO_8859_1)),
            box(String(byteArrayOf(0xA9.toByte(), 'c'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte()), Charsets.ISO_8859_1), "Private memo".toByteArray(Charsets.ISO_8859_1)),
        ))
        val meta = fullBox("meta", version = 0, flags = 0, body = "com.apple.quicktime.location.ISO6709+23.8+90.4/".toByteArray(Charsets.ISO_8859_1))
        val trak = box("trak", concat(tkhdV1, mdia))
        val moov = box("moov", concat(mvhdV0, trak, udta, meta))
        val xmpUuid = box("uuid", concat(
            byteArrayOf(
                0xBE.toByte(), 0x7A.toByte(), 0xCF.toByte(), 0xCB.toByte(),
                0x97.toByte(), 0xA9.toByte(), 0x42.toByte(), 0xE8.toByte(),
                0x9C.toByte(), 0x71.toByte(), 0x99.toByte(), 0x94.toByte(),
                0x91.toByte(), 0xE3.toByte(), 0xAF.toByte(), 0xAC.toByte(),
            ),
            "<x:xmpmeta>secret</x:xmpmeta>".toByteArray(Charsets.ISO_8859_1),
        ))
        val ftyp = box("ftyp", concat("isom".toByteArray(), u32(0x200), "isommp42".toByteArray()))
        val mdat = box("mdat", mdatPayload)
        val mp4 = concat(ftyp, moov, xmpUuid, mdat)

        val report = LosslessMetadataScrubber.inspect(mp4)
        assertEquals(ImageContainerFormat.MP4, report.format)
        assertTrue(report.hasLocation)
        assertTrue(report.hasDeviceInfo)
        assertTrue(report.hasTimestamp)
        assertTrue(report.hasXmp)
        assertTrue(report.hasCommentOrText)
        assertTrue(report.metadataBytes > 0L)

        // ByteArray strip
        val (result, cleanedOpt) = LosslessMetadataScrubber.stripLossless(mp4)
        assertTrue(result is LosslessStripResult.Stripped)
        val cleaned = requireNotNull(cleanedOpt)
        assertEquals(mp4.size, cleaned.size)

        val cleanedText = String(cleaned, Charsets.ISO_8859_1)
        assertFalse(cleanedText.contains("23.8103"))
        assertFalse(cleanedText.contains("AcmePhone"))
        assertFalse(cleanedText.contains("Private memo"))
        assertFalse(cleanedText.contains("x:xmpmeta"))

        // Verify stco and mdat bytes remain bit-for-bit identical at original offsets
        val stcoIdx = indexOfAscii(cleaned, "stco")
        assertTrue(stcoIdx > 0)
        assertEquals(stcoOffsetValue, readIntBE(cleaned, stcoIdx + 12))
        val mdatIdx = indexOfAscii(cleaned, "mdat")
        assertTrue(mdatIdx > 0)
        assertArrayEquals(mdatPayload, cleaned.copyOfRange(mdatIdx + 4, mdatIdx + 4 + mdatPayload.size))

        // Re-inspect reports zero privacy metadata
        val after = LosslessMetadataScrubber.inspect(cleaned)
        assertEquals(ImageContainerFormat.MP4, after.format)
        assertFalse(after.hasLocation)
        assertFalse(after.hasDeviceInfo)
        assertFalse(after.hasTimestamp)
        assertFalse(after.hasXmp)
        assertFalse(after.hasCommentOrText)
        assertEquals(0, after.metadataSegmentCount)

        // File streaming strip produces identical bytes
        val inFile = tempFolder.newFile("sample.mp4")
        val outFile = tempFolder.newFile("sample_clean.mp4")
        Files.write(inFile.toPath(), mp4)
        val fileResult = LosslessMetadataScrubber.stripLossless(inFile, outFile)
        assertTrue(fileResult is LosslessStripResult.Stripped)
        assertArrayEquals(cleaned, Files.readAllBytes(outFile.toPath()))
    }

    @Test
    fun movLargeSizeUdtaIsReplacedWithEqualSizeFreeBox() {
        val ftyp = box("ftyp", concat("qt  ".toByteArray(), u32(0), "qt  ".toByteArray()))
        val secret = "SecretLocation+23.7+90.4/".toByteArray(Charsets.ISO_8859_1)
        val largeUdta = largeBox("udta", secret)
        val mdat = box("mdat", byteArrayOf(1, 2, 3, 4))
        val mov = concat(ftyp, largeUdta, mdat)

        val (result, cleanedOpt) = LosslessMetadataScrubber.stripLossless(mov)
        assertTrue(result is LosslessStripResult.Stripped)
        val cleaned = requireNotNull(cleanedOpt)
        assertEquals(mov.size, cleaned.size)
        assertEquals("free", String(cleaned, ftyp.size + 4, 4, Charsets.ISO_8859_1))
        assertEquals(1, readIntBE(cleaned, ftyp.size))
        assertEquals(largeUdta.size.toLong(), readLongBE(cleaned, ftyp.size + 8))
        assertFalse(String(cleaned, Charsets.ISO_8859_1).contains("SecretLocation"))
    }

    @Test
    fun heicMetaBeforeMdatWipesExifAndXmpPreservingPrimaryPixelsAndProperties() {
        val hvc1Bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08)
        val exifBytes = "Exif\u0000\u0000SECRET_GPS_DATA".toByteArray(Charsets.ISO_8859_1)
        val xmpBytes = "<x:xmpmeta>SECRET_XMP</x:xmpmeta>".toByteArray(Charsets.ISO_8859_1)
        val ftyp = box("ftyp", concat("heic".toByteArray(), u32(0), "mif1heic".toByteArray()))
        val mdatPayload = concat(hvc1Bytes, exifBytes, xmpBytes)

        val infe1 = fullBox("infe", version = 2, flags = 0, body = concat(u16(1), u16(0), "hvc1".toByteArray(), byteArrayOf(0)))
        val infe2 = fullBox("infe", version = 2, flags = 0, body = concat(u16(2), u16(0), "Exif".toByteArray(), "Exif\u0000".toByteArray()))
        val infe3 = fullBox("infe", version = 2, flags = 0, body = concat(
            u16(3),
            u16(0),
            "mime".toByteArray(),
            "\u0000application/rdf+xml\u0000".toByteArray(),
        ))
        val iinf = fullBox("iinf", version = 0, flags = 0, body = concat(u16(3), infe1, infe2, infe3))
        val cdscExif = box("cdsc", concat(u16(2), u16(1), u16(1)))
        val cdscXmp = box("cdsc", concat(u16(3), u16(1), u16(1)))
        val thmb = box("thmb", concat(u16(9), u16(1), u16(1)))
        val iref = fullBox("iref", version = 0, flags = 0, body = concat(cdscExif, cdscXmp, thmb))
        val colr = box("colr", concat("prof".toByteArray(), byteArrayOf(0x01, 0x02)))
        val irot = box("irot", byteArrayOf(3)) // 270° CCW -> EXIF 6
        val ipco = box("ipco", concat(colr, irot))
        val iprp = box("iprp", ipco)

        // Pre-compute meta size so iloc absolute offsets point exactly into mdat
        val placeholderIloc = buildIlocV1(
            item1Offset = 0, item1Len = hvc1Bytes.size, item1Method = 0,
            item2Offset = 0, item2Len = exifBytes.size, item2Method = 0,
            item3Offset = 0, item3Len = xmpBytes.size, item3Method = 0,
        )
        val metaPlaceholder = fullBox("meta", version = 0, flags = 0, body = concat(iinf, iref, iprp, placeholderIloc))
        val mdatPayloadOffset = ftyp.size + metaPlaceholder.size + 8
        val realIloc = buildIlocV1(
            item1Offset = mdatPayloadOffset, item1Len = hvc1Bytes.size, item1Method = 0,
            item2Offset = mdatPayloadOffset + hvc1Bytes.size, item2Len = exifBytes.size, item2Method = 0,
            item3Offset = mdatPayloadOffset + hvc1Bytes.size + exifBytes.size, item3Len = xmpBytes.size, item3Method = 0,
        )
        val meta = fullBox("meta", version = 0, flags = 0, body = concat(iinf, iref, iprp, realIloc))
        val heic = concat(ftyp, meta, box("mdat", mdatPayload))

        val report = LosslessMetadataScrubber.inspect(heic)
        assertEquals(ImageContainerFormat.HEIF, report.format)
        assertTrue(report.hasExif)
        assertTrue(report.hasXmp)
        assertTrue(report.hasIccProfile)
        assertTrue(report.hasEmbeddedThumbnail)
        assertEquals(6, report.orientation)
        assertEquals((exifBytes.size + xmpBytes.size).toLong(), report.metadataBytes)

        val (result, cleanedOpt) = LosslessMetadataScrubber.stripLossless(heic)
        assertTrue(result is LosslessStripResult.Stripped)
        val cleaned = requireNotNull(cleanedOpt)
        assertEquals(heic.size, cleaned.size)

        // Primary hvc1 pixels untouched
        assertArrayEquals(hvc1Bytes, cleaned.copyOfRange(mdatPayloadOffset, mdatPayloadOffset + hvc1Bytes.size))
        // Exif & XMP payloads zeroed
        assertArrayEquals(ByteArray(exifBytes.size), cleaned.copyOfRange(mdatPayloadOffset + hvc1Bytes.size, mdatPayloadOffset + hvc1Bytes.size + exifBytes.size))
        assertArrayEquals(ByteArray(xmpBytes.size), cleaned.copyOfRange(mdatPayloadOffset + hvc1Bytes.size + exifBytes.size, mdatPayloadOffset + mdatPayload.size))
        val asText = String(cleaned, Charsets.ISO_8859_1)
        assertFalse(asText.contains("SECRET_GPS_DATA"))
        assertFalse(asText.contains("SECRET_XMP"))
        assertFalse(asText.contains("application/rdf+xml"))
        assertTrue(asText.contains("void"))
        assertTrue(asText.contains("prof"))

        // Re-inspect confirms no Exif/XMP remain while ICC/thmb/irot remain intact
        val after = LosslessMetadataScrubber.inspect(cleaned)
        assertEquals(ImageContainerFormat.HEIF, after.format)
        assertFalse(after.hasExif)
        assertFalse(after.hasXmp)
        assertTrue(after.hasIccProfile)
        assertTrue(after.hasEmbeddedThumbnail)
        assertEquals(6, after.orientation)
    }

    @Test
    fun avifMdatBeforeMetaWithIdatItemScrubsViaFileSink() {
        val imagePixels = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte())
        val idatExif = "Exif\u0000\u0000AVIF_SECRET".toByteArray(Charsets.ISO_8859_1)
        val ftyp = box("ftyp", concat("mif1".toByteArray(), u32(0), "avifmif1".toByteArray()))
        val mdat = box("mdat", imagePixels)
        val mdatPayloadOffset = ftyp.size + 8

        val infe1 = fullBox("infe", version = 2, flags = 0, body = concat(u16(1), u16(0), "av01".toByteArray(), byteArrayOf(0)))
        val infe2 = fullBox("infe", version = 2, flags = 0, body = concat(u16(2), u16(0), "Exif".toByteArray(), "Exif\u0000".toByteArray()))
        val iinf = fullBox("iinf", version = 0, flags = 0, body = concat(u16(2), infe1, infe2))
        val idat = box("idat", idatExif)
        val iloc = buildIlocV1(
            item1Offset = mdatPayloadOffset, item1Len = imagePixels.size, item1Method = 0,
            item2Offset = 0, item2Len = idatExif.size, item2Method = 1,
            item3Offset = null, item3Len = 0, item3Method = 0,
        )
        val meta = fullBox("meta", version = 0, flags = 0, body = concat(iinf, idat, iloc))
        val avif = concat(ftyp, mdat, meta)

        val inFile = tempFolder.newFile("photo.avif")
        val outFile = tempFolder.newFile("photo_clean.avif")
        Files.write(inFile.toPath(), avif)

        val result = LosslessMetadataScrubber.stripLossless(inFile, outFile)
        assertTrue(result is LosslessStripResult.Stripped)
        val cleaned = Files.readAllBytes(outFile.toPath())
        assertEquals(avif.size, cleaned.size)
        assertArrayEquals(imagePixels, cleaned.copyOfRange(mdatPayloadOffset, mdatPayloadOffset + imagePixels.size))
        assertFalse(String(cleaned, Charsets.ISO_8859_1).contains("AVIF_SECRET"))
        val after = LosslessMetadataScrubber.inspect(cleaned)
        assertEquals(ImageContainerFormat.HEIF, after.format)
        assertFalse(after.hasExif)
    }

    @Test
    fun hostileIsoBmffInputsFailSafelyWithoutExceptions() {
        val truncatedFtyp = byteArrayOf(0, 0, 0, 20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'm'.code.toByte())
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(truncatedFtyp).first)

        val ftyp = box("ftyp", concat("isom".toByteArray(), u32(0), "isom".toByteArray()))
        val badBoxBeyondEof = concat(ftyp, u32(99999), "moov".toByteArray())
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(badBoxBeyondEof).first)

        // Overlapping iloc: Exif item overlaps primary hvc1 pixels -> MUST reject
        val heicFtyp = box("ftyp", concat("heic".toByteArray(), u32(0), "mif1heic".toByteArray()))
        val infe1 = fullBox("infe", version = 2, flags = 0, body = concat(u16(1), u16(0), "hvc1".toByteArray(), byteArrayOf(0)))
        val infe2 = fullBox("infe", version = 2, flags = 0, body = concat(u16(2), u16(0), "Exif".toByteArray(), "Exif\u0000".toByteArray()))
        val iinf = fullBox("iinf", version = 0, flags = 0, body = concat(u16(2), infe1, infe2))
        val placeholderIloc = buildIlocV1(0, 10, 0, 0, 10, 0, null, 0, 0)
        val metaLen = fullBox("meta", 0, 0, concat(iinf, placeholderIloc)).size
        val mdatStart = heicFtyp.size + metaLen + 8
        val overlapIloc = buildIlocV1(mdatStart, 10, 0, mdatStart + 4, 6, 0, null, 0, 0)
        val overlapHeic = concat(heicFtyp, fullBox("meta", 0, 0, concat(iinf, overlapIloc)), box("mdat", ByteArray(16) { 0x55 }))
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(overlapHeic).first)

        // Corrupt iloc offset_size = 3
        val badIloc = fullBox("iloc", version = 0, flags = 0, body = byteArrayOf(0x34, 0x00, 0x00, 0x00))
        val badIlocHeic = concat(heicFtyp, fullBox("meta", 0, 0, concat(iinf, badIloc)), box("mdat", ByteArray(16)))
        assertEquals(LosslessStripResult.UnsupportedContainer, LosslessMetadataScrubber.stripLossless(badIlocHeic).first)
    }

    private fun buildIlocV1(
        item1Offset: Int,
        item1Len: Int,
        item1Method: Int,
        item2Offset: Int,
        item2Len: Int,
        item2Method: Int,
        item3Offset: Int?,
        item3Len: Int,
        item3Method: Int,
    ): ByteArray {
        val count = if (item3Offset != null) 3 else 2
        val out = ByteArrayOutputStream()
        out.write(0x44) // offsetSize=4, lengthSize=4
        out.write(0x00) // baseOffsetSize=0, indexSize=0
        out.write(u16(count))
        fun addItem(id: Int, method: Int, off: Int, len: Int) {
            out.write(u16(id))
            out.write(u16(method))
            out.write(u16(0)) // data_reference_index
            out.write(u16(1)) // extent_count
            out.write(u32(off))
            out.write(u32(len))
        }
        addItem(1, item1Method, item1Offset, item1Len)
        addItem(2, item2Method, item2Offset, item2Len)
        if (item3Offset != null) {
            addItem(3, item3Method, item3Offset, item3Len)
        }
        return fullBox("iloc", version = 1, flags = 0, body = out.toByteArray())
    }

    private fun box(type: String, payload: ByteArray): ByteArray =
        concat(u32(8 + payload.size), type.toByteArray(Charsets.ISO_8859_1), payload)

    private fun largeBox(type: String, payload: ByteArray): ByteArray =
        concat(u32(1), type.toByteArray(Charsets.ISO_8859_1), u64((16 + payload.size).toLong()), payload)

    private fun fullBox(type: String, version: Int, flags: Int, body: ByteArray): ByteArray {
        val verFlags = byteArrayOf(
            version.toByte(),
            ((flags ushr 16) and 0xFF).toByte(),
            ((flags ushr 8) and 0xFF).toByte(),
            (flags and 0xFF).toByte(),
        )
        return box(type, concat(verFlags, body))
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p)
        return out.toByteArray()
    }

    private fun u16(value: Int): ByteArray =
        byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())

    private fun u32(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array()

    private fun u64(value: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(value).array()

    private fun readIntBE(data: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).int

    private fun readLongBE(data: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(data, offset, 8).order(ByteOrder.BIG_ENDIAN).long

    private fun indexOfAscii(data: ByteArray, needle: String): Int {
        val bytes = needle.toByteArray(Charsets.ISO_8859_1)
        outer@ for (i in 0..(data.size - bytes.size)) {
            for (j in bytes.indices) {
                if (data[i + j] != bytes[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
