package io.github.nrshafi.kerf.tools.stitch

enum class StitchDirection(val label: String) {
    VERTICAL("Vertical"),
    HORIZONTAL("Horizontal"),
}

enum class StitchOutputFormat(val label: String, val extension: String) {
    PNG("PNG (lossless)", "png"),
    JPEG("JPEG (smaller)", "jpg"),
}

enum class StitchBackground(val label: String, val argb: Int) {
    WHITE("White", 0xFFFFFFFF.toInt()),
    BLACK("Black", 0xFF000000.toInt()),
    TRANSPARENT("Transparent", 0x00000000),
}

data class SourceImageSize(
    val width: Int,
    val height: Int,
)

data class StitchPlacement(
    val index: Int,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

data class StitchLayoutPlan(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val placements: List<StitchPlacement>,
    val wasDownscaled: Boolean,
)

data class StitchSourceItem(
    val uriString: String,
    val displayName: String,
    val size: SourceImageSize,
)

data class StitchOutputResult(
    val outputPath: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val wasDownscaled: Boolean,
)

data class StitchUiState(
    val items: List<StitchSourceItem> = emptyList(),
    val direction: StitchDirection = StitchDirection.VERTICAL,
    val outputFormat: StitchOutputFormat = StitchOutputFormat.PNG,
    val background: StitchBackground = StitchBackground.WHITE,
    val gapPx: Int = 0,
    val paddingPx: Int = 0,
    val isStitching: Boolean = false,
    val output: StitchOutputResult? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val predictedPlan: StitchLayoutPlan?
        get() = if (items.size >= 2) {
            StitchLayoutEngine.computeLayout(
                sources = items.map { it.size },
                direction = direction,
                gapPx = gapPx,
                paddingPx = paddingPx,
            )
        } else {
            null
        }
}
