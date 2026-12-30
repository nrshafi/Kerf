package io.github.nrshafi.kerf.tools.redact

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.core.net.toUri
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.max
import kotlin.math.roundToInt

object ImageRedactorEngine {
    private const val PREVIEW_MAX_EDGE = 1440
    private const val EXPORT_MAX_EDGE = 4096

    fun decodePreview(contentResolver: ContentResolver, uriString: String): Bitmap {
        val source = ImageDecoder.createSource(contentResolver, uriString.toUri())
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest > PREVIEW_MAX_EDGE) {
                val factor = PREVIEW_MAX_EDGE.toFloat() / longest.toFloat()
                decoder.setTargetSize(
                    (info.size.width * factor).roundToInt().coerceAtLeast(1),
                    (info.size.height * factor).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }

    fun exportRedactedCopy(
        contentResolver: ContentResolver,
        uriString: String,
        originalName: String,
        boxes: List<RedactionBox>,
        outputDir: Path,
    ): RedactorExportSummary {
        Files.createDirectories(outputDir)
        val source = ImageDecoder.createSource(contentResolver, uriString.toUri())
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
            val longest = max(info.size.width, info.size.height)
            if (longest > EXPORT_MAX_EDGE) {
                val factor = EXPORT_MAX_EDGE.toFloat() / longest.toFloat()
                decoder.setTargetSize(
                    (info.size.width * factor).roundToInt().coerceAtLeast(1),
                    (info.size.height * factor).roundToInt().coerceAtLeast(1),
                )
            }
        }
        val mutable = if (decoded.config == Bitmap.Config.ARGB_8888 && decoded.isMutable) {
            decoded
        } else {
            val copy = decoded.copy(Bitmap.Config.ARGB_8888, true)
            decoded.recycle()
            copy
        }
        try {
            val w = mutable.width
            val h = mutable.height
            val pixels = IntArray(w * h)
            mutable.getPixels(pixels, 0, w, 0, 0, w, h)
            val blockSize = (max(w, h) / 64).coerceIn(10, 48)
            val blurRadius = (max(w, h) / 96).coerceIn(6, 20)
            for (box in boxes) {
                val left = (box.rect.left * w).roundToInt()
                val top = (box.rect.top * h).roundToInt()
                val right = (box.rect.right * w).roundToInt()
                val bottom = (box.rect.bottom * h).roundToInt()
                when (box.style) {
                    RedactionStyle.SOLID_BLACK -> RedactionMath.solidFillRegion(pixels, w, h, left, top, right, bottom)
                    RedactionStyle.PIXELATE -> RedactionMath.pixelateRegion(pixels, w, h, left, top, right, bottom, blockSize)
                    RedactionStyle.BLUR -> RedactionMath.boxBlurRegion(pixels, w, h, left, top, right, bottom, blurRadius)
                }
            }
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)

            val stem = SafeFileOps.splitName(originalName).first
                .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
                .ifBlank { "image" }
            val outPath = SafeFileOps.resolveUniquePath(outputDir, "${stem}_redacted.png")
            Files.newOutputStream(outPath).use { out ->
                mutable.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            return RedactorExportSummary(
                outputPath = outPath.toString(),
                sizeBytes = Files.size(outPath),
                boxCount = boxes.size,
            )
        } finally {
            mutable.recycle()
        }
    }
}
