package io.github.nrshafi.kerf.tools.urlclean

data class RemovedQueryParam(
    val key: String,
    val valuePreview: String,
    val reason: String = "Tracking parameter",
)

data class KeptQueryParam(
    val key: String,
    val valuePreview: String,
)

data class CleanedUrlEntry(
    val originalUrl: String,
    val cleanedUrl: String,
    val unwrappedFrom: String?,
    val removedParams: List<RemovedQueryParam>,
    val keptParams: List<KeptQueryParam> = emptyList(),
    val strippedPathSuffix: String?,
    val strippedFragment: String? = null,
    val matchedRuleLabel: String? = null,
    val isOpaqueShortener: Boolean = false,
) {
    val changed: Boolean
        get() = originalUrl != cleanedUrl
}

data class UrlSanitizeOptions(
    val stripAllParams: Boolean = false,
    val manualRemoveKeys: Set<String> = emptySet(),
)

data class UrlSanitizeResult(
    val originalInput: String,
    val cleanedFullText: String,
    val entries: List<CleanedUrlEntry>,
) {
    val totalRemovedParams: Int
        get() = entries.sumOf { it.removedParams.size }

    val totalKeptParams: Int
        get() = entries.sumOf { it.keptParams.size }

    val anyChanged: Boolean
        get() = entries.any { it.changed }

    val anyOpaqueShortener: Boolean
        get() = entries.any { it.isOpaqueShortener }

    val primaryCleanedUrl: String?
        get() = entries.firstOrNull()?.cleanedUrl

    val hasSurroundingText: Boolean
        get() = entries.size == 1 && originalInput.trim() != entries.first().originalUrl
}
