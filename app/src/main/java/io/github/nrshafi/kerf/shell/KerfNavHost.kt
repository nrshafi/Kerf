package io.github.nrshafi.kerf.shell

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import io.github.nrshafi.kerf.core.plugin.HubSearchEngine
import io.github.nrshafi.kerf.core.plugin.ToolHandoff
import io.github.nrshafi.kerf.core.plugin.ToolHandoffMapper
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import androidx.compose.ui.platform.LocalContext
import io.github.nrshafi.kerf.core.plugin.AgeRadarRoute
import io.github.nrshafi.kerf.core.plugin.ApkManagerRoute
import io.github.nrshafi.kerf.core.plugin.AppInspectorRoute
import io.github.nrshafi.kerf.core.plugin.ArchiveRoute
import io.github.nrshafi.kerf.core.plugin.AutoClickerRoute
import io.github.nrshafi.kerf.core.plugin.CacheCleanerRoute
import io.github.nrshafi.kerf.core.plugin.ChecksumRoute
import io.github.nrshafi.kerf.core.plugin.CodecRoute
import io.github.nrshafi.kerf.core.plugin.CounterRoute
import io.github.nrshafi.kerf.core.plugin.DeviceInfoRoute
import io.github.nrshafi.kerf.core.plugin.DuplicatesRoute
import io.github.nrshafi.kerf.core.plugin.FolderDiffRoute
import io.github.nrshafi.kerf.core.plugin.FormatterRoute
import io.github.nrshafi.kerf.core.plugin.FrameGrabRoute
import io.github.nrshafi.kerf.core.plugin.HubRoute
import io.github.nrshafi.kerf.core.plugin.ImagesToPdfRoute
import io.github.nrshafi.kerf.core.plugin.LightRoute
import io.github.nrshafi.kerf.core.plugin.MarkdownToPdfRoute
import io.github.nrshafi.kerf.core.plugin.MediaRoute
import io.github.nrshafi.kerf.core.plugin.NearDuplicatesRoute
import io.github.nrshafi.kerf.core.plugin.NoMediaRoute
import io.github.nrshafi.kerf.core.plugin.PdfToPngRoute
import io.github.nrshafi.kerf.core.plugin.RedactorRoute
import io.github.nrshafi.kerf.core.plugin.RegexLabRoute
import io.github.nrshafi.kerf.core.plugin.RenamerRoute
import io.github.nrshafi.kerf.core.plugin.SettingsRoute
import io.github.nrshafi.kerf.core.plugin.SorterRoute
import io.github.nrshafi.kerf.core.plugin.StitchRoute
import io.github.nrshafi.kerf.core.plugin.SweeperRoute
import io.github.nrshafi.kerf.core.plugin.SwipeRoute
import io.github.nrshafi.kerf.core.plugin.TextDiffRoute
import io.github.nrshafi.kerf.core.plugin.TrashRoute
import io.github.nrshafi.kerf.core.plugin.TreemapRoute
import io.github.nrshafi.kerf.core.plugin.UrlCleanerRoute
import io.github.nrshafi.kerf.core.plugin.VaultRoute
import io.github.nrshafi.kerf.core.plugin.WhatsAppRoute
import io.github.nrshafi.kerf.shell.hub.HubScreen
import io.github.nrshafi.kerf.shell.hub.HubViewModel
import io.github.nrshafi.kerf.shell.settings.SettingsScreen
import io.github.nrshafi.kerf.shell.settings.SettingsViewModel
import io.github.nrshafi.kerf.tools.ageradar.AgeRadarScreen
import io.github.nrshafi.kerf.tools.ageradar.AgeRadarViewModel
import io.github.nrshafi.kerf.tools.apks.ApkManagerScreen
import io.github.nrshafi.kerf.tools.apks.ApkManagerViewModel
import io.github.nrshafi.kerf.tools.appinspect.AppInspectorScreen
import io.github.nrshafi.kerf.tools.appinspect.AppInspectorViewModel
import io.github.nrshafi.kerf.tools.archive.ArchiveScreen
import io.github.nrshafi.kerf.tools.archive.ArchiveViewModel
import io.github.nrshafi.kerf.tools.autoclicker.ui.AutoClickerScreen
import io.github.nrshafi.kerf.tools.autoclicker.ui.AutoClickerViewModel
import io.github.nrshafi.kerf.tools.cache.CacheCleanerScreen
import io.github.nrshafi.kerf.tools.cache.CacheCleanerViewModel
import io.github.nrshafi.kerf.tools.checksum.ChecksumScreen
import io.github.nrshafi.kerf.tools.checksum.ChecksumViewModel
import io.github.nrshafi.kerf.tools.codec.CodecScreen
import io.github.nrshafi.kerf.tools.codec.CodecViewModel
import io.github.nrshafi.kerf.tools.counter.ui.CounterScreen
import io.github.nrshafi.kerf.tools.counter.ui.CounterViewModel
import io.github.nrshafi.kerf.tools.deviceinfo.DeviceInfoScreen
import io.github.nrshafi.kerf.tools.deviceinfo.DeviceInfoViewModel
import io.github.nrshafi.kerf.tools.duplicates.DuplicatesScreen
import io.github.nrshafi.kerf.tools.duplicates.DuplicatesViewModel
import io.github.nrshafi.kerf.tools.folderdiff.FolderDiffScreen
import io.github.nrshafi.kerf.tools.folderdiff.FolderDiffViewModel
import io.github.nrshafi.kerf.tools.formatter.FormatterScreen
import io.github.nrshafi.kerf.tools.formatter.FormatterViewModel
import io.github.nrshafi.kerf.tools.framegrab.FrameGrabScreen
import io.github.nrshafi.kerf.tools.framegrab.FrameGrabViewModel
import io.github.nrshafi.kerf.tools.img2pdf.ImagesToPdfScreen
import io.github.nrshafi.kerf.tools.img2pdf.ImagesToPdfViewModel
import io.github.nrshafi.kerf.tools.light.ui.LightScreen
import io.github.nrshafi.kerf.tools.light.ui.LightViewModel
import io.github.nrshafi.kerf.tools.md2pdf.MarkdownToPdfScreen
import io.github.nrshafi.kerf.tools.md2pdf.MarkdownToPdfViewModel
import io.github.nrshafi.kerf.tools.media.MediaScreen
import io.github.nrshafi.kerf.tools.media.MediaViewModel
import io.github.nrshafi.kerf.tools.neardupes.NearDuplicatesScreen
import io.github.nrshafi.kerf.tools.neardupes.NearDuplicatesViewModel
import io.github.nrshafi.kerf.tools.nomedia.NoMediaScreen
import io.github.nrshafi.kerf.tools.nomedia.NoMediaViewModel
import io.github.nrshafi.kerf.tools.pdfrender.PdfRenderScreen
import io.github.nrshafi.kerf.tools.pdfrender.PdfRenderViewModel
import io.github.nrshafi.kerf.tools.redact.RedactorScreen
import io.github.nrshafi.kerf.tools.redact.RedactorViewModel
import io.github.nrshafi.kerf.tools.regexlab.RegexLabScreen
import io.github.nrshafi.kerf.tools.regexlab.RegexLabViewModel
import io.github.nrshafi.kerf.tools.renamer.RenamerScreen
import io.github.nrshafi.kerf.tools.renamer.RenamerViewModel
import io.github.nrshafi.kerf.tools.sorter.SorterScreen
import io.github.nrshafi.kerf.tools.sorter.SorterViewModel
import io.github.nrshafi.kerf.tools.stitch.StitchScreen
import io.github.nrshafi.kerf.tools.stitch.StitchViewModel
import io.github.nrshafi.kerf.tools.sweeper.SweeperScreen
import io.github.nrshafi.kerf.tools.sweeper.SweeperViewModel
import io.github.nrshafi.kerf.tools.swipe.SwipeScreen
import io.github.nrshafi.kerf.tools.swipe.SwipeViewModel
import io.github.nrshafi.kerf.tools.textdiff.TextDiffScreen
import io.github.nrshafi.kerf.tools.textdiff.TextDiffViewModel
import io.github.nrshafi.kerf.tools.trash.TrashScreen
import io.github.nrshafi.kerf.tools.trash.TrashViewModel
import io.github.nrshafi.kerf.tools.treemap.TreemapScreen
import io.github.nrshafi.kerf.tools.treemap.TreemapViewModel
import io.github.nrshafi.kerf.tools.urlclean.UrlCleanerScreen
import io.github.nrshafi.kerf.tools.urlclean.UrlCleanerViewModel
import io.github.nrshafi.kerf.tools.vault.VaultScreen
import io.github.nrshafi.kerf.tools.vault.VaultViewModel
import io.github.nrshafi.kerf.tools.whatsapp.WhatsAppScreen
import io.github.nrshafi.kerf.tools.whatsapp.WhatsAppViewModel
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

private val kerfSavedStateConfig = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(HubRoute::class, HubRoute.serializer())
            subclass(SettingsRoute::class, SettingsRoute.serializer())
            subclass(TreemapRoute::class, TreemapRoute.serializer())
            subclass(SorterRoute::class, SorterRoute.serializer())
            subclass(MediaRoute::class, MediaRoute.serializer())
            subclass(CacheCleanerRoute::class, CacheCleanerRoute.serializer())
            subclass(TrashRoute::class, TrashRoute.serializer())
            subclass(DuplicatesRoute::class, DuplicatesRoute.serializer())
            subclass(WhatsAppRoute::class, WhatsAppRoute.serializer())
            subclass(SwipeRoute::class, SwipeRoute.serializer())
            subclass(UrlCleanerRoute::class, UrlCleanerRoute.serializer())
            subclass(VaultRoute::class, VaultRoute.serializer())
            subclass(SweeperRoute::class, SweeperRoute.serializer())
            subclass(ApkManagerRoute::class, ApkManagerRoute.serializer())
            subclass(RenamerRoute::class, RenamerRoute.serializer())
            subclass(ArchiveRoute::class, ArchiveRoute.serializer())
            subclass(ImagesToPdfRoute::class, ImagesToPdfRoute.serializer())
            subclass(PdfToPngRoute::class, PdfToPngRoute.serializer())
            subclass(RedactorRoute::class, RedactorRoute.serializer())
            subclass(ChecksumRoute::class, ChecksumRoute.serializer())
            subclass(FormatterRoute::class, FormatterRoute.serializer())
            subclass(CodecRoute::class, CodecRoute.serializer())
            subclass(AgeRadarRoute::class, AgeRadarRoute.serializer())
            subclass(NoMediaRoute::class, NoMediaRoute.serializer())
            subclass(FolderDiffRoute::class, FolderDiffRoute.serializer())
            subclass(NearDuplicatesRoute::class, NearDuplicatesRoute.serializer())
            subclass(StitchRoute::class, StitchRoute.serializer())
            subclass(FrameGrabRoute::class, FrameGrabRoute.serializer())
            subclass(MarkdownToPdfRoute::class, MarkdownToPdfRoute.serializer())
            subclass(TextDiffRoute::class, TextDiffRoute.serializer())
            subclass(RegexLabRoute::class, RegexLabRoute.serializer())
            subclass(AppInspectorRoute::class, AppInspectorRoute.serializer())
            subclass(CounterRoute::class, CounterRoute.serializer())
            subclass(LightRoute::class, LightRoute.serializer())
            subclass(AutoClickerRoute::class, AutoClickerRoute.serializer())
            subclass(DeviceInfoRoute::class, DeviceInfoRoute.serializer())
        }
    }
}

@Composable
fun KerfNavHost(
    appContainer: AppContainer,
    initialBackStack: List<NavKey>,
    pendingExternalNavigation: NavKey?,
    onExternalNavigationConsumed: () -> Unit,
) {
    val startArray = initialBackStack.ifEmpty { listOf(HubRoute) }.toTypedArray()
    val backStack = rememberNavBackStack(
        configuration = kerfSavedStateConfig,
        *startArray,
    )

    val context = LocalContext.current
    val navScope = rememberCoroutineScope()
    val resolveToolIdForRoute: (NavKey) -> String? = { route ->
        when (route) {
            is TreemapRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.TREEMAP
            is SorterRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.SORTER
            is MediaRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.MEDIA
            is CacheCleanerRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.CACHE
            is TrashRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.TRASH
            is DuplicatesRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.DUPLICATES
            is WhatsAppRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.WHATSAPP
            is SwipeRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.SWIPE
            is UrlCleanerRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.URL_CLEAN
            is VaultRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.VAULT
            is SweeperRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.SWEEPER
            is ApkManagerRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.APK_MANAGER
            is RenamerRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.RENAMER
            is ArchiveRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.ARCHIVE
            is ImagesToPdfRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.IMG_TO_PDF
            is PdfToPngRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.PDF_TO_PNG
            is RedactorRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.REDACTOR
            is ChecksumRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.CHECKSUM
            is FormatterRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.FORMATTER
            is CodecRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.CODEC
            is AgeRadarRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.AGE_RADAR
            is NoMediaRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.NOMEDIA
            is FolderDiffRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.FOLDER_DIFF
            is NearDuplicatesRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.NEAR_DUPES
            is StitchRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.STITCH
            is FrameGrabRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.FRAME_GRAB
            is MarkdownToPdfRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.MD_TO_PDF
            is TextDiffRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.TEXT_DIFF
            is RegexLabRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.REGEX_LAB
            is AppInspectorRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.APP_INSPECT
            is CounterRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.COUNTER
            is LightRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.LIGHT
            is AutoClickerRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.AUTO_CLICKER
            is DeviceInfoRoute -> io.github.nrshafi.kerf.core.plugin.ToolIds.DEVICE_INFO
            else -> null
        }
    }
    val reportShortcutForRoute: (NavKey) -> Unit = { route ->
        val toolId = resolveToolIdForRoute(route)
        if (toolId != null) {
            ShortcutSyncHelper.reportToolUsed(context, toolId)
            navScope.launch {
                val current = appContainer.preferencesRepository.readCurrentPreferences().recentToolIds
                appContainer.preferencesRepository.setRecentToolIds(
                    HubSearchEngine.recordRecentTool(current, toolId),
                )
            }
        }
    }

    LaunchedEffect(pendingExternalNavigation) {
        val route = pendingExternalNavigation ?: return@LaunchedEffect
        while (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
        reportShortcutForRoute(route)
        onExternalNavigationConsumed()
    }

    val navigateBack: () -> Unit = {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    val pushUnique: (NavKey) -> Unit = { route ->
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
        reportShortcutForRoute(route)
    }

    val dispatchHandoff: (ToolHandoff) -> Unit = { handoff ->
        pushUnique(ToolHandoffMapper.toRoute(handoff))
    }

    NavDisplay(
        backStack = backStack,
        onBack = navigateBack,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        transitionSpec = {
            slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            ) togetherWith slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        },
        popTransitionSpec = {
            slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            ) togetherWith slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
        },
        predictivePopTransitionSpec = { _ ->
            slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = tween(durationMillis = 240, easing = LinearEasing),
            ) togetherWith slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(durationMillis = 240, easing = LinearEasing),
            )
        },
        entryProvider = entryProvider {
            entry<HubRoute> {
                val vm: HubViewModel = viewModel(factory = appContainer.hubViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                HubScreen(
                    state = state,
                    onResume = vm::refreshStorageStats,
                    onToolClick = { tool -> pushUnique(tool.route) },
                    onStorageSummaryClick = { pushUnique(TreemapRoute()) },
                    onSettingsClick = { pushUnique(SettingsRoute) },
                    onToggleEditMode = vm::toggleEditMode,
                    onToggleCompactMode = vm::toggleCompactMode,
                    onMoveTool = vm::moveTool,
                    onToggleVisibility = vm::toggleToolVisibility,
                    onTogglePinStart = vm::togglePinnedStartTool,
                    onSelectCategory = vm::setSelectedCategory,
                    onSearchQueryChange = vm::setSearchQuery,
                )
            }
            entry<SettingsRoute> {
                val vm: SettingsViewModel = viewModel(factory = appContainer.settingsViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                SettingsScreen(
                    state = state,
                    onBack = navigateBack,
                    onThemeModeChange = vm::setThemeMode,
                    onDynamicColorChange = vm::setDynamicColorEnabled,
                    onOledBlackChange = vm::setOledBlackEnabled,
                    onAddExcludedFolder = vm::addExcludedFolder,
                    onRemoveExcludedFolder = vm::removeExcludedFolder,
                    onRefreshDiagnostics = vm::refreshDiagnostics,
                    onClearCrashLogs = vm::clearCrashLogs,
                    onOpenCacheCleaner = { pushUnique(CacheCleanerRoute) },
                    onOpenAutoClicker = { pushUnique(AutoClickerRoute()) },
                    onExportBackup = vm::exportBackupToUri,
                    onPreviewBackup = vm::previewBackupFromUri,
                    onDismissBackupPreview = vm::dismissBackupPreview,
                    onApplyBackup = vm::applyPendingBackup,
                    onBackupStatusShown = vm::clearBackupStatusMessage,
                    onRunSelfTest = vm::runHardwareSelfTest,
                )
            }
            entry<TreemapRoute> { route ->
                val vm: TreemapViewModel = viewModel(
                    key = "treemap_${route.initialFolderPath.hashCode()}",
                    factory = appContainer.treemapViewModelFactory(initialFolderPath = route.initialFolderPath),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                TreemapScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::startScan,
                    onCancelScan = vm::cancelScan,
                    onTabChange = vm::setActiveTab,
                    onSortOrderChange = vm::setSortOrder,
                    onSearchQueryChange = vm::setSearchQuery,
                    onDrillInto = vm::drillInto,
                    onJumpToBreadcrumb = vm::jumpToBreadcrumb,
                    onSelectFile = vm::selectFile,
                    onDismissFileDetail = vm::dismissFileDetail,
                    onRequestDelete = vm::requestDelete,
                    onDismissDelete = vm::dismissDeleteDialog,
                    onConfirmDelete = vm::confirmDelete,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<SorterRoute> { route ->
                val vm: SorterViewModel = viewModel(
                    key = "sorter_${route.autoPreview}",
                    factory = appContainer.sorterViewModelFactory(autoPreview = route.autoPreview),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                SorterScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onToggleDownloads = vm::toggleDownloadsSource,
                    onToggleScreenshots = vm::toggleScreenshotsSource,
                    onOpenAddSource = vm::openAddSourceDialog,
                    onDismissAddSource = vm::dismissAddSourceDialog,
                    onAddCustomSource = vm::addCustomSourceFromInput,
                    onToggleCustomSource = vm::toggleCustomSource,
                    onRemoveCustomSource = vm::removeCustomSource,
                    onOpenSettings = { pushUnique(SettingsRoute) },
                    onToggleRuleEnabled = vm::toggleRuleEnabled,
                    onToggleRuleYearMonth = vm::toggleRuleYearMonth,
                    onOpenAddRule = vm::openAddRuleDialog,
                    onDismissAddRule = vm::dismissAddRuleDialog,
                    onAddCustomRule = vm::addCustomRule,
                    onDeleteCustomRule = vm::deleteCustomRule,
                    onEditRule = vm::openRuleEditor,
                    onDismissRuleEditor = vm::dismissRuleEditor,
                    onSaveEditedRule = vm::saveEditedRule,
                    onResetRules = vm::resetRulesToDefaults,
                    onPreviewSort = vm::previewSort,
                    onDismissDryRun = vm::dismissDryRunSheet,
                    onTogglePlannedItem = vm::togglePlannedItem,
                    onSelectAllPlanned = vm::selectAllPlannedItems,
                    onApplySort = vm::applySort,
                    onOpenUndoSheet = vm::openUndoSheet,
                    onDismissUndoSheet = vm::dismissUndoSheet,
                    onUndoBatch = vm::undoBatch,
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<MediaRoute> { route ->
                val vm: MediaViewModel = viewModel(
                    key = "media_${route.sharedUris.hashCode()}_${route.initialMode}_${route.presetHint}",
                    factory = appContainer.mediaViewModelFactory(
                        sharedUris = route.sharedUris,
                        initialOpenExifEdit = route.initialMode == ToolHandoffMapper.MEDIA_MODE_EXIF_EDIT,
                        initialPresetHint = route.presetHint,
                    ),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                MediaScreen(
                    state = state,
                    onBack = navigateBack,
                    onRefreshPermissions = vm::refreshPermissions,
                    onFilesPicked = { uris -> vm.loadUris(uris, fromShareSheet = false) },
                    onRemoveInput = vm::removeInput,
                    onImageModeChange = vm::setImageMode,
                    onImageFormatChange = vm::setImageFormat,
                    onImageQualityChange = vm::setImageQuality,
                    onImageResizeChange = vm::setImageResizeCap,
                    onStripIccChange = vm::setStripIccProfile,
                    onExifSubModeChange = vm::setExifSubMode,
                    onUpdateExifDraft = vm::updateExifDraft,
                    onClearExifGps = vm::clearExifGps,
                    onUpdateBatchShiftSpec = vm::updateBatchShiftSpec,
                    onSetFixedBaseNow = vm::setFixedBaseToNow,
                    onVideoPresetChange = vm::setVideoAudioPreset,
                    onVideoResolutionChange = vm::setVideoResolutionCap,
                    onVideoTargetSizeChange = vm::setVideoTargetSizePreset,
                    onMuteVideoChange = vm::setMuteVideo,
                    onTrimRangeChange = vm::setTrimRange,
                    onResetTrim = vm::resetTrimRange,
                    onToneMapHdrChange = vm::setToneMapHdrToSdr,
                    onOverwriteChange = vm::setOverwriteOriginal,
                    onStartConversion = vm::startConversion,
                    onCancelConversion = vm::cancelConversion,
                    onRetrySmaller = vm::retrySmallerTarget,
                    onDone = vm::clearSummaryAndInputs,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<CacheCleanerRoute> {
                val vm: CacheCleanerViewModel = viewModel(factory = appContainer.cacheCleanerViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current
                CacheCleanerScreen(
                    state = state,
                    onBack = navigateBack,
                    onTabChange = vm::setActiveTab,
                    onRefreshShizuku = vm::refreshShizukuState,
                    onRequestShizukuPermission = vm::requestShizukuPermission,
                    onOpenShizukuApp = { vm.openShizukuApp(context) },
                    onTrimSystemCaches = vm::trimAllSystemCaches,
                    onScanPublicCaches = vm::scanPublicAppCaches,
                    onToggleAppSelection = vm::toggleAppSelection,
                    onSelectAll = vm::selectAll,
                    onSelectUninstalled = vm::selectUninstalledOnly,
                    onClearSelection = vm::clearSelection,
                    onSearchQueryChange = vm::setSearchQuery,
                    onRequestCleanSelected = vm::requestCleanSelected,
                    onDismissConfirmClean = vm::dismissConfirmCleanDialog,
                    onConfirmCleanSelected = vm::confirmCleanSelected,
                    onScanLeftovers = vm::scanLeftoverFolders,
                    onToggleLeftoverSelection = vm::toggleLeftoverSelection,
                    onClearLeftoverSelection = vm::clearLeftoverSelection,
                    onRequestCleanLeftovers = vm::requestCleanSelectedLeftovers,
                    onDismissConfirmLeftovers = vm::dismissConfirmLeftoversDialog,
                    onConfirmCleanLeftovers = vm::confirmCleanSelectedLeftovers,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<TrashRoute> {
                val vm: TrashViewModel = viewModel(factory = appContainer.trashViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                TrashScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRefresh = vm::refresh,
                    onToggleSelection = vm::toggleSelection,
                    onSelectAll = vm::selectAll,
                    onClearSelection = vm::clearSelection,
                    onRestoreOne = vm::restoreOne,
                    onRestoreSelected = vm::restoreSelected,
                    onRequestDeleteSelected = vm::requestPermanentDeleteSelected,
                    onDismissDeleteDialog = vm::dismissPermanentDeleteDialog,
                    onConfirmPermanentDelete = vm::confirmPermanentDelete,
                    onRequestEmptyTrash = vm::requestEmptyTrash,
                    onDismissEmptyTrashDialog = vm::dismissEmptyTrashDialog,
                    onConfirmEmptyTrash = vm::confirmEmptyTrash,
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<DuplicatesRoute> {
                val vm: DuplicatesViewModel = viewModel(factory = appContainer.duplicatesViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                DuplicatesScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::startScan,
                    onCancelScan = vm::cancelScan,
                    onToggleFile = vm::toggleFileSelection,
                    onSelectKeepOldest = vm::selectKeepOldest,
                    onSelectKeepNewest = vm::selectKeepNewest,
                    onClearSelection = vm::clearSelection,
                    onRequestMoveToTrash = vm::requestMoveToTrash,
                    onDismissConfirmTrash = vm::dismissConfirmTrashDialog,
                    onConfirmMoveToTrash = vm::confirmMoveToTrash,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<WhatsAppRoute> {
                val vm: WhatsAppViewModel = viewModel(factory = appContainer.whatsAppViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                WhatsAppScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::startScan,
                    onCancelScan = vm::cancelScan,
                    onAccountFilterChange = vm::setAccountFilter,
                    onTabChange = vm::setActiveTab,
                    onLargeVideoThresholdChange = vm::setLargeVideoMinMb,
                    onAgeBucketFilterChange = vm::setAgeBucketFilter,
                    onToggleItem = vm::toggleSelection,
                    onSelectVisible = vm::selectVisible,
                    onClearSelection = vm::clearSelection,
                    onRequestMoveToTrash = vm::requestMoveToTrash,
                    onDismissConfirmTrash = vm::dismissConfirmTrashDialog,
                    onConfirmMoveToTrash = vm::confirmMoveToTrash,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<SwipeRoute> {
                val vm: SwipeViewModel = viewModel(factory = appContainer.swipeViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                SwipeScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::rescan,
                    onSelectPreset = vm::selectPreset,
                    onDismissCustomFolderDialog = vm::dismissCustomFolderDialog,
                    onApplyCustomFolder = vm::applyCustomFolder,
                    onSwipeLeftTrash = vm::swipeLeftTrash,
                    onSwipeRightKeep = vm::swipeRightKeep,
                    onUndo = vm::undoLast,
                    onOpenSummary = vm::openSummary,
                    onCloseSummary = vm::closeSummary,
                    onUnmarkFromSummary = vm::unmarkFromSummary,
                    onConfirmMoveToTrash = vm::confirmMoveStagedToTrash,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<UrlCleanerRoute> { route ->
                val vm: UrlCleanerViewModel = viewModel(
                    key = "url_clean_${route.sharedText.hashCode()}",
                    factory = appContainer.urlCleanerViewModelFactory(sharedText = route.sharedText),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                UrlCleanerScreen(
                    state = state,
                    onBack = navigateBack,
                    onInputChanged = vm::onInputChanged,
                    onClearInput = vm::clearInput,
                    onShareLinkOnlyChange = vm::setShareLinkOnly,
                    onStripAllParamsChange = vm::setStripAllParams,
                    onToggleManualRemoveKey = vm::toggleManualRemoveKey,
                    onResetManualRemovals = vm::resetManualRemovals,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<VaultRoute> {
                val vm: VaultViewModel = viewModel(factory = appContainer.vaultViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                VaultScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onTabChange = vm::setActiveTab,
                    onSourcePicked = vm::onSourcePicked,
                    onMoveOriginalChange = vm::setMoveOriginalToTrash,
                    onLockToVaultFolder = vm::lockSelectedToVaultFolder,
                    onLockToSafUri = vm::lockSelectedToSafUri,
                    onUnlockToFolder = vm::unlockToFolder,
                    onUnlockToSafUri = vm::unlockToSafUri,
                    onRequestTrashEntry = vm::requestTrashEntry,
                    onDismissTrashDialog = vm::dismissTrashDialog,
                    onConfirmTrashEntry = vm::confirmTrashEntry,
                    onRefreshEntries = vm::refreshEntries,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<SweeperRoute> {
                val vm: SweeperViewModel = viewModel(factory = appContainer.sweeperViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                SweeperScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::startScan,
                    onCancelScan = vm::cancelScan,
                    onTabChange = vm::setActiveTab,
                    onToggleSelection = vm::toggleSelection,
                    onSelectVisible = vm::selectVisible,
                    onClearSelection = vm::clearSelection,
                    onRequestMoveToTrash = vm::requestMoveToTrash,
                    onDismissConfirm = vm::dismissConfirmDialog,
                    onConfirmMoveToTrash = vm::confirmMoveToTrash,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<ApkManagerRoute> {
                val vm: ApkManagerViewModel = viewModel(factory = appContainer.apkManagerViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                ApkManagerScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onTabChange = vm::setActiveTab,
                    onRescanLocal = vm::scanLocalApks,
                    onLocalFilterChange = vm::setLocalFilter,
                    onToggleLocalSelection = vm::toggleLocalSelection,
                    onSelectStaleInstalled = vm::selectStaleAndInstalled,
                    onClearLocalSelection = vm::clearLocalSelection,
                    onRequestTrashSelected = vm::requestTrashSelected,
                    onDismissTrashDialog = vm::dismissTrashDialog,
                    onConfirmTrashSelected = vm::confirmTrashSelected,
                    onSearchQueryChange = vm::setSearchQuery,
                    onToggleSystemApps = vm::toggleShowSystemApps,
                    onExportApp = vm::exportApp,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<RenamerRoute> {
                val vm: RenamerViewModel = viewModel(factory = appContainer.renamerViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                RenamerScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onSelectPreset = vm::selectFolderPreset,
                    onSelectFolderUri = vm::selectFolderFromUri,
                    onUpdateConfig = vm::updateConfig,
                    onApplyRenames = vm::applyRenames,
                    onOpenUndoSheet = vm::openUndoSheet,
                    onDismissUndoSheet = vm::dismissUndoSheet,
                    onUndoBatch = vm::undoBatch,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<ArchiveRoute> {
                val vm: ArchiveViewModel = viewModel(factory = appContainer.archiveViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                ArchiveScreen(
                    state = state,
                    onBack = navigateBack,
                    onTabChange = vm::setActiveTab,
                    onPickZip = vm::loadZipForInspection,
                    onSearchQueryChange = vm::setEntrySearchQuery,
                    onToggleEntry = vm::toggleEntrySelection,
                    onClearEntries = vm::clearEntrySelection,
                    onExtract = vm::extractArchive,
                    onAddSources = vm::addCreateSources,
                    onRemoveSource = vm::removeCreateSource,
                    onOutputNameChange = vm::setOutputArchiveName,
                    onStoreOnlyChange = vm::setStoreOnly,
                    onCreateZip = vm::createZipToDefaultFolder,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<ImagesToPdfRoute> { route ->
                val vm: ImagesToPdfViewModel = viewModel(
                    key = "img2pdf_${route.initialUris.hashCode()}",
                    factory = appContainer.imagesToPdfViewModelFactory(initialUris = route.initialUris),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                ImagesToPdfScreen(
                    state = state,
                    onBack = navigateBack,
                    onAddImages = vm::addImages,
                    onMoveImage = vm::moveImage,
                    onRemoveImage = vm::removeImage,
                    onPagePresetChange = vm::setPagePreset,
                    onMarginPresetChange = vm::setMarginPreset,
                    onQualityChange = vm::setJpegQuality,
                    onOutputNameChange = vm::setOutputFileName,
                    onBuildPdf = vm::buildPdf,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<PdfToPngRoute> {
                val vm: PdfRenderViewModel = viewModel(factory = appContainer.pdfRenderViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                PdfRenderScreen(
                    state = state,
                    onBack = navigateBack,
                    onPickPdf = vm::loadPdf,
                    onRangeChange = vm::setPageRangeSpec,
                    onScaleChange = vm::setScale,
                    onRender = vm::renderPages,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<RedactorRoute> { route ->
                val vm: RedactorViewModel = viewModel(
                    key = "redact_${route.initialUri.hashCode()}",
                    factory = appContainer.redactorViewModelFactory(initialUri = route.initialUri),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                RedactorScreen(
                    state = state,
                    onBack = navigateBack,
                    onPickImage = vm::loadImage,
                    onStyleChange = vm::setStyle,
                    onAddBox = vm::addBox,
                    onUndoBox = vm::undoBox,
                    onClearBoxes = vm::clearBoxes,
                    onExport = vm::exportRedacted,
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<ChecksumRoute> { route ->
                val vm: ChecksumViewModel = viewModel(
                    key = "checksum_${route.initialPathOrUri.hashCode()}",
                    factory = appContainer.checksumViewModelFactory(initialPathOrUri = route.initialPathOrUri),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                ChecksumScreen(
                    state = state,
                    onBack = navigateBack,
                    onPickFile = vm::inspectUri,
                    onExpectedHashChange = vm::onExpectedHashChanged,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<FormatterRoute> {
                val vm: FormatterViewModel = viewModel(factory = appContainer.formatterViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                FormatterScreen(
                    state = state,
                    onBack = navigateBack,
                    onFormatChange = vm::setFormat,
                    onInputChange = vm::onInputChanged,
                    onLoadFile = vm::loadFromUri,
                    onFormatPretty = vm::formatPretty,
                    onMinify = vm::minify,
                    onCsvToJson = vm::convertCsvToJson,
                    onClear = vm::clear,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<CodecRoute> {
                val vm: CodecViewModel = viewModel(factory = appContainer.codecViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                CodecScreen(
                    state = state,
                    onBack = navigateBack,
                    onTabChange = vm::setTab,
                    onInputChange = vm::onInputChanged,
                    onToggleDecode = vm::toggleDecodeMode,
                    onToggleBase64UrlSafe = vm::toggleBase64UrlSafe,
                    onToggleBase64NoPadding = vm::toggleBase64NoPadding,
                    onToggleUrlPlus = vm::toggleUrlPlusForSpace,
                    onToggleHexSpaced = vm::toggleHexSpacedUppercase,
                    onSwap = vm::swapInputAndOutput,
                    onClear = vm::clear,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<AgeRadarRoute> {
                val vm: AgeRadarViewModel = viewModel(factory = appContainer.ageRadarViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                AgeRadarScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::startScan,
                    onCancelScan = vm::cancelScan,
                    onMinSizeMbChange = vm::setMinSizeMb,
                    onMinAgeDaysChange = vm::setMinAgeDays,
                    onCategoryChange = vm::setCategoryFilter,
                    onSortChange = vm::setSortOrder,
                    onToggleSelection = vm::toggleSelection,
                    onSelectVisible = vm::selectVisible,
                    onClearSelection = vm::clearSelection,
                    onRequestMoveToTrash = vm::requestMoveToTrash,
                    onDismissConfirm = vm::dismissConfirmDialog,
                    onConfirmMoveToTrash = vm::confirmMoveToTrash,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<NoMediaRoute> {
                val vm: NoMediaViewModel = viewModel(factory = appContainer.noMediaViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                NoMediaScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::startScan,
                    onFilterChange = vm::setFilter,
                    onSearchQueryChange = vm::setSearchQuery,
                    onToggleFolder = vm::toggleFolder,
                    onHideFolderUri = vm::hidePickedTreeUri,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<FolderDiffRoute> {
                val vm: FolderDiffViewModel = viewModel(factory = appContainer.folderDiffViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                FolderDiffScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onLeftPreset = vm::setLeftPreset,
                    onRightPreset = vm::setRightPreset,
                    onLeftTreeUri = vm::setLeftTreeUri,
                    onRightTreeUri = vm::setRightTreeUri,
                    onSwapFolders = vm::swapFolders,
                    onModeChange = vm::setMode,
                    onCompare = vm::compare,
                    onTabChange = vm::setActiveTab,
                    onSearchQueryChange = vm::setSearchQuery,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<NearDuplicatesRoute> {
                val vm: NearDuplicatesViewModel = viewModel(factory = appContainer.nearDuplicatesViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                NearDuplicatesScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::onResumeCheckPermission,
                    onRescan = vm::startScan,
                    onCancelScan = vm::cancelScan,
                    onPresetChange = vm::setPreset,
                    onSensitivityChange = vm::setSensitivity,
                    onTogglePhoto = vm::togglePhoto,
                    onSelectKeepBest = vm::selectKeepBest,
                    onSelectKeepNewest = vm::selectKeepNewest,
                    onClearSelection = vm::clearSelection,
                    onRequestMoveToTrash = vm::requestMoveToTrash,
                    onDismissConfirm = vm::dismissConfirmDialog,
                    onConfirmMoveToTrash = vm::confirmMoveToTrash,
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<StitchRoute> {
                val vm: StitchViewModel = viewModel(factory = appContainer.stitchViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                StitchScreen(
                    state = state,
                    onBack = navigateBack,
                    onAddImages = vm::addImages,
                    onMoveItem = vm::moveItem,
                    onRemoveItem = vm::removeItem,
                    onClearAll = vm::clearAll,
                    onDirectionChange = vm::setDirection,
                    onFormatChange = vm::setFormat,
                    onBackgroundChange = vm::setBackground,
                    onGapChange = vm::setGapPx,
                    onPaddingChange = vm::setPaddingPx,
                    onStitch = vm::stitch,
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<FrameGrabRoute> {
                val vm: FrameGrabViewModel = viewModel(factory = appContainer.frameGrabViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                FrameGrabScreen(
                    state = state,
                    onBack = navigateBack,
                    onPickVideo = vm::loadVideo,
                    onSeekTo = vm::seekTo,
                    onNudgeBy = vm::nudgeBy,
                    onExportFrame = vm::exportCurrentFrame,
                    onStatusMessageShown = vm::clearStatusMessage,
                    onHandoff = dispatchHandoff,
                )
            }
            entry<MarkdownToPdfRoute> {
                val vm: MarkdownToPdfViewModel = viewModel(factory = appContainer.markdownToPdfViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                MarkdownToPdfScreen(
                    state = state,
                    onBack = navigateBack,
                    onMarkdownChange = vm::onMarkdownChanged,
                    onFileNameChange = vm::onFileNameStemChanged,
                    onPageSizeChange = vm::setPageSize,
                    onFontScaleChange = vm::setFontScale,
                    onPreviewModeChange = vm::setPreviewMode,
                    onLoadFile = vm::loadFromUri,
                    onExportPdf = vm::exportPdf,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<TextDiffRoute> {
                val vm: TextDiffViewModel = viewModel(factory = appContainer.textDiffViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                TextDiffScreen(
                    state = state,
                    onBack = navigateBack,
                    onOriginalChange = vm::onOriginalChanged,
                    onModifiedChange = vm::onModifiedChanged,
                    onLoadOriginal = { uri -> vm.loadFileInto(uri, isOriginal = true) },
                    onLoadModified = { uri -> vm.loadFileInto(uri, isOriginal = false) },
                    onSwap = vm::swapInputs,
                    onToggleIgnoreCase = vm::toggleIgnoreCase,
                    onToggleIgnoreWhitespace = vm::toggleIgnoreWhitespace,
                    onToggleChangesOnly = vm::toggleChangesOnly,
                    onClear = vm::clearAll,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<RegexLabRoute> {
                val vm: RegexLabViewModel = viewModel(factory = appContainer.regexLabViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                RegexLabScreen(
                    state = state,
                    onBack = navigateBack,
                    onPatternChange = vm::onPatternChanged,
                    onSampleTextChange = vm::onSampleTextChanged,
                    onReplacementChange = vm::onReplacementChanged,
                    onToggleShowReplace = vm::toggleShowReplace,
                    onToggleIgnoreCase = vm::toggleIgnoreCase,
                    onToggleMultiline = vm::toggleMultiline,
                    onToggleDotAll = vm::toggleDotAll,
                    onApplyPreset = vm::applyPreset,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<AppInspectorRoute> { route ->
                val vm: AppInspectorViewModel = viewModel(
                    key = "appinspect_${route.initialPackageName.hashCode()}",
                    factory = appContainer.appInspectorViewModelFactory(initialPackageName = route.initialPackageName),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                AppInspectorScreen(
                    state = state,
                    onBack = navigateBack,
                    onSearchQueryChange = vm::onSearchQueryChanged,
                    onToggleSystemApps = vm::toggleSystemApps,
                    onOpenPackage = vm::openPackage,
                    onCloseDetail = vm::closeDetail,
                    onTabChange = vm::setActiveTab,
                    onToggleExportedOnly = vm::toggleExportedOnly,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<CounterRoute> { route ->
                val vm: CounterViewModel = viewModel(
                    key = "counter_${route.initialCounterId.orEmpty()}",
                    factory = appContainer.counterViewModelFactory(initialCounterId = route.initialCounterId),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                CounterScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::checkAutoResetsOnResume,
                    onModeChange = vm::setMode,
                    onSelectTag = vm::setSelectedTag,
                    onToggleBoardColumns = vm::toggleBoardColumns,
                    onSelectCounterForFocus = vm::selectCounterForFocus,
                    onSelectActiveCounter = vm::selectActiveCounter,
                    onStepCounter = vm::stepCounter,
                    onStepActiveBySign = vm::stepActiveBySign,
                    onToggleLock = vm::toggleLock,
                    onResetCounter = vm::resetCounter,
                    onUndoSnackbarAction = vm::undoLastResetOrAction,
                    onUndo = vm::undo,
                    onRedo = vm::redo,
                    onMoveCounter = vm::moveCounter,
                    onOpenNewDialog = vm::openNewCounterDialog,
                    onOpenEditDialog = vm::openEditCounterDialog,
                    onUpdateDraft = vm::updateDraft,
                    onDismissEditDialog = vm::dismissEditDialog,
                    onSaveEditDialog = vm::saveEditDraft,
                    onDuplicateCounter = vm::duplicateCounter,
                    onDeleteCounter = vm::deleteCounter,
                    onToggleVolumeKeys = vm::toggleVolumeKeys,
                    onToggleHaptics = vm::toggleHaptics,
                    onToggleKeepScreenOn = vm::toggleKeepScreenOn,
                    onSetImmersiveTapMode = vm::setImmersiveTapMode,
                    onSetShowDetailSheet = vm::setShowDetailSheet,
                    onSetShow30DayChart = vm::setShow30DayChart,
                    onComputeStats = vm::computeStats,
                    onExportToUri = vm::exportToUri,
                    onImportFromUri = vm::previewImportFromUri,
                    onDismissPendingImport = vm::dismissPendingImport,
                    onApplyPendingImport = vm::applyPendingImport,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<LightRoute> { route ->
                val vm: LightViewModel = viewModel(
                    key = "light_${route.launchFullScreen}",
                    factory = appContainer.lightViewModelFactory(launchFullScreen = route.launchFullScreen),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                LightScreen(
                    state = state,
                    onBack = navigateBack,
                    onModeChange = vm::setMode,
                    onToggleTorch = vm::toggleTorch,
                    onLedStrengthChange = vm::setLedStrength,
                    onScreenKelvinChange = vm::setScreenKelvin,
                    onScreenColorChange = vm::setScreenColor,
                    onScreenBrightnessChange = vm::setScreenBrightness,
                    onNudgeScreenBrightness = vm::nudgeScreenBrightness,
                    onCyclePreset = vm::cycleScreenPreset,
                    onScreenAmbientChange = vm::setScreenAmbientMode,
                    onOpenFullScreen = vm::openFullScreenLight,
                    onCloseFullScreen = vm::closeFullScreenLight,
                    onSaveFavoriteSwatch = vm::saveFavoriteSwatch,
                    onRemoveFavoriteSwatch = vm::removeFavoriteSwatch,
                    onStrobeBpmChange = vm::setStrobeBpm,
                    onStrobeHzChange = vm::setStrobeHz,
                    onStrobeDutyChange = vm::setStrobeDuty,
                    onMorseTextChange = vm::setMorseText,
                    onMorseWpmChange = vm::setMorseWpm,
                    onToggleMorseLoop = vm::toggleMorseLoop,
                    onToggleRouteLed = vm::toggleRouteLed,
                    onToggleRouteScreen = vm::toggleRouteScreen,
                    onToggleRouteHaptic = vm::toggleRouteHaptic,
                    onRequestStartStrobe = vm::requestStartStrobe,
                    onConfirmPhotosensitive = vm::confirmPhotosensitiveWarning,
                    onDismissPhotosensitive = vm::dismissPhotosensitiveDialog,
                    onStartSos = vm::startSosMorse,
                    onToggleCustomMorse = vm::toggleCustomMorse,
                    onToggleSoftBeacon = vm::toggleSoftBeacon,
                    onStopSignal = vm::stopSignal,
                    onAutoOffMinutesChange = vm::setAutoOffMinutes,
                    onBatteryGuardChange = vm::setBatteryGuardPercent,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<AutoClickerRoute> { route ->
                val vm: AutoClickerViewModel = viewModel(
                    key = "autoclicker_${route.autoStartOverlay}",
                    factory = appContainer.autoClickerViewModelFactory(autoStart = route.autoStartOverlay),
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                AutoClickerScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::refreshStatus,
                    onRequestShizukuPermission = vm::requestShizukuPermission,
                    onOpenShizukuApp = vm::openShizukuApp,
                    onStartProfile = vm::startProfile,
                    onQuickSingleTarget = vm::quickSingleTargetStart,
                    onTogglePlayPause = vm::togglePlayPause,
                    onStopExecution = vm::stopExecution,
                    onCreateProfile = vm::createProfile,
                    onCreateFromTemplate = vm::createFromTemplate,
                    onOpenEditor = vm::openEditor,
                    onCloseEditor = vm::closeEditor,
                    onSelectStep = vm::selectStep,
                    onSetTargetApp = vm::setTargetApp,
                    onLoadInstalledApps = vm::loadInstalledAppsIfNeeded,
                    onDuplicateProfile = vm::duplicateProfile,
                    onDeleteProfile = vm::deleteProfile,
                    onUpdateProfile = vm::updateEditingProfile,
                    onAddStep = vm::addStepToEditing,
                    onAddStepAt = vm::addStepAt,
                    onUpdateStep = vm::updateStep,
                    onUpdateStepHandle = vm::updateStepHandle,
                    onNudgeSelectedStep = vm::nudgeSelectedStep,
                    onMoveStep = vm::moveStep,
                    onDeleteStep = vm::deleteStep,
                    onUpdateHumanization = vm::updateHumanization,
                    onSetStopCondition = vm::setStopCondition,
                    onCaptureBackdrop = vm::captureBackdropWithShizuku,
                    onImportBackdrop = vm::importBackdropFromUri,
                    onClearBackdrop = vm::clearBackdrop,
                    onExportProfile = vm::exportProfileToUri,
                    onImportProfile = vm::importProfileFromUri,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
            entry<DeviceInfoRoute> {
                val vm: DeviceInfoViewModel = viewModel(factory = appContainer.deviceInfoViewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                DeviceInfoScreen(
                    state = state,
                    onBack = navigateBack,
                    onResume = vm::startLivePolling,
                    onPause = vm::stopLivePolling,
                    onBatteryChanged = vm::onBatteryChanged,
                    onSelectSection = vm::setSelectedSection,
                    onToggleSensorMonitor = vm::toggleSensorMonitor,
                    onSensorReading = vm::updateSensorReading,
                    onRefresh = vm::loadSnapshot,
                    onShowMessage = vm::showMessage,
                    onStatusMessageShown = vm::clearStatusMessage,
                )
            }
        },
    )
}
