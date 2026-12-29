package io.github.nrshafi.kerf.tools.duplicates

import io.github.nrshafi.kerf.core.storage.DefaultFileStatProvider
import io.github.nrshafi.kerf.core.storage.FileStatProvider
import io.github.nrshafi.kerf.core.storage.TrashManager
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

class DuplicateScanner(
    private val minFileSizeBytes: Long = 1L,
    private val partialChunkBytes: Int = DEFAULT_PARTIAL_CHUNK_BYTES,
    private val statProvider: FileStatProvider = DefaultFileStatProvider.create(),
    private val isPathExcluded: (Path) -> Boolean = { false },
) {
    suspend fun scan(
        rootPath: Path,
        onProgress: (DuplicateScanProgress) -> Unit = {},
    ): DuplicateScanResult {
        val canonicalRoot = rootPath.toAbsolutePath().normalize()
        val seenIdentityKeys = HashSet<Any>()
        val sizeBuckets = HashMap<Long, MutableList<DuplicateFile>>()
        var scannedFiles = 0
        var skippedCount = 0

        val ctx = coroutineContext
        var entriesSinceCheck = 0
        var lastEmit = 0L

        // Stage 1: Group regular files by exact apparent size (never follow symlinks, skip Trash & exclusions).
        Files.walkFileTree(
            canonicalRoot,
            emptySet(),
            Int.MAX_VALUE,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    entriesSinceCheck++
                    if (entriesSinceCheck >= 200) {
                        entriesSinceCheck = 0
                        ctx.ensureActive()
                    }
                    val stat = statProvider.lstat(dir)
                    if (attrs.isSymbolicLink || stat?.isSymbolicLink == true) {
                        skippedCount++
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    if (TrashManager.isInsideTrash(dir) || isPathExcluded(dir)) {
                        skippedCount++
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    entriesSinceCheck++
                    if (entriesSinceCheck >= 200) {
                        entriesSinceCheck = 0
                        ctx.ensureActive()
                    }
                    val stat = statProvider.lstat(file)
                    if (attrs.isSymbolicLink || stat?.isSymbolicLink == true) {
                        skippedCount++
                        return FileVisitResult.CONTINUE
                    }
                    val isRegular = stat?.isRegularFile ?: attrs.isRegularFile
                    if (!isRegular) return FileVisitResult.CONTINUE
                    if (TrashManager.isInsideTrash(file) || isPathExcluded(file)) {
                        skippedCount++
                        return FileVisitResult.CONTINUE
                    }
                    val identityKey = stat?.identityKey ?: attrs.fileKey()
                    if (identityKey != null && !seenIdentityKeys.add(identityKey)) {
                        skippedCount++
                        return FileVisitResult.CONTINUE
                    }
                    val size = (stat?.apparentSizeBytes ?: attrs.size()).coerceAtLeast(0L)
                    scannedFiles++
                    if (size >= minFileSizeBytes) {
                        val normalized = file.toAbsolutePath().normalize()
                        val item = DuplicateFile(
                            path = normalized.toString(),
                            name = normalized.fileName?.toString().orEmpty(),
                            parentPath = normalized.parent?.toString().orEmpty(),
                            sizeBytes = size,
                            lastModifiedMillis = stat?.lastModifiedMillis ?: attrs.lastModifiedTime().toMillis(),
                        )
                        sizeBuckets.getOrPut(size) { mutableListOf() }.add(item)
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= PROGRESS_INTERVAL_MS) {
                        lastEmit = now
                        onProgress(
                            DuplicateScanProgress(
                                stage = DuplicateScanStage.WALKING_SIZES,
                                scannedFiles = scannedFiles,
                                candidateFiles = 0,
                                hashedFiles = 0,
                                groupsFound = 0,
                                skippedCount = skippedCount,
                            ),
                        )
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    skippedCount++
                    return FileVisitResult.CONTINUE
                }
            },
        )
        ctx.ensureActive()

        val sizeCandidates = sizeBuckets.values.filter { it.size >= 2 }
        val totalSizeCandidateFiles = sizeCandidates.sumOf { it.size }
        val fullHashCache = HashMap<String, String>()
        val partialBuckets = HashMap<String, MutableList<DuplicateFile>>()
        var hashedFiles = 0

        // Stage 2: Partial hash (first chunk + last chunk). Files <= 2 chunks compute full SHA-256 directly.
        for (bucket in sizeCandidates) {
            for (file in bucket) {
                ctx.ensureActive()
                val filePath = Paths.get(file.path)
                val key = try {
                    if (file.sizeBytes <= partialChunkBytes.toLong() * 2L) {
                        val fullHash = computeFullSha256(filePath)
                        fullHashCache[file.path] = fullHash
                        "full:$fullHash"
                    } else {
                        val partialHash = computePartialSha256(filePath, file.sizeBytes, partialChunkBytes)
                        "partial:${file.sizeBytes}:$partialHash"
                    }
                } catch (_: IOException) {
                    skippedCount++
                    continue
                } catch (_: SecurityException) {
                    skippedCount++
                    continue
                }
                partialBuckets.getOrPut(key) { mutableListOf() }.add(file)
                hashedFiles++
                val now = System.currentTimeMillis()
                if (now - lastEmit >= PROGRESS_INTERVAL_MS) {
                    lastEmit = now
                    onProgress(
                        DuplicateScanProgress(
                            stage = DuplicateScanStage.PARTIAL_HASHING,
                            scannedFiles = scannedFiles,
                            candidateFiles = totalSizeCandidateFiles,
                            hashedFiles = hashedFiles,
                            groupsFound = 0,
                            skippedCount = skippedCount,
                        ),
                    )
                }
            }
        }

        val partialCandidates = partialBuckets.values.filter { it.size >= 2 }
        val fullBuckets = HashMap<String, MutableList<DuplicateFile>>()
        var fullHashedCount = 0
        val totalFullCandidates = partialCandidates.sumOf { it.size }

        // Stage 3: Full streaming SHA-256 confirmation.
        for (bucket in partialCandidates) {
            for (file in bucket) {
                ctx.ensureActive()
                val digest = try {
                    fullHashCache[file.path] ?: computeFullSha256(Paths.get(file.path))
                } catch (_: IOException) {
                    skippedCount++
                    continue
                } catch (_: SecurityException) {
                    skippedCount++
                    continue
                }
                fullBuckets.getOrPut(digest) { mutableListOf() }.add(file)
                fullHashedCount++
                val now = System.currentTimeMillis()
                if (now - lastEmit >= PROGRESS_INTERVAL_MS) {
                    lastEmit = now
                    onProgress(
                        DuplicateScanProgress(
                            stage = DuplicateScanStage.FULL_HASHING,
                            scannedFiles = scannedFiles,
                            candidateFiles = totalFullCandidates,
                            hashedFiles = fullHashedCount,
                            groupsFound = fullBuckets.values.count { it.size >= 2 },
                            skippedCount = skippedCount,
                        ),
                    )
                }
            }
        }

        val groups = fullBuckets.entries
            .filter { it.value.size >= 2 }
            .map { (sha, files) ->
                val sortedFiles = files.sortedWith(compareBy<DuplicateFile>({ it.lastModifiedMillis }, { it.path }))
                DuplicateGroup(
                    sha256 = sha,
                    sizeBytes = sortedFiles.first().sizeBytes,
                    files = sortedFiles,
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        onProgress(
            DuplicateScanProgress(
                stage = DuplicateScanStage.FULL_HASHING,
                scannedFiles = scannedFiles,
                candidateFiles = totalFullCandidates,
                hashedFiles = fullHashedCount,
                groupsFound = groups.size,
                skippedCount = skippedCount,
            ),
        )
        return DuplicateScanResult(
            groups = groups,
            scannedFiles = scannedFiles,
            skippedCount = skippedCount,
        )
    }

    companion object {
        const val DEFAULT_PARTIAL_CHUNK_BYTES = 8 * 1024
        private const val FULL_STREAM_BUFFER_BYTES = 64 * 1024
        private const val PROGRESS_INTERVAL_MS = 120L

        fun computePartialSha256(path: Path, sizeBytes: Long, chunkBytes: Int): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(chunkBytes)
            RandomAccessFile(path.toFile(), "r").use { raf ->
                val headRead = raf.read(buf, 0, chunkBytes)
                if (headRead > 0) {
                    digest.update(buf, 0, headRead)
                }
                val tailOffset = (sizeBytes - chunkBytes.toLong()).coerceAtLeast(0L)
                raf.seek(tailOffset)
                var remaining = chunkBytes
                while (remaining > 0) {
                    val read = raf.read(buf, 0, remaining)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                    remaining -= read
                }
            }
            return toHex(digest.digest())
        }

        fun computeFullSha256(path: Path): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(FULL_STREAM_BUFFER_BYTES)
            Files.newInputStream(path).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            return toHex(digest.digest())
        }

        private fun toHex(bytes: ByteArray): String {
            val chars = CharArray(bytes.size * 2)
            val alphabet = "0123456789abcdef"
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                chars[i * 2] = alphabet[v ushr 4]
                chars[i * 2 + 1] = alphabet[v and 0x0F]
            }
            return String(chars)
        }
    }
}
