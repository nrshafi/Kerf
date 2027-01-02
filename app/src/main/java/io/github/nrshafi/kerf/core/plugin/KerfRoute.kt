package io.github.nrshafi.kerf.core.plugin

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface KerfRoute : NavKey

@Serializable
data object HubRoute : KerfRoute

@Serializable
data object SettingsRoute : KerfRoute

@Serializable
data class TreemapRoute(val initialFolderPath: String? = null) : KerfRoute

@Serializable
data class SorterRoute(val autoPreview: Boolean = false) : KerfRoute

@Serializable
data class MediaRoute(
    val sharedUris: List<String> = emptyList(),
    val initialMode: String? = null,
    val presetHint: String? = null,
) : KerfRoute

@Serializable
data object CacheCleanerRoute : KerfRoute

@Serializable
data object TrashRoute : KerfRoute

@Serializable
data object DuplicatesRoute : KerfRoute

@Serializable
data object WhatsAppRoute : KerfRoute

@Serializable
data object SwipeRoute : KerfRoute

@Serializable
data class UrlCleanerRoute(val sharedText: String = "") : KerfRoute

@Serializable
data object VaultRoute : KerfRoute

@Serializable
data object SweeperRoute : KerfRoute

@Serializable
data object ApkManagerRoute : KerfRoute

@Serializable
data object RenamerRoute : KerfRoute

@Serializable
data object ArchiveRoute : KerfRoute

@Serializable
data class ImagesToPdfRoute(val initialUris: List<String> = emptyList()) : KerfRoute

@Serializable
data object PdfToPngRoute : KerfRoute

@Serializable
data class RedactorRoute(val initialUri: String? = null) : KerfRoute

@Serializable
data class ChecksumRoute(val initialPathOrUri: String? = null) : KerfRoute

@Serializable
data object FormatterRoute : KerfRoute

@Serializable
data object CodecRoute : KerfRoute

@Serializable
data object AgeRadarRoute : KerfRoute

@Serializable
data object NoMediaRoute : KerfRoute

@Serializable
data object FolderDiffRoute : KerfRoute

@Serializable
data object NearDuplicatesRoute : KerfRoute

@Serializable
data object StitchRoute : KerfRoute

@Serializable
data object FrameGrabRoute : KerfRoute

@Serializable
data object MarkdownToPdfRoute : KerfRoute

@Serializable
data object TextDiffRoute : KerfRoute

@Serializable
data object RegexLabRoute : KerfRoute

@Serializable
data class AppInspectorRoute(val initialPackageName: String? = null) : KerfRoute

@Serializable
data class CounterRoute(val initialCounterId: String? = null) : KerfRoute

@Serializable
data class LightRoute(val launchFullScreen: Boolean = false) : KerfRoute

@Serializable
data class AutoClickerRoute(val autoStartOverlay: Boolean = false) : KerfRoute

@Serializable
data object DeviceInfoRoute : KerfRoute
