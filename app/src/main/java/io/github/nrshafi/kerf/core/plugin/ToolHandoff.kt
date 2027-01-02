package io.github.nrshafi.kerf.core.plugin

import kotlinx.serialization.Serializable

/**
 * Isolated cross-tool handoff contract. Tools emit these intents via a `(ToolHandoff) -> Unit`
 * lambda supplied by `KerfNavHost` so tool packages never import one another.
 */
@Serializable
sealed interface ToolHandoff {
    @Serializable
    data class OpenMediaConvert(
        val uris: List<String>,
        val presetHint: String? = null,
    ) : ToolHandoff

    @Serializable
    data class OpenExifEdit(
        val uris: List<String>,
    ) : ToolHandoff

    @Serializable
    data class OpenPrivacyRedactor(
        val uri: String,
    ) : ToolHandoff

    @Serializable
    data class OpenImagesToPdf(
        val uris: List<String>,
    ) : ToolHandoff

    @Serializable
    data class OpenChecksumInspector(
        val pathOrUri: String,
    ) : ToolHandoff

    @Serializable
    data class OpenAppInspector(
        val packageName: String,
    ) : ToolHandoff

    @Serializable
    data class OpenStorageTreemap(
        val folderPath: String,
    ) : ToolHandoff
}

object ToolHandoffMapper {
    const val MEDIA_MODE_EXIF_EDIT = "EXIF_EDIT"

    fun toRoute(handoff: ToolHandoff): KerfRoute = when (handoff) {
        is ToolHandoff.OpenMediaConvert -> MediaRoute(
            sharedUris = handoff.uris,
            initialMode = null,
            presetHint = handoff.presetHint,
        )
        is ToolHandoff.OpenExifEdit -> MediaRoute(
            sharedUris = handoff.uris,
            initialMode = MEDIA_MODE_EXIF_EDIT,
            presetHint = null,
        )
        is ToolHandoff.OpenPrivacyRedactor -> RedactorRoute(
            initialUri = handoff.uri,
        )
        is ToolHandoff.OpenImagesToPdf -> ImagesToPdfRoute(
            initialUris = handoff.uris,
        )
        is ToolHandoff.OpenChecksumInspector -> ChecksumRoute(
            initialPathOrUri = handoff.pathOrUri,
        )
        is ToolHandoff.OpenAppInspector -> AppInspectorRoute(
            initialPackageName = handoff.packageName,
        )
        is ToolHandoff.OpenStorageTreemap -> TreemapRoute(
            initialFolderPath = handoff.folderPath,
        )
    }

    fun targetToolId(handoff: ToolHandoff): String = when (handoff) {
        is ToolHandoff.OpenMediaConvert,
        is ToolHandoff.OpenExifEdit,
        -> ToolIds.MEDIA
        is ToolHandoff.OpenPrivacyRedactor -> ToolIds.REDACTOR
        is ToolHandoff.OpenImagesToPdf -> ToolIds.IMG_TO_PDF
        is ToolHandoff.OpenChecksumInspector -> ToolIds.CHECKSUM
        is ToolHandoff.OpenAppInspector -> ToolIds.APP_INSPECT
        is ToolHandoff.OpenStorageTreemap -> ToolIds.TREEMAP
    }
}
