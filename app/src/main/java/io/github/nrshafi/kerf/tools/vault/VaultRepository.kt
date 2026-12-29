package io.github.nrshafi.kerf.tools.vault

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.net.toUri
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

class VaultRepository(
    private val application: Application,
    private val trashManager: TrashManager,
    private val mediaScanHelper: MediaScanHelper,
    private val isPathProtectedForDeletion: (Path) -> Boolean,
) {
    private fun vaultDir(): Path =
        Environment.getExternalStorageDirectory().toPath().resolve("Documents").resolve("KerfVault")

    private fun unlockedDir(): Path =
        Environment.getExternalStorageDirectory().toPath().resolve("Documents").resolve("KerfUnlocked")

    fun resolveSource(uriString: String): SelectedVaultSource? {
        val uri = try {
            uriString.toUri()
        } catch (_: Exception) {
            return null
        }
        val mime = application.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "document"
        var sizeBytes = 0L

        if (uri.scheme == "content") {
            try {
                application.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                        }
                    }
                }
            } catch (_: SecurityException) {
                return null
            }
        } else if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            if (file != null && file.exists()) {
                displayName = file.name
                sizeBytes = file.length()
            }
        }

        val writablePath = when (uri.scheme) {
            "file" -> uri.path?.takeIf { File(it).exists() && !Files.isSymbolicLink(Paths.get(it)) }
            "content" -> resolvePrimaryDocumentPath(
                uriString = uriString,
                externalStorageRoot = Environment.getExternalStorageDirectory().toPath(),
            )?.takeIf {
                val p = Paths.get(it)
                SafeFileOps.existsNoFollow(p) && !Files.isSymbolicLink(p)
            }
            else -> null
        }
        val protected = writablePath != null && isPathProtectedForDeletion(Paths.get(writablePath))

        return SelectedVaultSource(
            uriString = uriString,
            displayName = displayName,
            mimeType = mime,
            sizeBytes = sizeBytes,
            writableLocalPath = writablePath,
            isProtectedByExclusion = protected,
        )
    }

    fun listVaultEntries(): List<VaultEntryItem> {
        if (!StoragePermissionHelper.hasAllFilesAccess()) return emptyList()
        val dir = vaultDir()
        if (!SafeFileOps.existsNoFollow(dir) || Files.isSymbolicLink(dir)) return emptyList()
        val items = mutableListOf<VaultEntryItem>()
        try {
            Files.newDirectoryStream(dir).use { stream ->
                for (path in stream) {
                    if (Files.isSymbolicLink(path)) continue
                    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) continue
                    val name = path.fileName?.toString() ?: continue
                    if (!name.lowercase().endsWith(VaultCryptoEngine.VAULT_EXTENSION)) continue
                    val size = try {
                        Files.size(path)
                    } catch (_: IOException) {
                        continue
                    }
                    val modified = try {
                        Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis()
                    } catch (_: IOException) {
                        0L
                    }
                    items.add(
                        VaultEntryItem(
                            path = path.toAbsolutePath().normalize().toString(),
                            fileName = name,
                            sizeBytes = size,
                            modifiedEpochMs = modified,
                        ),
                    )
                }
            }
        } catch (_: IOException) {
            return emptyList()
        } catch (_: SecurityException) {
            return emptyList()
        }
        return items.sortedByDescending { it.modifiedEpochMs }
    }

    fun lockToVaultFolder(
        source: SelectedVaultSource,
        passphrase: CharArray,
        moveOriginalToTrash: Boolean,
    ): VaultCryptoResult {
        val tempFile = File.createTempFile("kerf_vault_enc_", ".tmp", application.cacheDir)
        return try {
            val outName = VaultCryptoEngine.buildVaultFileName(source.displayName)
            val encryptedBytes = encryptSourceToTemp(source, passphrase, tempFile)
            val dir = vaultDir()
            ensureVaultDirWithNomedia(dir)
            val target = SafeFileOps.resolveUniquePath(dir, outName)
            SafeFileOps.moveWithFallback(tempFile.toPath(), target, allowOverwrite = false)
            val savedPath = target.toAbsolutePath().normalize().toString()

            val verified = FileInputStream(savedPath).use { VaultCryptoEngine.verifyPreamble(it) }
            if (!verified || File(savedPath).length() != encryptedBytes) {
                throw IOException("Encrypted vault file failed verification")
            }
            var trashed = false
            var trashNote: String? = null
            if (moveOriginalToTrash && !source.writableLocalPath.isNullOrBlank() && !source.isProtectedByExclusion) {
                when (val res = trashManager.moveToTrash(Paths.get(source.writableLocalPath))) {
                    is TrashMoveResult.Moved -> {
                        trashed = true
                    }
                    is TrashMoveResult.Rejected -> {
                        trashNote = "Original kept: ${res.reason}"
                    }
                    is TrashMoveResult.SkippedSymlink -> {
                        trashNote = "Original kept: symbolic link skipped"
                    }
                }
            }
            VaultCryptoResult.Locked(
                outputPathOrUri = savedPath,
                vaultFileName = target.fileName.toString(),
                encryptedBytes = encryptedBytes,
                originalMovedToTrash = trashed,
                trashNote = trashNote,
            )
        } catch (ex: Exception) {
            tempFile.delete()
            VaultCryptoResult.Error(ex.message ?: "Failed to lock file")
        }
    }

    fun lockToSafUri(
        source: SelectedVaultSource,
        destinationUriString: String,
        passphrase: CharArray,
    ): VaultCryptoResult {
        val tempFile = File.createTempFile("kerf_vault_enc_", ".tmp", application.cacheDir)
        return try {
            val encryptedBytes = encryptSourceToTemp(source, passphrase, tempFile)
            val written = copyFileToSafUri(tempFile, destinationUriString.toUri())
            if (written != encryptedBytes) {
                throw IOException("Destination write size mismatch")
            }
            tempFile.delete()
            VaultCryptoResult.Locked(
                outputPathOrUri = destinationUriString,
                vaultFileName = VaultCryptoEngine.buildVaultFileName(source.displayName),
                encryptedBytes = encryptedBytes,
                originalMovedToTrash = false,
            )
        } catch (ex: Exception) {
            tempFile.delete()
            VaultCryptoResult.Error(ex.message ?: "Failed to lock file")
        }
    }

    fun unlockLocalOrUriToFolder(
        sourceUriOrPath: String,
        passphrase: CharArray,
    ): VaultCryptoResult {
        val tempFile = File.createTempFile("kerf_vault_dec_", ".tmp", application.cacheDir)
        return try {
            val metadata = decryptToTemp(sourceUriOrPath, passphrase, tempFile)
            val outDir = unlockedDir()
            Files.createDirectories(outDir)
            val safeName = sanitizeOutputName(metadata.originalName)
            val target = SafeFileOps.resolveUniquePath(outDir, safeName)
            SafeFileOps.moveWithFallback(tempFile.toPath(), target, allowOverwrite = false)
            val savedPath = target.toAbsolutePath().normalize().toString()
            mediaScanHelper.scanPaths(listOf(savedPath))
            VaultCryptoResult.Unlocked(
                outputPathOrUri = savedPath,
                originalName = target.fileName.toString(),
                restoredBytes = File(savedPath).length(),
            )
        } catch (ex: Exception) {
            tempFile.delete()
            VaultCryptoResult.Error(ex.message ?: "Failed to unlock file")
        }
    }

    fun unlockToSafUri(
        sourceUriOrPath: String,
        destinationUriString: String,
        passphrase: CharArray,
    ): VaultCryptoResult {
        val tempFile = File.createTempFile("kerf_vault_dec_", ".tmp", application.cacheDir)
        return try {
            val metadata = decryptToTemp(sourceUriOrPath, passphrase, tempFile)
            val expected = tempFile.length()
            val written = copyFileToSafUri(tempFile, destinationUriString.toUri())
            if (written != expected) {
                throw IOException("Destination write size mismatch")
            }
            tempFile.delete()
            VaultCryptoResult.Unlocked(
                outputPathOrUri = destinationUriString,
                originalName = metadata.originalName,
                restoredBytes = written,
            )
        } catch (ex: Exception) {
            tempFile.delete()
            VaultCryptoResult.Error(ex.message ?: "Failed to unlock file")
        }
    }

    fun moveVaultEntryToTrash(entry: VaultEntryItem): TrashMoveResult {
        return trashManager.moveToTrash(Paths.get(entry.path))
    }

    private fun encryptSourceToTemp(
        source: SelectedVaultSource,
        passphrase: CharArray,
        tempFile: File,
    ): Long {
        val srcUri = source.uriString.toUri()
        val metadata = VaultFileMetadata(
            originalName = source.displayName,
            mimeType = source.mimeType,
            originalSizeBytes = source.sizeBytes,
            lockedAtEpochMs = System.currentTimeMillis(),
        )
        return application.contentResolver.openInputStream(srcUri)?.use { rawIn ->
            BufferedInputStream(rawIn, STREAM_BUF_BYTES).use { bufferedIn ->
                BufferedOutputStream(FileOutputStream(tempFile), STREAM_BUF_BYTES).use { bufferedOut ->
                    VaultCryptoEngine.encrypt(
                        input = bufferedIn,
                        output = bufferedOut,
                        passphrase = passphrase,
                        metadata = metadata,
                    )
                }
            }
        } ?: throw IOException("Unable to open selected file")
    }

    private fun decryptToTemp(
        sourceUriOrPath: String,
        passphrase: CharArray,
        tempFile: File,
    ): VaultFileMetadata {
        val rawStream = if (sourceUriOrPath.startsWith("content://")) {
            application.contentResolver.openInputStream(sourceUriOrPath.toUri())
        } else {
            val file = File(sourceUriOrPath)
            if (Files.isSymbolicLink(file.toPath())) {
                throw IOException("Refusing to read symbolic link")
            }
            FileInputStream(file)
        } ?: throw IOException("Unable to open vault file")

        return rawStream.use { rawIn ->
            BufferedInputStream(rawIn, STREAM_BUF_BYTES).use { bufferedIn ->
                BufferedOutputStream(FileOutputStream(tempFile), STREAM_BUF_BYTES).use { bufferedOut ->
                    VaultCryptoEngine.decrypt(
                        input = bufferedIn,
                        output = bufferedOut,
                        passphrase = passphrase,
                    )
                }
            }
        }
    }

    private fun copyFileToSafUri(sourceFile: File, destUri: Uri): Long {
        val out = try {
            application.contentResolver.openOutputStream(destUri, "wt")
        } catch (_: IllegalArgumentException) {
            application.contentResolver.openOutputStream(destUri, "w")
        } ?: throw IOException("Unable to open destination file")
        var total = 0L
        out.use { stream ->
            FileInputStream(sourceFile).use { input ->
                val buf = ByteArray(STREAM_BUF_BYTES)
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    stream.write(buf, 0, read)
                    total += read.toLong()
                }
            }
            stream.flush()
        }
        return total
    }

    private fun ensureVaultDirWithNomedia(dir: Path) {
        Files.createDirectories(dir)
        val nomedia = dir.resolve(".nomedia")
        if (!SafeFileOps.existsNoFollow(nomedia)) {
            SafeFileOps.writeTextAtomically(nomedia, "")
        }
    }

    private fun sanitizeOutputName(name: String): String {
        val stripped = name.replace('/', '_').replace('\\', '_').trim()
        return stripped.ifBlank { "unlocked_file" }
    }

    private fun resolvePrimaryDocumentPath(uriString: String, externalStorageRoot: Path): String? {
        val prefix = "content://com.android.externalstorage.documents/document/"
        if (!uriString.startsWith(prefix)) return null
        val rawDocId = uriString.removePrefix(prefix).substringBefore('?').substringBefore('#')
        if (rawDocId.isBlank()) return null
        val decoded = try {
            URLDecoder.decode(rawDocId, StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!decoded.startsWith("primary:", ignoreCase = true)) return null
        val relative = decoded.substringAfter(':').trimStart('/')
        if (relative.isBlank() || relative.contains('\u0000')) return null
        if (relative.split('/', '\\').any { it == ".." }) return null
        val rootNorm = externalStorageRoot.toAbsolutePath().normalize()
        val resolved = try {
            rootNorm.resolve(relative).toAbsolutePath().normalize()
        } catch (_: java.nio.file.InvalidPathException) {
            return null
        }
        return if (resolved.startsWith(rootNorm) && resolved != rootNorm) resolved.toString() else null
    }

    private companion object {
        const val STREAM_BUF_BYTES = 16 * 1024
    }
}
