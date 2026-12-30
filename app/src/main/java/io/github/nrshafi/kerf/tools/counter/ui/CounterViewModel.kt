package io.github.nrshafi.kerf.tools.counter.ui

import android.app.Application
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.tools.counter.data.CounterRepository
import io.github.nrshafi.kerf.tools.counter.domain.AutoResetPeriod
import io.github.nrshafi.kerf.tools.counter.domain.CounterAnalytics
import io.github.nrshafi.kerf.tools.counter.domain.CounterEngine
import io.github.nrshafi.kerf.tools.counter.domain.CounterImportExport
import io.github.nrshafi.kerf.tools.counter.domain.CounterImportMode
import io.github.nrshafi.kerf.tools.counter.domain.CounterItem
import io.github.nrshafi.kerf.tools.counter.domain.CounterStats
import io.github.nrshafi.kerf.tools.counter.widget.CounterWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class CounterViewMode {
    BOARD,
    FOCUS,
}

enum class CounterImportFormat {
    JSON,
    CSV,
}

data class PendingCounterImport(
    val format: CounterImportFormat,
    val counters: List<CounterItem>,
    val skippedRows: Int,
    val rawVolumeKeys: Boolean? = null,
    val rawHaptics: Boolean? = null,
)

data class CounterEditDraft(
    val id: String? = null,
    val name: String = "",
    val valueText: String = "0",
    val defaultValueText: String = "0",
    val stepText: String = "1",
    val quickStepsText: String = "1, 5, 10",
    val minValueText: String = "",
    val maxValueText: String = "",
    val goalValueText: String = "",
    val milestoneEveryText: String = "",
    val tag: String = "",
    val colorTokenIndex: Int = 0,
    val locked: Boolean = false,
    val autoReset: AutoResetPeriod = AutoResetPeriod.NONE,
)

data class CounterUiState(
    val counters: List<CounterItem> = emptyList(),
    val mode: CounterViewMode = CounterViewMode.BOARD,
    val selectedTag: String? = null,
    val activeCounterId: String? = null,
    val boardTwoColumns: Boolean = true,
    val volumeKeysEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val keepScreenOn: Boolean = false,
    val immersiveTapMode: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val lastResetUndoAvailable: Boolean = false,
    val showDetailSheet: Boolean = false,
    val show30DayChart: Boolean = false,
    val editDraft: CounterEditDraft? = null,
    val pendingImport: PendingCounterImport? = null,
    val statusMessage: String? = null,
    val snackbarActionLabel: String? = null,
    val isLoaded: Boolean = false,
) {
    val tags: List<String>
        get() = counters.mapNotNull { it.tag.trim().takeIf { t -> t.isNotEmpty() } }
            .distinct()
            .sortedBy { it.lowercase() }

    val filteredCounters: List<CounterItem>
        get() = if (selectedTag == null) counters else counters.filter { it.tag.equals(selectedTag, ignoreCase = true) }

    val activeCounter: CounterItem?
        get() = counters.firstOrNull { it.id == activeCounterId } ?: counters.firstOrNull()

    val totalCount: Long
        get() = filteredCounters.sumOf { it.value }

    val goalsReached: Int
        get() = filteredCounters.count { item ->
            val goal = item.goalValue
            goal != null && goal > 0L && item.value >= goal
        }
}

class CounterViewModel(
    private val application: Application,
    private val repository: CounterRepository,
    private val dispatchers: CoroutineDispatchers,
    private val initialCounterId: String? = null,
) : ViewModel() {

    private val haptics = CounterHaptics(application)
    private val _uiState = MutableStateFlow(CounterUiState())
    val uiState: StateFlow<CounterUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<List<CounterItem>>()
    private val redoStack = ArrayDeque<List<CounterItem>>()
    private var lastResetBackup: CounterItem? = null

    init {
        viewModelScope.launch {
            repository.payload.collect { payload ->
                _uiState.update { current ->
                    val resolvedActive = when {
                        current.activeCounterId != null && payload.counters.any { it.id == current.activeCounterId } ->
                            current.activeCounterId
                        initialCounterId != null && payload.counters.any { it.id == initialCounterId } ->
                            initialCounterId
                        else -> payload.counters.firstOrNull()?.id
                    }
                    val validTag = current.selectedTag?.takeIf { tag ->
                        payload.counters.any { it.tag.equals(tag, ignoreCase = true) }
                    }
                    current.copy(
                        counters = payload.counters,
                        activeCounterId = resolvedActive,
                        selectedTag = validTag,
                        boardTwoColumns = payload.boardTwoColumns,
                        volumeKeysEnabled = payload.volumeKeysEnabled,
                        hapticsEnabled = payload.hapticsEnabled,
                        keepScreenOn = payload.keepScreenOn,
                    )
                }
            }
        }
        viewModelScope.launch(dispatchers.io) {
            val resetCount = repository.loadAndCheckResets()
            _uiState.update { state ->
                val jumpToFocus = !initialCounterId.isNullOrBlank() &&
                    state.counters.any { it.id == initialCounterId }
                state.copy(
                    isLoaded = true,
                    mode = if (jumpToFocus) CounterViewMode.FOCUS else state.mode,
                    activeCounterId = if (jumpToFocus) initialCounterId else state.activeCounterId,
                    statusMessage = if (resetCount > 0) {
                        "$resetCount scheduled counter${if (resetCount == 1) "" else "s"} auto-reset"
                    } else {
                        state.statusMessage
                    },
                )
            }
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun checkAutoResetsOnResume() {
        viewModelScope.launch(dispatchers.io) {
            val resetCount = repository.loadAndCheckResets()
            if (resetCount > 0) {
                emitMessage("$resetCount scheduled counter${if (resetCount == 1) "" else "s"} auto-reset")
                CounterWidgetUpdater.refreshAll(application)
            }
        }
    }

    fun setMode(mode: CounterViewMode) {
        _uiState.update { it.copy(mode = mode, immersiveTapMode = if (mode == CounterViewMode.BOARD) false else it.immersiveTapMode) }
    }

    fun selectCounterForFocus(counterId: String) {
        _uiState.update { it.copy(activeCounterId = counterId, mode = CounterViewMode.FOCUS) }
    }

    fun selectActiveCounter(counterId: String) {
        _uiState.update { it.copy(activeCounterId = counterId) }
    }

    fun setSelectedTag(tag: String?) {
        _uiState.update { it.copy(selectedTag = if (it.selectedTag == tag) null else tag) }
    }

    fun toggleBoardColumns() {
        viewModelScope.launch(dispatchers.io) {
            repository.updatePayload { it.copy(boardTwoColumns = !it.boardTwoColumns) }
        }
    }

    fun toggleVolumeKeys() {
        viewModelScope.launch(dispatchers.io) {
            val updated = repository.updatePayload { it.copy(volumeKeysEnabled = !it.volumeKeysEnabled) }
            emitMessage(if (updated.volumeKeysEnabled) "Volume keys count ±step" else "Volume keys restored")
        }
    }

    fun toggleHaptics() {
        viewModelScope.launch(dispatchers.io) {
            repository.updatePayload { it.copy(hapticsEnabled = !it.hapticsEnabled) }
        }
    }

    fun toggleKeepScreenOn() {
        viewModelScope.launch(dispatchers.io) {
            repository.updatePayload { it.copy(keepScreenOn = !it.keepScreenOn) }
        }
    }

    fun setImmersiveTapMode(enabled: Boolean) {
        _uiState.update { it.copy(immersiveTapMode = enabled) }
    }

    fun setShowDetailSheet(visible: Boolean) {
        _uiState.update { it.copy(showDetailSheet = visible) }
    }

    fun setShow30DayChart(show30: Boolean) {
        _uiState.update { it.copy(show30DayChart = show30) }
    }

    fun stepCounter(counterId: String, delta: Long) {
        viewModelScope.launch(dispatchers.io) {
            val before = repository.readSnapshot().counters
            val result = repository.applyDelta(counterId, delta) ?: return@launch
            if (result.blockedByLock) {
                emitMessage("Counter is locked")
                return@launch
            }
            if (result.appliedDelta != 0L) {
                pushUndo(before)
                if (_uiState.value.hapticsEnabled) {
                    if (result.hitGoal || result.hitMilestone) {
                        haptics.performMilestoneDoublePulse()
                    } else {
                        haptics.performStep()
                    }
                }
                if (result.hitGoal) {
                    emitMessage("Goal reached on ${result.item.name}")
                } else if (result.hitMilestone) {
                    emitMessage("Milestone reached on ${result.item.name}")
                }
                CounterWidgetUpdater.refreshAll(application)
            } else if (result.clampedByBound) {
                emitMessage("Bound limit reached")
            }
        }
    }

    fun stepActiveBySign(sign: Int) {
        val active = _uiState.value.activeCounter ?: return
        val delta = if (sign >= 0) active.step else -active.step
        stepCounter(active.id, delta)
    }

    fun toggleLock(counterId: String) {
        viewModelScope.launch(dispatchers.io) {
            val before = repository.readSnapshot().counters
            var newLocked = false
            repository.updatePayload { current ->
                current.copy(
                    counters = current.counters.map { item ->
                        if (item.id == counterId) {
                            newLocked = !item.locked
                            item.copy(locked = newLocked)
                        } else {
                            item
                        }
                    },
                )
            }
            pushUndo(before)
            emitMessage(if (newLocked) "Counter locked" else "Counter unlocked")
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun resetCounter(counterId: String) {
        viewModelScope.launch(dispatchers.io) {
            val snapshot = repository.readSnapshot().counters
            val existing = snapshot.firstOrNull { it.id == counterId } ?: return@launch
            if (existing.locked) {
                emitMessage("Unlock counter before resetting")
                return@launch
            }
            pushUndo(snapshot)
            lastResetBackup = existing
            val now = System.currentTimeMillis()
            repository.updatePayload { current ->
                current.copy(
                    counters = current.counters.map { item ->
                        if (item.id == counterId) CounterEngine.resetCounter(item, now, isAutoReset = false) else item
                    },
                )
            }
            _uiState.update {
                it.copy(
                    lastResetUndoAvailable = true,
                    statusMessage = "Reset ${existing.name}",
                    snackbarActionLabel = "Undo",
                )
            }
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun undoLastResetOrAction() {
        val backup = lastResetBackup
        if (backup != null) {
            lastResetBackup = null
            viewModelScope.launch(dispatchers.io) {
                repository.updatePayload { current ->
                    current.copy(
                        counters = current.counters.map { item ->
                            if (item.id == backup.id) backup else item
                        },
                    )
                }
                _uiState.update { it.copy(lastResetUndoAvailable = false, snackbarActionLabel = null) }
                CounterWidgetUpdater.refreshAll(application)
            }
        } else {
            undo()
        }
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        viewModelScope.launch(dispatchers.io) {
            val current = repository.readSnapshot().counters
            redoStack.addLast(current)
            repository.updatePayload { it.copy(counters = previous) }
            syncUndoRedoFlags()
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        viewModelScope.launch(dispatchers.io) {
            val current = repository.readSnapshot().counters
            undoStack.addLast(current)
            repository.updatePayload { it.copy(counters = next) }
            syncUndoRedoFlags()
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun moveCounter(counterId: String, delta: Int) {
        viewModelScope.launch(dispatchers.io) {
            val currentList = repository.readSnapshot().counters.toMutableList()
            val index = currentList.indexOfFirst { it.id == counterId }
            if (index == -1) return@launch
            val target = (index + delta).coerceIn(0, currentList.lastIndex)
            if (target == index) return@launch
            val item = currentList.removeAt(index)
            currentList.add(target, item)
            repository.updatePayload { it.copy(counters = currentList) }
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun openNewCounterDialog() {
        val nextColor = _uiState.value.counters.size % CounterEngine.COLOR_TOKEN_COUNT
        _uiState.update {
            it.copy(
                editDraft = CounterEditDraft(
                    colorTokenIndex = nextColor,
                    tag = it.selectedTag.orEmpty(),
                ),
            )
        }
    }

    fun openEditCounterDialog(item: CounterItem) {
        _uiState.update {
            it.copy(
                editDraft = CounterEditDraft(
                    id = item.id,
                    name = item.name,
                    valueText = item.value.toString(),
                    defaultValueText = item.defaultValue.toString(),
                    stepText = item.step.toString(),
                    quickStepsText = item.quickSteps.joinToString(", "),
                    minValueText = item.minValue?.toString().orEmpty(),
                    maxValueText = item.maxValue?.toString().orEmpty(),
                    goalValueText = item.goalValue?.toString().orEmpty(),
                    milestoneEveryText = item.milestoneEvery?.toString().orEmpty(),
                    tag = item.tag,
                    colorTokenIndex = item.colorTokenIndex,
                    locked = item.locked,
                    autoReset = item.autoReset,
                ),
            )
        }
    }

    fun updateDraft(transform: (CounterEditDraft) -> CounterEditDraft) {
        _uiState.update { state ->
            val current = state.editDraft ?: return@update state
            state.copy(editDraft = transform(current))
        }
    }

    fun dismissEditDialog() {
        _uiState.update { it.copy(editDraft = null) }
    }

    fun saveEditDraft() {
        val draft = _uiState.value.editDraft ?: return
        viewModelScope.launch(dispatchers.io) {
            val before = repository.readSnapshot().counters
            val now = System.currentTimeMillis()
            val parsedStep = draft.stepText.trim().toLongOrNull()?.coerceAtLeast(1L) ?: 1L
            val parsedDefault = draft.defaultValueText.trim().toLongOrNull() ?: 0L
            val parsedValue = draft.valueText.trim().toLongOrNull() ?: parsedDefault
            val parsedQuick = draft.quickStepsText
                .split(',', ' ', ';')
                .mapNotNull { it.trim().toLongOrNull() }
                .filter { it > 0L }
                .distinct()
                .ifEmpty { listOf(1L, 5L, 10L) }
            val parsedMin = draft.minValueText.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
            val parsedMax = draft.maxValueText.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
            val parsedGoal = draft.goalValueText.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()?.takeIf { it > 0L }
            val parsedMilestone = draft.milestoneEveryText.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()?.takeIf { it > 0L }

            var savedId = draft.id
            repository.updatePayload { current ->
                if (draft.id == null) {
                    val newId = UUID.randomUUID().toString()
                    savedId = newId
                    val item = CounterEngine.normalizeItem(
                        CounterItem(
                            id = newId,
                            name = draft.name,
                            value = parsedValue,
                            defaultValue = parsedDefault,
                            step = parsedStep,
                            quickSteps = parsedQuick,
                            minValue = parsedMin,
                            maxValue = parsedMax,
                            goalValue = parsedGoal,
                            milestoneEvery = parsedMilestone,
                            tag = draft.tag,
                            colorTokenIndex = draft.colorTokenIndex,
                            locked = draft.locked,
                            autoReset = draft.autoReset,
                            lastResetEpochMillis = now,
                            createdEpochMillis = now,
                            sortOrder = current.counters.size,
                        ),
                        nowMillis = now,
                    )
                    current.copy(counters = current.counters + item)
                } else {
                    current.copy(
                        counters = current.counters.map { existing ->
                            if (existing.id == draft.id) {
                                val updatedFields = existing.copy(
                                    name = draft.name,
                                    defaultValue = parsedDefault,
                                    step = parsedStep,
                                    quickSteps = parsedQuick,
                                    minValue = parsedMin,
                                    maxValue = parsedMax,
                                    goalValue = parsedGoal,
                                    milestoneEvery = parsedMilestone,
                                    tag = draft.tag,
                                    colorTokenIndex = draft.colorTokenIndex,
                                    locked = draft.locked,
                                    autoReset = draft.autoReset,
                                )
                                val normalized = CounterEngine.normalizeItem(updatedFields, now)
                                if (parsedValue != existing.value && !draft.locked) {
                                    CounterEngine.setValue(normalized, parsedValue, now).item
                                } else {
                                    normalized
                                }
                            } else {
                                existing
                            }
                        },
                    )
                }
            }
            pushUndo(before)
            _uiState.update { it.copy(editDraft = null, activeCounterId = savedId ?: it.activeCounterId) }
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun duplicateCounter(item: CounterItem) {
        viewModelScope.launch(dispatchers.io) {
            val before = repository.readSnapshot().counters
            val now = System.currentTimeMillis()
            val copy = CounterEngine.normalizeItem(
                item.copy(
                    id = UUID.randomUUID().toString(),
                    name = "${item.name} copy",
                    createdEpochMillis = now,
                    lastResetEpochMillis = now,
                    events = emptyList(),
                ),
                nowMillis = now,
            )
            repository.updatePayload { it.copy(counters = it.counters + copy) }
            pushUndo(before)
            emitMessage("Duplicated ${item.name}")
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun deleteCounter(counterId: String) {
        viewModelScope.launch(dispatchers.io) {
            val before = repository.readSnapshot().counters
            val removed = before.firstOrNull { it.id == counterId } ?: return@launch
            repository.updatePayload { current ->
                current.copy(counters = current.counters.filterNot { it.id == counterId })
            }
            pushUndo(before)
            _uiState.update { state ->
                state.copy(
                    showDetailSheet = if (state.activeCounterId == counterId) false else state.showDetailSheet,
                    statusMessage = "Deleted ${removed.name}",
                    snackbarActionLabel = "Undo",
                )
            }
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun computeStats(item: CounterItem): CounterStats = CounterAnalytics.compute(item, System.currentTimeMillis())

    fun exportToUri(uriString: String, format: CounterImportFormat) {
        viewModelScope.launch(dispatchers.io) {
            try {
                val payload = repository.readSnapshot()
                val text = when (format) {
                    CounterImportFormat.JSON -> CounterImportExport.exportJson(payload)
                    CounterImportFormat.CSV -> CounterImportExport.exportCsv(payload.counters)
                }
                val uri: Uri = uriString.toUri()
                application.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(text.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                } ?: throw IOException("Could not open destination file")
                emitMessage("Exported ${payload.counters.size} counters (${format.name})")
            } catch (ex: IOException) {
                emitMessage("Export failed: ${ex.message ?: "I/O error"}")
            } catch (_: SecurityException) {
                emitMessage("Export denied for selected destination")
            }
        }
    }

    fun previewImportFromUri(uriString: String) {
        viewModelScope.launch(dispatchers.io) {
            try {
                val uri: Uri = uriString.toUri()
                val raw = withContext(dispatchers.io) {
                    application.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(StandardCharsets.UTF_8)
                    } ?: throw IOException("Could not read selected file")
                }
                val now = System.currentTimeMillis()
                val trimmed = raw.removePrefix("\uFEFF").trimStart()
                if (trimmed.startsWith("{")) {
                    val result = CounterImportExport.importJson(raw, now)
                    result.fold(
                        onSuccess = { decoded ->
                            _uiState.update {
                                it.copy(
                                    pendingImport = PendingCounterImport(
                                        format = CounterImportFormat.JSON,
                                        counters = decoded.counters,
                                        skippedRows = 0,
                                        rawVolumeKeys = decoded.volumeKeysEnabled,
                                        rawHaptics = decoded.hapticsEnabled,
                                    ),
                                )
                            }
                        },
                        onFailure = { err -> emitMessage("Invalid JSON: ${err.message ?: "parse error"}") },
                    )
                } else {
                    val result = CounterImportExport.importCsv(raw, now)
                    result.fold(
                        onSuccess = { parsed ->
                            _uiState.update {
                                it.copy(
                                    pendingImport = PendingCounterImport(
                                        format = CounterImportFormat.CSV,
                                        counters = parsed.counters,
                                        skippedRows = parsed.skippedRows,
                                    ),
                                )
                            }
                        },
                        onFailure = { err -> emitMessage("Invalid CSV: ${err.message ?: "parse error"}") },
                    )
                }
            } catch (ex: IOException) {
                emitMessage("Import failed: ${ex.message ?: "I/O error"}")
            } catch (_: SecurityException) {
                emitMessage("Import denied for selected file")
            }
        }
    }

    fun dismissPendingImport() {
        _uiState.update { it.copy(pendingImport = null) }
    }

    fun applyPendingImport(mode: CounterImportMode) {
        val pending = _uiState.value.pendingImport ?: return
        viewModelScope.launch(dispatchers.io) {
            val before = repository.readSnapshot().counters
            val now = System.currentTimeMillis()
            repository.updatePayload { current ->
                val merged = CounterImportExport.applyImport(current.counters, pending.counters, mode, now)
                current.copy(
                    counters = merged,
                    volumeKeysEnabled = if (mode == CounterImportMode.REPLACE && pending.rawVolumeKeys != null) {
                        pending.rawVolumeKeys
                    } else {
                        current.volumeKeysEnabled
                    },
                    hapticsEnabled = if (mode == CounterImportMode.REPLACE && pending.rawHaptics != null) {
                        pending.rawHaptics
                    } else {
                        current.hapticsEnabled
                    },
                )
            }
            pushUndo(before)
            _uiState.update { it.copy(pendingImport = null) }
            val action = if (mode == CounterImportMode.MERGE) "Merged" else "Replaced with"
            emitMessage("$action ${pending.counters.size} counters")
            CounterWidgetUpdater.refreshAll(application)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null, snackbarActionLabel = null) }
    }

    private fun pushUndo(snapshot: List<CounterItem>) {
        if (undoStack.size >= MAX_UNDO_DEPTH) {
            undoStack.removeFirst()
        }
        undoStack.addLast(snapshot)
        redoStack.clear()
        lastResetBackup = null
        syncUndoRedoFlags()
    }

    private fun syncUndoRedoFlags() {
        _uiState.update {
            it.copy(
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                lastResetUndoAvailable = lastResetBackup != null,
            )
        }
    }

    private fun emitMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message, snackbarActionLabel = null) }
    }

    class Factory(
        private val application: Application,
        private val repository: CounterRepository,
        private val dispatchers: CoroutineDispatchers,
        private val initialCounterId: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CounterViewModel(application, repository, dispatchers, initialCounterId) as T
        }
    }

    private companion object {
        const val MAX_UNDO_DEPTH = 50
    }
}
