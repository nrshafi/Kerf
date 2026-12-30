package io.github.nrshafi.kerf.shell

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import io.github.nrshafi.kerf.core.plugin.KerfTool
import io.github.nrshafi.kerf.core.plugin.ToolIds

object ShortcutSyncHelper {
    private const val MAX_DYNAMIC_SHORTCUTS = 4

    fun syncDynamicShortcuts(context: Context, visibleOrderedTools: List<KerfTool>) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        val shortcuts = visibleOrderedTools
            .take(MAX_DYNAMIC_SHORTCUTS)
            .map { tool ->
                val intent = Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra(KerfIntentExtras.EXTRA_START_TOOL, tool.id)
                    if (tool.id == ToolIds.SORTER) {
                        putExtra(KerfIntentExtras.EXTRA_AUTO_PREVIEW, true)
                    }
                    if (tool.id == ToolIds.AUTO_CLICKER) {
                        putExtra(KerfIntentExtras.EXTRA_AUTOCLICKER_START_OVERLAY, true)
                    }
                }
                ShortcutInfo.Builder(context, "dyn_${tool.id}")
                    .setShortLabel(tool.title)
                    .setLongLabel(tool.title)
                    .setIcon(Icon.createWithResource(context, tool.iconRes))
                    .setIntent(intent)
                    .build()
            }
        try {
            manager.dynamicShortcuts = shortcuts
        } catch (_: SecurityException) {
            // Ignore launcher shortcut restrictions.
        } catch (_: IllegalStateException) {
            // Ignore if user locked or profile unavailable.
        }
    }

    fun reportToolUsed(context: Context, toolId: String) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        try {
            manager.reportShortcutUsed("dyn_$toolId")
        } catch (_: SecurityException) {
            // Ignore launcher shortcut restrictions.
        } catch (_: IllegalStateException) {
            // Ignore if user locked or profile unavailable.
        }
    }
}
