package io.github.nrshafi.kerf.shell

import io.github.nrshafi.kerf.core.plugin.HubRoute
import io.github.nrshafi.kerf.core.plugin.MediaRoute
import io.github.nrshafi.kerf.core.plugin.SorterRoute
import io.github.nrshafi.kerf.core.plugin.ToolIds
import io.github.nrshafi.kerf.core.plugin.ToolRegistry
import io.github.nrshafi.kerf.core.plugin.TreemapRoute
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchIntentResolverTest {
    private val registry = ToolRegistry()

    @Test
    fun shareIntentOverridesPinnedStartTool() {
        val request = LaunchIntentResolver.resolve(
            action = KerfIntentExtras.ACTION_SEND_MULTIPLE,
            startToolExtra = ToolIds.TREEMAP,
            autoPreviewExtra = false,
            sharedUris = listOf("content://media/1", "content://media/2", "content://media/1"),
        )
        val stack = LaunchIntentResolver.buildInitialBackStack(
            request = request,
            registry = registry,
            pinnedStartTool = registry.findById(ToolIds.TREEMAP),
        )
        assertEquals(
            listOf(HubRoute, MediaRoute(listOf("content://media/1", "content://media/2"))),
            stack,
        )
    }

    @Test
    fun quickTileExtraOpensSorterWithAutoPreview() {
        val request = LaunchIntentResolver.resolve(
            action = null,
            startToolExtra = ToolIds.SORTER,
            autoPreviewExtra = true,
            sharedUris = emptyList(),
        )
        val stack = LaunchIntentResolver.buildInitialBackStack(
            request = request,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(listOf(HubRoute, SorterRoute(autoPreview = true)), stack)
    }

    @Test
    fun coldLaunchUsesPinnedStartToolOrHubOnly() {
        val pinned = registry.findById(ToolIds.TREEMAP)
        val pinnedStack = LaunchIntentResolver.buildInitialBackStack(
            request = LaunchRequest.Default,
            registry = registry,
            pinnedStartTool = pinned,
        )
        assertEquals(listOf(HubRoute, TreemapRoute()), pinnedStack)

        val defaultStack = LaunchIntentResolver.buildInitialBackStack(
            request = LaunchRequest.Default,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(listOf(HubRoute), defaultStack)
    }

    @Test
    fun sharedTextRoutesToUrlCleanerAndMediaTakesPriority() {
        val textReq = LaunchIntentResolver.resolve(
            action = KerfIntentExtras.ACTION_SEND,
            startToolExtra = null,
            autoPreviewExtra = false,
            sharedUris = emptyList(),
            sharedText = "  https://example.com/?utm_source=test  ",
        )
        val textStack = LaunchIntentResolver.buildInitialBackStack(
            request = textReq,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(
            listOf(HubRoute, io.github.nrshafi.kerf.core.plugin.UrlCleanerRoute("https://example.com/?utm_source=test")),
            textStack,
        )

        val bothReq = LaunchIntentResolver.resolve(
            action = KerfIntentExtras.ACTION_SEND,
            startToolExtra = null,
            autoPreviewExtra = false,
            sharedUris = listOf("content://media/42"),
            sharedText = "Caption with https://example.com/?fbclid=1",
        )
        val bothStack = LaunchIntentResolver.buildInitialBackStack(
            request = bothReq,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(listOf(HubRoute, MediaRoute(listOf("content://media/42"))), bothStack)
    }

    @Test
    fun counterWidgetExtraOpensCounterRouteWithInitialId() {
        val request = LaunchIntentResolver.resolve(
            action = "android.intent.action.VIEW",
            startToolExtra = ToolIds.COUNTER,
            autoPreviewExtra = false,
            sharedUris = emptyList(),
            counterIdExtra = "ctr-42",
        )
        val stack = LaunchIntentResolver.buildInitialBackStack(
            request = request,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(
            listOf(HubRoute, io.github.nrshafi.kerf.core.plugin.CounterRoute(initialCounterId = "ctr-42")),
            stack,
        )
    }

    @Test
    fun lightTileOpensFullScreenScreenLight() {
        val request = LaunchIntentResolver.resolve(
            action = null,
            startToolExtra = ToolIds.LIGHT,
            autoPreviewExtra = false,
            sharedUris = emptyList(),
            lightFullScreenExtra = true,
        )
        val stack = LaunchIntentResolver.buildInitialBackStack(
            request = request,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(
            listOf(HubRoute, io.github.nrshafi.kerf.core.plugin.LightRoute(launchFullScreen = true)),
            stack,
        )
    }

    @Test
    fun autoClickerTileOpensAutoClickerRoute() {
        val request = LaunchIntentResolver.resolve(
            action = null,
            startToolExtra = ToolIds.AUTO_CLICKER,
            autoPreviewExtra = false,
            sharedUris = emptyList(),
            autoStartOverlayExtra = true,
        )
        val stack = LaunchIntentResolver.buildInitialBackStack(
            request = request,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(
            listOf(HubRoute, io.github.nrshafi.kerf.core.plugin.AutoClickerRoute(autoStartOverlay = true)),
            stack,
        )
    }
}
