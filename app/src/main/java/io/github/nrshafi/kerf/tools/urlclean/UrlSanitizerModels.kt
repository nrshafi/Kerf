package io.github.nrshafi.kerf.tools.urlclean

data class RemovedQueryParam(
    val key: String,
    val valuePreview: String,
)

data class CleanedUrlEntry(
    val originalUrl: String,
    val cleanedUrl: String,
    val unwrappedFrom: String?,
    val removedParams: List<RemovedQueryParam>,
    val strippedPathSuffix: String?,
) {
    val changed: Boolean
        get() = originalUrl != cleanedUrl
}

data class UrlSanitizeResult(
    val originalInput: String,
    val cleanedFullText: String,
    val entries: List<CleanedUrlEntry>,
) {
    val totalRemovedParams: Int
        get() = entries.sumOf { it.removedParams.size }

    val anyChanged: Boolean
        get() = entries.any { it.changed }

    val primaryCleanedUrl: String?
        get() = entries.firstOrNull()?.cleanedUrl

    val hasSurroundingText: Boolean
        get() = entries.size == 1 && originalInput.trim() != entries.first().originalUrl
}
