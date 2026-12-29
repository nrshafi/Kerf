package io.github.nrshafi.kerf.tools.media

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class SharePayloadSpec(
    val action: String,
    val mimeType: String,
    val itemCount: Int,
)

object MediaShareHelper {
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif")
    private val videoExtensions = setOf("mp4", "webm", "mkv", "mov", "m4v", "3gp", "avi")
    private val audioExtensions = setOf("m4a", "aac", "ogg", "opus", "mp3", "wav", "flac")

    fun resolveTopLevelMimeForPath(path: String): String {
        val decoded = try {
            URLDecoder.decode(path, StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            path
        }
        val clean = decoded.substringBefore('?').substringBefore('#')
        val name = clean.substringAfterLast('/').substringAfterLast(':')
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in imageExtensions -> "image/*"
            in videoExtensions -> "video/*"
            in audioExtensions -> "audio/*"
            else -> "*/*"
        }
    }

    fun resolveShareMimeType(paths: List<String>): String {
        if (paths.isEmpty()) return "*/*"
        val distinct = paths.map { resolveTopLevelMimeForPath(it) }.distinct()
        return if (distinct.size == 1) distinct.first() else "*/*"
    }

    fun resolveShareSpec(paths: List<String>): SharePayloadSpec? {
        if (paths.isEmpty()) return null
        val mime = resolveShareMimeType(paths)
        val action = if (paths.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE
        return SharePayloadSpec(
            action = action,
            mimeType = mime,
            itemCount = paths.size,
        )
    }

    fun buildShareChooserIntent(
        context: Context,
        paths: List<String>,
        chooserTitle: String = "Share cleaned media",
    ): Intent? {
        val resolvedPairs = mutableListOf<Pair<String, Uri>>()
        val resolvedMimes = mutableListOf<String>()
        val authority = "${context.packageName}.fileprovider"
        for (path in paths) {
            if (path.startsWith("content://")) {
                val uri = try {
                    path.toUri()
                } catch (_: Exception) {
                    continue
                }
                var mime = resolveTopLevelMimeForPath(path)
                if (mime == "*/*") {
                    val crMime = context.contentResolver.getType(uri).orEmpty()
                    mime = when {
                        crMime.startsWith("image/") -> "image/*"
                        crMime.startsWith("video/") -> "video/*"
                        crMime.startsWith("audio/") -> "audio/*"
                        else -> "*/*"
                    }
                }
                resolvedPairs.add(path to uri)
                resolvedMimes.add(mime)
            } else {
                try {
                    val file = File(path)
                    val uri = FileProvider.getUriForFile(context, authority, file)
                    resolvedPairs.add(path to uri)
                    resolvedMimes.add(resolveTopLevelMimeForPath(path))
                } catch (_: IllegalArgumentException) {
                    // Skip paths outside configured FileProvider roots.
                }
            }
        }
        if (resolvedPairs.isEmpty()) return null

        val distinctMimes = resolvedMimes.distinct()
        val mimeType = if (distinctMimes.size == 1) distinctMimes.first() else "*/*"
        val action = if (resolvedPairs.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE
        val uris = ArrayList<Uri>(resolvedPairs.map { it.second })

        val shareIntent = if (uris.size == 1) {
            Intent(action).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri("Cleaned media", uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(action).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                val clip = ClipData.newRawUri("Cleaned media", uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildOpenFolderIntent(paths: List<String>): Intent? {
        val first = paths.firstOrNull() ?: return null
        if (first.startsWith("content://")) return null
        val firstParent = File(first).parentFile ?: return null
        val storageRoot = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        val parentAbs = firstParent.absolutePath.trimEnd('/')
        val relative = if (parentAbs.startsWith("$storageRoot/")) {
            parentAbs.removePrefix("$storageRoot/")
        } else {
            return null
        }
        val docUri = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "primary:$relative",
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
