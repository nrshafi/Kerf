package io.github.nrshafi.kerf.tools.archive

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipArchiveEngine {
    const val DEFAULT_MAX_EXTRACT_BYTES: Long = 2L * 1024L * 1024L * 1024L // 2 GB zip-bomb guard
    private const val BUFFER_BYTES = 16 * 1024

    /**
     * Strict Zip-Slip validator rejecting absolute paths, Windows drive letters,
     * backslashes/segments traversing above [targetDir], and null bytes.
     */
    fun validateSafeRelativePath(targetDir: Path, entryName: String): Path? {
        if (entryName.isBlank() || entryName.contains('\u0000')) return null
        val normalizedSlash = entryName.replace('\\', '/')
        if (normalizedSlash.startsWith('/')) return null
        if (normalizedSlash.length >= 2 && normalizedSlash[1] == ':' && normalizedSlash[0].isLetter()) return null
        val segments = normalizedSlash.split('/')
        if (segments.any { it == ".." }) return null

        val normTarget = targetDir.toAbsolutePath().normalize()
        val resolved = try {
            normTarget.resolve(normalizedSlash).toAbsolutePath().normalize()
        } catch (_: Exception) {
            return null
        }
        if (!resolved.startsWith(normTarget) || resolved == normTarget) return null
        return resolved
    }

    fun inspectZip(inputStream: InputStream, archiveName: String): ZipInspectionResult {
        val entries = mutableListOf<ZipEntryInfo>()
        var totalComp = 0L
        var totalUncomp = 0L
        var suspiciousCount = 0
        val dummyRoot = java.nio.file.Paths.get("/kerf_zip_check")

        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val safe = validateSafeRelativePath(dummyRoot, entry.name) != null
                if (!safe) suspiciousCount++
                val comp = entry.compressedSize.coerceAtLeast(0L)
                val uncomp = entry.size.coerceAtLeast(0L)
                totalComp += comp
                totalUncomp += uncomp
                entries.add(
                    ZipEntryInfo(
                        name = entry.name,
                        compressedBytes = comp,
                        uncompressedBytes = uncomp,
                        isDirectory = entry.isDirectory,
                        lastModifiedMillis = entry.time.coerceAtLeast(0L),
                        isSuspiciousPath = !safe,
                    ),
                )
                zis.closeEntry()
            }
        }
        return ZipInspectionResult(
            archiveName = archiveName,
            entries = entries.sortedWith(compareByDescending<ZipEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase() }),
            totalCompressedBytes = totalComp,
            totalUncompressedBytes = totalUncomp,
            skippedUnsafeEntries = suspiciousCount,
        )
    }

    fun extractEntries(
        inputStream: InputStream,
        targetDir: Path,
        selectedNames: Set<String>? = null,
        maxTotalBytes: Long = DEFAULT_MAX_EXTRACT_BYTES,
    ): ZipExtractSummary {
        val normTarget = targetDir.toAbsolutePath().normalize()
        Files.createDirectories(normTarget)
        val extractedFiles = mutableListOf<String>()
        var writtenTotal = 0L
        var skippedUnsafe = 0
        val buffer = ByteArray(BUFFER_BYTES)

        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (selectedNames != null && entry.name !in selectedNames) {
                    zis.closeEntry()
                    continue
                }
                val safeDest = validateSafeRelativePath(normTarget, entry.name)
                if (safeDest == null) {
                    skippedUnsafe++
                    zis.closeEntry()
                    continue
                }
                if (entry.isDirectory) {
                    Files.createDirectories(safeDest)
                    zis.closeEntry()
                    continue
                }
                val parent = safeDest.parent ?: normTarget
                Files.createDirectories(parent)
                val fileName = safeDest.fileName?.toString() ?: "entry"
                val finalDest = SafeFileOps.resolveUniquePath(parent, fileName)
                Files.newOutputStream(finalDest).use { out ->
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        writtenTotal += read
                        if (writtenTotal > maxTotalBytes) {
                            throw IOException("Archive exceeds safe extraction limit (${maxTotalBytes / (1024 * 1024)} MB)")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
                extractedFiles.add(finalDest.toString())
                zis.closeEntry()
            }
        }
        return ZipExtractSummary(
            outputDirPath = normTarget.toString(),
            extractedFiles = extractedFiles,
            totalBytes = writtenTotal,
            skippedUnsafe = skippedUnsafe,
        )
    }

    fun createZip(
        sources: List<Pair<String, () -> InputStream>>,
        outputStream: OutputStream,
        compressionLevel: Int = Deflater.DEFAULT_COMPRESSION,
    ): Int {
        val buffer = ByteArray(BUFFER_BYTES)
        val usedNames = mutableSetOf<String>()
        var added = 0
        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            zos.setLevel(compressionLevel)
            for ((rawName, streamProvider) in sources) {
                val cleanName = rawName.replace('\\', '/').trimStart('/').ifBlank { "file_$added" }
                val (stem, ext) = SafeFileOps.splitName(cleanName)
                var uniqueName = cleanName
                var counter = 1
                while (!usedNames.add(uniqueName)) {
                    uniqueName = "$stem ($counter)$ext"
                    counter++
                }
                streamProvider().use { input ->
                    zos.putNextEntry(ZipEntry(uniqueName))
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        zos.write(buffer, 0, read)
                    }
                    zos.closeEntry()
                    added++
                }
            }
            zos.finish()
        }
        return added
    }
}
