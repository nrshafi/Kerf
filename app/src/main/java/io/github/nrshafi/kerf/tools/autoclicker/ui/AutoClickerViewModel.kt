package io.github.nrshafi.kerf.tools.autoclicker.ui

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileJson
import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileRepository
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickBackend
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickMode
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.GlobalNavAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import io.github.nrshafi.kerf.tools.autoclicker.domain.NormalizedPoint
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopCondition
import io.github.nrshafi.kerf.tools.autoclicker.service.AutoClickerRuntimeBridge
import io.github.nrshafi.kerf.tools.autoclicker.service.AutoClickerRuntimeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

data class AutoClickerUiState(
    val profiles: List<ClickProfile> = emptyList(),
    val activeProfileId: String? = null,
    val editingProfileId: String? = null,
    val accessibilityEnabledInSettings: Boolean = false,
    val shizukuStatusLabel: String = "Not installed",
    val runtime: AutoClickerRuntimeState = AutoClickerRuntimeState(),
    val showRestrictedGuide: Boolean = false,
    val statusMessage: String? = null,
) {
    val editingProfile: ClickProfile?
        get() = editingProfileId?.let { id -> profiles.firstOrNull { it.id == id } }
}

class AutoClickerViewModel(
    private val application: Application,
    private val repository: ClickProfileRepository,
    private val shizukuBridge: ShizukuBridge,
    private val dispatchers: CoroutineDispatchers,
    private val autoStartOverlay: Boolean = false,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AutoClickerUiState())
    val uiState: StateFlow<AutoClickerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.payload.collect { payload ->
                _uiState.update { state ->
                    val validEdit = state.editingProfileId?.takeIf { id -> payload.profiles.any { it.id == id } }
                    state.copy(
                        profiles = payload.profiles,
                        activeProfileId = payload.activeProfileId,
                        editingProfileId = validEdit,
                    )
                }
            }
        }
        viewModelScope.launch {
            AutoClickerRuntimeBridge.state.collect { rt ->
                _uiState.update { it.copy(runtime = rt) }
            }
        }
        viewModelScope.launch {
            shizukuBridge.state.collect { sh ->
                _uiState.update { it.copy(shizukuStatusLabel = sh.shortLabel) }
            }
        }
        viewModelScope.launch(dispatchers.io) {
            val loaded = repository.load()
            refreshStatus()
            if (autoStartOverlay && AutoClickerRuntimeBridge.state.value.isServiceConnected) {
                val targetId = loaded.activeProfileId ?: loaded.profiles.firstOrNull()?.id
                if (targetId != null) {
                    AutoClickerRuntimeBridge.requestShowOverlay(targetId)
                }
            }
        }
    }

    fun refreshStatus() {
        shizukuBridge.refresh()
        val enabled = AutoClickerRuntimeBridge.isAccessibilityServiceEnabled(application)
        _uiState.update {
            it.copy(
                accessibilityEnabledInSettings = enabled,
                shizukuStatusLabel = shizukuBridge.state.value.shortLabel,
            )
        }
    }

    fun toggleRestrictedGuide() {
        _uiState.update { it.copy(showRestrictedGuide = !it.showRestrictedGuide) }
    }

    fun openAccessibilitySettings() {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            application.startActivity(intent)
        } catch (_: RuntimeException) {
            emitMessage("Unable to open Accessibility settings")
        }
    }

    fun openAppInfoSettings() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = "package:${application.packageName}".toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            application.startActivity(intent)
        } catch (_: RuntimeException) {
            emitMessage("Unable to open App Info")
        }
    }

    fun launchOverlay(profileId: String) {
        viewModelScope.launch(dispatchers.io) {
            repository.updatePayload { it.copy(activeProfileId = profileId) }
            val started = AutoClickerRuntimeBridge.requestShowOverlay(profileId)
            if (!started) {
                _uiState.update {
                    it.copy(
                        showRestrictedGuide = true,
                        statusMessage = "Enable Kerf Auto Clicker in Accessibility settings first",
                    )
                }
            }
        }
    }

    fun quickSingleTargetLaunch() {
        viewModelScope.launch(dispatchers.io) {
            val snapshot = repository.readSnapshot()
            val single = snapshot.profiles.firstOrNull { it.mode == ClickMode.SINGLE_TARGET }
                ?: repository.upsertProfile(ClickProfileJson.createStarterProfile(), makeActive = true)
            val started = AutoClickerRuntimeBridge.requestShowOverlay(single.id)
            if (!started) {
                _uiState.update {
                    it.copy(
                        showRestrictedGuide = true,
                        statusMessage = "Enable Kerf Auto Clicker in Accessibility settings first",
                    )
                }
            }
        }
    }

    fun hideOverlay() {
        AutoClickerRuntimeBridge.requestHideOverlay()
    }

    fun stopExecution() {
        AutoClickerRuntimeBridge.requestStop()
    }

    fun createProfile() {
        viewModelScope.launch(dispatchers.io) {
            val created = ClickProfileJson.normalizeProfile(
                ClickProfile(
                    id = UUID.randomUUID().toString(),
                    name = "Sequence ${_uiState.value.profiles.size + 1}",
                    mode = ClickMode.MULTI_SEQUENCE,
                    steps = listOf(
                        ClickStep(
                            id = UUID.randomUUID().toString(),
                            order = 0,
                            label = "Tap 1",
                            action = ClickAction.Tap(0.5f, 0.5f, 35L),
                            delayAfterMs = 250L,
                        ),
                    ),
                ),
            )
            repository.upsertProfile(created, makeActive = true)
            _uiState.update { it.copy(editingProfileId = created.id) }
        }
    }

    fun openEditor(profileId: String) {
        _uiState.update { it.copy(editingProfileId = profileId) }
    }

    fun closeEditor() {
        _uiState.update { it.copy(editingProfileId = null) }
    }

    fun duplicateProfile(profile: ClickProfile) {
        viewModelScope.launch(dispatchers.io) {
            val copy = profile.copy(
                id = UUID.randomUUID().toString(),
                name = "${profile.name} copy",
                steps = profile.steps.map { it.copy(id = UUID.randomUUID().toString()) },
            )
            repository.upsertProfile(copy)
            emitMessage("Duplicated ${profile.name}")
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch(dispatchers.io) {
            repository.updatePayload { current ->
                current.copy(profiles = current.profiles.filterNot { it.id == profileId })
            }
            if (_uiState.value.editingProfileId == profileId) {
                _uiState.update { it.copy(editingProfileId = null) }
            }
            emitMessage("Profile deleted")
        }
    }

    fun updateEditingProfile(transform: (ClickProfile) -> ClickProfile) {
        val id = _uiState.value.editingProfileId ?: return
        viewModelScope.launch(dispatchers.io) {
            repository.updatePayload { current ->
                current.copy(
                    profiles = current.profiles.map { p -> if (p.id == id) transform(p) else p },
                )
            }
            AutoClickerRuntimeBridge.notifyProfileUpdated()
        }
    }

    fun addStepToEditing(kind: String) {
        updateEditingProfile { profile ->
            val nextIdx = profile.steps.size
            val action: ClickAction = when (kind) {
                "HOLD" -> ClickAction.Hold(0.5f, 0.5f, 600L)
                "SWIPE" -> ClickAction.Swipe(0.35f, 0.65f, 0.35f, 0.30f, 280L)
                "MULTITAP" -> ClickAction.MultiTap(
                    points = listOf(NormalizedPoint(0.35f, 0.5f), NormalizedPoint(0.65f, 0.5f)),
                    pressDurationMs = 40L,
                )
                "BACK" -> ClickAction.GlobalAction(GlobalNavAction.BACK)
                "HOME" -> ClickAction.GlobalAction(GlobalNavAction.HOME)
                "RECENTS" -> ClickAction.GlobalAction(GlobalNavAction.RECENTS)
                "DELAY" -> ClickAction.DelayOnly(500L)
                else -> ClickAction.Tap(0.5f, 0.5f, 35L)
            }
            val step = ClickStep(
                id = UUID.randomUUID().toString(),
                order = nextIdx,
                label = ClickProfileJson.defaultStepLabel(action, nextIdx),
                action = action,
                delayAfterMs = 250L,
                repeatCount = 1,
                enabled = true,
            )
            profile.copy(steps = profile.steps + step)
        }
    }

    fun updateStep(stepId: String, transform: (ClickStep) -> ClickStep) {
        updateEditingProfile { profile ->
            profile.copy(
                steps = profile.steps.map { step -> if (step.id == stepId) transform(step) else step },
            )
        }
    }

    fun moveStep(stepId: String, delta: Int) {
        updateEditingProfile { profile ->
            val list = profile.steps.sortedBy { it.order }.toMutableList()
            val idx = list.indexOfFirst { it.id == stepId }
            if (idx == -1) return@updateEditingProfile profile
            val target = (idx + delta).coerceIn(0, list.lastIndex)
            if (target == idx) return@updateEditingProfile profile
            val item = list.removeAt(idx)
            list.add(target, item)
            profile.copy(steps = list.mapIndexed { orderIdx, s -> s.copy(order = orderIdx) })
        }
    }

    fun deleteStep(stepId: String) {
        updateEditingProfile { profile ->
            profile.copy(
                steps = profile.steps.filterNot { it.id == stepId }
                    .mapIndexed { idx, s -> s.copy(order = idx) },
            )
        }
    }

    fun updateHumanization(transform: (HumanizationConfig) -> HumanizationConfig) {
        updateEditingProfile { it.copy(humanization = transform(it.humanization)) }
    }

    fun setStopCondition(condition: StopCondition) {
        updateEditingProfile { it.copy(stopCondition = condition) }
    }

    fun setBackend(backend: ClickBackend) {
        updateEditingProfile { it.copy(backend = backend) }
    }

    fun exportProfileToUri(profile: ClickProfile, uriString: String) {
        viewModelScope.launch(dispatchers.io) {
            try {
                val jsonText = ClickProfileJson.encodeProfile(profile)
                application.contentResolver.openOutputStream(uriString.toUri())?.use { out ->
                    out.write(jsonText.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                } ?: throw IOException("Unable to open destination")
                emitMessage("Exported ${profile.name}")
            } catch (ex: IOException) {
                emitMessage("Export failed: ${ex.message ?: "I/O error"}")
            } catch (_: SecurityException) {
                emitMessage("Export denied for selected destination")
            }
        }
    }

    fun importProfileFromUri(uriString: String) {
        viewModelScope.launch(dispatchers.io) {
            try {
                val raw = application.contentResolver.openInputStream(uriString.toUri())?.use { input ->
                    input.readBytes().toString(StandardCharsets.UTF_8)
                } ?: throw IOException("Unable to read selected file")
                val single = ClickProfileJson.decodeProfile(raw)
                val asPayload = ClickProfileJson.decodePayload(raw)
                when {
                    single.isSuccess && single.getOrNull()?.steps?.isNotEmpty() == true -> {
                        val imported = single.getOrThrow().copy(id = UUID.randomUUID().toString())
                        repository.upsertProfile(imported, makeActive = true)
                        emitMessage("Imported ${imported.name}")
                    }
                    asPayload.isSuccess && asPayload.getOrNull()?.profiles?.isNotEmpty() == true -> {
                        val incoming = asPayload.getOrThrow().profiles.map { it.copy(id = UUID.randomUUID().toString()) }
                        repository.updatePayload { current ->
                            current.copy(profiles = current.profiles + incoming)
                        }
                        emitMessage("Imported ${incoming.size} profile(s)")
                    }
                    else -> emitMessage("Invalid Auto Clicker JSON profile")
                }
            } catch (ex: IOException) {
                emitMessage("Import failed: ${ex.message ?: "I/O error"}")
            } catch (_: SecurityException) {
                emitMessage("Import denied for selected file")
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun emitMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    class Factory(
        private val application: Application,
        private val repository: ClickProfileRepository,
        private val shizukuBridge: ShizukuBridge,
        private val dispatchers: CoroutineDispatchers,
        private val autoStartOverlay: Boolean = false,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AutoClickerViewModel(application, repository, shizukuBridge, dispatchers, autoStartOverlay) as T
        }
    }
}
