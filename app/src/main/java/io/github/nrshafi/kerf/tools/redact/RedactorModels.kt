package io.github.nrshafi.kerf.tools.redact

import androidx.compose.ui.graphics.ImageBitmap

enum class RedactionStyle(val label: String) {
    SOLID_BLACK("Solid black"),
    PIXELATE("Pixelate"),
    BLUR("Blur"),
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

data class RedactionBox(
    val id: String,
    val rect: NormalizedRect,
    val style: RedactionStyle,
)

data class RedactorExportSummary(
    val outputPath: String,
    val sizeBytes: Long,
    val boxCount: Int,
)

data class RedactorUiState(
    val selectedUri: String? = null,
    val displayName: String = "",
    val previewBitmap: ImageBitmap? = null,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val activeStyle: RedactionStyle = RedactionStyle.SOLID_BLACK,
    val boxes: List<RedactionBox> = emptyList(),
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val exportSummary: RedactorExportSummary? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)
