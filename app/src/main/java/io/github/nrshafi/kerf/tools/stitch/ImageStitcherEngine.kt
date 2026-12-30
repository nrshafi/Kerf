package io.github.nrshafi.kerf.tools.stitch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ImageStitcherEngine {
    fun probeImage(context: Context, uri: Uri): StitchSourceItem? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return null
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
        var width = bounds.outWidth
        var height = bounds.outHeight
        if (width <= 0 || height <= 0) return null

        val orientation = try {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val swapped = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        if (swapped) {
            val tmp = width
            width = height
            height = tmp
        }

        val displayName = resolveDisplayName(context, uri)
        return StitchSourceItem(
            uriString = uri.toString(),
            displayName = displayName,
            size = SourceImageSize(width, height),
        )
    }

    fun stitchToDirectory(
        context: Context,
        items: List<StitchSourceItem>,
        direction: StitchDirection,
        format: StitchOutputFormat,
        background: StitchBackground,
        gapPx: Int,
        paddingPx: Int,
        outputDir: Path,
    ): StitchOutputResult {
        require(items.size >= 2) { "Select at least two images" }
        val plan = StitchLayoutEngine.computeLayout(
            sources = items.map { it.size },
            direction = direction,
            gapPx = gapPx,
            paddingPx = paddingPx,
        )

        Files.createDirectories(outputDir)
        val canvasBitmap = createBitmap(plan.canvasWidth, plan.canvasHeight, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        try {
            val canvas = Canvas(canvasBitmap)
            val fillColor = if (format == StitchOutputFormat.JPEG && background == StitchBackground.TRANSPARENT) {
                Color.WHITE
            } else {
                background.argb
            }
            if (fillColor != Color.TRANSPARENT) {
                canvas.drawColor(fillColor)
            }

            for (placement in plan.placements) {
                val item = items[placement.index]
                val uri = item.uriString.toUri()
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSize(placement.width, placement.height)
                }
                try {
                    val dst = android.graphics.Rect(
                        placement.left,
                        placement.top,
                        placement.left + placement.width,
                        placement.top + placement.height,
                    )
                    canvas.drawBitmap(decoded, null, dst, paint)
                } finally {
                    decoded.recycle()
                }
            }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outPath = SafeFileOps.resolveUniquePath(outputDir, "stitched_$stamp.${format.extension}")
            val compressFormat = when (format) {
                StitchOutputFormat.PNG -> Bitmap.CompressFormat.PNG
                StitchOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            }
            val quality = if (format == StitchOutputFormat.PNG) 100 else 92
            Files.newOutputStream(outPath).use { out ->
                val ok = canvasBitmap.compress(compressFormat, quality, out)
                if (!ok) throw IOException("Failed to encode stitched image")
            }
            return StitchOutputResult(
                outputPath = outPath.toString(),
                width = plan.canvasWidth,
                height = plan.canvasHeight,
                sizeBytes = Files.size(outPath),
                wasDownscaled = plan.wasDownscaled,
            )
        } finally {
            canvasBitmap.recycle()
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "image"
    }
}
