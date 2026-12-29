package io.github.nrshafi.kerf.tools.cache

import androidx.compose.ui.graphics.ImageBitmap
import io.github.nrshafi.kerf.core.shizuku.BlockedScanPath
import io.github.nrshafi.kerf.core.shizuku.LeftoverFolderRecord
import io.github.nrshafi.kerf.core.shizuku.MatchConfidence
import io.github.nrshafi.kerf.core.shizuku.ShizukuState

enum class CacheCleanerTab(val label: String) {
    APP_CACHES("App caches"),
    LEFTOVERS("Leftover folders"),
}

data class AppCacheItem(
    val packageName: String,
    val label: String,
    val iconBitmap: ImageBitmap? = null,
    val isInstalled: Boolean = true,
    val cacheBytes: Long,
    val fileCount: Int,
    val selected: Boolean = false,
)

data class LeftoverFolderItem(
    val record: LeftoverFolderRecord,
    val selected: Boolean = false,
)

data class CacheCleanerUiState(
    val activeTab: CacheCleanerTab = CacheCleanerTab.APP_CACHES,
    val shizukuState: ShizukuState = ShizukuState.NotInstalled,
    val isTrimmingSystem: Boolean = false,
    val lastTrimReclaimedBytes: Long? = null,
    val lastTrimMessage: String? = null,
    val isScanningApps: Boolean = false,
    val isDeletingApps: Boolean = false,
    val appCaches: List<AppCacheItem> = emptyList(),
    val searchQuery: String = "",
    val showConfirmCleanDialog: Boolean = false,
    val isScanningLeftovers: Boolean = false,
    val isCleaningLeftovers: Boolean = false,
    val leftovers: List<LeftoverFolderItem> = emptyList(),
    val blockedLeftoverPaths: List<BlockedScanPath> = emptyList(),
    val hasScannedLeftovers: Boolean = false,
    val showConfirmLeftoversDialog: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val selectedItems: List<AppCacheItem> get() = appCaches.filter { it.selected }
    val selectedBytes: Long get() = selectedItems.sumOf { it.cacheBytes }
    val totalCacheBytes: Long get() = appCaches.sumOf { it.cacheBytes }
    val uninstalledCount: Int get() = appCaches.count { !it.isInstalled }
    val filteredAppCaches: List<AppCacheItem>
        get() {
            val q = searchQuery.trim()
            if (q.isEmpty()) return appCaches
            return appCaches.filter {
                it.label.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
        }

    val selectedLeftovers: List<LeftoverFolderItem> get() = leftovers.filter { it.selected }
    val selectedLeftoverBytes: Long get() = selectedLeftovers.sumOf { it.record.sizeBytes }
    val selectedTrashLeftoversCount: Int get() = selectedLeftovers.count { !it.record.requiresShizuku }
    val selectedShizukuLeftoversCount: Int get() = selectedLeftovers.count { it.record.requiresShizuku }
    val selectedUncertainLeftoversCount: Int get() =
        selectedLeftovers.count { it.record.confidence == MatchConfidence.UNCERTAIN }
    val totalLeftoverBytes: Long get() = leftovers.sumOf { it.record.sizeBytes }
}
