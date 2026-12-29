package io.github.nrshafi.kerf.tools.media

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

enum class ImageContainerFormat {
    JPEG,
    PNG,
    WEBP,
    HEIF,
    MP4,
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
    val hasLocation: Boolean = false,
    val hasDeviceInfo: Boolean = false,
    val hasTimestamp: Boolean = false,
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
 * Pure Kotlin clean-room streaming binary metadata inspector and lossless stripper for
 * JPEG (APP1/APP2/APP13/COM/trailing data), PNG (eXIf/tEXt/zTXt/iTXt/tIME/iCCP/trailing data),
 * and WebP (RIFF VP8X flags, EXIF/XMP/ICCP chunks). Zero Android dependencies and O(1) RAM usage.
 */
object LosslessMetadataScrubber {
    private const val STREAM_BUFFER_SIZE = 16 * 1024
    private const val HEADER_PROBE_SIZE = 12
    private const val MAX_PNG_CHUNK_LEN = 0x7FFFFFFFL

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

    fun detectFormat(bytes: ByteArray): ImageContainerFormat = detectFormat(bytes, bytes.size)

    fun detectFormat(header: ByteArray, length: Int): ImageContainerFormat {
        val len = length.coerceAtMost(header.size)
        if (len >= 2 &&
            (header[0].toInt() and 0xFF) == 0xFF &&
            (header[1].toInt() and 0xFF) == 0xD8
        ) {
            return ImageContainerFormat.JPEG
        }
        if (len >= PNG_SIGNATURE.size && matchesAt(header, 0, len, PNG_SIGNATURE)) {
            return ImageContainerFormat.PNG
        }
        if (len >= 12 &&
            asciiEquals(header, 0, len, "RIFF") &&
            asciiEquals(header, 8, len, "WEBP")
        ) {
            return ImageContainerFormat.WEBP
        }
        val isoFormat = IsoBmffMetadataScrubber.detectBrandFormat(header, len)
        if (isoFormat != ImageContainerFormat.UNKNOWN) {
            return isoFormat
        }
        return ImageContainerFormat.UNKNOWN
    }

    fun inspect(bytes: ByteArray): ContainerPrivacyReport =
        inspect(ByteArrayInputStream(bytes))

    fun inspect(input: InputStream): ContainerPrivacyReport {
        val header = ByteArray(HEADER_PROBE_SIZE)
        val headerLen = readUpTo(input, header, HEADER_PROBE_SIZE)
        if (IsoBmffMetadataScrubber.isFtypHeader(header, headerLen)) {
            return IsoBmffMetadataScrubber.inspect(header, headerLen, input)
        }
        val format = detectFormat(header, headerLen)
        if (format == ImageContainerFormat.UNKNOWN) {
            return ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
        }
        val cursor = StreamCursor(header, headerLen, input)
        return when (format) {
            ImageContainerFormat.JPEG -> processJpeg(cursor, output = null, stripIccProfile = false, preserveOrientation = true).report
            ImageContainerFormat.PNG -> processPng(cursor, output = null, stripIccProfile = false).report
            ImageContainerFormat.WEBP -> processWebp(cursor, sink = null, stripIccProfile = false).report
            ImageContainerFormat.HEIF, ImageContainerFormat.MP4 -> IsoBmffMetadataScrubber.inspect(header, headerLen, input)
            ImageContainerFormat.UNKNOWN -> ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
        }
    }

    fun stripLossless(
        bytes: ByteArray,
        stripIccProfile: Boolean = false,
        preserveOrientation: Boolean = true,
    ): Pair<LosslessStripResult, ByteArray?> {
        val out = ByteArrayOutputStream(bytes.size.coerceAtMost(64 * 1024))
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
    ): LosslessStripResult = stripLossless(
        input = ByteArrayInputStream(bytes),
        output = output,
        stripIccProfile = stripIccProfile,
        preserveOrientation = preserveOrientation,
    )

    fun stripLossless(
        input: InputStream,
        output: OutputStream,
        stripIccProfile: Boolean = false,
        preserveOrientation: Boolean = true,
    ): LosslessStripResult {
        val header = ByteArray(HEADER_PROBE_SIZE)
        val headerLen = readUpTo(input, header, HEADER_PROBE_SIZE)
        if (IsoBmffMetadataScrubber.isFtypHeader(header, headerLen)) {
            return IsoBmffMetadataScrubber.stripToStream(header, headerLen, input, output)
        }
        val format = detectFormat(header, headerLen)
        if (format == ImageContainerFormat.UNKNOWN) {
            return LosslessStripResult.UnsupportedContainer
        }
        val cursor = StreamCursor(header, headerLen, input)
        return when (format) {
            ImageContainerFormat.JPEG -> processJpeg(cursor, output, stripIccProfile, preserveOrientation).result
            ImageContainerFormat.PNG -> processPng(cursor, output, stripIccProfile).result
            ImageContainerFormat.WEBP -> {
                val sink = MemoryWebpSink()
                val outcome = processWebp(cursor, sink, stripIccProfile)
                if (outcome.result is LosslessStripResult.Stripped) {
                    sink.writeTo(output)
                    output.flush()
                }
                outcome.result
            }
            ImageContainerFormat.HEIF, ImageContainerFormat.MP4 -> {
                IsoBmffMetadataScrubber.stripToStream(header, headerLen, input, output)
            }
            ImageContainerFormat.UNKNOWN -> LosslessStripResult.UnsupportedContainer
        }
    }

    /**
     * Streams [input] directly to [outputFile] using bounded buffers (~16 KB).
     * For WebP and HEIF, patches header bytes in place via [RandomAccessFile].
     */
    fun stripLossless(
        input: InputStream,
        outputFile: File,
        stripIccProfile: Boolean = false,
        preserveOrientation: Boolean = true,
    ): LosslessStripResult {
        val header = ByteArray(HEADER_PROBE_SIZE)
        val headerLen = readUpTo(input, header, HEADER_PROBE_SIZE)
        if (IsoBmffMetadataScrubber.isFtypHeader(header, headerLen)) {
            return IsoBmffMetadataScrubber.stripToFile(header, headerLen, input, outputFile)
        }
        val format = detectFormat(header, headerLen)
        if (format == ImageContainerFormat.UNKNOWN) {
            return LosslessStripResult.UnsupportedContainer
        }
        val cursor = StreamCursor(header, headerLen, input)
        return when (format) {
            ImageContainerFormat.JPEG -> {
                BufferedOutputStream(FileOutputStream(outputFile), STREAM_BUFFER_SIZE).use { out ->
                    processJpeg(cursor, out, stripIccProfile, preserveOrientation).result
                }
            }
            ImageContainerFormat.PNG -> {
                BufferedOutputStream(FileOutputStream(outputFile), STREAM_BUFFER_SIZE).use { out ->
                    processPng(cursor, out, stripIccProfile).result
                }
            }
            ImageContainerFormat.WEBP -> {
                RandomAccessFile(outputFile, "rw").use { raf ->
                    raf.setLength(0L)
                    val sink = FileWebpSink(raf)
                    processWebp(cursor, sink, stripIccProfile).result
                }
            }
            ImageContainerFormat.HEIF, ImageContainerFormat.MP4 -> {
                IsoBmffMetadataScrubber.stripToFile(header, headerLen, input, outputFile)
            }
            ImageContainerFormat.UNKNOWN -> LosslessStripResult.UnsupportedContainer
        }
    }

    fun stripLossless(
        inputFile: File,
        outputFile: File,
        stripIccProfile: Boolean = false,
        preserveOrientation: Boolean = true,
    ): LosslessStripResult = BufferedInputStream(FileInputStream(inputFile), STREAM_BUFFER_SIZE).use { input ->
        stripLossless(input, outputFile, stripIccProfile, preserveOrientation)
    }

    private data class ProcessOutcome(
        val report: ContainerPrivacyReport,
        val result: LosslessStripResult,
    )

    private fun processJpeg(
        cursor: StreamCursor,
        output: OutputStream?,
        stripIccProfile: Boolean,
        preserveOrientation: Boolean,
    ): ProcessOutcome {
        // Consume SOI (0xFF 0xD8)
        if (cursor.readByte() != 0xFF || cursor.readByte() != 0xD8) {
            return unsupported(ImageContainerFormat.JPEG)
        }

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
        var writtenBytes = 0L
        var wroteMinimalOrient = false
        var sawEoi = false

        if (output != null) {
            output.write(0xFF)
            output.write(0xD8)
            writtenBytes += 2L
        }

        var pendingMarker: Int? = null
        val scanBuf = ByteArray(STREAM_BUFFER_SIZE)

        while (true) {
            val marker: Int
            val markerPrefixBytes: Long
            if (pendingMarker != null) {
                marker = pendingMarker
                pendingMarker = null
                markerPrefixBytes = 2L
            } else {
                val first = cursor.readByte()
                if (first < 0) break
                if (first != 0xFF) return unsupported(ImageContainerFormat.JPEG)
                var ffCount = 1L
                var next = cursor.readByte()
                while (next == 0xFF) {
                    ffCount++
                    next = cursor.readByte()
                }
                if (next < 0) return unsupported(ImageContainerFormat.JPEG)
                marker = next
                markerPrefixBytes = ffCount + 1L
            }

            if (marker == 0x00 || marker == 0xD8) {
                return unsupported(ImageContainerFormat.JPEG)
            }

            if (marker == 0xD9) {
                if (output != null) {
                    output.write(0xFF)
                    output.write(0xD9)
                    writtenBytes += 2L
                }
                sawEoi = true
                val trailing = drainTrailing(cursor)
                if (trailing.hasNonZero) {
                    hasTrailing = true
                    metaSegments++
                    metaBytes += trailing.length
                }
                break
            }

            // Standalone markers without length field (TEM, RST0..RST7)
            if (marker == 0x01 || marker in 0xD0..0xD7) {
                if (output != null) {
                    output.write(0xFF)
                    output.write(marker)
                    writtenBytes += 2L
                }
                continue
            }

            val lenHi = cursor.readByte()
            val lenLo = cursor.readByte()
            if (lenHi < 0 || lenLo < 0) return unsupported(ImageContainerFormat.JPEG)
            val segLen = (lenHi shl 8) or lenLo
            if (segLen < 2) return unsupported(ImageContainerFormat.JPEG)
            val payloadLen = segLen - 2
            val totalSegLen = markerPrefixBytes + segLen.toLong()

            when {
                marker == 0xE0 || marker == 0xEE -> {
                    // Preserve JFIF (APP0) and Adobe color transform (APP14).
                    if (output != null) {
                        output.write(0xFF)
                        output.write(marker)
                        output.write(lenHi)
                        output.write(lenLo)
                        writtenBytes += 4L
                        if (!copyExact(cursor, output, payloadLen.toLong(), scanBuf)) {
                            return unsupported(ImageContainerFormat.JPEG)
                        }
                        writtenBytes += payloadLen.toLong()
                    } else if (!cursor.skipExact(payloadLen.toLong())) {
                        return unsupported(ImageContainerFormat.JPEG)
                    }
                }
                marker == 0xE1 -> {
                    // APP1 payload is bounded by JPEG 16-bit segment length (<= 65,533 bytes).
                    val payload = cursor.readExact(payloadLen) ?: return unsupported(ImageContainerFormat.JPEG)
                    if (payloadLen >= EXIF_APP1_PREFIX.size && matchesAt(payload, 0, payloadLen, EXIF_APP1_PREFIX)) {
                        hasExif = true
                        val tiffInfo = parseTiffExif(payload, EXIF_APP1_PREFIX.size, payloadLen)
                        if (tiffInfo.orientation in 1..8) {
                            orientation = tiffInfo.orientation
                        }
                        if (tiffInfo.hasIfd1) {
                            hasThumbnail = true
                        }
                        if (output != null && preserveOrientation && orientation in 2..8 && !wroteMinimalOrient) {
                            val app1 = buildMinimalOrientationApp1(orientation)
                            output.write(app1)
                            writtenBytes += app1.size.toLong()
                            wroteMinimalOrient = true
                        }
                    } else if (
                        (payloadLen >= XMP_APP1_PREFIX.size && matchesAt(payload, 0, payloadLen, XMP_APP1_PREFIX)) ||
                        (payloadLen >= XMP_EXT_APP1_PREFIX.size && matchesAt(payload, 0, payloadLen, XMP_EXT_APP1_PREFIX))
                    ) {
                        hasXmp = true
                    }
                    metaSegments++
                    metaBytes += totalSegLen
                }
                marker == 0xE2 -> {
                    val payload = cursor.readExact(payloadLen) ?: return unsupported(ImageContainerFormat.JPEG)
                    val isIcc = payloadLen >= ICC_APP2_PREFIX.size && matchesAt(payload, 0, payloadLen, ICC_APP2_PREFIX)
                    if (isIcc) {
                        hasIcc = true
                        if (stripIccProfile) {
                            metaSegments++
                            metaBytes += totalSegLen
                        } else if (output != null) {
                            output.write(0xFF)
                            output.write(marker)
                            output.write(lenHi)
                            output.write(lenLo)
                            output.write(payload)
                            writtenBytes += 4L + payloadLen.toLong()
                        }
                    } else {
                        metaSegments++
                        metaBytes += totalSegLen
                    }
                }
                marker in 0xE3..0xEF -> {
                    if (marker == 0xED) {
                        hasIptc = true
                    }
                    if (!cursor.skipExact(payloadLen.toLong())) return unsupported(ImageContainerFormat.JPEG)
                    metaSegments++
                    metaBytes += totalSegLen
                }
                marker == 0xFE -> {
                    hasComment = true
                    if (!cursor.skipExact(payloadLen.toLong())) return unsupported(ImageContainerFormat.JPEG)
                    metaSegments++
                    metaBytes += totalSegLen
                }
                marker == 0xDA -> {
                    // SOS header followed by entropy-coded scan data; supports progressive multi-scan JPEGs.
                    if (output != null) {
                        output.write(0xFF)
                        output.write(marker)
                        output.write(lenHi)
                        output.write(lenLo)
                        writtenBytes += 4L
                        if (!copyExact(cursor, output, payloadLen.toLong(), scanBuf)) {
                            return unsupported(ImageContainerFormat.JPEG)
                        }
                        writtenBytes += payloadLen.toLong()
                    } else if (!cursor.skipExact(payloadLen.toLong())) {
                        return unsupported(ImageContainerFormat.JPEG)
                    }

                    // Stream entropy-coded scan data until next non-stuffed, non-RST marker.
                    var outIdx = 0
                    while (true) {
                        val b = cursor.readByte()
                        if (b < 0) {
                            // Truncated inside scan data (no EOI)
                            return unsupported(ImageContainerFormat.JPEG)
                        }
                        if (b != 0xFF) {
                            if (output != null) {
                                scanBuf[outIdx++] = b.toByte()
                                if (outIdx == scanBuf.size) {
                                    output.write(scanBuf, 0, outIdx)
                                    writtenBytes += outIdx.toLong()
                                    outIdx = 0
                                }
                            }
                            continue
                        }
                        var ffRun = 1
                        var next = cursor.readByte()
                        while (next == 0xFF) {
                            ffRun++
                            next = cursor.readByte()
                        }
                        if (next < 0) {
                            return unsupported(ImageContainerFormat.JPEG)
                        }
                        if (next == 0x00 || next in 0xD0..0xD7) {
                            // Byte-stuffed 0xFF 0x00 or restart marker inside entropy scan
                            if (output != null) {
                                if (outIdx > 0) {
                                    output.write(scanBuf, 0, outIdx)
                                    writtenBytes += outIdx.toLong()
                                    outIdx = 0
                                }
                                repeat(ffRun) { output.write(0xFF) }
                                output.write(next)
                                writtenBytes += (ffRun + 1).toLong()
                            }
                            continue
                        }
                        // Real marker encountered: flush buffered scan bytes and hand off marker
                        if (output != null && outIdx > 0) {
                            output.write(scanBuf, 0, outIdx)
                            writtenBytes += outIdx.toLong()
                        }
                        pendingMarker = next
                        break
                    }
                }
                else -> {
                    if (output != null) {
                        output.write(0xFF)
                        output.write(marker)
                        output.write(lenHi)
                        output.write(lenLo)
                        writtenBytes += 4L
                        if (!copyExact(cursor, output, payloadLen.toLong(), scanBuf)) {
                            return unsupported(ImageContainerFormat.JPEG)
                        }
                        writtenBytes += payloadLen.toLong()
                    } else if (!cursor.skipExact(payloadLen.toLong())) {
                        return unsupported(ImageContainerFormat.JPEG)
                    }
                }
            }
        }

        if (!sawEoi) {
            return unsupported(ImageContainerFormat.JPEG)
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

        if (output == null) {
            return ProcessOutcome(report, LosslessStripResult.UnsupportedContainer)
        }

        output.flush()
        val keepOrient = preserveOrientation && orientation in 2..8
        return ProcessOutcome(
            report = report,
            result = LosslessStripResult.Stripped(
                format = ImageContainerFormat.JPEG,
                removedSegments = metaSegments,
                bytesRemoved = (cursor.bytesRead - writtenBytes).coerceAtLeast(0L),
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
        val ifd0Pos = tiffStart.toLong() + ifd0Offset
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
        cursor: StreamCursor,
        output: OutputStream?,
        stripIccProfile: Boolean,
    ): ProcessOutcome {
        val sig = cursor.readExact(PNG_SIGNATURE.size) ?: return unsupported(ImageContainerFormat.PNG)
        if (!matchesAt(sig, 0, sig.size, PNG_SIGNATURE)) return unsupported(ImageContainerFormat.PNG)

        var hasExif = false
        var hasXmp = false
        var hasText = false
        var hasIcc = false
        var hasTrailing = false
        var metaSegments = 0
        var metaBytes = 0L
        var writtenBytes = 0L
        var sawIend = false

        if (output != null) {
            output.write(PNG_SIGNATURE)
            writtenBytes += PNG_SIGNATURE.size.toLong()
        }

        val chunkHeader = ByteArray(8)
        val copyBuf = ByteArray(STREAM_BUFFER_SIZE)

        while (true) {
            val readHeader = cursor.readUpTo(chunkHeader, 8)
            if (readHeader == 0) break
            if (readHeader < 8) return unsupported(ImageContainerFormat.PNG)

            val dataLen = readU32BE(chunkHeader, 0)
            if (dataLen > MAX_PNG_CHUNK_LEN) {
                return unsupported(ImageContainerFormat.PNG)
            }
            val type = String(chunkHeader, 4, 4, Charsets.ISO_8859_1)
            val isCritical = type.isNotEmpty() && type[0] in 'A'..'Z'
            val totalLen = 12L + dataLen

            val keepChunk: Boolean = when {
                isCritical || type in PNG_SAFE_ANCILLARY -> true
                type == "iCCP" -> {
                    hasIcc = true
                    if (stripIccProfile) {
                        metaSegments++
                        metaBytes += totalLen
                        false
                    } else {
                        true
                    }
                }
                type == "eXIf" -> {
                    hasExif = true
                    metaSegments++
                    metaBytes += totalLen
                    false
                }
                type == "iTXt" -> {
                    // Inspect only the leading keyword prefix (17 bytes) without buffering the chunk.
                    val probeLen = dataLen.coerceAtMost(PNG_XMP_KEYWORD.size.toLong()).toInt()
                    val probe = cursor.readExact(probeLen) ?: return unsupported(ImageContainerFormat.PNG)
                    if (probeLen >= PNG_XMP_KEYWORD.size && matchesAt(probe, 0, probeLen, PNG_XMP_KEYWORD)) {
                        hasXmp = true
                    } else {
                        hasText = true
                    }
                    val remaining = dataLen - probeLen.toLong() + 4L // remaining data + CRC
                    if (!cursor.skipExact(remaining)) return unsupported(ImageContainerFormat.PNG)
                    metaSegments++
                    metaBytes += totalLen
                    continue
                }
                type == "tEXt" || type == "zTXt" || type == "tIME" -> {
                    hasText = true
                    metaSegments++
                    metaBytes += totalLen
                    false
                }
                else -> {
                    metaSegments++
                    metaBytes += totalLen
                    false
                }
            }

            if (keepChunk) {
                if (output != null) {
                    output.write(chunkHeader, 0, 8)
                    writtenBytes += 8L
                    if (!copyExact(cursor, output, dataLen + 4L, copyBuf)) {
                        return unsupported(ImageContainerFormat.PNG)
                    }
                    writtenBytes += dataLen + 4L
                } else if (!cursor.skipExact(dataLen + 4L)) {
                    return unsupported(ImageContainerFormat.PNG)
                }
            } else {
                if (!cursor.skipExact(dataLen + 4L)) {
                    return unsupported(ImageContainerFormat.PNG)
                }
            }

            if (type == "IEND") {
                sawIend = true
                val trailing = drainTrailing(cursor)
                if (trailing.hasNonZero) {
                    hasTrailing = true
                    metaSegments++
                    metaBytes += trailing.length
                }
                break
            }
        }

        if (!sawIend) {
            return unsupported(ImageContainerFormat.PNG)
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

        if (output == null) {
            return ProcessOutcome(report, LosslessStripResult.UnsupportedContainer)
        }

        output.flush()
        return ProcessOutcome(
            report = report,
            result = LosslessStripResult.Stripped(
                format = ImageContainerFormat.PNG,
                removedSegments = metaSegments,
                bytesRemoved = (cursor.bytesRead - writtenBytes).coerceAtLeast(0L),
                preservedOrientation = 1,
            ),
        )
    }

    private interface WebpSink {
        val size: Long
        fun write(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size)
        fun writeByte(value: Int)
        fun patchAt(offset: Long, bytes: ByteArray)
        fun shiftLeftAndTruncate(srcOffset: Long, dstOffset: Long)
    }

    private class FileWebpSink(private val raf: RandomAccessFile) : WebpSink {
        override var size: Long = 0L
            private set

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            raf.write(bytes, offset, length)
            size += length.toLong()
        }

        override fun writeByte(value: Int) {
            raf.write(value)
            size += 1L
        }

        override fun patchAt(offset: Long, bytes: ByteArray) {
            val saved = raf.filePointer
            raf.seek(offset)
            raf.write(bytes)
            raf.seek(saved)
        }

        override fun shiftLeftAndTruncate(srcOffset: Long, dstOffset: Long) {
            val total = size
            val buf = ByteArray(STREAM_BUFFER_SIZE)
            var readPos = srcOffset
            var writePos = dstOffset
            while (readPos < total) {
                val toRead = (total - readPos).coerceAtMost(buf.size.toLong()).toInt()
                raf.seek(readPos)
                val read = raf.read(buf, 0, toRead)
                if (read <= 0) break
                raf.seek(writePos)
                raf.write(buf, 0, read)
                readPos += read.toLong()
                writePos += read.toLong()
            }
            raf.setLength(writePos)
            size = writePos
        }
    }

    private class MemoryWebpSink : WebpSink {
        private var buffer = ByteArray(4096)
        private var count = 0

        override val size: Long
            get() = count.toLong()

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            ensureCapacity(count + length)
            System.arraycopy(bytes, offset, buffer, count, length)
            count += length
        }

        override fun writeByte(value: Int) {
            ensureCapacity(count + 1)
            buffer[count++] = value.toByte()
        }

        override fun patchAt(offset: Long, bytes: ByteArray) {
            System.arraycopy(bytes, 0, buffer, offset.toInt(), bytes.size)
        }

        override fun shiftLeftAndTruncate(srcOffset: Long, dstOffset: Long) {
            val src = srcOffset.toInt()
            val dst = dstOffset.toInt()
            val moveLen = count - src
            if (moveLen > 0) {
                System.arraycopy(buffer, src, buffer, dst, moveLen)
            }
            count = dst + moveLen.coerceAtLeast(0)
        }

        fun writeTo(out: OutputStream) {
            out.write(buffer, 0, count)
        }

        private fun ensureCapacity(minCapacity: Int) {
            if (minCapacity <= buffer.size) return
            var newCap = buffer.size * 2
            if (newCap < minCapacity) newCap = minCapacity
            buffer = buffer.copyOf(newCap)
        }
    }

    private fun processWebp(
        cursor: StreamCursor,
        sink: WebpSink?,
        stripIccProfile: Boolean,
    ): ProcessOutcome {
        val riffHeader = cursor.readExact(12) ?: return unsupported(ImageContainerFormat.WEBP)
        if (!asciiEquals(riffHeader, 0, 12, "RIFF") || !asciiEquals(riffHeader, 8, 12, "WEBP")) {
            return unsupported(ImageContainerFormat.WEBP)
        }
        val riffSize = readU32LE(riffHeader, 4)
        if (riffSize < 4L) {
            return unsupported(ImageContainerFormat.WEBP)
        }

        var hasExif = false
        var hasXmp = false
        var hasIcc = false
        var hasTrailing = false
        var metaSegments = 0
        var metaBytes = 0L
        var vp8xPayload: ByteArray? = null
        var vp8xChunkOffset = -1L
        var hasKeptIcc = false
        var keptChunkCount = 0
        var firstKeptFourCC: String? = null

        if (sink != null) {
            sink.write(riffHeader, 0, 12)
        }

        var riffConsumed = 4L // "WEBP"
        val chunkHeader = ByteArray(8)
        val copyBuf = ByteArray(STREAM_BUFFER_SIZE)

        while (riffConsumed < riffSize) {
            if (riffConsumed + 8L > riffSize) {
                return unsupported(ImageContainerFormat.WEBP)
            }
            val readHdr = cursor.readUpTo(chunkHeader, 8)
            if (readHdr < 8) return unsupported(ImageContainerFormat.WEBP)

            val fourCC = String(chunkHeader, 0, 4, Charsets.ISO_8859_1)
            val chunkSize = readU32LE(chunkHeader, 4)
            if (riffConsumed + 8L + chunkSize > riffSize) {
                return unsupported(ImageContainerFormat.WEBP)
            }
            val needsPad = (chunkSize and 1L) == 1L
            val hasInputPad = needsPad && (riffConsumed + 8L + chunkSize + 1L <= riffSize)
            val inputConsumed = 8L + chunkSize + if (hasInputPad) 1L else 0L

            when (fourCC) {
                "VP8X" -> {
                    if (chunkSize != 10L || vp8xPayload != null) {
                        return unsupported(ImageContainerFormat.WEBP)
                    }
                    val payload = cursor.readExact(10) ?: return unsupported(ImageContainerFormat.WEBP)
                    // Reject reserved high bits (RFC 9649 §2.7: bits 0..1 reserved=0, bits 6..7 reserved=0;
                    // byte 0 valid mask is 0x3E: I=0x20, L=0x10, E=0x08, X=0x04, A=0x02).
                    if ((payload[0].toInt() and 0xC1) != 0) {
                        return unsupported(ImageContainerFormat.WEBP)
                    }
                    vp8xPayload = payload
                    if (sink != null) {
                        vp8xChunkOffset = sink.size
                        sink.write(chunkHeader, 0, 8)
                        sink.write(payload, 0, 10)
                    }
                }
                "EXIF" -> {
                    hasExif = true
                    if (!cursor.skipExact(chunkSize + if (hasInputPad) 1L else 0L)) {
                        return unsupported(ImageContainerFormat.WEBP)
                    }
                    metaSegments++
                    metaBytes += inputConsumed
                }
                "XMP " -> {
                    hasXmp = true
                    if (!cursor.skipExact(chunkSize + if (hasInputPad) 1L else 0L)) {
                        return unsupported(ImageContainerFormat.WEBP)
                    }
                    metaSegments++
                    metaBytes += inputConsumed
                }
                "ICCP" -> {
                    hasIcc = true
                    if (stripIccProfile) {
                        if (!cursor.skipExact(chunkSize + if (hasInputPad) 1L else 0L)) {
                            return unsupported(ImageContainerFormat.WEBP)
                        }
                        metaSegments++
                        metaBytes += inputConsumed
                    } else {
                        hasKeptIcc = true
                        if (keptChunkCount == 0) firstKeptFourCC = fourCC
                        keptChunkCount++
                        if (!streamWebpChunk(cursor, sink, chunkHeader, chunkSize, needsPad, hasInputPad, copyBuf)) {
                            return unsupported(ImageContainerFormat.WEBP)
                        }
                    }
                }
                else -> {
                    if (keptChunkCount == 0) firstKeptFourCC = fourCC
                    keptChunkCount++
                    if (!streamWebpChunk(cursor, sink, chunkHeader, chunkSize, needsPad, hasInputPad, copyBuf)) {
                        return unsupported(ImageContainerFormat.WEBP)
                    }
                }
            }
            riffConsumed += inputConsumed
        }

        if (keptChunkCount == 0) {
            return unsupported(ImageContainerFormat.WEBP)
        }

        val trailing = drainTrailing(cursor)
        if (trailing.hasNonZero) {
            hasTrailing = true
            metaSegments++
            metaBytes += trailing.length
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

        if (sink == null) {
            return ProcessOutcome(report, LosslessStripResult.UnsupportedContainer)
        }

        val existingVp8x = vp8xPayload
        if (existingVp8x != null && vp8xChunkOffset >= 0L) {
            var flags = existingVp8x[0].toInt() and 0xFF
            flags = flags and WEBP_FLAG_EXIF.inv()
            flags = flags and WEBP_FLAG_XMP.inv()
            if (!hasKeptIcc) {
                flags = flags and WEBP_FLAG_ICC.inv()
            }
            val canDowngradeToSimple = flags == 0 &&
                keptChunkCount == 1 &&
                (firstKeptFourCC == "VP8 " || firstKeptFourCC == "VP8L")
            if (canDowngradeToSimple) {
                sink.shiftLeftAndTruncate(srcOffset = vp8xChunkOffset + 18L, dstOffset = vp8xChunkOffset)
            } else {
                sink.patchAt(vp8xChunkOffset + 8L, byteArrayOf(flags.toByte()))
            }
        }

        val finalBodySize = (sink.size - 8L).coerceAtLeast(4L)
        sink.patchAt(4L, encodeU32LE(finalBodySize))

        return ProcessOutcome(
            report = report,
            result = LosslessStripResult.Stripped(
                format = ImageContainerFormat.WEBP,
                removedSegments = metaSegments,
                bytesRemoved = (cursor.bytesRead - sink.size).coerceAtLeast(0L),
                preservedOrientation = 1,
            ),
        )
    }

    private fun streamWebpChunk(
        cursor: StreamCursor,
        sink: WebpSink?,
        chunkHeader: ByteArray,
        chunkSize: Long,
        needsPad: Boolean,
        hasInputPad: Boolean,
        copyBuf: ByteArray,
    ): Boolean {
        if (sink != null) {
            sink.write(chunkHeader, 0, 8)
            var remaining = chunkSize
            while (remaining > 0L) {
                val toRead = remaining.coerceAtMost(copyBuf.size.toLong()).toInt()
                val read = cursor.read(copyBuf, 0, toRead)
                if (read <= 0) return false
                sink.write(copyBuf, 0, read)
                remaining -= read.toLong()
            }
            if (hasInputPad) {
                val padByte = cursor.readByte()
                if (padByte < 0) return false
            }
            if (needsPad) {
                sink.writeByte(0)
            }
            return true
        } else {
            return cursor.skipExact(chunkSize + if (hasInputPad) 1L else 0L)
        }
    }

    private data class TrailingInfo(val length: Long, val hasNonZero: Boolean)

    private fun drainTrailing(cursor: StreamCursor): TrailingInfo {
        val buf = ByteArray(STREAM_BUFFER_SIZE)
        var total = 0L
        var hasNonZero = false
        while (true) {
            val read = cursor.read(buf, 0, buf.size)
            if (read <= 0) break
            total += read.toLong()
            if (!hasNonZero) {
                for (i in 0 until read) {
                    if (buf[i].toInt() != 0) {
                        hasNonZero = true
                        break
                    }
                }
            }
        }
        return TrailingInfo(length = total, hasNonZero = hasNonZero)
    }

    private fun copyExact(
        cursor: StreamCursor,
        output: OutputStream,
        count: Long,
        buf: ByteArray,
    ): Boolean {
        var remaining = count
        while (remaining > 0L) {
            val toRead = remaining.coerceAtMost(buf.size.toLong()).toInt()
            val read = cursor.read(buf, 0, toRead)
            if (read <= 0) return false
            output.write(buf, 0, read)
            remaining -= read.toLong()
        }
        return true
    }

    private fun unsupported(format: ImageContainerFormat): ProcessOutcome = ProcessOutcome(
        report = ContainerPrivacyReport(format),
        result = LosslessStripResult.UnsupportedContainer,
    )

    private fun readUpTo(input: InputStream, dest: ByteArray, count: Int): Int {
        var total = 0
        while (total < count) {
            val read = input.read(dest, total, count - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    private class StreamCursor(
        private val prefix: ByteArray,
        private val prefixLen: Int,
        input: InputStream,
    ) {
        private val buffered = if (input is BufferedInputStream || input is ByteArrayInputStream) {
            input
        } else {
            BufferedInputStream(input, STREAM_BUFFER_SIZE)
        }
        private var prefixPos = 0
        private val skipBuf = ByteArray(4096)

        var bytesRead: Long = 0L
            private set

        fun readByte(): Int {
            if (prefixPos < prefixLen) {
                bytesRead++
                return prefix[prefixPos++].toInt() and 0xFF
            }
            val b = buffered.read()
            if (b >= 0) bytesRead++
            return b
        }

        fun read(dest: ByteArray, offset: Int, length: Int): Int {
            if (length <= 0) return 0
            if (prefixPos < prefixLen) {
                val avail = (prefixLen - prefixPos).coerceAtMost(length)
                System.arraycopy(prefix, prefixPos, dest, offset, avail)
                prefixPos += avail
                bytesRead += avail.toLong()
                return avail
            }
            val n = buffered.read(dest, offset, length)
            if (n > 0) bytesRead += n.toLong()
            return n
        }

        fun readUpTo(dest: ByteArray, count: Int): Int {
            var total = 0
            while (total < count) {
                val n = read(dest, total, count - total)
                if (n <= 0) break
                total += n
            }
            return total
        }

        fun readExact(count: Int): ByteArray? {
            if (count == 0) return ByteArray(0)
            val out = ByteArray(count)
            return if (readUpTo(out, count) == count) out else null
        }

        fun skipExact(count: Long): Boolean {
            var remaining = count
            while (remaining > 0L) {
                val toRead = remaining.coerceAtMost(skipBuf.size.toLong()).toInt()
                val n = read(skipBuf, 0, toRead)
                if (n <= 0) return false
                remaining -= n.toLong()
            }
            return true
        }
    }

    private fun matchesAt(data: ByteArray, offset: Int, limit: Int, prefix: ByteArray): Boolean {
        if (offset < 0 || offset + prefix.size > limit) return false
        for (i in prefix.indices) {
            if (data[offset + i] != prefix[i]) return false
        }
        return true
    }

    private fun asciiEquals(data: ByteArray, offset: Int, limit: Int, text: String): Boolean {
        if (offset < 0 || offset + text.length > limit) return false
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

    private fun encodeU32LE(value: Long): ByteArray = byteArrayOf(
        (value and 0xFFL).toByte(),
        ((value shr 8) and 0xFFL).toByte(),
        ((value shr 16) and 0xFFL).toByte(),
        ((value shr 24) and 0xFFL).toByte(),
    )
}
