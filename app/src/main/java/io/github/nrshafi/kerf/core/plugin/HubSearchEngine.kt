package io.github.nrshafi.kerf.core.plugin

object HubSearchEngine {
    private const val MAX_RECENT_TOOLS = 3

    /**
     * Ranks search results strictly by:
     * 1. Title prefix match
     * 2. Title contains match
     * 3. Keyword match (prefix prioritized ahead of contains inside tier)
     * 4. Summary or category label contains match
     *
     * Ties preserve the original order from [tools].
     */
    fun rankSearchResults(tools: List<KerfTool>, rawQuery: String): List<KerfTool> {
        val query = rawQuery.trim().lowercase()
        if (query.isEmpty()) return tools

        val scored = mutableListOf<Pair<Int, Pair<Int, KerfTool>>>()
        tools.forEachIndexed { index, tool ->
            val rank = scoreTool(tool, query)
            if (rank != null) {
                scored += rank to (index to tool)
            }
        }
        return scored
            .sortedWith(compareBy({ it.first }, { it.second.first }))
            .map { it.second.second }
    }

    private fun scoreTool(tool: KerfTool, query: String): Int? {
        val title = tool.title.lowercase()
        if (title.startsWith(query)) return 0
        if (title.contains(query)) return 1

        var keywordMatched = false
        for (kw in tool.keywords) {
            val normalized = kw.lowercase()
            if (normalized.startsWith(query)) return 2
            if (normalized.contains(query)) keywordMatched = true
        }
        if (keywordMatched) return 3

        val summary = tool.summary.lowercase()
        if (summary.contains(query) || tool.category.label.lowercase().contains(query)) {
            return 4
        }
        return null
    }

    fun recordRecentTool(currentRecents: List<String>, toolId: String, maxCount: Int = MAX_RECENT_TOOLS): List<String> {
        if (toolId.isBlank()) return currentRecents.take(maxCount)
        return (listOf(toolId) + currentRecents.filter { it.isNotBlank() && it != toolId }).take(maxCount)
    }

    /**
     * Builds the deduplicated Hub quick-launch strip: pinned start tool first (if visible),
     * followed by up to [MAX_RECENT_TOOLS] recently opened visible tools.
     */
    fun buildQuickLaunchTools(
        tools: List<KerfTool>,
        pinnedStartToolId: String?,
        recentToolIds: List<String>,
        hiddenToolIds: Set<String>,
    ): List<QuickLaunchEntry> {
        val byId = tools.associateBy { it.id }
        val result = mutableListOf<QuickLaunchEntry>()
        val seen = mutableSetOf<String>()

        if (!pinnedStartToolId.isNullOrBlank() && pinnedStartToolId !in hiddenToolIds) {
            byId[pinnedStartToolId]?.let { tool ->
                result += QuickLaunchEntry(tool = tool, isPinned = true)
                seen += tool.id
            }
        }

        for (recentId in recentToolIds) {
            if (recentId in hiddenToolIds || !seen.add(recentId)) continue
            byId[recentId]?.let { tool ->
                result += QuickLaunchEntry(tool = tool, isPinned = false)
            }
            if (result.count { !it.isPinned } >= MAX_RECENT_TOOLS) break
        }

        return result
    }
}

data class QuickLaunchEntry(
    val tool: KerfTool,
    val isPinned: Boolean,
)
