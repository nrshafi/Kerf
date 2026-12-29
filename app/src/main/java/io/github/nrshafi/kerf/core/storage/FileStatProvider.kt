package io.github.nrshafi.kerf.core.storage

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

data class FileIdentityKey(
    val deviceId: Long,
    val inode: Long,
)

data class FileStat(
    val deviceId: Long = 0L,
    val inode: Long = 0L,
    val apparentSizeBytes: Long,
    val allocatedBlocks512: Long = 0L,
    val isSymbolicLink: Boolean,
    val isRegularFile: Boolean,
    val isDirectory: Boolean,
    val lastModifiedMillis: Long,
    val fallbackFileKey: Any? = null,
) {
    /**
     * Real allocated disk usage in bytes (512-byte POSIX blocks).
     * Falls back to apparent size for inline tiny files where st_blocks == 0.
     */
    val diskUsageBytes: Long
        get() = if (allocatedBlocks512 > 0L) {
            allocatedBlocks512 * 512L
        } else {
            apparentSizeBytes.coerceAtLeast(0L)
        }

    /**
     * Deduplication key for hardlinked regular files: prefers (st_dev, st_ino) from lstat,
     * falling back to NIO BasicFileAttributes.fileKey() on host JVM.
     */
    val identityKey: Any?
        get() = when {
            deviceId != 0L || inode != 0L -> FileIdentityKey(deviceId, inode)
            else -> fallbackFileKey
        }
}

interface FileStatProvider {
    fun lstat(path: Path): FileStat?
}

object AndroidOsFileStatProvider : FileStatProvider {
    override fun lstat(path: Path): FileStat? {
        return try {
            val st = Os.lstat(path.toString())
            val mode = st.st_mode
            FileStat(
                deviceId = st.st_dev,
                inode = st.st_ino,
                apparentSizeBytes = st.st_size.coerceAtLeast(0L),
                allocatedBlocks512 = st.st_blocks.coerceAtLeast(0L),
                isSymbolicLink = OsConstants.S_ISLNK(mode),
                isRegularFile = OsConstants.S_ISREG(mode),
                isDirectory = OsConstants.S_ISDIR(mode),
                lastModifiedMillis = st.st_mtime * 1000L,
            )
        } catch (_: ErrnoException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
}

object JvmFileStatProvider : FileStatProvider {
    override fun lstat(path: Path): FileStat? {
        return try {
            val attrs = Files.readAttributes(
                path,
                BasicFileAttributes::class.java,
                LinkOption.NOFOLLOW_LINKS,
            )
            FileStat(
                apparentSizeBytes = attrs.size().coerceAtLeast(0L),
                allocatedBlocks512 = 0L,
                isSymbolicLink = attrs.isSymbolicLink,
                isRegularFile = attrs.isRegularFile,
                isDirectory = attrs.isDirectory,
                lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                fallbackFileKey = attrs.fileKey(),
            )
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
}

object DefaultFileStatProvider {
    fun create(): FileStatProvider {
        val vmName = System.getProperty("java.vm.name").orEmpty()
        val vendor = System.getProperty("java.vendor").orEmpty()
        val isAndroid = vmName.contains("Dalvik", ignoreCase = true) ||
            vendor.contains("Android", ignoreCase = true)
        return if (isAndroid) AndroidOsFileStatProvider else JvmFileStatProvider
    }
}
