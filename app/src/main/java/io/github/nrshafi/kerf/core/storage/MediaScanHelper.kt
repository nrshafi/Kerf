package io.github.nrshafi.kerf.core.storage

import android.content.Context
import android.media.MediaScannerConnection

interface MediaScanHelper {
    fun scanPaths(paths: List<String>)
}

class AndroidMediaScanHelper(
    private val context: Context,
) : MediaScanHelper {
    override fun scanPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        MediaScannerConnection.scanFile(
            context.applicationContext,
            paths.toTypedArray(),
            null,
            null,
        )
    }
}

object NoOpMediaScanHelper : MediaScanHelper {
    override fun scanPaths(paths: List<String>) = Unit
}
