package io.github.nrshafi.kerf.core.plugin

import androidx.annotation.DrawableRes

interface KerfTool {
    val id: String
    val title: String
    val summary: String
    val category: ToolCategory
    @get:DrawableRes
    val iconRes: Int
    val route: KerfRoute
    val requiresAllFiles: Boolean
    val requiresShizuku: Boolean
    val supportsQuickTile: Boolean
    val supportsShareIntent: Boolean
    val keywords: List<String>
        get() = emptyList()
}
