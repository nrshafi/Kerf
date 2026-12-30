package io.github.nrshafi.kerf.tools.pdfrender

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

object PdfRenderEngine {
    fun probePageCount(contentResolver: ContentResolver, uriString: String): Int {
        val pfd = contentResolver.openFileDescriptor(uriString.toUri(), "r")
            ?: throw IOException("Unable to open PDF descriptor")
        return pfd.use { descriptor ->
            val renderer = PdfRenderer(descriptor)
            try {
                renderer.pageCount
            } finally {
                renderer.close()
            }
        }
    }

    suspend fun renderPagesToPng(
        contentResolver: ContentResolver,
        uriString: String,
        pdfStem: String,
        pageIndices: List<Int>,
        scale: PdfRenderScale,
        outputDir: Path,
        onProgress: (current: Int, total: Int) -> Unit,
    ): PdfRenderSummary {
        Files.createDirectories(outputDir)
        val pfd = contentResolver.openFileDescriptor(uriString.toUri(), "r")
            ?: throw IOException("Unable to open PDF descriptor")
        val written = mutableListOf<String>()
        var totalBytes = 0L

        pfd.use { descriptor ->
            val renderer = PdfRenderer(descriptor)
            try {
                pageIndices.forEachIndexed { idx, pageIndex ->
                    coroutineContext.ensureActive()
                    onProgress(idx + 1, pageIndices.size)
                    val page = renderer.openPage(pageIndex)
                    try {
                        val (w, h) = PdfPageRangeParser.computeRenderDimensions(
                            pageWidth = page.width,
                            pageHeight = page.height,
                            scaleFactor = scale.factor,
                        )
                        val bitmap = createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val paddedNum = (pageIndex + 1).toString().padStart(3, '0')
                            val outPath = SafeFileOps.resolveUniquePath(outputDir, "${pdfStem}_page_$paddedNum.png")
                            Files.newOutputStream(outPath).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                                out.flush()
                            }
                            written.add(outPath.toString())
                            totalBytes += Files.size(outPath)
                        } finally {
                            bitmap.recycle()
                        }
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        }
        return PdfRenderSummary(
            outputDirPath = outputDir.toString(),
            outputFiles = written,
            totalBytes = totalBytes,
        )
    }
}
