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
                ToolIds.SWEEPER,
                ToolIds.APK_MANAGER,
                ToolIds.RENAMER,
                ToolIds.ARCHIVE,
                ToolIds.IMG_TO_PDF,
                ToolIds.PDF_TO_PNG,
                ToolIds.REDACTOR,
                ToolIds.CHECKSUM,
                ToolIds.FORMATTER,
                ToolIds.CODEC,
                ToolIds.AGE_RADAR,
                ToolIds.NOMEDIA,
                ToolIds.FOLDER_DIFF,
                ToolIds.NEAR_DUPES,
                ToolIds.STITCH,
                ToolIds.FRAME_GRAB,
                ToolIds.MD_TO_PDF,
                ToolIds.TEXT_DIFF,
                ToolIds.REGEX_LAB,
                ToolIds.APP_INSPECT,
                ToolIds.COUNTER,
                ToolIds.LIGHT,
                ToolIds.AUTO_CLICKER,
                ToolIds.DEVICE_INFO,
            ),
            ids,
        )
        assertEquals(34, ids.size)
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
                ToolIds.SWEEPER,
                ToolIds.APK_MANAGER,
                ToolIds.RENAMER,
                ToolIds.ARCHIVE,
                ToolIds.IMG_TO_PDF,
                ToolIds.PDF_TO_PNG,
                ToolIds.REDACTOR,
                ToolIds.CHECKSUM,
                ToolIds.FORMATTER,
                ToolIds.CODEC,
                ToolIds.AGE_RADAR,
                ToolIds.NOMEDIA,
                ToolIds.FOLDER_DIFF,
                ToolIds.NEAR_DUPES,
                ToolIds.STITCH,
                ToolIds.FRAME_GRAB,
                ToolIds.MD_TO_PDF,
                ToolIds.TEXT_DIFF,
                ToolIds.REGEX_LAB,
                ToolIds.APP_INSPECT,
                ToolIds.COUNTER,
                ToolIds.LIGHT,
                ToolIds.AUTO_CLICKER,
                ToolIds.DEVICE_INFO,
            ),
            normalized,
        )
    }

    @Test
    fun moveToolReordersWithinBounds() {
        val start = registry.defaultOrderIds()
        assertEquals(ToolIds.SORTER, registry.moveTool(start, ToolIds.SORTER, -1).first())
        assertEquals(start, registry.moveTool(start, ToolIds.TREEMAP, -1))
        assertEquals(start, registry.moveTool(start, ToolIds.DEVICE_INFO, 1))
    }

    @Test
    fun toggleVisibilityKeepsAtLeastOneToolVisible() {
        var hidden = emptySet<String>()
        registry.defaultOrderIds().filter { it != ToolIds.CACHE }.forEach { id ->
            hidden = registry.toggleVisibility(hidden, id)
        }
        assertEquals(33, hidden.size)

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
