package io.github.nrshafi.kerf.tools.autoclicker.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.shizuku.ScreenshotPathValidator
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileJson
import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileRepository
import io.github.nrshafi.kerf.tools.autoclicker.domain.AutoClickerTemplates
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickMode
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.GlobalNavAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import io.github.nrshafi.kerf.tools.autoclicker.domain.NormalizedPoint
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopCondition
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import io.github.nrshafi.kerf.tools.autoclicker.engine.ClickRateMath
import io.github.nrshafi.kerf.tools.autoclicker.service.AutoClickerRuntimeBridge
import io.github.nrshafi.kerf.tools.autoclicker.service.AutoClickerRuntimeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlin.math.max

data class LaunchableAppItem(
    val packageName: String,
    val label: String,
)

enum class CanvasHandleKind {
    PRIMARY,
    SWIPE_START,
    SWIPE_END,
    MULTI_POINT,
}

data class AutoClickerUiState(
    val profiles: List<ClickProfile> = emptyList(),
    val activeProfileId: String? = null,
    val editingProfileId: String? = null,
    val selectedStepId: String? = null,
    val backdropBitmap: ImageBitmap? = null,
    val backdropCapturingSeconds: Int? = null,
    val installedApps: List<LaunchableAppItem> = emptyList(),
    val appsLoading: Boolean = false,
    val displayWidthPx: Int = 1080,
    val displayHeightPx: Int = 2400,
    val shizukuState: ShizukuState = ShizukuState.NotInstalled,
    val runtime: AutoClickerRuntimeState = AutoClickerRuntimeState(),
    val statusMessage: String? = null,
) {
    val shizukuReady: Boolean
        get() = shizukuState is ShizukuState.Ready

    val shizukuStatusLabel: String
        get() = shizukuState.shortLabel

    val editingProfile: ClickProfile?
        get() = editingProfileId?.let { id -> profiles.firstOrNull { it.id == id } }

    val selectedStep: ClickStep?
        get() {
            val steps = editingProfile?.steps?.sortedBy { it.order }.orEmpty()
            if (steps.isEmpty()) return null
            return selectedStepId?.let { id -> steps.firstOrNull { it.id == id } } ?: steps.first()
        }
}

class AutoClickerViewModel(
    private val application: Application,
    private val repository: ClickProfileRepository,
    private val shizukuBridge: ShizukuBridge,
    private val dispatchers: CoroutineDispatchers,
    private val autoStart: Boolean = false,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AutoClickerUiState(shizukuState = shizukuBridge.state.value))
    val uiState: StateFlow<AutoClickerUiState> = _uiState.asStateFlow()

    init {
        refreshDisplayMetrics()
        viewModelScope.launch {
            repository.payload.collect { payload ->
                _uiState.update { state ->
                    val validEdit = state.editingProfileId?.takeIf { id -> payload.profiles.any { it.id == id } }
                    val validSteps = validEdit?.let { eid ->
                        payload.profiles.firstOrNull { it.id == eid }?.steps?.sortedBy { it.order }
                    }.orEmpty()
                    val validSelected = state.selectedStepId?.takeIf { sid -> validSteps.any { it.id == sid } }
                        ?: validSteps.firstOrNull()?.id
                    state.copy(
                        profiles = payload.profiles,
                        activeProfileId = payload.activeProfileId,
                        editingProfileId = validEdit,
                        selectedStepId = if (validEdit != null) validSelected else null,
                        backdropBitmap = if (validEdit != null) state.backdropBitmap else null,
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
                _uiState.update { it.copy(shizukuState = sh) }
            }
        }
        viewModelScope.launch(dispatchers.io) {
            val loaded = repository.load()
            refreshStatus()
            loadInstalledAppsInternal()
            if (autoStart && shizukuBridge.state.value is ShizukuState.Ready) {
                val targetId = loaded.activeProfileId ?: loaded.profiles.firstOrNull()?.id
                if (targetId != null) {
                    AutoClickerRuntimeBridge.requestStart(targetId)
                }
            }
        }
    }

    fun refreshStatus() {
        shizukuBridge.refresh()
        refreshDisplayMetrics()
        _uiState.update { it.copy(shizukuState = shizukuBridge.state.value) }
    }

    fun requestShizukuPermission() {
        shizukuBridge.requestPermission()
        refreshStatus()
    }

    fun openShizukuApp() {
        if (!shizukuBridge.openShizukuApp(application)) {
            emitMessage("Shizuku app is not installed")
        }
    }

    fun startProfile(profileId: String) {
        shizukuBridge.refresh()
        if (shizukuBridge.state.value !is ShizukuState.Ready) {
            emitMessage("Shizuku is not ready: ${shizukuBridge.state.value.shortLabel}")
            return
        }
        viewModelScope.launch(dispatchers.io) {
            repository.updatePayload { it.copy(activeProfileId = profileId) }
            val started = AutoClickerRuntimeBridge.requestStart(profileId)
            if (!started) {
                emitMessage("Shizuku Auto Clicker runner is unavailable")
            }
        }
    }

    fun quickSingleTargetStart() {
        shizukuBridge.refresh()
        if (shizukuBridge.state.value !is ShizukuState.Ready) {
            emitMessage("Shizuku is not ready: ${shizukuBridge.state.value.shortLabel}")
            return
        }
        viewModelScope.launch(dispatchers.io) {
            val snapshot = repository.readSnapshot()
            val single = snapshot.profiles.firstOrNull { it.mode == ClickMode.SINGLE_TARGET }
                ?: repository.upsertProfile(ClickProfileJson.createStarterProfile(), makeActive = true)
            val started = AutoClickerRuntimeBridge.requestStart(single.id)
            if (!started) {
                emitMessage("Shizuku Auto Clicker runner is unavailable")
            }
        }
    }

    fun togglePlayPause() {
        AutoClickerRuntimeBridge.requestTogglePlayPause()
    }

    fun stopExecution(reason: StopReason = StopReason.USER_STOPPED) {
        AutoClickerRuntimeBridge.requestStop(reason)
    }

    fun createProfile() {
        viewModelScope.launch(dispatchers.io) {
            val firstStep = ClickStep(
                id = UUID.randomUUID().toString(),
                order = 0,
                label = "Tap 1",
                action = ClickAction.Tap(0.5f, 0.5f, 35L),
                delayAfterMs = 250L,
            )
            val created = ClickProfileJson.normalizeProfile(
                ClickProfile(
                    id = UUID.randomUUID().toString(),
                    name = "Sequence ${_uiState.value.profiles.size + 1}",
                    mode = ClickMode.MULTI_SEQUENCE,
                    steps = listOf(firstStep),
                ),
            )
            repository.upsertProfile(created, makeActive = true)
            _uiState.update {
                it.copy(
                    editingProfileId = created.id,
                    selectedStepId = created.steps.firstOrNull()?.id,
                    backdropBitmap = null,
                )
            }
        }
    }

    fun createFromTemplate(templateId: String) {
        val template = AutoClickerTemplates.findById(templateId) ?: return
        viewModelScope.launch(dispatchers.io) {
            val created = template.createProfile()
            repository.upsertProfile(created, makeActive = true)
            _uiState.update {
                it.copy(
                    editingProfileId = created.id,
                    selectedStepId = created.steps.firstOrNull()?.id,
                    backdropBitmap = null,
                )
            }
            emitMessage("Created ${template.title}")
        }
    }

    fun openEditor(profileId: String) {
        val firstStepId = _uiState.value.profiles
            .firstOrNull { it.id == profileId }
            ?.steps
            ?.minByOrNull { it.order }
            ?.id
        _uiState.update {
            it.copy(
                editingProfileId = profileId,
                selectedStepId = firstStepId,
                backdropBitmap = null,
            )
        }
        viewModelScope.launch(dispatchers.io) {
            val file = backdropFileFor(profileId)
            val decoded = if (file.isFile) decodeDownsampledFile(file) else null
            if (_uiState.value.editingProfileId == profileId) {
                _uiState.update { it.copy(backdropBitmap = decoded?.asImageBitmap()) }
            }
        }
    }

    fun closeEditor() {
        _uiState.update {
            it.copy(
                editingProfileId = null,
                selectedStepId = null,
                backdropBitmap = null,
            )
        }
    }

    fun selectStep(stepId: String?) {
        _uiState.update { it.copy(selectedStepId = stepId) }
    }

    fun setTargetApp(packageName: String?) {
        val cleaned = packageName?.trim()?.takeIf { it.isNotEmpty() }
        updateEditingProfile { it.copy(targetPackageName = cleaned) }
    }

    fun loadInstalledAppsIfNeeded() {
        if (_uiState.value.installedApps.isNotEmpty() || _uiState.value.appsLoading) return
        viewModelScope.launch(dispatchers.io) {
            loadInstalledAppsInternal()
        }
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
            if (_uiState.value.runtime.activeProfileId == profileId && _uiState.value.runtime.isActive) {
                AutoClickerRuntimeBridge.requestStop(StopReason.USER_STOPPED)
            }
            repository.updatePayload { current ->
                current.copy(profiles = current.profiles.filterNot { it.id == profileId })
            }
            try {
                backdropFileFor(profileId).delete()
            } catch (_: SecurityException) {
                // Ignore best-effort cache cleanup failure.
            }
            if (_uiState.value.editingProfileId == profileId) {
                _uiState.update {
                    it.copy(
                        editingProfileId = null,
                        selectedStepId = null,
                        backdropBitmap = null,
                    )
                }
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
        addStepAt(kind = kind, xNorm = 0.5f, yNorm = 0.5f)
    }

    fun addStepAt(kind: String, xNorm: Float = 0.5f, yNorm: Float = 0.5f) {
        val cx = ClickRateMath.clampNormalized(xNorm)
        val cy = ClickRateMath.clampNormalized(yNorm)
        val newStepId = UUID.randomUUID().toString()
        updateEditingProfile { profile ->
            val nextIdx = profile.steps.size
            val action: ClickAction = when (kind) {
                "HOLD" -> ClickAction.Hold(cx, cy, 600L)
                "SWIPE" -> ClickAction.Swipe(
                    startXNorm = cx,
                    startYNorm = (cy + 0.14f).coerceAtMost(0.92f),
                    endXNorm = cx,
                    endYNorm = (cy - 0.14f).coerceAtLeast(0.08f),
                    swipeDurationMs = 280L,
                )
                "MULTITAP" -> ClickAction.MultiTap(
                    points = listOf(
                        NormalizedPoint((cx - 0.14f).coerceAtLeast(0.08f), cy),
                        NormalizedPoint((cx + 0.14f).coerceAtMost(0.92f), cy),
                    ),
                    pressDurationMs = 40L,
                )
                "BACK" -> ClickAction.GlobalAction(GlobalNavAction.BACK)
                "HOME" -> ClickAction.GlobalAction(GlobalNavAction.HOME)
                "RECENTS" -> ClickAction.GlobalAction(GlobalNavAction.RECENTS)
                "DELAY" -> ClickAction.DelayOnly(500L)
                else -> ClickAction.Tap(cx, cy, 35L)
            }
            val step = ClickStep(
                id = newStepId,
                order = nextIdx,
                label = ClickProfileJson.defaultStepLabel(action, nextIdx),
                action = action,
                delayAfterMs = 250L,
                repeatCount = 1,
                enabled = true,
            )
            profile.copy(steps = profile.steps + step)
        }
        _uiState.update { it.copy(selectedStepId = newStepId) }
    }

    fun updateStep(stepId: String, transform: (ClickStep) -> ClickStep) {
        updateEditingProfile { profile ->
            profile.copy(
                steps = profile.steps.map { step -> if (step.id == stepId) transform(step) else step },
            )
        }
    }

    fun updateStepHandle(
        stepId: String,
        kind: CanvasHandleKind,
        pointIndex: Int,
        xNorm: Float,
        yNorm: Float,
    ) {
        val nx = ClickRateMath.clampNormalized(xNorm)
        val ny = ClickRateMath.clampNormalized(yNorm)
        updateStep(stepId) { step ->
            val updatedAction = when (val a = step.action) {
                is ClickAction.Tap -> if (kind == CanvasHandleKind.PRIMARY) a.copy(xNorm = nx, yNorm = ny) else a
                is ClickAction.Hold -> if (kind == CanvasHandleKind.PRIMARY) a.copy(xNorm = nx, yNorm = ny) else a
                is ClickAction.Swipe -> when (kind) {
                    CanvasHandleKind.SWIPE_START -> a.copy(startXNorm = nx, startYNorm = ny)
                    CanvasHandleKind.SWIPE_END -> a.copy(endXNorm = nx, endYNorm = ny)
                    else -> a
                }
                is ClickAction.MultiTap -> {
                    if (kind == CanvasHandleKind.MULTI_POINT && pointIndex in a.points.indices) {
                        a.copy(
                            points = a.points.mapIndexed { idx, pt ->
                                if (idx == pointIndex) NormalizedPoint(nx, ny) else pt
                            },
                        )
                    } else {
                        a
                    }
                }
                else -> a
            }
            step.copy(action = updatedAction)
        }
    }

    fun nudgeSelectedStep(dx: Float, dy: Float) {
        val step = _uiState.value.selectedStep ?: return
        updateStep(step.id) { current ->
            val nextAction = when (val a = current.action) {
                is ClickAction.Tap -> a.copy(
                    xNorm = ClickRateMath.nudgeNormalized(a.xNorm, dx),
                    yNorm = ClickRateMath.nudgeNormalized(a.yNorm, dy),
                )
                is ClickAction.Hold -> a.copy(
                    xNorm = ClickRateMath.nudgeNormalized(a.xNorm, dx),
                    yNorm = ClickRateMath.nudgeNormalized(a.yNorm, dy),
                )
                is ClickAction.Swipe -> a.copy(
                    startXNorm = ClickRateMath.nudgeNormalized(a.startXNorm, dx),
                    startYNorm = ClickRateMath.nudgeNormalized(a.startYNorm, dy),
                    endXNorm = ClickRateMath.nudgeNormalized(a.endXNorm, dx),
                    endYNorm = ClickRateMath.nudgeNormalized(a.endYNorm, dy),
                )
                is ClickAction.MultiTap -> a.copy(
                    points = a.points.map { pt ->
                        NormalizedPoint(
                            xNorm = ClickRateMath.nudgeNormalized(pt.xNorm, dx),
                            yNorm = ClickRateMath.nudgeNormalized(pt.yNorm, dy),
                        )
                    },
                )
                else -> a
            }
            current.copy(action = nextAction)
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

    fun captureBackdropWithShizuku() {
        if (_uiState.value.backdropCapturingSeconds != null) return
        val profile = _uiState.value.editingProfile ?: return
        shizukuBridge.refresh()
        if (shizukuBridge.state.value !is ShizukuState.Ready) {
            emitMessage("Authorize Shizuku to capture target app screenshots (or use Gallery)")
            return
        }
        viewModelScope.launch(dispatchers.io) {
            val extCache = application.externalCacheDir
            try {
                extCache?.mkdirs()
            } catch (_: SecurityException) {
                // Best-effort; shell process will also try to create parent.
            }

            val targetPkg = profile.targetPackageName
            if (!targetPkg.isNullOrBlank()) {
                val launchIntent = application.packageManager.getLaunchIntentForPackage(targetPkg)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (launchIntent != null) {
                    try {
                        withContext(dispatchers.main) {
                            application.startActivity(launchIntent)
                        }
                    } catch (_: Exception) {
                        emitMessage("Switch to your target app — capturing in 3s…")
                    }
                } else {
                    emitMessage("Switch to your target app — capturing in 3s…")
                }
            } else {
                emitMessage("Switch to your target app — capturing in 3s…")
            }

            val rawPath = ScreenshotPathValidator.expectedBackdropPath(application.packageName)
            val rawFile = File(rawPath)
            val captured = try {
                for (sec in 3 downTo 1) {
                    _uiState.update { it.copy(backdropCapturingSeconds = sec) }
                    delay(1_000L)
                }
                shizukuBridge.captureBackdropScreenshot(rawPath)
            } finally {
                _uiState.update { it.copy(backdropCapturingSeconds = null) }
            }

            val decoded = if (captured && rawFile.isFile) {
                decodeDownsampledFile(rawFile)
            } else {
                null
            }
            if (decoded != null) {
                saveBackdropJpeg(profile.id, decoded)
            }
            try {
                rawFile.delete()
            } catch (_: SecurityException) {
                // Ignore transient cleanup failure.
            }
            shizukuBridge.bringHostAppToFront()
            if (decoded != null) {
                if (_uiState.value.editingProfileId == profile.id) {
                    _uiState.update { it.copy(backdropBitmap = decoded.asImageBitmap()) }
                }
                emitMessage("Captured target app screen")
            } else {
                emitMessage("Screenshot capture failed — try Gallery import instead")
            }
        }
    }

    fun importBackdropFromUri(uriString: String) {
        val profileId = _uiState.value.editingProfileId ?: return
        viewModelScope.launch(dispatchers.io) {
            val decoded = try {
                decodeDownsampledUri(uriString)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
            if (decoded == null) {
                emitMessage("Could not load selected image")
                return@launch
            }
            saveBackdropJpeg(profileId, decoded)
            if (_uiState.value.editingProfileId == profileId) {
                _uiState.update { it.copy(backdropBitmap = decoded.asImageBitmap()) }
            }
            emitMessage("Loaded screenshot backdrop")
        }
    }

    fun clearBackdrop() {
        val profileId = _uiState.value.editingProfileId ?: return
        viewModelScope.launch(dispatchers.io) {
            try {
                backdropFileFor(profileId).delete()
            } catch (_: SecurityException) {
                // Ignore.
            }
            _uiState.update { it.copy(backdropBitmap = null) }
        }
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

    fun showMessage(message: String) {
        emitMessage(message)
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        try {
            File(ScreenshotPathValidator.expectedBackdropPath(application.packageName)).delete()
        } catch (_: SecurityException) {
            // Best-effort cleanup of transient capture file.
        }
    }

    private fun refreshDisplayMetrics() {
        val wm = application.getSystemService(WindowManager::class.java)
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val dm = application.resources.displayMetrics
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
        _uiState.update { it.copy(displayWidthPx = w, displayHeightPx = h) }
    }

    private fun loadInstalledAppsInternal() {
        _uiState.update { it.copy(appsLoading = true) }
        val pm = application.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (_: RuntimeException) {
            emptyList()
        }
        val ownPkg = application.packageName
        val items = resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName?.takeIf { it.isNotBlank() && it != ownPkg } ?: return@mapNotNull null
            val label = try {
                info.loadLabel(pm).toString().trim().ifEmpty { pkg }
            } catch (_: RuntimeException) {
                pkg
            }
            LaunchableAppItem(packageName = pkg, label = label)
        }
            .distinctBy { it.packageName }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        _uiState.update { it.copy(installedApps = items, appsLoading = false) }
    }

    private fun backdropFileFor(profileId: String): File {
        val safeId = profileId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "default" }
        val dir = File(application.cacheDir, "autoclicker_backdrops")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return File(dir, "$safeId.jpg")
    }

    private fun saveBackdropJpeg(profileId: String, bitmap: Bitmap) {
        try {
            val dest = backdropFileFor(profileId)
            FileOutputStream(dest).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                out.flush()
            }
        } catch (_: IOException) {
            // Non-fatal: in-memory bitmap still works for this session.
        }
    }

    private fun decodeDownsampledFile(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_BACKDROP_SIDE_PX)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun decodeDownsampledUri(uriString: String): Bitmap? {
        val uri = uriString.toUri()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        application.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null
        val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_BACKDROP_SIDE_PX)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return application.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }

    private fun computeSampleSize(width: Int, height: Int, maxSide: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        var longest = max(width, height)
        while (longest / sample > maxSide) {
            sample *= 2
        }
        return sample
    }

    private fun emitMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    private companion object {
        const val MAX_BACKDROP_SIDE_PX = 1080
    }

    class Factory(
        private val application: Application,
        private val repository: ClickProfileRepository,
        private val shizukuBridge: ShizukuBridge,
        private val dispatchers: CoroutineDispatchers,
        private val autoStart: Boolean = false,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AutoClickerViewModel(application, repository, shizukuBridge, dispatchers, autoStart) as T
        }
    }
}
