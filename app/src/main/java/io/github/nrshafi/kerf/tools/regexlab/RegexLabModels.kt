package io.github.nrshafi.kerf.tools.regexlab

data class RegexFlags(
    val ignoreCase: Boolean = false,
    val multiline: Boolean = true,
    val dotMatchesAll: Boolean = false,
)

data class RegexGroupMatch(
    val groupIndex: Int,
    val value: String?,
    val start: Int,
    val end: Int,
)

data class RegexMatchItem(
    val matchIndex: Int,
    val value: String,
    val start: Int,
    val end: Int,
    val groups: List<RegexGroupMatch>,
)

data class RegexEvalResult(
    val isValid: Boolean,
    val errorMessage: String?,
    val errorIndex: Int?,
    val matches: List<RegexMatchItem>,
    val truncatedAtLimit: Boolean,
    val replacedPreview: String?,
    val replaceError: String?,
)

data class RegexPreset(
    val label: String,
    val pattern: String,
    val sampleText: String,
)

data class RegexLabUiState(
    val pattern: String = RegexLabEngine.PRESETS.first().pattern,
    val sampleText: String = RegexLabEngine.PRESETS.first().sampleText,
    val replacement: String = "",
    val showReplace: Boolean = false,
    val flags: RegexFlags = RegexFlags(),
    val statusMessage: String? = null,
) {
    val result: RegexEvalResult
        get() = RegexLabEngine.evaluate(
            pattern = pattern,
            input = sampleText,
            flags = flags,
            replacement = if (showReplace) replacement else null,
        )
}
