package io.github.nrshafi.kerf.tools.img2pdf

enum class PdfPagePreset(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792),
    FIT_IMAGE("Fit image", 0, 0),
}

enum class PdfMarginPreset(val label: String, val marginPt: Int) {
    NONE("No margin", 0),
    SMALL("Small", 18),
    NORMAL("Normal", 36),
}

data class PdfImageEntry(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
)

data class PdfPagePlacement(
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val drawLeft: Float,
    val drawTop: Float,
    val drawRight: Float,
    val drawBottom: Float,
)

data class PdfBuildSummary(
    val outputPath: String,
    val pageCount: Int,
    val sizeBytes: Long,
)

data class ImagesToPdfUiState(
    val images: List<PdfImageEntry> = emptyList(),
    val pagePreset: PdfPagePreset = PdfPagePreset.A4,
    val marginPreset: PdfMarginPreset = PdfMarginPreset.SMALL,
    val jpegQuality: Int = 85,
    val outputFileName: String = "kerf_document.pdf",
    val isBuilding: Boolean = false,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val summary: PdfBuildSummary? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)
