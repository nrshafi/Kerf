package io.github.nrshafi.kerf.tools.textdiff

enum class TextDiffLineKind {
    EQUAL,
    ADDED,
    REMOVED,
}

data class TextDiffOptions(
    val ignoreCase: Boolean = false,
    val ignoreWhitespace: Boolean = false,
)

data class TextDiffLine(
    val kind: TextDiffLineKind,
    val leftLineNumber: Int?,
    val rightLineNumber: Int?,
    val text: String,
)

data class TextDiffResult(
    val lines: List<TextDiffLine>,
    val addedLines: Int,
    val removedLines: Int,
    val equalLines: Int,
    val unifiedDiff: String,
    val usedFallbackDiff: Boolean = false,
)

data class TextDiffUiState(
    val originalText: String = "",
    val modifiedText: String = "",
    val ignoreCase: Boolean = false,
    val ignoreWhitespace: Boolean = false,
    val changesOnly: Boolean = false,
    val result: TextDiffResult? = null,
    val statusMessage: String? = null,
)
