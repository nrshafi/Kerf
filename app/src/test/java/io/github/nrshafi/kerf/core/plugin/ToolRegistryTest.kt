package io.github.nrshafi.kerf.core.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRegistryTest {
    private val registry = ToolRegistry()

    @Test
    fun defaultToolsAreUniqueAndOrdered() {
        val ids = registry.tools.map { it.id }
        assertEquals(
            listOf(
                ToolIds.TREEMAP,
                ToolIds.SORTER,
                ToolIds.MEDIA,
                ToolIds.CACHE,
                ToolIds.TRASH,
                ToolIds.DUPLICATES,
                ToolIds.WHATSAPP,
                ToolIds.SWIPE,
                ToolIds.URL_CLEAN,
                ToolIds.VAULT,
            ),
            ids,
        )
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun normalizeOrderIdsDropsUnknownAndAppendsMissing() {
        val normalized = registry.normalizeOrderIds(listOf("unknown", ToolIds.MEDIA, ToolIds.MEDIA, ToolIds.CACHE))
        assertEquals(
            listOf(
                ToolIds.MEDIA,
                ToolIds.CACHE,
                ToolIds.TREEMAP,
                ToolIds.SORTER,
                ToolIds.TRASH,
                ToolIds.DUPLICATES,
                ToolIds.WHATSAPP,
                ToolIds.SWIPE,
                ToolIds.URL_CLEAN,
                ToolIds.VAULT,
            ),
            normalized,
        )
    }

    @Test
    fun moveToolReordersWithinBounds() {
        val start = registry.defaultOrderIds()
        assertEquals(
            listOf(
                ToolIds.SORTER,
                ToolIds.TREEMAP,
                ToolIds.MEDIA,
                ToolIds.CACHE,
                ToolIds.TRASH,
                ToolIds.DUPLICATES,
                ToolIds.WHATSAPP,
                ToolIds.SWIPE,
                ToolIds.URL_CLEAN,
                ToolIds.VAULT,
            ),
            registry.moveTool(start, ToolIds.SORTER, -1),
        )
        assertEquals(start, registry.moveTool(start, ToolIds.TREEMAP, -1))
        assertEquals(start, registry.moveTool(start, ToolIds.VAULT, 1))
    }

    @Test
    fun toggleVisibilityKeepsAtLeastOneToolVisible() {
        var hidden = emptySet<String>()
        hidden = registry.toggleVisibility(hidden, ToolIds.TREEMAP)
        hidden = registry.toggleVisibility(hidden, ToolIds.SORTER)
        hidden = registry.toggleVisibility(hidden, ToolIds.MEDIA)
        hidden = registry.toggleVisibility(hidden, ToolIds.TRASH)
        hidden = registry.toggleVisibility(hidden, ToolIds.DUPLICATES)
        hidden = registry.toggleVisibility(hidden, ToolIds.WHATSAPP)
        hidden = registry.toggleVisibility(hidden, ToolIds.SWIPE)
        hidden = registry.toggleVisibility(hidden, ToolIds.URL_CLEAN)
        hidden = registry.toggleVisibility(hidden, ToolIds.VAULT)
        assertEquals(9, hidden.size)

        // Attempting to hide the final visible tool must be ignored
        val attempted = registry.toggleVisibility(hidden, ToolIds.CACHE)
        assertEquals(hidden, attempted)

        val visible = registry.visibleTools(registry.defaultOrderIds(), attempted)
        assertEquals(listOf(ToolIds.CACHE), visible.map { it.id })
    }

    @Test
    fun resolvePinnedStartToolIgnoresHiddenOrUnknownTools() {
        assertNotNull(registry.resolvePinnedStartTool(ToolIds.MEDIA, emptySet()))
        assertNull(registry.resolvePinnedStartTool(ToolIds.MEDIA, setOf(ToolIds.MEDIA)))
        assertNull(registry.resolvePinnedStartTool("nonexistent", emptySet()))
        assertNull(registry.resolvePinnedStartTool(null, emptySet()))
        assertTrue(registry.tools.first { it.id == ToolIds.CACHE }.requiresShizuku)
    }
}
