package io.github.nrshafi.kerf.tools.pdfrender

enum class PdfRenderScale(val label: String, val factor: Float) {
    STANDARD_1X("1x", 1f),
    HIGH_2X("2x", 2f),
    ULTRA_3X("3x", 3f),
}

data class PdfRenderSummary(
    val outputDirPath: String,
    val outputFiles: List<String>,
    val totalBytes: Long,
)

data class PdfRenderUiState(
    val selectedPdfUri: String? = null,
    val pdfName: String = "",
    val pageCount: Int = 0,
    val pageRangeSpec: String = "",
    val scale: PdfRenderScale = PdfRenderScale.HIGH_2X,
    val isRendering: Boolean = false,
    val currentPage: Int = 0,
    val totalSelectedPages: Int = 0,
    val summary: PdfRenderSummary? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)
