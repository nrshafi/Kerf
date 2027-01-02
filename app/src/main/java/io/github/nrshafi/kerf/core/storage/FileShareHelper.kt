package io.github.nrshafi.kerf.core.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.util.Locale

object FileShareHelper {
    fun resolveMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heif"
            "avif" -> "image/avif"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "csv" -> "text/csv"
            "txt", "md", "log" -> "text/plain"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "m4a", "mp3", "ogg", "opus", "wav" -> "audio/*"
            else -> "application/octet-stream"
        }
    }

    fun resolveCommonMimeType(fileNames: List<String>): String {
        if (fileNames.isEmpty()) return "application/octet-stream"
        val mimes = fileNames.map { resolveMimeType(it) }.distinct()
        if (mimes.size == 1) return mimes.first()
        val topTypes = mimes.map { it.substringBefore('/') }.distinct()
        return if (topTypes.size == 1) "${topTypes.first()}/*" else "*/*"
    }

    fun buildShareIntent(context: Context, files: List<File>, title: String = "Share"): Intent? {
        val existing = files.filter { it.exists() && it.isFile }
        if (existing.isEmpty()) return null
        val authority = "${context.packageName}.fileprovider"
        val uris = ArrayList<Uri>(existing.size)
        for (file in existing) {
            val uri = try {
                FileProvider.getUriForFile(context, authority, file)
            } catch (_: IllegalArgumentException) {
                continue
            }
            uris.add(uri)
        }
        if (uris.isEmpty()) return null
        val mime = resolveCommonMimeType(existing.map { it.name })
        val sendIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return Intent.createChooser(sendIntent, title)
    }

    fun buildViewIntent(context: Context, file: File): Intent? {
        if (!file.exists() || !file.isFile) return null
        val authority = "${context.packageName}.fileprovider"
        val uri = try {
            FileProvider.getUriForFile(context, authority, file)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolveMimeType(file.name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun isImageFileName(nameOrPath: String): Boolean {
        val ext = nameOrPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif", "bmp")
    }

    fun resolveReadableUri(context: Context, pathOrUri: String): Uri {
        val trimmed = pathOrUri.trim()
        if (trimmed.startsWith("content://") || trimmed.startsWith("file://")) {
            return trimmed.toUri()
        }
        val file = File(trimmed)
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (_: IllegalArgumentException) {
            Uri.fromFile(file)
        }
    }
}
