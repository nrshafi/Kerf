package io.github.nrshafi.kerf.shell

import io.github.nrshafi.kerf.core.plugin.HubRoute
import io.github.nrshafi.kerf.core.plugin.KerfRoute
import io.github.nrshafi.kerf.core.plugin.KerfTool
import io.github.nrshafi.kerf.core.plugin.MediaRoute
import io.github.nrshafi.kerf.core.plugin.SorterRoute
import io.github.nrshafi.kerf.core.plugin.ToolIds
import io.github.nrshafi.kerf.core.plugin.ToolRegistry

object KerfIntentExtras {
    const val EXTRA_START_TOOL = "io.github.nrshafi.kerf.EXTRA_START_TOOL"
    const val EXTRA_AUTO_PREVIEW = "io.github.nrshafi.kerf.EXTRA_AUTO_PREVIEW"
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
}

sealed interface LaunchRequest {
    data object Default : LaunchRequest
    data class OpenTool(val toolId: String, val autoPreview: Boolean = false) : LaunchRequest
    data class OpenSharedMedia(val uris: List<String>) : LaunchRequest
}

object LaunchIntentResolver {
    fun resolve(
        action: String?,
        startToolExtra: String?,
        autoPreviewExtra: Boolean,
        sharedUris: List<String>,
    ): LaunchRequest {
        if ((action == KerfIntentExtras.ACTION_SEND || action == KerfIntentExtras.ACTION_SEND_MULTIPLE) &&
            sharedUris.isNotEmpty()
        ) {
            return LaunchRequest.OpenSharedMedia(sharedUris.distinct())
        }
        val normalizedTool = startToolExtra?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (normalizedTool != null) {
            return LaunchRequest.OpenTool(toolId = normalizedTool, autoPreview = autoPreviewExtra)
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
            is LaunchRequest.OpenTool -> {
                when (request.toolId) {
                    ToolIds.SORTER -> SorterRoute(autoPreview = request.autoPreview)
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
