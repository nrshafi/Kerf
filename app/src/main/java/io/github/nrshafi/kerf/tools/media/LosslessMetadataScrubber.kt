package io.github.nrshafi.kerf.tools.media

import java.io.ByteArrayOutputStream
import java.io.OutputStream

enum class ImageContainerFormat {
    JPEG,
    PNG,
    WEBP,
    UNKNOWN,
}

data class ContainerPrivacyReport(
    val format: ImageContainerFormat,
    val hasExif: Boolean = false,
    val hasXmp: Boolean = false,
    val hasIptc: Boolean = false,
    val hasCommentOrText: Boolean = false,
    val hasIccProfile: Boolean = false,
    val hasEmbeddedThumbnail: Boolean = false,
    val hasTrailingData: Boolean = false,
    val orientation: Int = 1,
    val metadataSegmentCount: Int = 0,
    val metadataBytes: Long = 0L,
)

sealed interface LosslessStripResult {
    data class Stripped(
        val format: ImageContainerFormat,
        val removedSegments: Int,
        val bytesRemoved: Long,
        val preservedOrientation: Int,
    ) : LosslessStripResult

    data object UnsupportedContainer : LosslessStripResult
}

/**
 * Pure Kotlin clean-room binary metadata inspector and lossless stripper for
 * JPEG (APP1/APP2/APP13/COM/trailing data), PNG (eXIf/tEXt/zTXt/iTXt/tIME/iCCP/trailing data),
 * and WebP (RIFF VP8X flags, EXIF/XMP/ICCP chunks). Zero Android dependencies.
 */
object LosslessMetadataScrubber {
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val EXIF_APP1_PREFIX = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
    private val XMP_APP1_PREFIX = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.ISO_8859_1)
    private val XMP_EXT_APP1_PREFIX = "http://ns.adobe.com/xmp/extension/\u0000".toByteArray(Charsets.ISO_8859_1)
    private val ICC_APP2_PREFIX = "ICC_PROFILE\u0000".toByteArray(Charsets.ISO_8859_1)
    private val PNG_XMP_KEYWORD = "XML:com.adobe.xmp".toByteArray(Charsets.ISO_8859_1)

    private val PNG_SAFE_ANCILLARY = setOf(
        "tRNS", "gAMA", "cHRM", "sRGB", "sBIT", "bKGD", "pHYs", "acTL", "fcTL", "fdAT",
    )

    private const val WEBP_FLAG_ICC = 0x20
    private const val WEBP_FLAG_EXIF = 0x08
    private const val WEBP_FLAG_XMP = 0x04

    fun detectFormat(bytes: ByteArray): ImageContainerFormat {
        if (bytes.size >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8
        ) {
            return ImageContainerFormat.JPEG
        }
        if (bytes.size >= PNG_SIGNATURE.size && matchesAt(bytes, 0, PNG_SIGNATURE)) {
            return ImageContainerFormat.PNG
        }
        if (bytes.size >= 12 &&
            asciiEquals(bytes, 0, "RIFF") &&
            asciiEquals(bytes, 8, "WEBP")
        ) {
            return ImageContainerFormat.WEBP
        }
        return ImageContainerFormat.UNKNOWN
    }

    fun inspect(bytes: ByteArray): ContainerPrivacyReport {
        return when (detectFormat(bytes)) {
            ImageContainerFormat.JPEG -> processJpeg(bytes, output = null, stripIccProfile = false, preserveOrientation = true).report
            ImageContainerFormat.PNG -> processPng(bytes, output = null, stripIccProfile = false).report
            ImageContainerFormat.WEBP -> processWebp(bytes, output = null, stripIccProfile = false).report
            ImageContainerFormat.UNKNOWN -> ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
        }
    }

    fun stripLossless(
        bytes: ByteArray,
        stripIccProfile: Boolean = false,
        preserveOrientation: Boolean = true,
    ): Pair<LosslessStripResult, ByteArray?> {
        val out = ByteArrayOutputStream(bytes.size)
        val result = stripLossless(bytes, out, stripIccProfile, preserveOrientation)
        return if (result is LosslessStripResult.Stripped) {
            result to out.toByteArray()
        } else {
            result to null
        }
    }

    fun stripLossless(
        bytes: ByteArray,
        output: OutputStream,
        stripIccProfile: Boolean = false,
        preserveOrientation: Boolean = true,
    ): LosslessStripResult {
        return when (detectFormat(bytes)) {
            ImageContainerFormat.JPEG -> processJpeg(bytes, output, stripIccProfile, preserveOrientation).result
            ImageContainerFormat.PNG -> processPng(bytes, output, stripIccProfile).result
            ImageContainerFormat.WEBP -> processWebp(bytes, output, stripIccProfile).result
            ImageContainerFormat.UNKNOWN -> LosslessStripResult.UnsupportedContainer
        }
    }

    private data class ProcessOutcome(
        val report: ContainerPrivacyReport,
        val result: LosslessStripResult,
    )

    private fun processJpeg(
        bytes: ByteArray,
        output: OutputStream?,
        stripIccProfile: Boolean,
        preserveOrientation: Boolean,
    ): ProcessOutcome {
        // First pass: detect orientation & report so we can inject minimal APP1 right after leading APP0.
        var hasExif = false
        var hasXmp = false
        var hasIptc = false
        var hasComment = false
        var hasIcc = false
        var hasThumbnail = false
        var hasTrailing = false
        var orientation = 1
        var metaSegments = 0
        var metaBytes = 0L

        val segmentsToWrite = if (output != null) mutableListOf<IntRange>() else null
        var pos = 2
        var sawEoi = false

        while (pos < bytes.size) {
            val segStart = pos
            if ((bytes[pos].toInt() and 0xFF) != 0xFF) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.JPEG),
                    LosslessStripResult.UnsupportedContainer,
                )
            }
            while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) == 0xFF) {
                pos++
            }
            if (pos >= bytes.size) break
            val marker = bytes[pos++].toInt() and 0xFF

            if (marker == 0x00 || marker == 0xD8) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.JPEG),
                    LosslessStripResult.UnsupportedContainer,
                )
            }

            if (marker == 0xD9) {
                segmentsToWrite?.add(segStart until pos)
                sawEoi = true
                if (pos < bytes.size) {
                    val trailingLen = bytes.size - pos
                    val hasNonZero = (pos until bytes.size).any { bytes[it].toInt() != 0 }
                    if (hasNonZero) {
                        hasTrailing = true
                        metaSegments++
                        metaBytes += trailingLen.toLong()
                    }
                }
                break
            }

            // Standalone markers without length field (TEM, RST0..RST7)
            if (marker == 0x01 || marker in 0xD0..0xD7) {
                segmentsToWrite?.add(segStart until pos)
                continue
            }

            if (pos + 2 > bytes.size) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.JPEG),
                    LosslessStripResult.UnsupportedContainer,
                )
            }
            val segLen = readU16BE(bytes, pos)
            if (segLen < 2 || pos + segLen > bytes.size) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.JPEG),
                    LosslessStripResult.UnsupportedContainer,
                )
            }
            val payloadStart = pos + 2
            val payloadEnd = pos + segLen
            val payloadLen = segLen - 2
            val totalSegLen = payloadEnd - segStart

            when {
                marker == 0xE0 || marker == 0xEE -> {
                    // Preserve JFIF (APP0) and Adobe color transform (APP14).
                    segmentsToWrite?.add(segStart until payloadEnd)
                }
                marker == 0xE1 -> {
                    if (payloadLen >= EXIF_APP1_PREFIX.size && matchesAt(bytes, payloadStart, EXIF_APP1_PREFIX)) {
                        hasExif = true
                        val tiffInfo = parseTiffExif(bytes, payloadStart + EXIF_APP1_PREFIX.size, payloadEnd)
                        if (tiffInfo.orientation in 1..8) {
                            orientation = tiffInfo.orientation
                        }
                        if (tiffInfo.hasIfd1) {
                            hasThumbnail = true
                        }
                    } else if (
                        (payloadLen >= XMP_APP1_PREFIX.size && matchesAt(bytes, payloadStart, XMP_APP1_PREFIX)) ||
                        (payloadLen >= XMP_EXT_APP1_PREFIX.size && matchesAt(bytes, payloadStart, XMP_EXT_APP1_PREFIX))
                    ) {
                        hasXmp = true
                    }
                    metaSegments++
                    metaBytes += totalSegLen.toLong()
                }
                marker == 0xE2 -> {
                    val isIcc = payloadLen >= ICC_APP2_PREFIX.size && matchesAt(bytes, payloadStart, ICC_APP2_PREFIX)
                    if (isIcc) {
                        hasIcc = true
                        if (stripIccProfile) {
                            metaSegments++
                            metaBytes += totalSegLen.toLong()
                        } else {
                            segmentsToWrite?.add(segStart until payloadEnd)
                        }
                    } else {
                        metaSegments++
                        metaBytes += totalSegLen.toLong()
                    }
                }
                marker in 0xE3..0xEF -> {
                    if (marker == 0xED) {
                        hasIptc = true
                    }
                    metaSegments++
                    metaBytes += totalSegLen.toLong()
                }
                marker == 0xFE -> {
                    hasComment = true
                    metaSegments++
                    metaBytes += totalSegLen.toLong()
                }
                marker == 0xDA -> {
                    // SOS header followed by entropy-coded scan data; supports progressive multi-scan JPEGs.
                    var scanPos = payloadEnd
                    var nextMarkerPos = bytes.size
                    while (scanPos < bytes.size) {
                        if ((bytes[scanPos].toInt() and 0xFF) != 0xFF) {
                            scanPos++
                            continue
                        }
                        val markerStart = scanPos
                        while (scanPos < bytes.size && (bytes[scanPos].toInt() and 0xFF) == 0xFF) {
                            scanPos++
                        }
                        if (scanPos >= bytes.size) {
                            nextMarkerPos = bytes.size
                            break
                        }
                        val scanMarker = bytes[scanPos].toInt() and 0xFF
                        if (scanMarker == 0x00 || scanMarker in 0xD0..0xD7) {
                            scanPos++
                            continue
                        }
                        nextMarkerPos = markerStart
                        break
                    }
                    segmentsToWrite?.add(segStart until nextMarkerPos)
                    pos = nextMarkerPos
                    continue
                }
                else -> {
                    segmentsToWrite?.add(segStart until payloadEnd)
                }
            }
            pos = payloadEnd
        }

        if (!sawEoi) {
            return ProcessOutcome(
                ContainerPrivacyReport(ImageContainerFormat.JPEG),
                LosslessStripResult.UnsupportedContainer,
            )
        }

        val report = ContainerPrivacyReport(
            format = ImageContainerFormat.JPEG,
            hasExif = hasExif,
            hasXmp = hasXmp,
            hasIptc = hasIptc,
            hasCommentOrText = hasComment,
            hasIccProfile = hasIcc,
            hasEmbeddedThumbnail = hasThumbnail,
            hasTrailingData = hasTrailing,
            orientation = orientation,
            metadataSegmentCount = metaSegments,
            metadataBytes = metaBytes,
        )

        if (output == null || segmentsToWrite == null) {
            return ProcessOutcome(report, LosslessStripResult.UnsupportedContainer)
        }

        val keepOrient = preserveOrientation && orientation in 2..8
        var writtenBytes = 0L
        output.write(0xFF)
        output.write(0xD8)
        writtenBytes += 2

        var wroteMinimalOrient = false
        for (range in segmentsToWrite) {
            val isApp0 = range.last >= range.first + 1 &&
                (bytes[range.first].toInt() and 0xFF) == 0xFF &&
                (bytes[range.first + 1].toInt() and 0xFF) == 0xE0
            if (keepOrient && !wroteMinimalOrient && !isApp0) {
                val app1 = buildMinimalOrientationApp1(orientation)
                output.write(app1)
                writtenBytes += app1.size
                wroteMinimalOrient = true
            }
            val len = range.last - range.first + 1
            output.write(bytes, range.first, len)
            writtenBytes += len
        }
        if (keepOrient && !wroteMinimalOrient) {
            val app1 = buildMinimalOrientationApp1(orientation)
            output.write(app1)
            writtenBytes += app1.size
        }
        output.flush()

        return ProcessOutcome(
            report = report,
            result = LosslessStripResult.Stripped(
                format = ImageContainerFormat.JPEG,
                removedSegments = metaSegments,
                bytesRemoved = (bytes.size.toLong() - writtenBytes).coerceAtLeast(0L),
                preservedOrientation = if (keepOrient) orientation else 1,
            ),
        )
    }

    private fun buildMinimalOrientationApp1(orientation: Int): ByteArray {
        val o = orientation.coerceIn(1, 8).toByte()
        return byteArrayOf(
            0xFF.toByte(), 0xE1.toByte(), // APP1 marker
            0x00, 0x22,                   // Length = 34 bytes (2 + 6 + 8 + 2 + 12 + 4)
            0x45, 0x78, 0x69, 0x66, 0x00, 0x00, // "Exif\0\0"
            0x4D, 0x4D,                   // Big-endian TIFF ("MM")
            0x00, 0x2A,                   // TIFF magic 42
            0x00, 0x00, 0x00, 0x08,       // Offset to IFD0 = 8
            0x00, 0x01,                   // Entry count = 1
            0x01, 0x12,                   // Tag = Orientation (0x0112)
            0x00, 0x03,                   // Type = SHORT (3)
            0x00, 0x00, 0x00, 0x01,       // Count = 1
            0x00, o, 0x00, 0x00,          // Value = orientation (big-endian SHORT + 2 pad bytes)
            0x00, 0x00, 0x00, 0x00,       // Next IFD offset = 0 (no IFD1 thumbnail)
        )
    }

    private data class TiffInfo(val orientation: Int = 1, val hasIfd1: Boolean = false)

    private fun parseTiffExif(bytes: ByteArray, tiffStart: Int, limit: Int): TiffInfo {
        if (tiffStart + 8 > limit) return TiffInfo()
        val littleEndian = when {
            bytes[tiffStart] == 'I'.code.toByte() && bytes[tiffStart + 1] == 'I'.code.toByte() -> true
            bytes[tiffStart] == 'M'.code.toByte() && bytes[tiffStart + 1] == 'M'.code.toByte() -> false
            else -> return TiffInfo()
        }
        val magic = if (littleEndian) readU16LE(bytes, tiffStart + 2) else readU16BE(bytes, tiffStart + 2)
        if (magic != 42) return TiffInfo()
        val ifd0Offset = if (littleEndian) readU32LE(bytes, tiffStart + 4) else readU32BE(bytes, tiffStart + 4)
        val ifd0Pos = tiffStart + ifd0Offset
        if (ifd0Pos < tiffStart.toLong() || ifd0Pos + 2L > limit.toLong()) return TiffInfo()

        val entryCount = if (littleEndian) readU16LE(bytes, ifd0Pos.toInt()) else readU16BE(bytes, ifd0Pos.toInt())
        var orientation = 1
        var cursor = ifd0Pos + 2L
        for (i in 0 until entryCount) {
            if (cursor + 12L > limit.toLong()) return TiffInfo(orientation = orientation)
            val entryOffset = cursor.toInt()
            val tag = if (littleEndian) readU16LE(bytes, entryOffset) else readU16BE(bytes, entryOffset)
            val type = if (littleEndian) readU16LE(bytes, entryOffset + 2) else readU16BE(bytes, entryOffset + 2)
            val count = if (littleEndian) readU32LE(bytes, entryOffset + 4) else readU32BE(bytes, entryOffset + 4)
            if (tag == 0x0112 && type == 3 && count == 1L) {
                val value = if (littleEndian) readU16LE(bytes, entryOffset + 8) else readU16BE(bytes, entryOffset + 8)
                if (value in 1..8) {
                    orientation = value
                }
            }
            cursor += 12L
        }
        val hasIfd1 = if (cursor + 4L <= limit.toLong()) {
            val nextIfd = if (littleEndian) readU32LE(bytes, cursor.toInt()) else readU32BE(bytes, cursor.toInt())
            nextIfd != 0L
        } else {
            false
        }
        return TiffInfo(orientation = orientation, hasIfd1 = hasIfd1)
    }

    private fun processPng(
        bytes: ByteArray,
        output: OutputStream?,
        stripIccProfile: Boolean,
    ): ProcessOutcome {
        var hasExif = false
        var hasXmp = false
        var hasText = false
        var hasIcc = false
        var hasTrailing = false
        var metaSegments = 0
        var metaBytes = 0L

        val keptChunks = if (output != null) mutableListOf<IntRange>() else null
        var pos = PNG_SIGNATURE.size
        var sawIend = false

        while (pos < bytes.size) {
            if (pos + 12L > bytes.size.toLong()) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.PNG),
                    LosslessStripResult.UnsupportedContainer,
                )
            }
            val dataLen = readU32BE(bytes, pos)
            val totalLen = 12L + dataLen
            if (dataLen < 0L || pos.toLong() + totalLen > bytes.size.toLong()) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.PNG),
                    LosslessStripResult.UnsupportedContainer,
                )
            }
            val chunkEnd = (pos.toLong() + totalLen).toInt()
            val type = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
            val isCritical = type.isNotEmpty() && type[0] in 'A'..'Z'
            val payloadStart = pos + 8

            when {
                isCritical || type in PNG_SAFE_ANCILLARY -> {
                    keptChunks?.add(pos until chunkEnd)
                }
                type == "iCCP" -> {
                    hasIcc = true
                    if (stripIccProfile) {
                        metaSegments++
                        metaBytes += totalLen
                    } else {
                        keptChunks?.add(pos until chunkEnd)
                    }
                }
                type == "eXIf" -> {
                    hasExif = true
                    metaSegments++
                    metaBytes += totalLen
                }
                type == "iTXt" -> {
                    if (dataLen >= PNG_XMP_KEYWORD.size && matchesAt(bytes, payloadStart, PNG_XMP_KEYWORD)) {
                        hasXmp = true
                    } else {
                        hasText = true
                    }
                    metaSegments++
                    metaBytes += totalLen
                }
                type == "tEXt" || type == "zTXt" || type == "tIME" -> {
                    hasText = true
                    metaSegments++
                    metaBytes += totalLen
                }
                else -> {
                    metaSegments++
                    metaBytes += totalLen
                }
            }

            pos = chunkEnd
            if (type == "IEND") {
                sawIend = true
                if (pos < bytes.size) {
                    val trailingLen = bytes.size - pos
                    val hasNonZero = (pos until bytes.size).any { bytes[it].toInt() != 0 }
                    if (hasNonZero) {
                        hasTrailing = true
                        metaSegments++
                        metaBytes += trailingLen.toLong()
                    }
                }
                break
            }
        }

        if (!sawIend) {
            return ProcessOutcome(
                ContainerPrivacyReport(ImageContainerFormat.PNG),
                LosslessStripResult.UnsupportedContainer,
            )
        }

        val report = ContainerPrivacyReport(
            format = ImageContainerFormat.PNG,
            hasExif = hasExif,
            hasXmp = hasXmp,
            hasCommentOrText = hasText,
            hasIccProfile = hasIcc,
            hasTrailingData = hasTrailing,
            metadataSegmentCount = metaSegments,
            metadataBytes = metaBytes,
        )

        if (output == null || keptChunks == null) {
            return ProcessOutcome(report, LosslessStripResult.UnsupportedContainer)
        }

        var writtenBytes = 0L
        output.write(PNG_SIGNATURE)
        writtenBytes += PNG_SIGNATURE.size
        for (range in keptChunks) {
            val len = range.last - range.first + 1
            output.write(bytes, range.first, len)
            writtenBytes += len
        }
        output.flush()

        return ProcessOutcome(
            report = report,
            result = LosslessStripResult.Stripped(
                format = ImageContainerFormat.PNG,
                removedSegments = metaSegments,
                bytesRemoved = (bytes.size.toLong() - writtenBytes).coerceAtLeast(0L),
                preservedOrientation = 1,
            ),
        )
    }

    private data class WebpChunkRef(val fourCC: String, val payloadStart: Int, val payloadSize: Int)

    private fun processWebp(
        bytes: ByteArray,
        output: OutputStream?,
        stripIccProfile: Boolean,
    ): ProcessOutcome {
        val riffSize = readU32LE(bytes, 4)
        val declaredEnd = (8L + riffSize).coerceAtMost(bytes.size.toLong()).toInt()
        if (riffSize < 4L || declaredEnd < 12) {
            return ProcessOutcome(
                ContainerPrivacyReport(ImageContainerFormat.WEBP),
                LosslessStripResult.UnsupportedContainer,
            )
        }

        var hasExif = false
        var hasXmp = false
        var hasIcc = false
        var hasTrailing = false
        var metaSegments = 0
        var metaBytes = 0L
        var vp8xPayload: ByteArray? = null
        var hasKeptIcc = false

        val keptChunks = mutableListOf<WebpChunkRef>()
        var pos = 12
        while (pos < declaredEnd) {
            if (pos + 8 > declaredEnd) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.WEBP),
                    LosslessStripResult.UnsupportedContainer,
                )
            }
            val fourCC = String(bytes, pos, 4, Charsets.ISO_8859_1)
            val chunkSizeLong = readU32LE(bytes, pos + 4)
            val payloadStart = pos + 8
            val paddedSize = chunkSizeLong + (chunkSizeLong and 1L)
            if (payloadStart.toLong() + chunkSizeLong > declaredEnd.toLong()) {
                return ProcessOutcome(
                    ContainerPrivacyReport(ImageContainerFormat.WEBP),
                    LosslessStripResult.UnsupportedContainer,
                )
            }
            val chunkSize = chunkSizeLong.toInt()
            val totalLen = 8L + paddedSize.coerceAtMost((declaredEnd - payloadStart).toLong())

            when (fourCC) {
                "VP8X" -> {
                    if (chunkSize != 10) {
                        return ProcessOutcome(
                            ContainerPrivacyReport(ImageContainerFormat.WEBP),
                            LosslessStripResult.UnsupportedContainer,
                        )
                    }
                    vp8xPayload = bytes.copyOfRange(payloadStart, payloadStart + 10)
                }
                "EXIF" -> {
                    hasExif = true
                    metaSegments++
                    metaBytes += totalLen
                }
                "XMP " -> {
                    hasXmp = true
                    metaSegments++
                    metaBytes += totalLen
                }
                "ICCP" -> {
                    hasIcc = true
                    if (stripIccProfile) {
                        metaSegments++
                        metaBytes += totalLen
                    } else {
                        hasKeptIcc = true
                        keptChunks.add(WebpChunkRef(fourCC, payloadStart, chunkSize))
                    }
                }
                else -> {
                    keptChunks.add(WebpChunkRef(fourCC, payloadStart, chunkSize))
                }
            }
            pos = (payloadStart.toLong() + paddedSize).coerceAtMost(declaredEnd.toLong()).toInt()
        }

        if (declaredEnd < bytes.size) {
            val trailingLen = bytes.size - declaredEnd
            val hasNonZero = (declaredEnd until bytes.size).any { bytes[it].toInt() != 0 }
            if (hasNonZero) {
                hasTrailing = true
                metaSegments++
                metaBytes += trailingLen.toLong()
            }
        }

        val report = ContainerPrivacyReport(
            format = ImageContainerFormat.WEBP,
            hasExif = hasExif,
            hasXmp = hasXmp,
            hasIccProfile = hasIcc,
            hasTrailingData = hasTrailing,
            metadataSegmentCount = metaSegments,
            metadataBytes = metaBytes,
        )

        if (output == null) {
            return ProcessOutcome(report, LosslessStripResult.UnsupportedContainer)
        }

        val emitVp8x = vp8xPayload?.let { payload ->
            var flags = payload[0].toInt() and 0xFF
            flags = flags and WEBP_FLAG_EXIF.inv()
            flags = flags and WEBP_FLAG_XMP.inv()
            if (!hasKeptIcc) {
                flags = flags and WEBP_FLAG_ICC.inv()
            }
            val canDowngradeToSimple = flags == 0 &&
                keptChunks.size == 1 &&
                (keptChunks[0].fourCC == "VP8 " || keptChunks[0].fourCC == "VP8L")
            if (canDowngradeToSimple) {
                null
            } else {
                payload.copyOf().also { it[0] = flags.toByte() }
            }
        }

        var bodySize = 4L // "WEBP"
        if (emitVp8x != null) {
            bodySize += 8L + emitVp8x.size.toLong()
        }
        for (chunk in keptChunks) {
            val pad = chunk.payloadSize and 1
            bodySize += 8L + chunk.payloadSize.toLong() + pad.toLong()
        }

        output.write("RIFF".toByteArray(Charsets.ISO_8859_1))
        writeU32LE(output, bodySize)
        output.write("WEBP".toByteArray(Charsets.ISO_8859_1))

        if (emitVp8x != null) {
            output.write("VP8X".toByteArray(Charsets.ISO_8859_1))
            writeU32LE(output, emitVp8x.size.toLong())
            output.write(emitVp8x)
        }
        for (chunk in keptChunks) {
            output.write(chunk.fourCC.toByteArray(Charsets.ISO_8859_1))
            writeU32LE(output, chunk.payloadSize.toLong())
            output.write(bytes, chunk.payloadStart, chunk.payloadSize)
            if ((chunk.payloadSize and 1) == 1) {
                output.write(0)
            }
        }
        output.flush()

        val writtenBytes = 8L + bodySize
        return ProcessOutcome(
            report = report,
            result = LosslessStripResult.Stripped(
                format = ImageContainerFormat.WEBP,
                removedSegments = metaSegments,
                bytesRemoved = (bytes.size.toLong() - writtenBytes).coerceAtLeast(0L),
                preservedOrientation = 1,
            ),
        )
    }

    private fun matchesAt(data: ByteArray, offset: Int, prefix: ByteArray): Boolean {
        if (offset < 0 || offset + prefix.size > data.size) return false
        for (i in prefix.indices) {
            if (data[offset + i] != prefix[i]) return false
        }
        return true
    }

    private fun asciiEquals(data: ByteArray, offset: Int, text: String): Boolean {
        if (offset < 0 || offset + text.length > data.size) return false
        for (i in text.indices) {
            if ((data[offset + i].toInt() and 0xFF) != text[i].code) return false
        }
        return true
    }

    private fun readU16BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readU16LE(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

    private fun readU32BE(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFFL) shl 24) or
            ((data[offset + 1].toLong() and 0xFFL) shl 16) or
            ((data[offset + 2].toLong() and 0xFFL) shl 8) or
            (data[offset + 3].toLong() and 0xFFL)

    private fun readU32LE(data: ByteArray, offset: Int): Long =
        (data[offset].toLong() and 0xFFL) or
            ((data[offset + 1].toLong() and 0xFFL) shl 8) or
            ((data[offset + 2].toLong() and 0xFFL) shl 16) or
            ((data[offset + 3].toLong() and 0xFFL) shl 24)

    private fun writeU32LE(out: OutputStream, value: Long) {
        out.write((value and 0xFFL).toInt())
        out.write(((value shr 8) and 0xFFL).toInt())
        out.write(((value shr 16) and 0xFFL).toInt())
        out.write(((value shr 24) and 0xFFL).toInt())
    }
}
