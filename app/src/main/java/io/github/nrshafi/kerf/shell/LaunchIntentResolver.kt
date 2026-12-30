package io.github.nrshafi.kerf.shell

import io.github.nrshafi.kerf.core.plugin.AutoClickerRoute
import io.github.nrshafi.kerf.core.plugin.CounterRoute
import io.github.nrshafi.kerf.core.plugin.HubRoute
import io.github.nrshafi.kerf.core.plugin.KerfRoute
import io.github.nrshafi.kerf.core.plugin.KerfTool
import io.github.nrshafi.kerf.core.plugin.LightRoute
import io.github.nrshafi.kerf.core.plugin.MediaRoute
import io.github.nrshafi.kerf.core.plugin.SorterRoute
import io.github.nrshafi.kerf.core.plugin.ToolIds
import io.github.nrshafi.kerf.core.plugin.ToolRegistry
import io.github.nrshafi.kerf.core.plugin.UrlCleanerRoute

object KerfIntentExtras {
    const val EXTRA_START_TOOL = "io.github.nrshafi.kerf.EXTRA_START_TOOL"
    const val EXTRA_AUTO_PREVIEW = "io.github.nrshafi.kerf.EXTRA_AUTO_PREVIEW"
    const val EXTRA_COUNTER_ID = "io.github.nrshafi.kerf.EXTRA_COUNTER_ID"
    const val EXTRA_LIGHT_FULLSCREEN = "io.github.nrshafi.kerf.EXTRA_LIGHT_FULLSCREEN"
    const val EXTRA_AUTOCLICKER_START_OVERLAY = "io.github.nrshafi.kerf.EXTRA_AUTOCLICKER_START_OVERLAY"
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
}

sealed interface LaunchRequest {
    data object Default : LaunchRequest
    data class OpenTool(
        val toolId: String,
        val autoPreview: Boolean = false,
        val counterId: String? = null,
        val lightFullScreen: Boolean = false,
        val autoStartOverlay: Boolean = false,
    ) : LaunchRequest
    data class OpenSharedMedia(val uris: List<String>) : LaunchRequest
    data class OpenSharedText(val text: String) : LaunchRequest
}

object LaunchIntentResolver {
    fun resolve(
        action: String?,
        startToolExtra: String?,
        autoPreviewExtra: Boolean,
        sharedUris: List<String>,
        sharedText: String? = null,
        counterIdExtra: String? = null,
        lightFullScreenExtra: Boolean = false,
        autoStartOverlayExtra: Boolean = false,
    ): LaunchRequest {
        if ((action == KerfIntentExtras.ACTION_SEND || action == KerfIntentExtras.ACTION_SEND_MULTIPLE) &&
            sharedUris.isNotEmpty()
        ) {
            return LaunchRequest.OpenSharedMedia(sharedUris.distinct())
        }
        if (action == KerfIntentExtras.ACTION_SEND && !sharedText.isNullOrBlank()) {
            return LaunchRequest.OpenSharedText(sharedText.trim())
        }
        val normalizedTool = startToolExtra?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (normalizedTool != null) {
            return LaunchRequest.OpenTool(
                toolId = normalizedTool,
                autoPreview = autoPreviewExtra,
                counterId = counterIdExtra?.trim()?.takeIf { it.isNotEmpty() },
                lightFullScreen = lightFullScreenExtra,
                autoStartOverlay = autoStartOverlayExtra,
            )
        }
        return LaunchRequest.Default
    }

    fun buildInitialBackStack(
        request: LaunchRequest,
        registry: ToolRegistry,
        pinnedStartTool: KerfTool?,
    ): List<KerfRoute> {
        val targetRoute: KerfRoute? = when (request) {
            is LaunchRequest.OpenSharedMedia -> MediaRoute(sharedUris = request.uris)
            is LaunchRequest.OpenSharedText -> UrlCleanerRoute(sharedText = request.text)
            is LaunchRequest.OpenTool -> {
                when (request.toolId) {
                    ToolIds.SORTER -> SorterRoute(autoPreview = request.autoPreview)
                    ToolIds.COUNTER -> CounterRoute(initialCounterId = request.counterId)
                    ToolIds.LIGHT -> LightRoute(launchFullScreen = request.lightFullScreen)
                    ToolIds.AUTO_CLICKER -> AutoClickerRoute(autoStartOverlay = request.autoStartOverlay)
                    else -> registry.findById(request.toolId)?.route
                }
            }
            LaunchRequest.Default -> pinnedStartTool?.route
        }
        return if (targetRoute != null && targetRoute != HubRoute) {
            listOf(HubRoute, targetRoute)
        } else {
            listOf(HubRoute)
        }
    }
}
