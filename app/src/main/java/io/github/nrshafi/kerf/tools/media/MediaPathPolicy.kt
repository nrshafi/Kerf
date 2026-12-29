package io.github.nrshafi.kerf.tools.media

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale

data class OverwriteEligibility(
    val allowed: Boolean,
    val reason: String? = null,
)

object MediaPathPolicy {
    private const val EXTERNAL_DOC_PREFIX = "content://com.android.externalstorage.documents/document/"

    fun classifyMime(mimeType: String?, fileName: String? = null): MediaKind? {
        val lowerMime = mimeType?.lowercase(Locale.US).orEmpty()
        when {
            lowerMime.startsWith("image/") -> return MediaKind.IMAGE
            lowerMime.startsWith("video/") -> return MediaKind.VIDEO
            lowerMime.startsWith("audio/") -> return MediaKind.AUDIO
        }
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()
        return when (ext) {
            "jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif" -> MediaKind.IMAGE
            "mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v" -> MediaKind.VIDEO
            "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac" -> MediaKind.AUDIO
            else -> null
        }
    }

    fun outputSubdirForKind(kind: MediaKind): String = when (kind) {
        MediaKind.IMAGE -> "Pictures/Kerf"
        MediaKind.VIDEO -> "Movies/Kerf"
        MediaKind.AUDIO -> "Music/Kerf"
    }

    fun defaultOutputDirectory(externalStorageRoot: Path, kind: MediaKind): Path {
        return when (kind) {
            MediaKind.IMAGE -> externalStorageRoot.resolve("Pictures").resolve("Kerf")
            MediaKind.VIDEO -> externalStorageRoot.resolve("Movies").resolve("Kerf")
            MediaKind.AUDIO -> externalStorageRoot.resolve("Music").resolve("Kerf")
        }
    }

    /**
     * Resolves a SAF external-storage document URI (`primary:...`) into a canonical path strictly
     * inside [externalStorageRoot], rejecting traversal segments and non-primary volumes.
     */
    fun resolvePrimaryExternalDocumentPath(uriString: String, externalStorageRoot: Path): String? {
        if (!uriString.startsWith(EXTERNAL_DOC_PREFIX)) return null
        val rawDocId = uriString.removePrefix(EXTERNAL_DOC_PREFIX).substringBefore('?').substringBefore('#')
        if (rawDocId.isBlank()) return null
        val decoded = try {
            URLDecoder.decode(rawDocId, StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!decoded.startsWith("primary:", ignoreCase = true)) return null
        val relative = decoded.substringAfter(':').trimStart('/')
        if (relative.isBlank() || relative.contains('\u0000')) return null
        val segments = relative.split('/', '\\')
        if (segments.any { it == ".." }) return null

        val rootNorm = externalStorageRoot.toAbsolutePath().normalize()
        val resolved = try {
            rootNorm.resolve(relative).toAbsolutePath().normalize()
        } catch (_: java.nio.file.InvalidPathException) {
            return null
        }
        if (!resolved.startsWith(rootNorm) || resolved == rootNorm) return null
        return resolved.toString()
    }

    fun resolveNonDestructiveOutput(
        externalStorageRoot: Path,
        kind: MediaKind,
        sourceDisplayName: String,
        targetExtension: String,
        reservedPaths: MutableSet<String> = mutableSetOf(),
    ): Path {
        val dir = defaultOutputDirectory(externalStorageRoot, kind)
        val (rawStem, _) = SafeFileOps.splitName(sourceDisplayName.ifBlank { "media" })
        val safeStem = rawStem.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "media" }
        val cleanExt = targetExtension.trim().trimStart('.').lowercase(Locale.US).ifBlank { "bin" }
        return SafeFileOps.resolveUniquePath(
            targetDir = dir,
            fileName = "${safeStem}_kerf.$cleanExt",
            reservedPaths = reservedPaths,
        )
    }

    fun evaluateOverwriteEligibility(
        inputs: List<MediaInputItem>,
        hasAllFilesAccess: Boolean,
        outputExtensionFor: (MediaInputItem) -> String,
    ): OverwriteEligibility {
        if (inputs.isEmpty()) {
            return OverwriteEligibility(false, null)
        }
        if (!hasAllFilesAccess) {
            return OverwriteEligibility(
                allowed = false,
                reason = "All files access required to overwrite originals; saving copy to Kerf folder",
            )
        }
        val anyReadOnly = inputs.any { it.writableLocalPath.isNullOrBlank() }
        if (anyReadOnly) {
            return OverwriteEligibility(
                allowed = false,
                reason = "Read-only shared URI; saving copy to Kerf folder",
            )
        }
        val anyExtensionChange = inputs.any { item ->
            val currentExt = Paths.get(item.writableLocalPath ?: "").fileName?.toString()
                ?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()
            val targetExt = outputExtensionFor(item).lowercase(Locale.US)
            currentExt.isNotEmpty() && currentExt != targetExt && !(currentExt == "jpeg" && targetExt == "jpg")
        }
        if (anyExtensionChange) {
            return OverwriteEligibility(
                allowed = false,
                reason = "Target format changes file extension; saving copy to Kerf folder",
            )
        }
        return OverwriteEligibility(allowed = true, reason = null)
    }

    fun targetExtensionForImage(
        item: MediaInputItem,
        mode: ImageOperationMode,
        selectedFormat: ImageOutputFormat,
    ): String {
        if (mode == ImageOperationMode.STRIP_EXIF_ONLY) {
            val ext = item.displayName.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "jpg", "jpeg" -> "jpg"
                "png" -> "png"
                "webp" -> "webp"
                else -> "jpg"
            }
        }
        return selectedFormat.extension
    }
}
