package io.github.nrshafi.kerf.tools.sorter

import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.ExclusionRegistry
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.SafTreePathResolver
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.nio.file.Paths

class SorterViewModel(
    private val autoPreviewOnLaunch: Boolean,
    private val rulesStore: SorterRulesStore,
    private val undoJournalStore: UndoJournalStore,
    private val planner: SortPlanner,
    private val executor: SortExecutor,
    private val preferencesRepository: AppPreferencesRepository,
    private val exclusionRegistry: ExclusionRegistry,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SorterUiState(
            hasAllFilesAccess = StoragePermissionHelper.hasAllFilesAccess(),
            excludedFolders = exclusionRegistry.currentPaths(),
        ),
    )
    val uiState: StateFlow<SorterUiState> = _uiState.asStateFlow()

    private var didAutoPreview = false

    init {
        loadInitialState()
        viewModelScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                exclusionRegistry.update(prefs.excludedFolderPaths)
                _uiState.update { it.copy(excludedFolders = exclusionRegistry.currentPaths()) }
            }
        }
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val (config, batches) = withContext(dispatchers.io) {
                rulesStore.load() to undoJournalStore.load().batches
            }
            val hasAccess = StoragePermissionHelper.hasAllFilesAccess()
            _uiState.update {
                it.copy(
                    hasAllFilesAccess = hasAccess,
                    config = config,
                    undoBatches = batches,
                )
            }
            if (autoPreviewOnLaunch && hasAccess && !didAutoPreview) {
                didAutoPreview = true
                previewSort()
            }
        }
    }

    fun onResumeCheckPermission() {
        val hasAccess = StoragePermissionHelper.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = hasAccess) }
        if (autoPreviewOnLaunch && hasAccess && !didAutoPreview) {
            didAutoPreview = true
            previewSort()
        }
    }

    fun toggleDownloadsSource(enabled: Boolean) {
        updateConfig { it.copy(downloadsEnabled = enabled) }
    }

    fun toggleScreenshotsSource(enabled: Boolean) {
        updateConfig { it.copy(screenshotsEnabled = enabled) }
    }

    fun openAddSourceDialog() {
        _uiState.update { it.copy(showAddSourceDialog = true) }
    }

    fun dismissAddSourceDialog() {
        _uiState.update { it.copy(showAddSourceDialog = false) }
    }

    fun addCustomSourceFromInput(rawInput: String) {
        val externalRoot = Environment.getExternalStorageDirectory().toPath()
        val resolved = SafTreePathResolver.resolveUserFolderInput(rawInput, externalRoot)
        if (resolved == null) {
            _uiState.update {
                it.copy(statusMessage = "Enter a valid folder inside internal storage (e.g. Documents/Inbox)")
            }
            return
        }
        val normPath = Paths.get(resolved).toAbsolutePath().normalize()
        if (TrashManager.isInsideTrash(normPath)) {
            _uiState.update { it.copy(statusMessage = "Cannot add Kerf Trash as a sort folder") }
            return
        }
        val normString = normPath.toString()
        val defaults = defaultSourceRoots().values.map { it.toAbsolutePath().normalize().toString() }.toSet()
        if (normString in defaults || _uiState.value.config.customSources.any { it.path == normString }) {
            _uiState.update {
                it.copy(showAddSourceDialog = false, statusMessage = "That folder is already watched")
            }
            return
        }
        val label = normPath.fileName?.toString().orEmpty().ifBlank { "Custom" }
        val newSource = CustomSortSource(
            id = "src_${System.currentTimeMillis()}",
            label = label,
            path = normString,
            enabled = true,
        )
        updateConfig { cfg -> cfg.copy(customSources = cfg.customSources + newSource) }
        _uiState.update {
            it.copy(showAddSourceDialog = false, statusMessage = "Added folder \"$label\"")
        }
    }

    fun toggleCustomSource(id: String, enabled: Boolean) {
        updateConfig { cfg ->
            cfg.copy(
                customSources = cfg.customSources.map {
                    if (it.id == id) it.copy(enabled = enabled) else it
                },
            )
        }
    }

    fun removeCustomSource(id: String) {
        updateConfig { cfg -> cfg.copy(customSources = cfg.customSources.filterNot { it.id == id }) }
        _uiState.update { it.copy(statusMessage = "Custom folder removed") }
    }

    fun toggleRuleEnabled(ruleId: String) {
        updateConfig { cfg ->
            cfg.copy(rules = cfg.rules.map { if (it.id == ruleId) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun toggleRuleYearMonth(ruleId: String) {
        updateConfig { cfg ->
            cfg.copy(
                rules = cfg.rules.map {
                    if (it.id == ruleId) it.copy(groupByYearMonth = !it.groupByYearMonth) else it
                },
            )
        }
    }

    fun openRuleEditor(rule: SortRule) {
        _uiState.update { it.copy(editingRule = rule) }
    }

    fun dismissRuleEditor() {
        _uiState.update { it.copy(editingRule = null) }
    }

    fun openAddRuleDialog() {
        _uiState.update { it.copy(showAddRuleDialog = true) }
    }

    fun dismissAddRuleDialog() {
        _uiState.update { it.copy(showAddRuleDialog = false) }
    }

    fun addCustomRule(
        name: String,
        source: SortSourceId,
        rawExtensions: String,
        nameContains: String,
        subfolder: String,
        groupByYearMonth: Boolean,
    ) {
        val cleanName = name.trim()
        val parsedExtensions = parseExtensions(rawExtensions)
        val cleanPattern = nameContains.trim()
        val cleanSubfolder = sanitizeSubfolder(subfolder)
        if (cleanName.isBlank() || (parsedExtensions.isEmpty() && cleanPattern.isEmpty())) {
            _uiState.update { it.copy(statusMessage = "Provide a name and at least one extension or filename keyword") }
            return
        }
        val finalSubfolder = if (source == SortSourceId.DOWNLOADS && cleanSubfolder.isBlank()) {
            cleanName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "Custom" }
        } else {
            cleanSubfolder
        }
        val newRule = SortRule(
            id = "custom_${System.currentTimeMillis()}",
            name = cleanName,
            source = source,
            extensions = parsedExtensions,
            destinationSubfolder = finalSubfolder,
            enabled = true,
            groupByYearMonth = groupByYearMonth,
            nameContains = cleanPattern,
        )
        updateConfig { cfg -> cfg.copy(rules = listOf(newRule) + cfg.rules) }
        _uiState.update { it.copy(showAddRuleDialog = false, statusMessage = "Added rule \"$cleanName\"") }
    }

    fun deleteCustomRule(ruleId: String) {
        if (!ruleId.startsWith("custom_")) return
        updateConfig { cfg -> cfg.copy(rules = cfg.rules.filterNot { it.id == ruleId }) }
        _uiState.update { it.copy(statusMessage = "Custom rule deleted") }
    }

    fun saveEditedRule(ruleId: String, rawExtensions: String, nameContains: String, subfolder: String) {
        val parsedExtensions = parseExtensions(rawExtensions)
        val cleanPattern = nameContains.trim()
        val sanitizedSubfolder = sanitizeSubfolder(subfolder)
        updateConfig { cfg ->
            cfg.copy(
                rules = cfg.rules.map { rule ->
                    if (rule.id == ruleId) {
                        val effectiveExts = if (parsedExtensions.isEmpty() && cleanPattern.isEmpty()) {
                            rule.extensions
                        } else {
                            parsedExtensions
                        }
                        rule.copy(
                            extensions = effectiveExts,
                            nameContains = cleanPattern,
                            destinationSubfolder = if (rule.source == SortSourceId.DOWNLOADS && sanitizedSubfolder.isBlank()) {
                                rule.destinationSubfolder
                            } else {
                                sanitizedSubfolder
                            },
                        )
                    } else {
                        rule
                    }
                },
            )
        }
        _uiState.update { it.copy(editingRule = null) }
    }

    fun resetRulesToDefaults() {
        updateConfig { cfg -> SorterConfig(customSources = cfg.customSources) }
        _uiState.update { it.copy(statusMessage = "Rules reset to defaults") }
    }

    fun previewSort() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.update { it.copy(hasAllFilesAccess = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, statusMessage = null) }
            val plan = withContext(dispatchers.io) {
                planner.plan(defaultSourceRoots(), _uiState.value.config)
            }
            _uiState.update {
                it.copy(
                    isWorking = false,
                    activePlan = plan,
                    showDryRunSheet = true,
                )
            }
        }
    }

    fun dismissDryRunSheet() {
        _uiState.update { it.copy(showDryRunSheet = false) }
    }

    fun togglePlannedItem(id: String) {
        _uiState.update { state ->
            val plan = state.activePlan ?: return@update state
            val updated = plan.items.map { item ->
                if (item.id == id) item.copy(included = !item.included) else item
            }
            state.copy(activePlan = plan.copy(items = updated))
        }
    }

    fun selectAllPlannedItems(included: Boolean) {
        _uiState.update { state ->
            val plan = state.activePlan ?: return@update state
            state.copy(activePlan = plan.copy(items = plan.items.map { it.copy(included = included) }))
        }
    }

    private fun parseExtensions(raw: String): List<String> = raw
        .split(',', ' ', ';')
        .map { it.trim().trimStart('.').lowercase() }
        .filter { it.isNotEmpty() && it.all { ch -> ch.isLetterOrDigit() } }
        .distinct()

    private fun sanitizeSubfolder(raw: String): String = raw
        .trim()
        .trim('/', '\\')
        .replace("..", "")
        .replace('\\', '/')

    fun applySort() {
        val plan = _uiState.value.activePlan ?: return
        if (plan.selectedItems.isEmpty()) {
            _uiState.update { it.copy(showDryRunSheet = false, statusMessage = "No files selected to sort") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, showDryRunSheet = false) }
            val (outcome, batches) = withContext(dispatchers.io) {
                val res = executor.execute(plan)
                res to undoJournalStore.load().batches
            }
            val msg = buildString {
                append("Moved ${outcome.movedCount} file(s) (${ByteFormatter.formatDecimal(outcome.totalBytes)})")
                if (outcome.failedCount > 0) append(" · ${outcome.failedCount} failed")
            }
            _uiState.update {
                it.copy(
                    isWorking = false,
                    activePlan = null,
                    undoBatches = batches,
                    statusMessage = msg,
                )
            }
        }
    }

    fun openUndoSheet() {
        viewModelScope.launch {
            val batches = withContext(dispatchers.io) { undoJournalStore.load().batches }
            _uiState.update { it.copy(undoBatches = batches, showUndoSheet = true) }
        }
    }

    fun dismissUndoSheet() {
        _uiState.update { it.copy(showUndoSheet = false) }
    }

    fun undoBatch(batchId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true) }
            val (outcome, batches) = withContext(dispatchers.io) {
                val res = executor.undoBatch(batchId)
                res to undoJournalStore.load().batches
            }
            val msg = buildString {
                append("Restored ${outcome.restoredCount} file(s)")
                if (outcome.renamedCount > 0) append(" · ${outcome.renamedCount} renamed to avoid overwrite")
                if (outcome.skippedMissingCount > 0) append(" · ${outcome.skippedMissingCount} missing")
                if (outcome.failedCount > 0) append(" · ${outcome.failedCount} failed")
            }
            _uiState.update {
                it.copy(
                    isWorking = false,
                    undoBatches = batches,
                    statusMessage = msg,
                )
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun updateConfig(transform: (SorterConfig) -> SorterConfig) {
        val updated = transform(_uiState.value.config)
        _uiState.update { it.copy(config = updated) }
        viewModelScope.launch {
            withContext(dispatchers.io) { rulesStore.save(updated) }
        }
    }

    private fun defaultSourceRoots(): Map<SortSourceId, Path> {
        val external = Environment.getExternalStorageDirectory().toPath()
        return linkedMapOf(
            SortSourceId.DOWNLOADS to external.resolve("Download"),
            SortSourceId.SCREENSHOTS to external.resolve("Pictures").resolve("Screenshots"),
        )
    }

    class Factory(
        private val autoPreviewOnLaunch: Boolean,
        private val rulesPath: Path,
        private val undoJournalPath: Path,
        private val mediaScanHelper: MediaScanHelper,
        private val preferencesRepository: AppPreferencesRepository,
        private val exclusionRegistry: ExclusionRegistry,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val rulesStore = SorterRulesStore(rulesPath)
            val undoStore = UndoJournalStore(undoJournalPath)
            return SorterViewModel(
                autoPreviewOnLaunch = autoPreviewOnLaunch,
                rulesStore = rulesStore,
                undoJournalStore = undoStore,
                planner = SortPlanner(isPathExcluded = exclusionRegistry::isExcluded),
                executor = SortExecutor(undoStore, mediaScanHelper),
                preferencesRepository = preferencesRepository,
                exclusionRegistry = exclusionRegistry,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
