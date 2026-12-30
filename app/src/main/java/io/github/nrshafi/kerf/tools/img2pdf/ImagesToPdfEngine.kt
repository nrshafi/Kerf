package io.github.nrshafi.kerf.tools.img2pdf

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.ensureActive

object ImagesToPdfEngine {
    const val MAX_FIT_PAGE_PT: Int = 1600
    const val MAX_DECODE_EDGE_PX: Int = 2480

    fun computePageLayout(
        imgWidth: Int,
        imgHeight: Int,
        pagePreset: PdfPagePreset,
        marginPreset: PdfMarginPreset,
    ): PdfPagePlacement {
        val safeW = imgWidth.coerceAtLeast(1)
        val safeH = imgHeight.coerceAtLeast(1)
        val margin = marginPreset.marginPt.toFloat().coerceAtLeast(0f)

        if (pagePreset == PdfPagePreset.FIT_IMAGE) {
            val maxEdge = max(safeW, safeH).toFloat()
            val scale = if (maxEdge > MAX_FIT_PAGE_PT) MAX_FIT_PAGE_PT.toFloat() / maxEdge else 1f
            val contentW = (safeW * scale).roundToInt().coerceAtLeast(1)
            val contentH = (safeH * scale).roundToInt().coerceAtLeast(1)
            val pageW = contentW + (margin * 2f).roundToInt()
            val pageH = contentH + (margin * 2f).roundToInt()
            return PdfPagePlacement(
                pageWidthPt = pageW,
                pageHeightPt = pageH,
                drawLeft = margin,
                drawTop = margin,
                drawRight = margin + contentW.toFloat(),
                drawBottom = margin + contentH.toFloat(),
            )
        }

        val pageW = pagePreset.widthPt
        val pageH = pagePreset.heightPt
        val availW = (pageW - margin * 2f).coerceAtLeast(1f)
        val availH = (pageH - margin * 2f).coerceAtLeast(1f)
        val scale = min(availW / safeW.toFloat(), availH / safeH.toFloat())
        val drawW = safeW.toFloat() * scale
        val drawH = safeH.toFloat() * scale
        val left = margin + (availW - drawW) / 2f
        val top = margin + (availH - drawH) / 2f
        return PdfPagePlacement(
            pageWidthPt = pageW,
            pageHeightPt = pageH,
            drawLeft = left,
            drawTop = top,
            drawRight = left + drawW,
            drawBottom = top + drawH,
        )
    }

    suspend fun buildPdf(
        contentResolver: ContentResolver,
        entries: List<PdfImageEntry>,
        pagePreset: PdfPagePreset,
        marginPreset: PdfMarginPreset,
        jpegQuality: Int,
        outputStream: OutputStream,
        onProgress: (current: Int, total: Int) -> Unit,
    ): Int {
        if (entries.isEmpty()) throw IOException("No images selected")
        val document = PdfDocument()
        var pagesWritten = 0
        try {
            entries.forEachIndexed { index, entry ->
                coroutineContext.ensureActive()
                onProgress(index + 1, entries.size)
                val uri = entry.uriString.toUri()
                val source = ImageDecoder.createSource(contentResolver, uri)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > MAX_DECODE_EDGE_PX) {
                        val factor = MAX_DECODE_EDGE_PX.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * factor).roundToInt().coerceAtLeast(1),
                            (h * factor).roundToInt().coerceAtLeast(1),
                        )
                    }
                }

                val pageBitmap: Bitmap = if (jpegQuality in 50..94) {
                    val baos = ByteArrayOutputStream()
                    decoded.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                    decoded.recycle()
                    val bytes = baos.toByteArray()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: throw IOException("Failed to recompress ${entry.displayName}")
                } else {
                    decoded
                }

                try {
                    val placement = computePageLayout(
                        imgWidth = pageBitmap.width,
                        imgHeight = pageBitmap.height,
                        pagePreset = pagePreset,
                        marginPreset = marginPreset,
                    )
                    val pageInfo = PdfDocument.PageInfo.Builder(
                        placement.pageWidthPt,
                        placement.pageHeightPt,
                        index + 1,
                    ).create()
                    val page = document.startPage(pageInfo)
                    try {
                        page.canvas.drawColor(Color.WHITE)
                        val dst = RectF(
                            placement.drawLeft,
                            placement.drawTop,
                            placement.drawRight,
                            placement.drawBottom,
                        )
                        page.canvas.drawBitmap(pageBitmap, null, dst, null)
                    } finally {
                        document.finishPage(page)
                    }
                    pagesWritten++
                } finally {
                    pageBitmap.recycle()
                }
            }
            document.writeTo(outputStream)
            outputStream.flush()
        } finally {
            document.close()
        }
        return pagesWritten
    }
}
