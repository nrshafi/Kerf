package io.github.nrshafi.kerf.tools.whatsapp

import io.github.nrshafi.kerf.core.storage.DefaultFileStatProvider
import io.github.nrshafi.kerf.core.storage.FileStatProvider
import io.github.nrshafi.kerf.core.storage.TrashManager
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.coroutines.coroutineContext

class WhatsAppScanner(
    private val statProvider: FileStatProvider = DefaultFileStatProvider.create(),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val isPathExcluded: (Path) -> Boolean = { false },
) {
    data class RootCandidate(
        val account: WhatsAppAccount,
        val relativePath: String,
    )

    suspend fun scan(
        storageRoot: Path,
        onProgress: (scannedFiles: Int, currentFolder: String) -> Unit = { _, _ -> },
    ): WhatsAppScanResult {
        val normalizedStorageRoot = storageRoot.toAbsolutePath().normalize()
        val nowMillis = clockMillis()
        val discoveredRoots = discoverRoots(normalizedStorageRoot)
        val detectedAccounts = LinkedHashSet<WhatsAppAccount>()
        val scannedRootPaths = mutableListOf<String>()
        val items = mutableListOf<WhatsAppMediaItem>()
        val seenIdentityKeys = HashSet<Any>()
        var skippedCount = 0
        var lastEmit = 0L

        val ctx = coroutineContext
        var entriesSinceCheck = 0

        for ((account, rootDir) in discoveredRoots) {
            ctx.ensureActive()
            if (isPathExcluded(rootDir) || TrashManager.isInsideTrash(rootDir)) {
                skippedCount++
                continue
            }
            detectedAccounts.add(account)
            scannedRootPaths.add(rootDir.toString())

            Files.walkFileTree(
                rootDir,
                emptySet(),
                Int.MAX_VALUE,
                object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                        entriesSinceCheck++
                        if (entriesSinceCheck >= 150) {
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
                        if (entriesSinceCheck >= 150) {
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
                        val name = file.fileName?.toString().orEmpty()
                        if (name.equals(TrashManager.NOMEDIA_FILE, ignoreCase = true)) {
                            skippedCount++
                            return FileVisitResult.CONTINUE
                        }
                        if (TrashManager.isInsideTrash(file) || isPathExcluded(file)) {
                            skippedCount++
                            return FileVisitResult.CONTINUE
                        }
                        val identityKey = stat?.identityKey ?: attrs.fileKey()
                        if (identityKey != null && !seenIdentityKeys.add(identityKey)) {
                            skippedCount++
                            return FileVisitResult.CONTINUE
                        }
                        val normalizedFile = file.toAbsolutePath().normalize()
                        val rel = rootDir.relativize(normalizedFile)
                        val segments = ArrayList<String>(rel.nameCount)
                        for (i in 0 until rel.nameCount) {
                            segments.add(rel.getName(i).toString())
                        }
                        val dirSegments = if (segments.size > 1) segments.dropLast(1) else emptyList()
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val isSent = dirSegments.any { it.equals("Sent", ignoreCase = true) }
                        val isVoiceNote = dirSegments.any { it.contains("Voice Notes", ignoreCase = true) } || ext == "opus"
                        val isVideo = dirSegments.any { it.contains("Video", ignoreCase = true) } || ext in VIDEO_EXTENSIONS
                        val category = dirSegments.firstOrNull() ?: "Other"
                        val sizeBytes = (stat?.diskUsageBytes ?: attrs.size()).coerceAtLeast(0L)
                        val modified = stat?.lastModifiedMillis ?: attrs.lastModifiedTime().toMillis()

                        items.add(
                            WhatsAppMediaItem(
                                path = normalizedFile.toString(),
                                name = name,
                                parentPath = normalizedFile.parent?.toString().orEmpty(),
                                account = account,
                                folderCategory = category,
                                sizeBytes = sizeBytes,
                                lastModifiedMillis = modified,
                                isSentCopy = isSent,
                                isVideo = isVideo,
                                isVoiceNote = isVoiceNote,
                                ageBucket = WhatsAppAgeBucket.fromTimestamp(modified, nowMillis),
                            ),
                        )

                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= PROGRESS_INTERVAL_MS) {
                            lastEmit = now
                            onProgress(items.size, category)
                        }
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                        skippedCount++
                        return FileVisitResult.CONTINUE
                    }
                },
            )
        }

        onProgress(items.size, "Done")
        return WhatsAppScanResult(
            items = items,
            detectedAccounts = detectedAccounts,
            scannedRoots = scannedRootPaths,
            skippedCount = skippedCount,
        )
    }

    fun discoverRoots(storageRoot: Path): List<Pair<WhatsAppAccount, Path>> {
        val found = mutableListOf<Pair<WhatsAppAccount, Path>>()
        for (candidate in ROOT_CANDIDATES) {
            val dir = storageRoot.resolve(candidate.relativePath).toAbsolutePath().normalize()
            if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(dir)) {
                found.add(candidate.account to dir)
            }
        }
        return found
    }

    companion object {
        private const val PROGRESS_INTERVAL_MS = 120L
        private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "3gp", "mov", "webm")

        val ROOT_CANDIDATES: List<RootCandidate> = listOf(
            RootCandidate(WhatsAppAccount.PERSONAL, "Android/media/com.whatsapp/WhatsApp/Media"),
            RootCandidate(WhatsAppAccount.PERSONAL, "WhatsApp/Media"),
            RootCandidate(WhatsAppAccount.BUSINESS, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media"),
            RootCandidate(WhatsAppAccount.BUSINESS, "WhatsApp Business/Media"),
        )
    }
}
