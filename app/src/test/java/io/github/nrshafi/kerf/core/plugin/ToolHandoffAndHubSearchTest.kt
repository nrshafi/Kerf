package io.github.nrshafi.kerf.core.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolHandoffAndHubSearchTest {

    private val registry = ToolRegistry()

    @Test
    fun allSevenHandoffsMapToExpectedRoutesAndToolIds() {
        val cases = listOf(
            ToolHandoff.OpenMediaConvert(listOf("/a.mp4"), "COMPRESS") to Pair(
                MediaRoute(sharedUris = listOf("/a.mp4"), initialMode = null, presetHint = "COMPRESS"),
                ToolIds.MEDIA,
            ),
            ToolHandoff.OpenExifEdit(listOf("/b.jpg")) to Pair(
                MediaRoute(sharedUris = listOf("/b.jpg"), initialMode = ToolHandoffMapper.MEDIA_MODE_EXIF_EDIT, presetHint = null),
                ToolIds.MEDIA,
            ),
            ToolHandoff.OpenPrivacyRedactor("/c.png") to Pair(
                RedactorRoute(initialUri = "/c.png"),
                ToolIds.REDACTOR,
            ),
            ToolHandoff.OpenImagesToPdf(listOf("/d.png", "/e.png")) to Pair(
                ImagesToPdfRoute(initialUris = listOf("/d.png", "/e.png")),
                ToolIds.IMG_TO_PDF,
            ),
            ToolHandoff.OpenChecksumInspector("/f.apk") to Pair(
                ChecksumRoute(initialPathOrUri = "/f.apk"),
                ToolIds.CHECKSUM,
            ),
            ToolHandoff.OpenAppInspector("io.github.nrshafi.kerf") to Pair(
                AppInspectorRoute(initialPackageName = "io.github.nrshafi.kerf"),
                ToolIds.APP_INSPECT,
            ),
            ToolHandoff.OpenStorageTreemap("/storage/emulated/0/Download") to Pair(
                TreemapRoute(initialFolderPath = "/storage/emulated/0/Download"),
                ToolIds.TREEMAP,
            ),
        )

        assertEquals(7, cases.size)
        for ((handoff, expected) in cases) {
            assertEquals(expected.first, ToolHandoffMapper.toRoute(handoff))
            assertEquals(expected.second, ToolHandoffMapper.targetToolId(handoff))
        }
    }

    @Test
    fun allThirtyFourToolsHaveActionKeywords() {
        assertEquals(34, registry.tools.size)
        for (tool in registry.tools) {
            assertTrue("Tool ${tool.id} should define non-empty keywords", tool.keywords.isNotEmpty())
        }

        val mustFind = mapOf(
            "gps" to ToolIds.MEDIA,
            "exif" to ToolIds.MEDIA,
            "blur" to ToolIds.REDACTOR,
            "zip" to ToolIds.ARCHIVE,
            "whatsapp" to ToolIds.WHATSAPP,
            "morse" to ToolIds.LIGHT,
            "strobe" to ToolIds.LIGHT,
            "flashlight" to ToolIds.LIGHT,
            "tally" to ToolIds.COUNTER,
            "tap" to ToolIds.AUTO_CLICKER,
            "macro" to ToolIds.AUTO_CLICKER,
            "cpu" to ToolIds.DEVICE_INFO,
            "battery" to ToolIds.DEVICE_INFO,
            "codec" to ToolIds.DEVICE_INFO,
        )
        for ((query, expectedId) in mustFind) {
            val ranked = HubSearchEngine.rankSearchResults(registry.tools, query)
            assertTrue("Query '$query' should match at least one tool", ranked.isNotEmpty())
            assertEquals("Query '$query' should rank $expectedId first", expectedId, ranked.first().id)
        }
    }

    @Test
    fun searchRankingOrdersPrefixBeforeContainsBeforeKeywordBeforeSummary() {
        val sample = listOf(
            object : KerfTool {
                override val id = "summary"
                override val title = "Helper"
                override val summary = "Handles pdf conversion"
                override val category = ToolCategory.DOCUMENTS
                override val iconRes = 0
                override val route = HubRoute
                override val requiresAllFiles = false
                override val requiresShizuku = false
                override val supportsQuickTile = false
                override val supportsShareIntent = false
                override val keywords = emptyList<String>()
            },
            object : KerfTool {
                override val id = "keyword"
                override val title = "Bundle tool"
                override val summary = "Exports notes"
                override val category = ToolCategory.DOCUMENTS
                override val iconRes = 0
                override val route = HubRoute
                override val requiresAllFiles = false
                override val requiresShizuku = false
                override val supportsQuickTile = false
                override val supportsShareIntent = false
                override val keywords = listOf("pdf")
            },
            object : KerfTool {
                override val id = "contains"
                override val title = "Images to PDF"
                override val summary = "Combines photos"
                override val category = ToolCategory.DOCUMENTS
                override val iconRes = 0
                override val route = HubRoute
                override val requiresAllFiles = false
                override val requiresShizuku = false
                override val supportsQuickTile = false
                override val supportsShareIntent = false
                override val keywords = emptyList<String>()
            },
            object : KerfTool {
                override val id = "prefix"
                override val title = "PDF to PNG"
                override val summary = "Renders pages"
                override val category = ToolCategory.DOCUMENTS
                override val iconRes = 0
                override val route = HubRoute
                override val requiresAllFiles = false
                override val requiresShizuku = false
                override val supportsQuickTile = false
                override val supportsShareIntent = false
                override val keywords = emptyList<String>()
            },
        )

        val ranked = HubSearchEngine.rankSearchResults(sample, "pdf").map { it.id }
        assertEquals(listOf("prefix", "contains", "keyword", "summary"), ranked)
    }

    @Test
    fun quickLaunchDeduplicatesPinnedAndRecentsAndExcludesHidden() {
        val recents = HubSearchEngine.recordRecentTool(
            listOf(ToolIds.MEDIA, ToolIds.TRASH, ToolIds.CACHE),
            ToolIds.DEVICE_INFO,
        )
        assertEquals(listOf(ToolIds.DEVICE_INFO, ToolIds.MEDIA, ToolIds.TRASH), recents)

        val bumped = HubSearchEngine.recordRecentTool(recents, ToolIds.MEDIA)
        assertEquals(listOf(ToolIds.MEDIA, ToolIds.DEVICE_INFO, ToolIds.TRASH), bumped)

        val strip = HubSearchEngine.buildQuickLaunchTools(
            tools = registry.tools,
            pinnedStartToolId = ToolIds.MEDIA,
            recentToolIds = listOf(ToolIds.MEDIA, ToolIds.DEVICE_INFO, ToolIds.TRASH, ToolIds.LIGHT),
            hiddenToolIds = setOf(ToolIds.TRASH),
        )
        assertEquals(
            listOf(
                ToolIds.MEDIA to true,
                ToolIds.DEVICE_INFO to false,
                ToolIds.LIGHT to false,
            ),
            strip.map { it.tool.id to it.isPinned },
        )
    }
}
