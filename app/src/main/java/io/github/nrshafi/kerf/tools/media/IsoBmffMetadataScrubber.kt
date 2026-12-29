package io.github.nrshafi.kerf.tools.media

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * Pure Kotlin clean-room streaming ISO BMFF metadata inspector and lossless scrubber for
 * HEIC/HEIF/AVIF images and MP4/MOV/M4V/3GP/M4A media containers.
 *
 * Preserves all chunk offsets (`stco`, `co64`, `sidx`, `iloc`) by neutralizing privacy metadata
 * boxes in place with equal-size zeroed `free` boxes and zeroing validated metadata item spans
 * without shifting media bytes. Zero Android dependencies.
 */
object IsoBmffMetadataScrubber {
    private const val STREAM_BUFFER_SIZE = 16 * 1024
    private const val MAX_FTYP_BOX_BYTES = 4096L
    private const val MAX_META_BOX_BYTES = 8 * 1024 * 1024L
    private const val MAX_HEADER_BOX_BYTES = 4096L
    private const val MAX_PRIVACY_SCAN_BYTES = 256 * 1024

    private val HEIF_BRANDS = setOf(
        "heic", "heix", "hevc", "hevx", "heim", "heis", "hevm", "hevs",
        "mif1", "msf1", "avif", "avis",
    )

    private val MP4_BRANDS = setOf(
        "isom", "iso2", "iso3", "iso4", "iso5", "iso6",
        "mp41", "mp42", "mp71",
        "M4V ", "M4A ", "M4B ", "M4P ",
        "qt  ",
        "3gp4", "3gp5", "3gp6", "3gp7", "3g2a",
        "avc1", "mp4v", "dash", "msdh", "msix", "f4v ", "kddi", "nvr1",
    )

    // ISO/XMP UUID: BE7ACFCB-97A9-42E8-9C71-999491E3AFAC
    private val XMP_UUID = byteArrayOf(
        0xBE.toByte(), 0x7A.toByte(), 0xCF.toByte(), 0xCB.toByte(),
        0x97.toByte(), 0xA9.toByte(), 0x42.toByte(), 0xE8.toByte(),
        0x9C.toByte(), 0x71.toByte(), 0x99.toByte(), 0x94.toByte(),
        0x91.toByte(), 0xE3.toByte(), 0xAF.toByte(), 0xAC.toByte(),
    )

    private val LOCATION_MARKERS = listOf(
        byteArrayOf(0xA9.toByte(), 'x'.code.toByte(), 'y'.code.toByte(), 'z'.code.toByte()),
        "loci".toByteArray(Charsets.ISO_8859_1),
        "location.ISO6709".toByteArray(Charsets.ISO_8859_1),
        "com.apple.quicktime.location".toByteArray(Charsets.ISO_8859_1),
    )

    private val DEVICE_MARKERS = listOf(
        byteArrayOf(0xA9.toByte(), 'm'.code.toByte(), 'a'.code.toByte(), 'k'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 'm'.code.toByte(), 'o'.code.toByte(), 'd'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 's'.code.toByte(), 'w'.code.toByte(), 'r'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 't'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte()),
        "android.manufacturer".toByteArray(Charsets.ISO_8859_1),
        "android.model".toByteArray(Charsets.ISO_8859_1),
        "android.version".toByteArray(Charsets.ISO_8859_1),
        "quicktime.make".toByteArray(Charsets.ISO_8859_1),
        "quicktime.model".toByteArray(Charsets.ISO_8859_1),
        "quicktime.software".toByteArray(Charsets.ISO_8859_1),
    )

    private val TEXT_MARKERS = listOf(
        byteArrayOf(0xA9.toByte(), 'c'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 'n'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), 'T'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 'a'.code.toByte(), 'u'.code.toByte(), 't'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 'd'.code.toByte(), 'a'.code.toByte(), 'y'.code.toByte()),
        byteArrayOf(0xA9.toByte(), 'a'.code.toByte(), 'l'.code.toByte(), 'b'.code.toByte()),
    )

    private val XMP_MARKERS = listOf(
        "http://ns.adobe.com/xap/1.0/".toByteArray(Charsets.ISO_8859_1),
        "<x:xmpmeta".toByteArray(Charsets.ISO_8859_1),
    )

    private val ZERO_BUF = ByteArray(STREAM_BUFFER_SIZE)

    fun isFtypHeader(header: ByteArray, length: Int): Boolean {
        val len = length.coerceAtMost(header.size)
        if (len < 12) return false
        if (!asciiEquals(header, 4, len, "ftyp")) return false
        val boxSize = readU32BE(header, 0)
        return boxSize in 16L..MAX_FTYP_BOX_BYTES
    }

    /**
     * Classifies an ISO BMFF header prefix (first 12+ bytes) using the major brand.
     * Full classification including compatible brands happens inside [inspect] / [stripLossless].
     */
    fun detectBrandFormat(header: ByteArray, length: Int): ImageContainerFormat {
        val len = length.coerceAtMost(header.size)
        if (!isFtypHeader(header, len)) return ImageContainerFormat.UNKNOWN
        val major = String(header, 8, 4, Charsets.ISO_8859_1)
        return when {
            major in HEIF_BRANDS -> ImageContainerFormat.HEIF
            major in MP4_BRANDS -> ImageContainerFormat.MP4
            else -> ImageContainerFormat.UNKNOWN
        }
    }

    private fun classifyFtypBox(ftypPayload: ByteArray): ImageContainerFormat {
        if (ftypPayload.size < 8) return ImageContainerFormat.UNKNOWN
        val brands = mutableListOf<String>()
        brands.add(String(ftypPayload, 0, 4, Charsets.ISO_8859_1))
        var pos = 8
        while (pos + 4 <= ftypPayload.size) {
            brands.add(String(ftypPayload, pos, 4, Charsets.ISO_8859_1))
            pos += 4
        }
        if (brands.any { it in HEIF_BRANDS }) return ImageContainerFormat.HEIF
        if (brands.any { it in MP4_BRANDS }) return ImageContainerFormat.MP4
        return ImageContainerFormat.UNKNOWN
    }

    fun inspect(prefix: ByteArray, prefixLen: Int, input: InputStream): ContainerPrivacyReport {
        val cursor = IsoCursor(prefix, prefixLen, input)
        return try {
            val ftyp = readBoxHeader(cursor, remaining = -1L) ?: return ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
            if (ftyp.type != "ftyp" || ftyp.headerSize != 8 || ftyp.boxSize !in 16L..MAX_FTYP_BOX_BYTES) {
                return ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
            }
            val payloadLen = (ftyp.boxSize - ftyp.headerSize).toInt()
            val ftypPayload = cursor.readExact(payloadLen) ?: return ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
            val format = classifyFtypBox(ftypPayload)
            when (format) {
                ImageContainerFormat.MP4 -> processMp4(cursor, ftyp.rawHeader, ftypPayload, output = null).report
                ImageContainerFormat.HEIF -> inspectHeif(cursor, ftyp.boxSize)
                else -> ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
            }
        } catch (_: IOException) {
            ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)
        }
    }

    fun stripToStream(
        prefix: ByteArray,
        prefixLen: Int,
        input: InputStream,
        output: OutputStream,
    ): LosslessStripResult {
        val cursor = IsoCursor(prefix, prefixLen, input)
        return try {
            val ftyp = readBoxHeader(cursor, remaining = -1L) ?: return LosslessStripResult.UnsupportedContainer
            if (ftyp.type != "ftyp" || ftyp.headerSize != 8 || ftyp.boxSize !in 16L..MAX_FTYP_BOX_BYTES) {
                return LosslessStripResult.UnsupportedContainer
            }
            val payloadLen = (ftyp.boxSize - ftyp.headerSize).toInt()
            val ftypPayload = cursor.readExact(payloadLen) ?: return LosslessStripResult.UnsupportedContainer
            when (classifyFtypBox(ftypPayload)) {
                ImageContainerFormat.MP4 -> processMp4(cursor, ftyp.rawHeader, ftypPayload, output).result
                ImageContainerFormat.HEIF -> {
                    val sink = MemoryIsoBmffSink()
                    val outcome = processHeif(cursor, ftyp.rawHeader, ftypPayload, sink)
                    if (outcome.result is LosslessStripResult.Stripped) {
                        sink.writeTo(output)
                        output.flush()
                    }
                    outcome.result
                }
                else -> LosslessStripResult.UnsupportedContainer
            }
        } catch (_: IOException) {
            LosslessStripResult.UnsupportedContainer
        }
    }

    fun stripToFile(
        prefix: ByteArray,
        prefixLen: Int,
        input: InputStream,
        outputFile: File,
    ): LosslessStripResult {
        val cursor = IsoCursor(prefix, prefixLen, input)
        return try {
            val ftyp = readBoxHeader(cursor, remaining = -1L) ?: return LosslessStripResult.UnsupportedContainer
            if (ftyp.type != "ftyp" || ftyp.headerSize != 8 || ftyp.boxSize !in 16L..MAX_FTYP_BOX_BYTES) {
                return LosslessStripResult.UnsupportedContainer
            }
            val payloadLen = (ftyp.boxSize - ftyp.headerSize).toInt()
            val ftypPayload = cursor.readExact(payloadLen) ?: return LosslessStripResult.UnsupportedContainer
            when (classifyFtypBox(ftypPayload)) {
                ImageContainerFormat.MP4 -> {
                    java.io.BufferedOutputStream(java.io.FileOutputStream(outputFile), STREAM_BUFFER_SIZE).use { out ->
                        processMp4(cursor, ftyp.rawHeader, ftypPayload, out).result
                    }
                }
                ImageContainerFormat.HEIF -> {
                    RandomAccessFile(outputFile, "rw").use { raf ->
                        raf.setLength(0L)
                        val sink = FileIsoBmffSink(raf)
                        processHeif(cursor, ftyp.rawHeader, ftypPayload, sink).result
                    }
                }
                else -> LosslessStripResult.UnsupportedContainer
            }
        } catch (_: IOException) {
            LosslessStripResult.UnsupportedContainer
        }
    }

    // region MP4 / MOV / M4V / 3GP / M4A streaming scrubber

    private class Mp4Stats {
        var sawMoov = false
        var sawMdat = false
        var hasLocation = false
        var hasDeviceInfo = false
        var hasTimestamp = false
        var hasXmp = false
        var hasCommentOrText = false
        var removedSegments = 0
        var scrubbedBytes = 0L
    }

    private fun processMp4(
        cursor: IsoCursor,
        ftypHeader: ByteArray,
        ftypPayload: ByteArray,
        output: OutputStream?,
    ): IsoOutcome {
        val stats = Mp4Stats()
        val buf = ByteArray(STREAM_BUFFER_SIZE)
        if (output != null) {
            output.write(ftypHeader)
            output.write(ftypPayload)
        }
        val ok = walkMp4Container(
            cursor = cursor,
            remaining = -1L,
            context = Mp4Context.TOP_LEVEL,
            output = output,
            stats = stats,
            copyBuf = buf,
        )
        if (!ok || (!stats.sawMoov && !stats.sawMdat)) {
            return unsupportedIso(ImageContainerFormat.MP4)
        }
        output?.flush()
        val report = ContainerPrivacyReport(
            format = ImageContainerFormat.MP4,
            hasXmp = stats.hasXmp,
            hasCommentOrText = stats.hasCommentOrText,
            hasLocation = stats.hasLocation,
            hasDeviceInfo = stats.hasDeviceInfo,
            hasTimestamp = stats.hasTimestamp,
            metadataSegmentCount = stats.removedSegments,
            metadataBytes = stats.scrubbedBytes,
        )
        val result = if (output != null) {
            LosslessStripResult.Stripped(
                format = ImageContainerFormat.MP4,
                removedSegments = stats.removedSegments,
                bytesRemoved = stats.scrubbedBytes,
                preservedOrientation = 1,
            )
        } else {
            LosslessStripResult.UnsupportedContainer
        }
        return IsoOutcome(report, result)
    }

    private enum class Mp4Context {
        TOP_LEVEL,
        MOOV,
        TRAK,
        MDIA,
    }

    private fun walkMp4Container(
        cursor: IsoCursor,
        remaining: Long,
        context: Mp4Context,
        output: OutputStream?,
        stats: Mp4Stats,
        copyBuf: ByteArray,
    ): Boolean {
        var left = remaining
        while (left != 0L) {
            val header = readBoxHeader(cursor, left)
            if (header == null) {
                return left < 0L
            }
            if (header.malformed) return false
            val boxLen = header.boxSize
            val payloadLen = if (boxLen >= 0L) boxLen - header.headerSize else -1L
            if (left > 0L) {
                left = if (boxLen < 0L) 0L else left - boxLen
            }

            when (header.type) {
                "moov" -> {
                    if (context == Mp4Context.TOP_LEVEL) {
                        stats.sawMoov = true
                        output?.write(header.rawHeader)
                        if (!walkMp4Container(cursor, payloadLen, Mp4Context.MOOV, output, stats, copyBuf)) {
                            return false
                        }
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                "trak" -> {
                    if (context == Mp4Context.MOOV) {
                        output?.write(header.rawHeader)
                        if (!walkMp4Container(cursor, payloadLen, Mp4Context.TRAK, output, stats, copyBuf)) {
                            return false
                        }
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                "mdia" -> {
                    if (context == Mp4Context.TRAK) {
                        output?.write(header.rawHeader)
                        if (!walkMp4Container(cursor, payloadLen, Mp4Context.MDIA, output, stats, copyBuf)) {
                            return false
                        }
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                "mdat" -> {
                    if (context == Mp4Context.TOP_LEVEL) stats.sawMdat = true
                    if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                }
                "udta", "meta" -> {
                    if (context == Mp4Context.TOP_LEVEL || context == Mp4Context.MOOV || context == Mp4Context.TRAK) {
                        if (!scrubBoxToFree(cursor, header, payloadLen, output, stats, copyBuf, forceScrub = true)) {
                            return false
                        }
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                "uuid" -> {
                    if (context == Mp4Context.TOP_LEVEL || context == Mp4Context.MOOV || context == Mp4Context.TRAK) {
                        if (!scrubBoxToFree(cursor, header, payloadLen, output, stats, copyBuf, forceScrub = false)) {
                            return false
                        }
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                "mvhd" -> {
                    if (context == Mp4Context.MOOV && payloadLen in 12L..MAX_HEADER_BOX_BYTES) {
                        if (!scrubTimestampFullBox(cursor, header, payloadLen.toInt(), output, stats)) return false
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                "tkhd" -> {
                    if (context == Mp4Context.TRAK && payloadLen in 12L..MAX_HEADER_BOX_BYTES) {
                        if (!scrubTimestampFullBox(cursor, header, payloadLen.toInt(), output, stats)) return false
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                "mdhd" -> {
                    if (context == Mp4Context.MDIA && payloadLen in 12L..MAX_HEADER_BOX_BYTES) {
                        if (!scrubTimestampFullBox(cursor, header, payloadLen.toInt(), output, stats)) return false
                    } else {
                        if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                    }
                }
                else -> {
                    if (!copyOrSkipBox(cursor, header, payloadLen, output, copyBuf)) return false
                }
            }
            if (boxLen < 0L) break
        }
        return true
    }

    private fun scrubBoxToFree(
        cursor: IsoCursor,
        header: BoxHeader,
        payloadLen: Long,
        output: OutputStream?,
        stats: Mp4Stats,
        copyBuf: ByteArray,
        forceScrub: Boolean,
    ): Boolean {
        val sampleLimit = if (payloadLen >= 0L) {
            payloadLen.coerceAtMost(MAX_PRIVACY_SCAN_BYTES.toLong()).toInt()
        } else {
            MAX_PRIVACY_SCAN_BYTES
        }
        val sample = ByteArray(sampleLimit)
        val sampleRead = cursor.readUpTo(sample, sampleLimit)
        if (payloadLen >= 0L && sampleRead.toLong() < sampleLimit.toLong()) {
            return false
        }

        val isXmpUuid = header.type == "uuid" && sampleRead >= XMP_UUID.size &&
            matchesAt(sample, 0, sampleRead, XMP_UUID)
        val foundLoc = containsAnyMarker(sample, sampleRead, LOCATION_MARKERS)
        val foundDevice = containsAnyMarker(sample, sampleRead, DEVICE_MARKERS)
        val foundText = containsAnyMarker(sample, sampleRead, TEXT_MARKERS)
        val foundXmp = isXmpUuid || containsAnyMarker(sample, sampleRead, XMP_MARKERS)
        val hasAnyPrivacy = foundLoc || foundDevice || foundText || foundXmp
        val shouldScrub = forceScrub || hasAnyPrivacy

        val tailLen = if (payloadLen >= 0L) payloadLen - sampleRead.toLong() else -1L
        if (!shouldScrub) {
            output?.write(header.rawHeader)
            if (sampleRead > 0) output?.write(sample, 0, sampleRead)
            return copyOrSkipRemaining(cursor, tailLen, output, copyBuf)
        }

        val hasNonZero = sampleHasNonZero(sample, sampleRead)
        if (hasAnyPrivacy || hasNonZero) {
            if (foundLoc) stats.hasLocation = true
            if (foundDevice) stats.hasDeviceInfo = true
            if (foundXmp) stats.hasXmp = true
            if (foundText || (!foundLoc && !foundDevice && !foundXmp && hasNonZero)) {
                stats.hasCommentOrText = true
            }
            stats.removedSegments++
            stats.scrubbedBytes += if (payloadLen >= 0L) payloadLen + header.headerSize else sampleRead.toLong()
        }

        if (output != null) {
            output.write(buildFreeHeader(header.rawHeader))
            var zerosLeft = sampleRead.toLong()
            while (zerosLeft > 0L) {
                val n = zerosLeft.coerceAtMost(ZERO_BUF.size.toLong()).toInt()
                output.write(ZERO_BUF, 0, n)
                zerosLeft -= n.toLong()
            }
            return writeZerosForRemaining(cursor, tailLen, output, copyBuf)
        }
        return skipRemaining(cursor, tailLen, copyBuf)
    }

    private fun scrubTimestampFullBox(
        cursor: IsoCursor,
        header: BoxHeader,
        payloadLen: Int,
        output: OutputStream?,
        stats: Mp4Stats,
    ): Boolean {
        val payload = cursor.readExact(payloadLen) ?: return false
        val version = payload[0].toInt() and 0xFF
        val tsStart = 4
        val tsLen = when (version) {
            0 -> 8 // creation_time (4) + modification_time (4)
            1 -> 16 // creation_time (8) + modification_time (8)
            else -> 0
        }
        if (tsLen > 0 && tsStart + tsLen <= payload.size) {
            var nonZero = false
            for (i in tsStart until tsStart + tsLen) {
                if (payload[i].toInt() != 0) {
                    nonZero = true
                    break
                }
            }
            if (nonZero) {
                stats.hasTimestamp = true
                stats.removedSegments++
                stats.scrubbedBytes += tsLen.toLong()
                if (output != null) {
                    for (i in tsStart until tsStart + tsLen) {
                        payload[i] = 0
                    }
                }
            }
        }
        if (output != null) {
            output.write(header.rawHeader)
            output.write(payload)
        }
        return true
    }

    // endregion

    // region HEIC / HEIF / AVIF non-shifting iloc-safe scrubber

    private interface RandomAccessSink {
        val size: Long
        fun write(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size)
        fun patchAt(offset: Long, bytes: ByteArray)
        fun zeroRange(offset: Long, length: Long)
    }

    private class FileIsoBmffSink(private val raf: RandomAccessFile) : RandomAccessSink {
        override var size: Long = 0L
            private set

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            raf.write(bytes, offset, length)
            size += length.toLong()
        }

        override fun patchAt(offset: Long, bytes: ByteArray) {
            val saved = raf.filePointer
            raf.seek(offset)
            raf.write(bytes)
            raf.seek(saved)
        }

        override fun zeroRange(offset: Long, length: Long) {
            val saved = raf.filePointer
            raf.seek(offset)
            var left = length
            while (left > 0L) {
                val n = left.coerceAtMost(ZERO_BUF.size.toLong()).toInt()
                raf.write(ZERO_BUF, 0, n)
                left -= n.toLong()
            }
            raf.seek(saved)
        }
    }

    private class MemoryIsoBmffSink : RandomAccessSink {
        private var buffer = ByteArray(4096)
        private var count = 0

        override val size: Long
            get() = count.toLong()

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            ensureCapacity(count + length)
            System.arraycopy(bytes, offset, buffer, count, length)
            count += length
        }

        override fun patchAt(offset: Long, bytes: ByteArray) {
            System.arraycopy(bytes, 0, buffer, offset.toInt(), bytes.size)
        }

        override fun zeroRange(offset: Long, length: Long) {
            val start = offset.toInt()
            val end = (offset + length).toInt()
            for (i in start until end) {
                buffer[i] = 0
            }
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

    private fun inspectHeif(cursor: IsoCursor, ftypSize: Long): ContainerPrivacyReport {
        val copyBuf = ByteArray(STREAM_BUFFER_SIZE)
        var currentOffset = ftypSize
        var metaPayload: ByteArray? = null
        var metaPayloadStart = -1L
        val mdatSpans = mutableListOf<LongRange>()
        var hasXmpUuid = false
        var hasUdta = false
        var extraSegments = 0
        var extraBytes = 0L

        while (true) {
            val header = readBoxHeader(cursor, remaining = -1L) ?: break
            if (header.malformed) return ContainerPrivacyReport(ImageContainerFormat.HEIF)
            val boxLen = header.boxSize
            val payloadLen = if (boxLen >= 0L) boxLen - header.headerSize else -1L
            val payloadStart = currentOffset + header.headerSize

            when (header.type) {
                "meta" -> {
                    if (payloadLen < 4L || payloadLen > MAX_META_BOX_BYTES || metaPayload != null) {
                        return ContainerPrivacyReport(ImageContainerFormat.HEIF)
                    }
                    metaPayload = cursor.readExact(payloadLen.toInt())
                        ?: return ContainerPrivacyReport(ImageContainerFormat.HEIF)
                    metaPayloadStart = payloadStart
                }
                "mdat" -> {
                    if (!skipRemaining(cursor, payloadLen, copyBuf)) {
                        return ContainerPrivacyReport(ImageContainerFormat.HEIF)
                    }
                    val end = if (payloadLen >= 0L) payloadStart + payloadLen else currentOffset + header.headerSize
                    mdatSpans.add(payloadStart until end)
                }
                "udta" -> {
                    hasUdta = true
                    val readLen = if (payloadLen >= 0L) payloadLen else 0L
                    if (!skipRemaining(cursor, payloadLen, copyBuf)) {
                        return ContainerPrivacyReport(ImageContainerFormat.HEIF)
                    }
                    extraSegments++
                    extraBytes += header.headerSize + readLen
                }
                "uuid" -> {
                    val probeLen = if (payloadLen >= 0L) payloadLen.coerceAtMost(XMP_UUID.size.toLong()).toInt() else XMP_UUID.size
                    val probe = ByteArray(probeLen)
                    val got = cursor.readUpTo(probe, probeLen)
                    val tail = if (payloadLen >= 0L) payloadLen - got.toLong() else -1L
                    if (got == XMP_UUID.size && matchesAt(probe, 0, got, XMP_UUID)) {
                        hasXmpUuid = true
                        extraSegments++
                        extraBytes += if (payloadLen >= 0L) payloadLen + header.headerSize else got.toLong()
                    }
                    if (!skipRemaining(cursor, tail, copyBuf)) {
                        return ContainerPrivacyReport(ImageContainerFormat.HEIF)
                    }
                }
                else -> {
                    if (!skipRemaining(cursor, payloadLen, copyBuf)) {
                        return ContainerPrivacyReport(ImageContainerFormat.HEIF)
                    }
                }
            }
            if (boxLen < 0L) break
            currentOffset += boxLen
        }

        val meta = metaPayload ?: return ContainerPrivacyReport(
            format = ImageContainerFormat.HEIF,
            hasXmp = hasXmpUuid,
            hasCommentOrText = hasUdta,
            metadataSegmentCount = extraSegments,
            metadataBytes = extraBytes,
        )
        val parsed = parseHeifMeta(meta, metaPayloadStart) ?: return ContainerPrivacyReport(ImageContainerFormat.HEIF)
        val metaBytesFromItems = parsed.wipeSpans.sumOf { it.endExclusive - it.start }
        return ContainerPrivacyReport(
            format = ImageContainerFormat.HEIF,
            hasExif = parsed.hasExif,
            hasXmp = parsed.hasXmp || hasXmpUuid,
            hasCommentOrText = hasUdta,
            hasIccProfile = parsed.hasIccProfile,
            hasEmbeddedThumbnail = parsed.hasEmbeddedThumbnail,
            orientation = parsed.orientation,
            metadataSegmentCount = parsed.metadataItemIds.size + extraSegments,
            metadataBytes = metaBytesFromItems + extraBytes,
        )
    }

    private fun processHeif(
        cursor: IsoCursor,
        ftypHeader: ByteArray,
        ftypPayload: ByteArray,
        sink: RandomAccessSink,
    ): IsoOutcome {
        val copyBuf = ByteArray(STREAM_BUFFER_SIZE)
        sink.write(ftypHeader)
        sink.write(ftypPayload)

        var metaPayload: ByteArray? = null
        var metaPayloadStart = -1L
        val mdatSpans = mutableListOf<ByteSpan>()
        var hasXmpUuid = false
        var hasUdta = false
        var extraSegments = 0
        var extraBytes = 0L

        while (true) {
            val header = readBoxHeader(cursor, remaining = -1L) ?: break
            if (header.malformed) return unsupportedIso(ImageContainerFormat.HEIF)
            val boxLen = header.boxSize
            val payloadLen = if (boxLen >= 0L) boxLen - header.headerSize else -1L
            val payloadStart = sink.size + header.headerSize

            when (header.type) {
                "meta" -> {
                    if (payloadLen < 4L || payloadLen > MAX_META_BOX_BYTES || metaPayload != null) {
                        return unsupportedIso(ImageContainerFormat.HEIF)
                    }
                    val bytes = cursor.readExact(payloadLen.toInt())
                        ?: return unsupportedIso(ImageContainerFormat.HEIF)
                    metaPayload = bytes
                    metaPayloadStart = payloadStart
                    sink.write(header.rawHeader)
                    sink.write(bytes)
                }
                "mdat" -> {
                    sink.write(header.rawHeader)
                    val spanStart = sink.size
                    val copied = copyToSink(cursor, sink, payloadLen, copyBuf)
                    if (copied < 0L) return unsupportedIso(ImageContainerFormat.HEIF)
                    val spanEnd = sink.size
                    if (spanEnd > spanStart) {
                        mdatSpans.add(ByteSpan(spanStart, spanEnd))
                    }
                }
                "udta" -> {
                    hasUdta = true
                    sink.write(buildFreeHeader(header.rawHeader))
                    val zeroed = zeroToSink(cursor, sink, payloadLen, copyBuf)
                    if (zeroed < 0L) return unsupportedIso(ImageContainerFormat.HEIF)
                    extraSegments++
                    extraBytes += header.headerSize + zeroed
                }
                "uuid" -> {
                    val sampleLimit = if (payloadLen >= 0L) {
                        payloadLen.coerceAtMost(XMP_UUID.size.toLong()).toInt()
                    } else {
                        XMP_UUID.size
                    }
                    val sample = ByteArray(sampleLimit)
                    val got = cursor.readUpTo(sample, sampleLimit)
                    if (payloadLen >= 0L && got < sampleLimit) return unsupportedIso(ImageContainerFormat.HEIF)
                    val tail = if (payloadLen >= 0L) payloadLen - got.toLong() else -1L
                    if (got == XMP_UUID.size && matchesAt(sample, 0, got, XMP_UUID)) {
                        hasXmpUuid = true
                        sink.write(buildFreeHeader(header.rawHeader))
                        sink.write(ZERO_BUF, 0, got)
                        val zeroed = zeroToSink(cursor, sink, tail, copyBuf)
                        if (zeroed < 0L) return unsupportedIso(ImageContainerFormat.HEIF)
                        extraSegments++
                        extraBytes += header.headerSize + got.toLong() + zeroed
                    } else {
                        sink.write(header.rawHeader)
                        if (got > 0) sink.write(sample, 0, got)
                        if (copyToSink(cursor, sink, tail, copyBuf) < 0L) {
                            return unsupportedIso(ImageContainerFormat.HEIF)
                        }
                    }
                }
                else -> {
                    sink.write(header.rawHeader)
                    if (copyToSink(cursor, sink, payloadLen, copyBuf) < 0L) {
                        return unsupportedIso(ImageContainerFormat.HEIF)
                    }
                }
            }
            if (boxLen < 0L) break
        }

        val totalFileSize = sink.size
        val meta = metaPayload ?: return unsupportedIso(ImageContainerFormat.HEIF)
        val parsed = parseHeifMeta(meta, metaPayloadStart) ?: return unsupportedIso(ImageContainerFormat.HEIF)

        // Validate every metadata wipe span strictly before mutating any byte.
        if (!parsed.ilocSafeForScrub) {
            return unsupportedIso(ImageContainerFormat.HEIF)
        }
        val allowedContainers = mdatSpans.toMutableList()
        parsed.idatSpan?.let { allowedContainers.add(it) }
        for (span in parsed.wipeSpans) {
            if (span.start < 0L || span.endExclusive <= span.start || span.endExclusive > totalFileSize) {
                return unsupportedIso(ImageContainerFormat.HEIF)
            }
            val contained = allowedContainers.any { box ->
                span.start >= box.start && span.endExclusive <= box.endExclusive
            }
            if (!contained) {
                return unsupportedIso(ImageContainerFormat.HEIF)
            }
            val overlapsProtected = parsed.protectedSpans.any { prot ->
                span.start < prot.endExclusive && prot.start < span.endExclusive
            }
            if (overlapsProtected) {
                return unsupportedIso(ImageContainerFormat.HEIF)
            }
        }

        // Apply meta patches first, then zero validated payload spans (handles idat inside meta cleanly).
        if (parsed.metaPatched) {
            sink.patchAt(metaPayloadStart, meta)
        }
        var wipedBytes = 0L
        for (span in parsed.wipeSpans) {
            val len = span.endExclusive - span.start
            sink.zeroRange(span.start, len)
            wipedBytes += len
        }

        val report = ContainerPrivacyReport(
            format = ImageContainerFormat.HEIF,
            hasExif = parsed.hasExif,
            hasXmp = parsed.hasXmp || hasXmpUuid,
            hasCommentOrText = hasUdta,
            hasIccProfile = parsed.hasIccProfile,
            hasEmbeddedThumbnail = parsed.hasEmbeddedThumbnail,
            orientation = parsed.orientation,
            metadataSegmentCount = parsed.metadataItemIds.size + extraSegments,
            metadataBytes = wipedBytes + extraBytes,
        )
        return IsoOutcome(
            report = report,
            result = LosslessStripResult.Stripped(
                format = ImageContainerFormat.HEIF,
                removedSegments = parsed.metadataItemIds.size + extraSegments,
                bytesRemoved = wipedBytes + extraBytes,
                preservedOrientation = parsed.orientation,
            ),
        )
    }

    private data class ByteSpan(val start: Long, val endExclusive: Long)

    private data class ParsedHeifMeta(
        val hasExif: Boolean,
        val hasXmp: Boolean,
        val hasIccProfile: Boolean,
        val hasEmbeddedThumbnail: Boolean,
        val orientation: Int,
        val metadataItemIds: Set<Long>,
        val wipeSpans: List<ByteSpan>,
        val protectedSpans: List<ByteSpan>,
        val idatSpan: ByteSpan?,
        val ilocSafeForScrub: Boolean,
        val metaPatched: Boolean,
    )

    private fun parseHeifMeta(metaPayload: ByteArray, metaPayloadStart: Long): ParsedHeifMeta? {
        if (metaPayload.size < 4) return null // FullBox version + flags
        var pos = 4
        val exifIds = mutableSetOf<Long>()
        val xmpIds = mutableSetOf<Long>()
        val metadataItemIdPositions = mutableListOf<Triple<Long, Int, Int>>() // (itemId, start, end)
        val irefCandidates = mutableListOf<Pair<Int, Int>>() // (offset, length) of iref boxes
        var idatSpan: ByteSpan? = null
        var ilocBoxRange: Pair<Int, Int>? = null
        var hasIcc = false
        var hasThumb = false
        var orientation = 1

        while (pos < metaPayload.size) {
            if (pos + 8 > metaPayload.size) return null
            val box = readMemBoxHeader(metaPayload, pos, metaPayload.size) ?: return null
            val contentStart = box.start + box.headerSize
            val contentEnd = box.end
            when (box.type) {
                "iinf" -> {
                    if (!parseIinf(metaPayload, contentStart, contentEnd, exifIds, xmpIds, metadataItemIdPositions)) {
                        return null
                    }
                }
                "iref" -> {
                    irefCandidates.add(contentStart to contentEnd)
                }
                "idat" -> {
                    idatSpan = ByteSpan(
                        start = metaPayloadStart + contentStart.toLong(),
                        endExclusive = metaPayloadStart + contentEnd.toLong(),
                    )
                }
                "iloc" -> {
                    ilocBoxRange = contentStart to contentEnd
                }
                "iprp" -> {
                    val iprpInfo = parseIprp(metaPayload, contentStart, contentEnd)
                    hasIcc = hasIcc || iprpInfo.hasIcc
                    if (iprpInfo.orientation in 1..8) {
                        orientation = iprpInfo.orientation
                    }
                }
            }
            pos = contentEnd
        }

        val metadataIds = exifIds + xmpIds
        var metaPatched = false

        // Neutralize metadata infe entries in place (hidden bit + "void" item type + zeroed strings).
        for ((itemId, start, end) in metadataItemIdPositions) {
            if (itemId in metadataIds) {
                neutralizeInfeInPlace(metaPayload, start, end)
                metaPatched = true
            }
        }

        // Inspect iref boxes for thmb flag and replace cdsc references from metadata items with free boxes.
        for ((contentStart, contentEnd) in irefCandidates) {
            if (contentStart + 4 > contentEnd) return null
            val irefVersion = metaPayload[contentStart].toInt() and 0xFF
            val idSize = if (irefVersion == 0) 2 else if (irefVersion == 1) 4 else return null
            var rPos = contentStart + 4
            while (rPos < contentEnd) {
                val refBox = readMemBoxHeader(metaPayload, rPos, contentEnd) ?: return null
                if (refBox.type == "thmb") {
                    hasThumb = true
                } else if (refBox.type == "cdsc") {
                    val bodyStart = refBox.start + refBox.headerSize
                    if (bodyStart + idSize <= refBox.end) {
                        val fromId = readMemUnsigned(metaPayload, bodyStart, idSize)
                        if (fromId in metadataIds) {
                            replaceMemBoxWithFree(metaPayload, refBox.start, refBox.headerSize, refBox.end)
                            metaPatched = true
                        }
                    }
                }
                rPos = refBox.end
            }
        }

        val wipeSpans = mutableListOf<ByteSpan>()
        val protectedSpans = mutableListOf<ByteSpan>()
        var ilocSafe = true
        if (ilocBoxRange != null && metadataIds.isNotEmpty()) {
            val parsedIloc = parseIloc(
                data = metaPayload,
                start = ilocBoxRange.first,
                end = ilocBoxRange.second,
                metadataIds = metadataIds,
                idatStart = idatSpan?.start,
            )
            if (parsedIloc == null) {
                ilocSafe = false
            } else {
                wipeSpans.addAll(parsedIloc.wipeSpans)
                protectedSpans.addAll(parsedIloc.protectedSpans)
            }
        }

        return ParsedHeifMeta(
            hasExif = exifIds.isNotEmpty(),
            hasXmp = xmpIds.isNotEmpty(),
            hasIccProfile = hasIcc,
            hasEmbeddedThumbnail = hasThumb,
            orientation = orientation,
            metadataItemIds = metadataIds,
            wipeSpans = wipeSpans,
            protectedSpans = protectedSpans,
            idatSpan = idatSpan,
            ilocSafeForScrub = ilocSafe,
            metaPatched = metaPatched,
        )
    }

    private fun parseIinf(
        data: ByteArray,
        contentStart: Int,
        contentEnd: Int,
        exifIds: MutableSet<Long>,
        xmpIds: MutableSet<Long>,
        infeRecords: MutableList<Triple<Long, Int, Int>>,
    ): Boolean {
        if (contentStart + 6 > contentEnd) return false
        val version = data[contentStart].toInt() and 0xFF
        val entryCount: Long
        var pos: Int
        if (version == 0) {
            entryCount = readU16BE(data, contentStart + 4).toLong()
            pos = contentStart + 6
        } else {
            if (contentStart + 8 > contentEnd) return false
            entryCount = readU32BE(data, contentStart + 4)
            pos = contentStart + 8
        }
        var seen = 0L
        while (seen < entryCount && pos < contentEnd) {
            val infe = readMemBoxHeader(data, pos, contentEnd) ?: return false
            if (infe.type == "infe") {
                val body = infe.start + infe.headerSize
                if (body + 4 <= infe.end) {
                    val infeVer = data[body].toInt() and 0xFF
                    if (infeVer == 2 || infeVer == 3) {
                        val idSize = if (infeVer == 2) 2 else 4
                        val typeOffset = body + 4 + idSize + 2
                        if (typeOffset + 4 <= infe.end) {
                            val itemId = readMemUnsigned(data, body + 4, idSize)
                            val itemType = String(data, typeOffset, 4, Charsets.ISO_8859_1)
                            val stringsStart = typeOffset + 4
                            if (itemType == "Exif") {
                                exifIds.add(itemId)
                                infeRecords.add(Triple(itemId, infe.start, infe.end))
                            } else if (itemType == "mime") {
                                val nameEnd = findNullByte(data, stringsStart, infe.end)
                                val contentTypeStart = if (nameEnd >= 0) nameEnd + 1 else infe.end
                                val contentTypeEnd = if (contentTypeStart < infe.end) {
                                    findNullByte(data, contentTypeStart, infe.end).let { if (it >= 0) it else infe.end }
                                } else {
                                    infe.end
                                }
                                if (contentTypeStart < contentTypeEnd) {
                                    val contentType = String(
                                        data,
                                        contentTypeStart,
                                        contentTypeEnd - contentTypeStart,
                                        Charsets.ISO_8859_1,
                                    ).lowercase()
                                    if (contentType.contains("rdf+xml") || contentType.contains("xmp")) {
                                        xmpIds.add(itemId)
                                        infeRecords.add(Triple(itemId, infe.start, infe.end))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            pos = infe.end
            seen++
        }
        return true
    }

    private fun neutralizeInfeInPlace(data: ByteArray, boxStart: Int, boxEnd: Int) {
        val header = readMemBoxHeader(data, boxStart, boxEnd) ?: return
        val body = header.start + header.headerSize
        if (body + 4 > boxEnd) return
        val version = data[body].toInt() and 0xFF
        // Set flags = 0x000001 (hidden item)
        data[body + 1] = 0
        data[body + 2] = 0
        data[body + 3] = 1
        val idSize = if (version == 2) 2 else if (version == 3) 4 else return
        val typeOffset = body + 4 + idSize + 2
        if (typeOffset + 4 <= boxEnd) {
            data[typeOffset] = 'v'.code.toByte()
            data[typeOffset + 1] = 'o'.code.toByte()
            data[typeOffset + 2] = 'i'.code.toByte()
            data[typeOffset + 3] = 'd'.code.toByte()
            for (i in typeOffset + 4 until boxEnd) {
                data[i] = 0
            }
        }
    }

    private fun replaceMemBoxWithFree(data: ByteArray, boxStart: Int, headerSize: Int, boxEnd: Int) {
        val typePos = boxStart + 4
        if (typePos + 4 <= boxEnd) {
            data[typePos] = 'f'.code.toByte()
            data[typePos + 1] = 'r'.code.toByte()
            data[typePos + 2] = 'e'.code.toByte()
            data[typePos + 3] = 'e'.code.toByte()
        }
        for (i in boxStart + headerSize until boxEnd) {
            data[i] = 0
        }
    }

    private data class IprpInfo(val hasIcc: Boolean, val orientation: Int)

    private fun parseIprp(data: ByteArray, start: Int, end: Int): IprpInfo {
        var hasIcc = false
        var orientation = 1
        var pos = start
        while (pos < end) {
            val box = readMemBoxHeader(data, pos, end) ?: break
            if (box.type == "ipco") {
                var cPos = box.start + box.headerSize
                while (cPos < box.end) {
                    val prop = readMemBoxHeader(data, cPos, box.end) ?: break
                    val pBody = prop.start + prop.headerSize
                    if (prop.type == "colr" && pBody + 4 <= prop.end) {
                        val colorType = String(data, pBody, 4, Charsets.ISO_8859_1)
                        if (colorType == "prof" || colorType == "rICC") {
                            hasIcc = true
                        }
                    } else if (prop.type == "irot" && pBody + 1 <= prop.end) {
                        orientation = when (data[pBody].toInt() and 0x03) {
                            1 -> 8
                            2 -> 3
                            3 -> 6
                            else -> 1
                        }
                    }
                    cPos = prop.end
                }
            }
            pos = box.end
        }
        return IprpInfo(hasIcc, orientation)
    }

    private data class ParsedIloc(
        val wipeSpans: List<ByteSpan>,
        val protectedSpans: List<ByteSpan>,
    )

    private fun parseIloc(
        data: ByteArray,
        start: Int,
        end: Int,
        metadataIds: Set<Long>,
        idatStart: Long?,
    ): ParsedIloc? {
        if (start + 8 > end) return null
        val version = data[start].toInt() and 0xFF
        if (version !in 0..2) return null
        val b4 = data[start + 4].toInt() and 0xFF
        val b5 = data[start + 5].toInt() and 0xFF
        val offsetSize = (b4 ushr 4) and 0x0F
        val lengthSize = b4 and 0x0F
        val baseOffsetSize = (b5 ushr 4) and 0x0F
        val indexSize = if (version == 1 || version == 2) (b5 and 0x0F) else 0

        val validSizes = setOf(0, 4, 8)
        if (offsetSize !in validSizes || lengthSize !in validSizes ||
            baseOffsetSize !in validSizes || indexSize !in validSizes
        ) {
            return null
        }

        var pos = start + 6
        val itemCount: Long
        if (version < 2) {
            if (pos + 2 > end) return null
            itemCount = readU16BE(data, pos).toLong()
            pos += 2
        } else {
            if (pos + 4 > end) return null
            itemCount = readU32BE(data, pos)
            pos += 4
        }

        val wipeSpans = mutableListOf<ByteSpan>()
        val protectedSpans = mutableListOf<ByteSpan>()

        var itemIdx = 0L
        while (itemIdx < itemCount) {
            val idSize = if (version < 2) 2 else 4
            if (pos + idSize > end) return null
            val itemId = readMemUnsigned(data, pos, idSize)
            pos += idSize

            val method = if (version == 1 || version == 2) {
                if (pos + 2 > end) return null
                val m = readU16BE(data, pos) and 0x0F
                pos += 2
                m
            } else {
                0
            }

            if (pos + 2 + baseOffsetSize + 2 > end) return null
            pos += 2 // data_reference_index
            val baseOffset = readMemUnsigned(data, pos, baseOffsetSize)
            if (baseOffset < 0L) return null
            pos += baseOffsetSize

            val extentCount = readU16BE(data, pos)
            pos += 2

            val isMeta = itemId in metadataIds
            if (method == 2) {
                return null
            }
            if (method != 0 && method != 1) {
                return null
            }
            if (method == 1 && idatStart == null) {
                return null
            }

            for (e in 0 until extentCount) {
                if (pos + indexSize + offsetSize + lengthSize > end) return null
                pos += indexSize
                val extentOffset = readMemUnsigned(data, pos, offsetSize)
                pos += offsetSize
                val extentLength = readMemUnsigned(data, pos, lengthSize)
                pos += lengthSize
                if (extentOffset < 0L || extentLength < 0L) return null
                if (extentLength == 0L) {
                    // Zero-length means "entire file"; refuse to scrub ambiguously.
                    return null
                }
                val origin = if (method == 1) (idatStart ?: return null) else 0L
                val absStart = safeAdd(safeAdd(origin, baseOffset) ?: return null, extentOffset) ?: return null
                val absEnd = safeAdd(absStart, extentLength) ?: return null
                val span = ByteSpan(absStart, absEnd)
                if (isMeta) {
                    wipeSpans.add(span)
                } else {
                    protectedSpans.add(span)
                }
            }
            itemIdx++
        }
        return ParsedIloc(wipeSpans, protectedSpans)
    }

    // endregion

    // region Shared ISO BMFF box & binary helpers

    private data class BoxHeader(
        val type: String,
        val boxSize: Long,
        val headerSize: Int,
        val rawHeader: ByteArray,
        val malformed: Boolean = false,
    )

    private data class MemBox(
        val type: String,
        val start: Int,
        val headerSize: Int,
        val end: Int,
    )

    private data class IsoOutcome(
        val report: ContainerPrivacyReport,
        val result: LosslessStripResult,
    )

    private fun unsupportedIso(format: ImageContainerFormat): IsoOutcome = IsoOutcome(
        report = ContainerPrivacyReport(format),
        result = LosslessStripResult.UnsupportedContainer,
    )

    private fun readBoxHeader(cursor: IsoCursor, remaining: Long): BoxHeader? {
        if (remaining == 0L) return null
        if (remaining in 1L..7L) return malformedBox()
        val hdr8 = ByteArray(8)
        val n = cursor.readUpTo(hdr8, 8)
        if (n == 0) return null
        if (n < 8) return malformedBox()

        val size32 = readU32BE(hdr8, 0)
        val type = String(hdr8, 4, 4, Charsets.ISO_8859_1)
        return when (size32) {
            1L -> {
                if (remaining in 8L..15L) return malformedBox()
                val ext = cursor.readExact(8) ?: return malformedBox()
                val largeSize = readS64BE(ext, 0)
                if (largeSize < 16L) return malformedBox()
                if (remaining >= 0L && largeSize > remaining) return malformedBox()
                val raw = ByteArray(16)
                System.arraycopy(hdr8, 0, raw, 0, 8)
                System.arraycopy(ext, 0, raw, 8, 8)
                BoxHeader(type = type, boxSize = largeSize, headerSize = 16, rawHeader = raw)
            }
            0L -> {
                val len = if (remaining >= 0L) remaining else -1L
                if (len in 0L..7L) return malformedBox()
                BoxHeader(type = type, boxSize = len, headerSize = 8, rawHeader = hdr8)
            }
            else -> {
                if (size32 < 8L) return malformedBox()
                if (remaining >= 0L && size32 > remaining) return malformedBox()
                BoxHeader(type = type, boxSize = size32, headerSize = 8, rawHeader = hdr8)
            }
        }
    }

    private fun malformedBox(): BoxHeader = BoxHeader(
        type = "",
        boxSize = 0L,
        headerSize = 0,
        rawHeader = ByteArray(0),
        malformed = true,
    )

    private fun readMemBoxHeader(data: ByteArray, start: Int, limit: Int): MemBox? {
        if (start + 8 > limit) return null
        val size32 = readU32BE(data, start)
        val type = String(data, start + 4, 4, Charsets.ISO_8859_1)
        val headerSize: Int
        val boxEnd: Long
        when (size32) {
            1L -> {
                if (start + 16 > limit) return null
                val large = readS64BE(data, start + 8)
                if (large < 16L) return null
                headerSize = 16
                boxEnd = safeAdd(start.toLong(), large) ?: return null
            }
            0L -> {
                headerSize = 8
                boxEnd = limit.toLong()
            }
            else -> {
                if (size32 < 8L) return null
                headerSize = 8
                boxEnd = safeAdd(start.toLong(), size32) ?: return null
            }
        }
        if (boxEnd > limit.toLong() || boxEnd < (start + headerSize).toLong()) return null
        return MemBox(type = type, start = start, headerSize = headerSize, end = boxEnd.toInt())
    }

    private fun buildFreeHeader(originalHeader: ByteArray): ByteArray {
        val copy = originalHeader.copyOf()
        copy[4] = 'f'.code.toByte()
        copy[5] = 'r'.code.toByte()
        copy[6] = 'e'.code.toByte()
        copy[7] = 'e'.code.toByte()
        return copy
    }

    private fun copyOrSkipBox(
        cursor: IsoCursor,
        header: BoxHeader,
        payloadLen: Long,
        output: OutputStream?,
        copyBuf: ByteArray,
    ): Boolean {
        output?.write(header.rawHeader)
        return copyOrSkipRemaining(cursor, payloadLen, output, copyBuf)
    }

    private fun copyOrSkipRemaining(
        cursor: IsoCursor,
        length: Long,
        output: OutputStream?,
        copyBuf: ByteArray,
    ): Boolean {
        if (output == null) return skipRemaining(cursor, length, copyBuf)
        if (length < 0L) {
            while (true) {
                val n = cursor.read(copyBuf, 0, copyBuf.size)
                if (n <= 0) break
                output.write(copyBuf, 0, n)
            }
            return true
        }
        var left = length
        while (left > 0L) {
            val toRead = left.coerceAtMost(copyBuf.size.toLong()).toInt()
            val n = cursor.read(copyBuf, 0, toRead)
            if (n <= 0) return false
            output.write(copyBuf, 0, n)
            left -= n.toLong()
        }
        return true
    }

    private fun writeZerosForRemaining(
        cursor: IsoCursor,
        length: Long,
        output: OutputStream,
        copyBuf: ByteArray,
    ): Boolean {
        if (length < 0L) {
            while (true) {
                val n = cursor.read(copyBuf, 0, copyBuf.size)
                if (n <= 0) break
                output.write(ZERO_BUF, 0, n)
            }
            return true
        }
        var left = length
        while (left > 0L) {
            val toRead = left.coerceAtMost(copyBuf.size.toLong()).toInt()
            val n = cursor.read(copyBuf, 0, toRead)
            if (n <= 0) return false
            output.write(ZERO_BUF, 0, n)
            left -= n.toLong()
        }
        return true
    }

    private fun skipRemaining(cursor: IsoCursor, length: Long, skipBuf: ByteArray): Boolean {
        if (length < 0L) {
            while (cursor.read(skipBuf, 0, skipBuf.size) > 0) {
                // Drain to EOF.
            }
            return true
        }
        var left = length
        while (left > 0L) {
            val toRead = left.coerceAtMost(skipBuf.size.toLong()).toInt()
            val n = cursor.read(skipBuf, 0, toRead)
            if (n <= 0) return false
            left -= n.toLong()
        }
        return true
    }

    private fun copyToSink(cursor: IsoCursor, sink: RandomAccessSink, length: Long, buf: ByteArray): Long {
        var total = 0L
        if (length < 0L) {
            while (true) {
                val n = cursor.read(buf, 0, buf.size)
                if (n <= 0) break
                sink.write(buf, 0, n)
                total += n.toLong()
            }
            return total
        }
        var left = length
        while (left > 0L) {
            val toRead = left.coerceAtMost(buf.size.toLong()).toInt()
            val n = cursor.read(buf, 0, toRead)
            if (n <= 0) return -1L
            sink.write(buf, 0, n)
            total += n.toLong()
            left -= n.toLong()
        }
        return total
    }

    private fun zeroToSink(cursor: IsoCursor, sink: RandomAccessSink, length: Long, buf: ByteArray): Long {
        var total = 0L
        if (length < 0L) {
            while (true) {
                val n = cursor.read(buf, 0, buf.size)
                if (n <= 0) break
                sink.write(ZERO_BUF, 0, n)
                total += n.toLong()
            }
            return total
        }
        var left = length
        while (left > 0L) {
            val toRead = left.coerceAtMost(buf.size.toLong()).toInt()
            val n = cursor.read(buf, 0, toRead)
            if (n <= 0) return -1L
            sink.write(ZERO_BUF, 0, n)
            total += n.toLong()
            left -= n.toLong()
        }
        return total
    }

    private fun containsAnyMarker(data: ByteArray, length: Int, markers: List<ByteArray>): Boolean {
        for (marker in markers) {
            if (indexOfSequence(data, length, marker) >= 0) return true
        }
        return false
    }

    private fun indexOfSequence(data: ByteArray, length: Int, pattern: ByteArray): Int {
        if (pattern.isEmpty() || length < pattern.size) return -1
        val maxStart = length - pattern.size
        outer@ for (i in 0..maxStart) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun sampleHasNonZero(data: ByteArray, length: Int): Boolean {
        for (i in 0 until length) {
            if (data[i].toInt() != 0) return true
        }
        return false
    }

    private fun findNullByte(data: ByteArray, start: Int, end: Int): Int {
        for (i in start until end) {
            if (data[i].toInt() == 0) return i
        }
        return -1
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

    private fun readU32BE(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFFL) shl 24) or
            ((data[offset + 1].toLong() and 0xFFL) shl 16) or
            ((data[offset + 2].toLong() and 0xFFL) shl 8) or
            (data[offset + 3].toLong() and 0xFFL)

    private fun readS64BE(data: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (data[offset + i].toLong() and 0xFFL)
        }
        return value
    }

    private fun readMemUnsigned(data: ByteArray, offset: Int, sizeBytes: Int): Long = when (sizeBytes) {
        0 -> 0L
        2 -> readU16BE(data, offset).toLong()
        4 -> readU32BE(data, offset)
        8 -> readS64BE(data, offset)
        else -> -1L
    }

    private fun safeAdd(a: Long, b: Long): Long? {
        val sum = a + b
        return if (((a xor sum) and (b xor sum)) < 0L) null else sum
    }

    private class IsoCursor(
        private val prefix: ByteArray,
        private val prefixLen: Int,
        input: InputStream,
    ) {
        private val buffered = if (input is BufferedInputStream || input is java.io.ByteArrayInputStream) {
            input
        } else {
            BufferedInputStream(input, STREAM_BUFFER_SIZE)
        }
        private var prefixPos = 0

        fun read(dest: ByteArray, offset: Int, length: Int): Int {
            if (length <= 0) return 0
            if (prefixPos < prefixLen) {
                val avail = (prefixLen - prefixPos).coerceAtMost(length)
                System.arraycopy(prefix, prefixPos, dest, offset, avail)
                prefixPos += avail
                return avail
            }
            return buffered.read(dest, offset, length)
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
    }

    // endregion
}
