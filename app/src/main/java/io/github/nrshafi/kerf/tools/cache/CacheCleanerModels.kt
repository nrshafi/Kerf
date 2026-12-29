package io.github.nrshafi.kerf.tools.cache

import android.graphics.drawable.Drawable
import io.github.nrshafi.kerf.core.shizuku.ShizukuState

data class AppCacheItem(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val cacheBytes: Long,
    val fileCount: Int,
    val selected: Boolean = false,
)

data class CacheCleanerUiState(
    val shizukuState: ShizukuState = ShizukuState.NotInstalled,
    val isTrimmingSystem: Boolean = false,
    val lastTrimReclaimedBytes: Long? = null,
    val lastTrimMessage: String? = null,
    val isScanningApps: Boolean = false,
    val isDeletingApps: Boolean = false,
    val appCaches: List<AppCacheItem> = emptyList(),
    val showConfirmCleanDialog: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val selectedItems: List<AppCacheItem> get() = appCaches.filter { it.selected }
    val selectedBytes: Long get() = selectedItems.sumOf { it.cacheBytes }
}
