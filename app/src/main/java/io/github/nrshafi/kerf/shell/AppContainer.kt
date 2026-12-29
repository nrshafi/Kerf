package io.github.nrshafi.kerf.shell

import android.app.Application
import io.github.nrshafi.kerf.core.plugin.ToolRegistry
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.storage.AndroidMediaScanHelper
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.CrashLogStore
import io.github.nrshafi.kerf.core.storage.DefaultCoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.shell.hub.HubViewModel
import io.github.nrshafi.kerf.shell.settings.SettingsViewModel
import io.github.nrshafi.kerf.tools.cache.CacheCleanerViewModel
import io.github.nrshafi.kerf.tools.duplicates.DuplicatesViewModel
import io.github.nrshafi.kerf.tools.media.MediaViewModel
import io.github.nrshafi.kerf.tools.sorter.SorterViewModel
import io.github.nrshafi.kerf.tools.swipe.SwipeViewModel
import io.github.nrshafi.kerf.tools.trash.TrashViewModel
import io.github.nrshafi.kerf.tools.treemap.TreemapViewModel
import io.github.nrshafi.kerf.tools.whatsapp.WhatsAppViewModel
import java.io.File

class AppContainer(
    private val application: Application,
    val crashLogStore: CrashLogStore,
) {
    val dispatchers: CoroutineDispatchers = DefaultCoroutineDispatchers()
    val preferencesRepository: AppPreferencesRepository = AppPreferencesRepository(application)
    val mediaScanHelper: MediaScanHelper = AndroidMediaScanHelper(application)
    val trashManager: TrashManager = TrashManager(
        manifestPath = File(application.filesDir, "trash_manifest.json").toPath(),
        mediaScanHelper = mediaScanHelper,
    )
    val shizukuBridge: ShizukuBridge = ShizukuBridge(application)
    val toolRegistry: ToolRegistry = ToolRegistry()

    fun hubViewModelFactory(): HubViewModel.Factory = HubViewModel.Factory(
        preferencesRepository = preferencesRepository,
        toolRegistry = toolRegistry,
        dispatchers = dispatchers,
    )

    fun settingsViewModelFactory(): SettingsViewModel.Factory = SettingsViewModel.Factory(
        application = application,
        preferencesRepository = preferencesRepository,
        crashLogStore = crashLogStore,
        shizukuBridge = shizukuBridge,
        dispatchers = dispatchers,
    )

    fun treemapViewModelFactory(): TreemapViewModel.Factory = TreemapViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
    )

    fun trashViewModelFactory(): TrashViewModel.Factory = TrashViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
    )

    fun duplicatesViewModelFactory(): DuplicatesViewModel.Factory = DuplicatesViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
    )

    fun whatsAppViewModelFactory(): WhatsAppViewModel.Factory = WhatsAppViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
    )

    fun swipeViewModelFactory(): SwipeViewModel.Factory = SwipeViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
    )

    fun sorterViewModelFactory(autoPreview: Boolean): SorterViewModel.Factory = SorterViewModel.Factory(
        autoPreviewOnLaunch = autoPreview,
        rulesPath = File(application.filesDir, "sorter_rules.json").toPath(),
        undoJournalPath = File(application.filesDir, "sorter_undo_journal.json").toPath(),
        mediaScanHelper = mediaScanHelper,
        dispatchers = dispatchers,
    )

    fun mediaViewModelFactory(sharedUris: List<String>): MediaViewModel.Factory = MediaViewModel.Factory(
        application = application,
        initialSharedUris = sharedUris,
        mediaScanHelper = mediaScanHelper,
        preferencesRepository = preferencesRepository,
        dispatchers = dispatchers,
    )

    fun cacheCleanerViewModelFactory(): CacheCleanerViewModel.Factory = CacheCleanerViewModel.Factory(
        application = application,
        shizukuBridge = shizukuBridge,
        trashManager = trashManager,
        dispatchers = dispatchers,
    )
}
