package io.github.nrshafi.kerf.tools.checksum

import java.util.Locale

object MagicByteDetector {
    fun detect(header: ByteArray, fileName: String): MagicFileMatch {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { fileName.contains('.') && it.isNotEmpty() }
        val (type, mime, expected) = identify(header, ext)
        val matches = if (ext == null || expected.isEmpty()) {
            null
        } else {
            ext in expected
        }
        return MagicFileMatch(
            detectedType = type,
            mimeType = mime,
            expectedExtensions = expected,
            extensionMatches = matches,
        )
    }

    private fun identify(b: ByteArray, ext: String?): Triple<String, String, List<String>> {
        if (b.isEmpty()) return Triple("Empty file (0 bytes)", "application/octet-stream", emptyList())

        // Kerf encrypted vault
        if (startsWithAscii(b, "KERFVLT1")) {
            return Triple("Kerf encrypted vault", "application/octet-stream", listOf("kerfvault"))
        }
        // PNG
        if (startsWith(b, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return Triple("PNG image", "image/png", listOf("png"))
        }
        // JPEG
        if (startsWith(b, 0xFF, 0xD8, 0xFF)) {
            return Triple("JPEG image", "image/jpeg", listOf("jpg", "jpeg", "jfif"))
        }
        // GIF
        if (startsWithAscii(b, "GIF87a") || startsWithAscii(b, "GIF89a")) {
            return Triple("GIF image", "image/gif", listOf("gif"))
        }
        // RIFF -> WebP / WAV / AVI
        if (b.size >= 12 && startsWithAscii(b, "RIFF")) {
            val form = asciiRange(b, 8, 12)
            return when (form) {
                "WEBP" -> Triple("WebP image", "image/webp", listOf("webp"))
                "WAVE" -> Triple("WAV audio", "audio/wav", listOf("wav"))
                "AVI " -> Triple("AVI video", "video/x-msvideo", listOf("avi"))
                else -> Triple("RIFF container ($form)", "application/octet-stream", emptyList())
            }
        }
        // BMP
        if (startsWith(b, 0x42, 0x4D)) {
            return Triple("BMP bitmap", "image/bmp", listOf("bmp"))
        }
        // PDF
        if (startsWithAscii(b, "%PDF-")) {
            return Triple("PDF document", "application/pdf", listOf("pdf"))
        }
        // Android DEX
        if (startsWithAscii(b, "dex\n")) {
            return Triple("Android DEX bytecode", "application/octet-stream", listOf("dex"))
        }
        // ELF binary
        if (startsWith(b, 0x7F, 0x45, 0x4C, 0x46)) {
            return Triple("ELF executable / library", "application/octet-stream", listOf("so", "elf", "bin"))
        }
        // SQLite3
        if (startsWithAscii(b, "SQLite format 3\u0000")) {
            return Triple("SQLite 3 database", "application/vnd.sqlite3", listOf("db", "sqlite", "sqlite3"))
        }
        // ZIP / APK / JAR / Office XML
        if (startsWith(b, 0x50, 0x4B, 0x03, 0x04) || startsWith(b, 0x50, 0x4B, 0x05, 0x06) || startsWith(b, 0x50, 0x4B, 0x07, 0x08)) {
            val zipExts = listOf("zip", "apk", "apks", "xapk", "jar", "docx", "xlsx", "pptx", "epub", "odt", "cbz")
            val label = when (ext) {
                "apk", "apks", "xapk" -> "ZIP-based Android package (APK)"
                "jar" -> "ZIP-based Java archive (JAR)"
                "docx", "xlsx", "pptx", "epub", "odt" -> "ZIP-based document container"
                else -> "ZIP archive"
            }
            return Triple(label, "application/zip", zipExts)
        }
        // GZIP
        if (startsWith(b, 0x1F, 0x8B)) {
            return Triple("GZIP compressed stream", "application/gzip", listOf("gz", "tgz"))
        }
        // 7-Zip
        if (startsWith(b, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C)) {
            return Triple("7-Zip archive", "application/x-7z-compressed", listOf("7z"))
        }
        // RAR
        if (startsWith(b, 0x52, 0x61, 0x72, 0x21, 0x1A, 0x07)) {
            return Triple("RAR archive", "application/vnd.rar", listOf("rar"))
        }
        // XZ
        if (startsWith(b, 0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00)) {
            return Triple("XZ compressed stream", "application/x-xz", listOf("xz"))
        }
        // BZIP2
        if (startsWithAscii(b, "BZh")) {
            return Triple("BZIP2 compressed stream", "application/x-bzip2", listOf("bz2"))
        }
        // EBML (WebM / MKV)
        if (startsWith(b, 0x1A, 0x45, 0xDF, 0xA3)) {
            return Triple("Matroska / WebM media", "video/x-matroska", listOf("mkv", "webm", "mka"))
        }
        // ISO BMFF (ftyp) -> MP4 / MOV / M4A / HEIC / AVIF / 3GP
        if (b.size >= 12 && asciiRange(b, 4, 8) == "ftyp") {
            val brand = asciiRange(b, 8, 12).lowercase(Locale.ROOT)
            return when {
                brand in setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1", "heif") ->
                    Triple("HEIC/HEIF image ($brand)", "image/heif", listOf("heic", "heif"))
                brand in setOf("avif", "avis") ->
                    Triple("AVIF image ($brand)", "image/avif", listOf("avif"))
                brand.startsWith("qt") ->
                    Triple("QuickTime MOV video", "video/quicktime", listOf("mov"))
                brand.startsWith("m4a") || brand.startsWith("m4b") ->
                    Triple("M4A audio ($brand)", "audio/mp4", listOf("m4a", "m4b", "mp4"))
                brand.startsWith("3g") ->
                    Triple("3GPP media ($brand)", "video/3gpp", listOf("3gp", "3g2"))
                else ->
                    Triple("MP4 / ISO BMFF media ($brand)", "video/mp4", listOf("mp4", "m4v", "m4a", "mov", "3gp"))
            }
        }
        // MP3
        if (startsWithAscii(b, "ID3") || (b.size >= 2 && (b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xE0) == 0xE0)) {
            return Triple("MP3 audio", "audio/mpeg", listOf("mp3"))
        }
        // FLAC
        if (startsWithAscii(b, "fLaC")) {
            return Triple("FLAC audio", "audio/flac", listOf("flac"))
        }
        // OGG / Opus
        if (startsWithAscii(b, "OggS")) {
            return Triple("Ogg / Opus container", "audio/ogg", listOf("ogg", "opus", "oga", "ogv"))
        }
        // UTF-16 BOM
        if (startsWith(b, 0xFF, 0xFE) || startsWith(b, 0xFE, 0xFF)) {
            return Triple("UTF-16 text", "text/plain", listOf("txt", "md", "xml", "json", "csv", "log"))
        }
        // Heuristic UTF-8 / ASCII text
        if (looksLikePlainText(b)) {
            return Triple("Plain text (UTF-8 / ASCII)", "text/plain", listOf("txt", "md", "json", "xml", "csv", "yaml", "yml", "log", "kt", "java", "py", "js", "html", "css", "sh", "toml", "ini", "cfg", "srt", "vtt"))
        }
        return Triple("Unknown binary data", "application/octet-stream", emptyList())
    }

    private fun startsWith(b: ByteArray, vararg expected: Int): Boolean {
        if (b.size < expected.size) return false
        for (i in expected.indices) {
            if ((b[i].toInt() and 0xFF) != expected[i]) return false
        }
        return true
    }

    private fun startsWithAscii(b: ByteArray, prefix: String): Boolean {
        if (b.size < prefix.length) return false
        for (i in prefix.indices) {
            if ((b[i].toInt() and 0xFF) != prefix[i].code) return false
        }
        return true
    }

    private fun asciiRange(b: ByteArray, start: Int, end: Int): String {
        val sb = StringBuilder(end - start)
        for (i in start until end) {
            val ch = b[i].toInt() and 0xFF
            sb.append(if (ch in 32..126) ch.toChar() else '?')
        }
        return sb.toString()
    }

    private fun looksLikePlainText(b: ByteArray): Boolean {
        val checkLen = b.size.coerceAtMost(64)
        for (i in 0 until checkLen) {
            val v = b[i].toInt() and 0xFF
            if (v == 0) return false
            if (v < 32 && v != 9 && v != 10 && v != 13) return false
        }
        return true
    }
}
