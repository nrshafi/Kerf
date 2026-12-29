package io.github.nrshafi.kerf.core.storage

import android.os.Environment
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

@Serializable
data class TrashEntry(
    val id: String,
    val originalPath: String,
    val trashedPath: String,
    val displayName: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val fileCount: Int,
    val deletedAtMillis: Long,
)

@Serializable
data class TrashManifest(
    val version: Int = 1,
    val entries: List<TrashEntry> = emptyList(),
)

sealed interface TrashMoveResult {
    data class Moved(val entry: TrashEntry) : TrashMoveResult
    data class SkippedSymlink(val path: String) : TrashMoveResult
    data class Rejected(val reason: String) : TrashMoveResult
}

sealed interface TrashRestoreResult {
    data class Restored(
        val entry: TrashEntry,
        val restoredPath: String,
        val renamedDueToCollision: Boolean,
    ) : TrashRestoreResult

    data class MissingPayload(val entryId: String) : TrashRestoreResult
    data class NotFound(val entryId: String) : TrashRestoreResult
}

data class TrashPurgeResult(
    val purgedCount: Int,
    val freedBytes: Long,
)

class TrashManager(
    private val manifestPath: Path,
    private val trashRootForPath: (Path) -> Path = ::defaultTrashRootForPath,
    private val mediaScanHelper: MediaScanHelper = NoOpMediaScanHelper,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val isPathProtectedForDeletion: (Path) -> Boolean = { false },
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Synchronized
    fun listEntries(): List<TrashEntry> = synchronized(lock) {
        loadManifest().entries.sortedByDescending { it.deletedAtMillis }
    }

    @Synchronized
    fun totalSizeBytes(): Long = synchronized(lock) {
        loadManifest().entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }

    @Synchronized
    fun moveToTrash(target: Path): TrashMoveResult = synchronized(lock) {
        val normalizedTarget = target.toAbsolutePath().normalize()
        if (!SafeFileOps.existsNoFollow(normalizedTarget)) {
            return TrashMoveResult.Rejected("File or folder does not exist")
        }
        if (Files.isSymbolicLink(normalizedTarget)) {
            return TrashMoveResult.SkippedSymlink(normalizedTarget.toString())
        }
        val fileName = normalizedTarget.fileName?.toString()
            ?: return TrashMoveResult.Rejected("Cannot move root path to Trash")

        val trashRoot = trashRootForPath(normalizedTarget).toAbsolutePath().normalize()
        if (isInsideTrash(normalizedTarget) || normalizedTarget == trashRoot || trashRoot.startsWith(normalizedTarget)) {
            return TrashMoveResult.Rejected("Cannot move Trash folder or its parent directory to Trash")
        }
        if (isPathProtectedForDeletion(normalizedTarget)) {
            return TrashMoveResult.Rejected("Folder or contained item is in Excluded folders")
        }

        val isDir = Files.isDirectory(normalizedTarget, LinkOption.NOFOLLOW_LINKS)
        val (sizeBytes, fileCount) = measureNoFollow(normalizedTarget, isDir)

        ensureTrashDir(trashRoot)
        val id = UUID.randomUUID().toString()
        val itemDir = trashRoot.resolve(ITEMS_DIR_NAME).resolve(id)
        val destination = itemDir.resolve(fileName)
        Files.createDirectories(itemDir)

        try {
            if (isDir) {
                moveDirectoryNoFollow(normalizedTarget, destination)
            } else {
                SafeFileOps.moveWithFallback(
                    source = normalizedTarget,
                    destination = destination,
                    allowOverwrite = false,
                )
            }
        } catch (ex: IOException) {
            try {
                SafeFileOps.deleteRecursivelyNoFollow(itemDir)
            } catch (_: IOException) {
                // Best-effort cleanup of staging directory.
            }
            throw ex
        } catch (ex: SecurityException) {
            try {
                SafeFileOps.deleteRecursivelyNoFollow(itemDir)
            } catch (_: IOException) {
                // Best-effort cleanup of staging directory.
            } catch (_: SecurityException) {
                // Best-effort cleanup of staging directory.
            }
            throw ex
        }

        val entry = TrashEntry(
            id = id,
            originalPath = normalizedTarget.toString(),
            trashedPath = destination.toAbsolutePath().normalize().toString(),
            displayName = fileName,
            sizeBytes = sizeBytes,
            isDirectory = isDir,
            fileCount = fileCount,
            deletedAtMillis = clockMillis(),
        )
        val current = loadManifest()
        saveManifest(current.copy(entries = current.entries + entry))
        mediaScanHelper.scanPaths(listOf(normalizedTarget.toString()))
        TrashMoveResult.Moved(entry)
    }

    @Synchronized
    fun restore(entryId: String): TrashRestoreResult = synchronized(lock) {
        val current = loadManifest()
        val entry = current.entries.firstOrNull { it.id == entryId }
            ?: return TrashRestoreResult.NotFound(entryId)
        val trashedPath = Paths.get(entry.trashedPath).toAbsolutePath().normalize()
        if (!SafeFileOps.existsNoFollow(trashedPath)) {
            saveManifest(current.copy(entries = current.entries.filterNot { it.id == entryId }))
            return TrashRestoreResult.MissingPayload(entryId)
        }

        val origPath = Paths.get(entry.originalPath).toAbsolutePath().normalize()
        val origParent = origPath.parent
            ?: throw IOException("Original path has no parent directory: $origPath")
        val origName = origPath.fileName?.toString()
            ?: throw IOException("Original path has no filename: $origPath")
        Files.createDirectories(origParent)

        val (restoreTarget, renamed) = if (!SafeFileOps.existsNoFollow(origPath)) {
            origPath to false
        } else {
            SafeFileOps.resolveUniquePath(origParent, origName) to true
        }

        val isDir = Files.isDirectory(trashedPath, LinkOption.NOFOLLOW_LINKS)
        if (isDir) {
            moveDirectoryNoFollow(trashedPath, restoreTarget)
        } else {
            SafeFileOps.moveWithFallback(
                source = trashedPath,
                destination = restoreTarget,
                allowOverwrite = false,
            )
        }

        cleanupItemWrapperDir(trashedPath)
        saveManifest(current.copy(entries = current.entries.filterNot { it.id == entryId }))
        mediaScanHelper.scanPaths(listOf(restoreTarget.toString()))
        TrashRestoreResult.Restored(
            entry = entry,
            restoredPath = restoreTarget.toString(),
            renamedDueToCollision = renamed,
        )
    }

    @Synchronized
    fun permanentlyDelete(entryIds: Set<String>): TrashPurgeResult = synchronized(lock) {
        if (entryIds.isEmpty()) return TrashPurgeResult(purgedCount = 0, freedBytes = 0L)
        val current = loadManifest()
        val toRemove = current.entries.filter { it.id in entryIds }
        if (toRemove.isEmpty()) return TrashPurgeResult(purgedCount = 0, freedBytes = 0L)

        var purgedCount = 0
        var freedBytes = 0L
        val remaining = mutableListOf<TrashEntry>()
        for (entry in current.entries) {
            if (entry.id !in entryIds) {
                remaining.add(entry)
                continue
            }
            val trashedPath = Paths.get(entry.trashedPath).toAbsolutePath().normalize()
            val deleteTarget = wrapperDirIfOwned(trashedPath) ?: trashedPath
            val summary = SafeFileOps.deleteRecursivelyNoFollow(deleteTarget)
            freedBytes += maxOf(entry.sizeBytes.coerceAtLeast(0L), summary.deletedBytes)
            purgedCount++
        }
        saveManifest(current.copy(entries = remaining))
        TrashPurgeResult(purgedCount = purgedCount, freedBytes = freedBytes)
    }

    @Synchronized
    fun emptyTrash(): TrashPurgeResult = synchronized(lock) {
        val allIds = loadManifest().entries.map { it.id }.toSet()
        permanentlyDelete(allIds)
    }

    @Synchronized
    fun purgeExpired(): TrashPurgeResult = synchronized(lock) {
        val now = clockMillis()
        val expiredIds = loadManifest().entries
            .filter { now - it.deletedAtMillis >= RETENTION_MILLIS }
            .map { it.id }
            .toSet()
        permanentlyDelete(expiredIds)
    }

    private fun ensureTrashDir(trashRoot: Path) {
        Files.createDirectories(trashRoot.resolve(ITEMS_DIR_NAME))
        val nomedia = trashRoot.resolve(NOMEDIA_FILE)
        if (!SafeFileOps.existsNoFollow(nomedia)) {
            Files.createFile(nomedia)
        }
    }

    private fun wrapperDirIfOwned(trashedPath: Path): Path? {
        val parent = trashedPath.parent ?: return null
        val grandParent = parent.parent ?: return null
        val greatGrandParent = grandParent.parent ?: return null
        return if (grandParent.fileName?.toString() == ITEMS_DIR_NAME &&
            greatGrandParent.fileName?.toString() == TRASH_DIR_NAME
        ) {
            parent
        } else {
            null
        }
    }

    private fun cleanupItemWrapperDir(trashedPath: Path) {
        val wrapper = wrapperDirIfOwned(trashedPath) ?: return
        try {
            Files.deleteIfExists(wrapper)
        } catch (_: IOException) {
            // Keep wrapper if unexpected extra files exist inside it.
        }
    }

    private fun measureNoFollow(target: Path, isDirectory: Boolean): Pair<Long, Int> {
        if (!isDirectory) {
            return Files.size(target).coerceAtLeast(0L) to 1
        }
        var totalBytes = 0L
        var fileCount = 0
        Files.walkFileTree(
            target,
            emptySet(),
            Int.MAX_VALUE,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    return if (attrs.isSymbolicLink) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (!attrs.isSymbolicLink && attrs.isRegularFile) {
                        totalBytes += attrs.size().coerceAtLeast(0L)
                        fileCount++
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                    FileVisitResult.CONTINUE
            },
        )
        return totalBytes to fileCount
    }

    private fun moveDirectoryNoFollow(source: Path, destination: Path) {
        try {
            Files.move(source, destination)
        } catch (_: IOException) {
            copyDirectoryNoFollow(source, destination)
            SafeFileOps.deleteRecursivelyNoFollow(source)
        }
    }

    private fun copyDirectoryNoFollow(source: Path, destination: Path) {
        Files.walkFileTree(
            source,
            emptySet(),
            Int.MAX_VALUE,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) return FileVisitResult.SKIP_SUBTREE
                    val rel = source.relativize(dir)
                    Files.createDirectories(destination.resolve(rel))
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink || !attrs.isRegularFile) return FileVisitResult.CONTINUE
                    val rel = source.relativize(file)
                    val destFile = destination.resolve(rel)
                    destFile.parent?.let { Files.createDirectories(it) }
                    Files.copy(file, destFile, StandardCopyOption.REPLACE_EXISTING)
                    return FileVisitResult.CONTINUE
                }
            },
        )
    }

    private fun loadManifest(): TrashManifest {
        if (!SafeFileOps.existsNoFollow(manifestPath)) return TrashManifest()
        return try {
            val raw = String(Files.readAllBytes(manifestPath), StandardCharsets.UTF_8)
            json.decodeFromString<TrashManifest>(raw)
        } catch (_: Exception) {
            TrashManifest()
        }
    }

    private fun saveManifest(manifest: TrashManifest) {
        val encoded = json.encodeToString(TrashManifest.serializer(), manifest)
        SafeFileOps.writeTextAtomically(manifestPath, encoded)
    }

    companion object {
        const val TRASH_DIR_NAME = ".KerfTrash"
        const val ITEMS_DIR_NAME = "items"
        const val NOMEDIA_FILE = ".nomedia"
        const val RETENTION_DAYS = 30L
        const val RETENTION_MILLIS = RETENTION_DAYS * 24L * 60L * 60L * 1000L

        fun isInsideTrash(path: Path): Boolean {
            val normalized = path.toAbsolutePath().normalize()
            for (i in 0 until normalized.nameCount) {
                if (normalized.getName(i).toString() == TRASH_DIR_NAME) {
                    return true
                }
            }
            return false
        }

        fun defaultTrashRootForPath(path: Path): Path {
            val normalized = path.toAbsolutePath().normalize()
            val primaryRoot = Environment.getExternalStorageDirectory().toPath().toAbsolutePath().normalize()
            if (normalized.startsWith(primaryRoot)) {
                return primaryRoot.resolve(TRASH_DIR_NAME)
            }
            // Match removable storage mounts like /storage/<VOLUME_ID>/... so Trash stays on the same volume.
            val pathStr = normalized.toString()
            if (pathStr.startsWith("/storage/")) {
                val remainder = pathStr.removePrefix("/storage/")
                val volumeId = remainder.substringBefore('/')
                if (volumeId.isNotEmpty() && volumeId != "emulated" && volumeId != "self") {
                    return Paths.get("/storage", volumeId, TRASH_DIR_NAME)
                }
            }
            return primaryRoot.resolve(TRASH_DIR_NAME)
        }
    }
}
