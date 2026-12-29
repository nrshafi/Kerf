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
        assertEquals(listOf(HubRoute, TreemapRoute), pinnedStack)

        val defaultStack = LaunchIntentResolver.buildInitialBackStack(
            request = LaunchRequest.Default,
            registry = registry,
            pinnedStartTool = null,
        )
        assertEquals(listOf(HubRoute), defaultStack)
    }
}
