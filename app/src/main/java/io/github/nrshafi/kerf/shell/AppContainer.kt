package io.github.nrshafi.kerf.shell

import android.app.Application
import io.github.nrshafi.kerf.core.plugin.ToolRegistry
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.storage.AndroidMediaScanHelper
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.CrashLogStore
import io.github.nrshafi.kerf.core.storage.DefaultCoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.ExclusionRegistry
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
    val exclusionRegistry: ExclusionRegistry = ExclusionRegistry()
    val mediaScanHelper: MediaScanHelper = AndroidMediaScanHelper(application)
    val trashManager: TrashManager = TrashManager(
        manifestPath = File(application.filesDir, "trash_manifest.json").toPath(),
        mediaScanHelper = mediaScanHelper,
        isPathProtectedForDeletion = exclusionRegistry::blocksDeletion,
    )
    val shizukuBridge: ShizukuBridge = ShizukuBridge(application)
    val counterRepository: io.github.nrshafi.kerf.tools.counter.data.CounterRepository =
        io.github.nrshafi.kerf.tools.counter.data.CounterRepository(
            storagePath = File(application.filesDir, "counters_v1.json").toPath(),
        )
    val torchController: io.github.nrshafi.kerf.tools.light.engine.TorchController =
        io.github.nrshafi.kerf.tools.light.engine.TorchController(application)
    val clickProfileRepository: io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileRepository =
        io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileRepository(
            storagePath = File(application.filesDir, "autoclicker_profiles_v1.json").toPath(),
        )
    val toolRegistry: ToolRegistry = ToolRegistry()

    val backupManager: io.github.nrshafi.kerf.core.storage.KerfBackupManager =
        io.github.nrshafi.kerf.core.storage.KerfBackupManager(
            filesDir = application.filesDir.toPath(),
            appVersionName = io.github.nrshafi.kerf.BuildConfig.VERSION_NAME,
            readPreferences = preferencesRepository::readCurrentPreferences,
            writePreferences = { updated ->
                preferencesRepository.applyPreferences(updated)
                exclusionRegistry.update(updated.excludedFolderPaths)
            },
            onAfterRestore = {
                counterRepository.reloadFromDisk()
                clickProfileRepository.reloadFromDisk()
                io.github.nrshafi.kerf.tools.counter.widget.CounterWidgetUpdater.refreshAll(application)
            },
        )

    fun hubViewModelFactory(): HubViewModel.Factory = HubViewModel.Factory(
        preferencesRepository = preferencesRepository,
        toolRegistry = toolRegistry,
        dispatchers = dispatchers,
    )

    fun settingsViewModelFactory(): SettingsViewModel.Factory = SettingsViewModel.Factory(
        application = application,
        preferencesRepository = preferencesRepository,
        exclusionRegistry = exclusionRegistry,
        crashLogStore = crashLogStore,
        shizukuBridge = shizukuBridge,
        backupManager = backupManager,
        isAutoClickerRunnerAttached = {
            autoClickerRunner.let { true }
        },
        dispatchers = dispatchers,
    )

    fun treemapViewModelFactory(initialFolderPath: String? = null): TreemapViewModel.Factory = TreemapViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
        isPathProtectedForDeletion = exclusionRegistry::blocksDeletion,
        initialFolderPath = initialFolderPath,
    )

    fun trashViewModelFactory(): TrashViewModel.Factory = TrashViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
    )

    fun duplicatesViewModelFactory(): DuplicatesViewModel.Factory = DuplicatesViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
        isPathExcluded = exclusionRegistry::isExcluded,
    )

    fun whatsAppViewModelFactory(): WhatsAppViewModel.Factory = WhatsAppViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
        isPathExcluded = exclusionRegistry::isExcluded,
    )

    fun swipeViewModelFactory(): SwipeViewModel.Factory = SwipeViewModel.Factory(
        trashManager = trashManager,
        dispatchers = dispatchers,
        isPathExcluded = exclusionRegistry::isExcluded,
    )

    fun sorterViewModelFactory(autoPreview: Boolean): SorterViewModel.Factory = SorterViewModel.Factory(
        autoPreviewOnLaunch = autoPreview,
        rulesPath = File(application.filesDir, "sorter_rules.json").toPath(),
        undoJournalPath = File(application.filesDir, "sorter_undo_journal.json").toPath(),
        mediaScanHelper = mediaScanHelper,
        preferencesRepository = preferencesRepository,
        exclusionRegistry = exclusionRegistry,
        dispatchers = dispatchers,
    )

    fun mediaViewModelFactory(
        sharedUris: List<String>,
        initialOpenExifEdit: Boolean = false,
        initialPresetHint: String? = null,
    ): MediaViewModel.Factory = MediaViewModel.Factory(
        application = application,
        initialSharedUris = sharedUris,
        mediaScanHelper = mediaScanHelper,
        preferencesRepository = preferencesRepository,
        dispatchers = dispatchers,
        initialOpenExifEdit = initialOpenExifEdit,
        initialPresetHint = initialPresetHint,
    )

    fun cacheCleanerViewModelFactory(): CacheCleanerViewModel.Factory = CacheCleanerViewModel.Factory(
        application = application,
        shizukuBridge = shizukuBridge,
        trashManager = trashManager,
        dispatchers = dispatchers,
        isPathExcluded = exclusionRegistry::isExcluded,
        isPathProtectedForDeletion = exclusionRegistry::blocksDeletion,
    )

    fun urlCleanerViewModelFactory(sharedText: String): io.github.nrshafi.kerf.tools.urlclean.UrlCleanerViewModel.Factory =
        io.github.nrshafi.kerf.tools.urlclean.UrlCleanerViewModel.Factory(initialSharedText = sharedText)

    fun vaultViewModelFactory(): io.github.nrshafi.kerf.tools.vault.VaultViewModel.Factory =
        io.github.nrshafi.kerf.tools.vault.VaultViewModel.Factory(
            application = application,
            trashManager = trashManager,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
            isPathProtectedForDeletion = exclusionRegistry::blocksDeletion,
        )

    fun sweeperViewModelFactory(): io.github.nrshafi.kerf.tools.sweeper.SweeperViewModel.Factory =
        io.github.nrshafi.kerf.tools.sweeper.SweeperViewModel.Factory(
            trashManager = trashManager,
            dispatchers = dispatchers,
            isPathExcluded = exclusionRegistry::isExcluded,
            isPathProtectedForDeletion = exclusionRegistry::blocksDeletion,
        )

    fun apkManagerViewModelFactory(): io.github.nrshafi.kerf.tools.apks.ApkManagerViewModel.Factory =
        io.github.nrshafi.kerf.tools.apks.ApkManagerViewModel.Factory(
            application = application,
            trashManager = trashManager,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
            isPathExcluded = exclusionRegistry::isExcluded,
        )

    fun renamerViewModelFactory(): io.github.nrshafi.kerf.tools.renamer.RenamerViewModel.Factory =
        io.github.nrshafi.kerf.tools.renamer.RenamerViewModel.Factory(
            undoJournalPath = File(application.filesDir, "renamer_undo_journal.json").toPath(),
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
            isPathExcluded = exclusionRegistry::isExcluded,
        )

    fun archiveViewModelFactory(): io.github.nrshafi.kerf.tools.archive.ArchiveViewModel.Factory =
        io.github.nrshafi.kerf.tools.archive.ArchiveViewModel.Factory(
            application = application,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
        )

    fun imagesToPdfViewModelFactory(initialUris: List<String> = emptyList()): io.github.nrshafi.kerf.tools.img2pdf.ImagesToPdfViewModel.Factory =
        io.github.nrshafi.kerf.tools.img2pdf.ImagesToPdfViewModel.Factory(
            application = application,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
            initialUris = initialUris,
        )

    fun pdfRenderViewModelFactory(): io.github.nrshafi.kerf.tools.pdfrender.PdfRenderViewModel.Factory =
        io.github.nrshafi.kerf.tools.pdfrender.PdfRenderViewModel.Factory(
            application = application,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
        )

    fun redactorViewModelFactory(initialUri: String? = null): io.github.nrshafi.kerf.tools.redact.RedactorViewModel.Factory =
        io.github.nrshafi.kerf.tools.redact.RedactorViewModel.Factory(
            application = application,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
            initialUri = initialUri,
        )

    fun checksumViewModelFactory(initialPathOrUri: String? = null): io.github.nrshafi.kerf.tools.checksum.ChecksumViewModel.Factory =
        io.github.nrshafi.kerf.tools.checksum.ChecksumViewModel.Factory(
            application = application,
            dispatchers = dispatchers,
            initialPathOrUri = initialPathOrUri,
        )

    fun formatterViewModelFactory(): io.github.nrshafi.kerf.tools.formatter.FormatterViewModel.Factory =
        io.github.nrshafi.kerf.tools.formatter.FormatterViewModel.Factory(
            application = application,
            dispatchers = dispatchers,
        )

    fun codecViewModelFactory(): io.github.nrshafi.kerf.tools.codec.CodecViewModel.Factory =
        io.github.nrshafi.kerf.tools.codec.CodecViewModel.Factory()

    fun ageRadarViewModelFactory(): io.github.nrshafi.kerf.tools.ageradar.AgeRadarViewModel.Factory =
        io.github.nrshafi.kerf.tools.ageradar.AgeRadarViewModel.Factory(
            trashManager = trashManager,
            dispatchers = dispatchers,
            isPathExcluded = exclusionRegistry::isExcluded,
        )

    fun noMediaViewModelFactory(): io.github.nrshafi.kerf.tools.nomedia.NoMediaViewModel.Factory =
        io.github.nrshafi.kerf.tools.nomedia.NoMediaViewModel.Factory(
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
            isPathExcluded = exclusionRegistry::isExcluded,
            isPathProtectedForDeletion = exclusionRegistry::blocksDeletion,
        )

    fun folderDiffViewModelFactory(): io.github.nrshafi.kerf.tools.folderdiff.FolderDiffViewModel.Factory =
        io.github.nrshafi.kerf.tools.folderdiff.FolderDiffViewModel.Factory(
            dispatchers = dispatchers,
            isPathExcluded = exclusionRegistry::isExcluded,
        )

    fun nearDuplicatesViewModelFactory(): io.github.nrshafi.kerf.tools.neardupes.NearDuplicatesViewModel.Factory =
        io.github.nrshafi.kerf.tools.neardupes.NearDuplicatesViewModel.Factory(
            trashManager = trashManager,
            dispatchers = dispatchers,
            isPathExcluded = exclusionRegistry::isExcluded,
        )

    fun stitchViewModelFactory(): io.github.nrshafi.kerf.tools.stitch.StitchViewModel.Factory =
        io.github.nrshafi.kerf.tools.stitch.StitchViewModel.Factory(
            application = application,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
        )

    fun frameGrabViewModelFactory(): io.github.nrshafi.kerf.tools.framegrab.FrameGrabViewModel.Factory =
        io.github.nrshafi.kerf.tools.framegrab.FrameGrabViewModel.Factory(
            application = application,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
        )

    fun markdownToPdfViewModelFactory(): io.github.nrshafi.kerf.tools.md2pdf.MarkdownToPdfViewModel.Factory =
        io.github.nrshafi.kerf.tools.md2pdf.MarkdownToPdfViewModel.Factory(
            application = application,
            mediaScanHelper = mediaScanHelper,
            dispatchers = dispatchers,
        )

    fun textDiffViewModelFactory(): io.github.nrshafi.kerf.tools.textdiff.TextDiffViewModel.Factory =
        io.github.nrshafi.kerf.tools.textdiff.TextDiffViewModel.Factory(
            application = application,
            dispatchers = dispatchers,
        )

    fun regexLabViewModelFactory(): io.github.nrshafi.kerf.tools.regexlab.RegexLabViewModel.Factory =
        io.github.nrshafi.kerf.tools.regexlab.RegexLabViewModel.Factory()

    fun appInspectorViewModelFactory(initialPackageName: String? = null): io.github.nrshafi.kerf.tools.appinspect.AppInspectorViewModel.Factory =
        io.github.nrshafi.kerf.tools.appinspect.AppInspectorViewModel.Factory(
            application = application,
            dispatchers = dispatchers,
            initialPackageName = initialPackageName,
        )

    fun counterViewModelFactory(initialCounterId: String?): io.github.nrshafi.kerf.tools.counter.ui.CounterViewModel.Factory =
        io.github.nrshafi.kerf.tools.counter.ui.CounterViewModel.Factory(
            application = application,
            repository = counterRepository,
            dispatchers = dispatchers,
            initialCounterId = initialCounterId,
        )

    fun lightViewModelFactory(launchFullScreen: Boolean): io.github.nrshafi.kerf.tools.light.ui.LightViewModel.Factory =
        io.github.nrshafi.kerf.tools.light.ui.LightViewModel.Factory(
            application = application,
            torchController = torchController,
            preferencesRepository = preferencesRepository,
            initialFullScreen = launchFullScreen,
        )

    val autoClickerRunner: io.github.nrshafi.kerf.tools.autoclicker.service.ShizukuAutoClickerRunner =
        io.github.nrshafi.kerf.tools.autoclicker.service.ShizukuAutoClickerRunner(
            application = application,
            repository = clickProfileRepository,
            shizukuBridge = shizukuBridge,
            dispatchers = dispatchers,
        )

    fun autoClickerViewModelFactory(autoStart: Boolean): io.github.nrshafi.kerf.tools.autoclicker.ui.AutoClickerViewModel.Factory =
        io.github.nrshafi.kerf.tools.autoclicker.ui.AutoClickerViewModel.Factory(
            application = application,
            repository = clickProfileRepository,
            shizukuBridge = shizukuBridge,
            dispatchers = dispatchers,
            autoStart = autoStart,
        )

    fun deviceInfoViewModelFactory(): io.github.nrshafi.kerf.tools.deviceinfo.DeviceInfoViewModel.Factory =
        io.github.nrshafi.kerf.tools.deviceinfo.DeviceInfoViewModel.Factory(
            application = application,
            dispatchers = dispatchers,
        )
}
