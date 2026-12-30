package io.github.nrshafi.kerf.tools.formatter

enum class DataFormatKind(val label: String) {
    AUTO("Auto"),
    JSON("JSON"),
    XML("XML"),
    CSV("CSV"),
}

data class FormatterResult(
    val detectedFormat: DataFormatKind,
    val formatted: String,
    val isValid: Boolean,
    val errorMessage: String? = null,
    val statsSummary: String = "",
)

data class FormatterUiState(
    val selectedFormat: DataFormatKind = DataFormatKind.AUTO,
    val rawInput: String = "",
    val result: FormatterResult? = null,
    val statusMessage: String? = null,
)
