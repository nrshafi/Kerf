package io.github.nrshafi.kerf.shell

import android.content.Context
import io.github.nrshafi.kerf.core.plugin.ToolRegistry
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.storage.AndroidMediaScanHelper
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.CrashLogStore
import io.github.nrshafi.kerf.core.storage.DefaultCoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.shell.hub.HubViewModel
import io.github.nrshafi.kerf.shell.settings.SettingsViewModel
import io.github.nrshafi.kerf.tools.cache.CacheCleanerViewModel
import io.github.nrshafi.kerf.tools.media.MediaViewModel
import io.github.nrshafi.kerf.tools.sorter.SorterViewModel
import io.github.nrshafi.kerf.tools.treemap.TreemapViewModel
import java.io.File

class AppContainer(
    context: Context,
    val crashLogStore: CrashLogStore,
) {
    private val appContext: Context = context.applicationContext

    val dispatchers: CoroutineDispatchers = DefaultCoroutineDispatchers()
    val preferencesRepository: AppPreferencesRepository = AppPreferencesRepository(appContext)
    val mediaScanHelper: MediaScanHelper = AndroidMediaScanHelper(appContext)
    val shizukuBridge: ShizukuBridge = ShizukuBridge(appContext)
    val toolRegistry: ToolRegistry = ToolRegistry()

    fun hubViewModelFactory(): HubViewModel.Factory = HubViewModel.Factory(
        preferencesRepository = preferencesRepository,
        toolRegistry = toolRegistry,
        dispatchers = dispatchers,
    )

    fun settingsViewModelFactory(): SettingsViewModel.Factory = SettingsViewModel.Factory(
        context = appContext,
        preferencesRepository = preferencesRepository,
        crashLogStore = crashLogStore,
        shizukuBridge = shizukuBridge,
        dispatchers = dispatchers,
    )

    fun treemapViewModelFactory(): TreemapViewModel.Factory = TreemapViewModel.Factory(
        mediaScanHelper = mediaScanHelper,
        dispatchers = dispatchers,
    )

    fun sorterViewModelFactory(autoPreview: Boolean): SorterViewModel.Factory = SorterViewModel.Factory(
        autoPreviewOnLaunch = autoPreview,
        rulesPath = File(appContext.filesDir, "sorter_rules.json").toPath(),
        undoJournalPath = File(appContext.filesDir, "sorter_undo_journal.json").toPath(),
        mediaScanHelper = mediaScanHelper,
        dispatchers = dispatchers,
    )

    fun mediaViewModelFactory(sharedUris: List<String>): MediaViewModel.Factory = MediaViewModel.Factory(
        context = appContext,
        initialSharedUris = sharedUris,
        mediaScanHelper = mediaScanHelper,
        preferencesRepository = preferencesRepository,
        dispatchers = dispatchers,
    )

    fun cacheCleanerViewModelFactory(): CacheCleanerViewModel.Factory = CacheCleanerViewModel.Factory(
        context = appContext,
        shizukuBridge = shizukuBridge,
        dispatchers = dispatchers,
    )
}
