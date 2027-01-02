package io.github.nrshafi.kerf.tools.autoclicker.service

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.KeyEvent
import android.view.WindowManager
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.shizuku.ShizukuInputSession
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileRepository
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.GlobalNavAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import io.github.nrshafi.kerf.tools.autoclicker.engine.ClickScheduler
import io.github.nrshafi.kerf.tools.autoclicker.engine.CoordinateMapper
import io.github.nrshafi.kerf.tools.autoclicker.engine.Humanizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shizuku-only Auto Clicker runner.
 * Dispatches tap, hold, swipe, multi-tap, and global key actions through Shizuku shell input
 * (`ICacheCleanerService`) with zero AccessibilityService and zero SYSTEM_ALERT_WINDOW permissions.
 */
class ShizukuAutoClickerRunner(
    private val application: Application,
    private val repository: ClickProfileRepository,
    private val shizukuBridge: ShizukuBridge,
    private val dispatchers: CoroutineDispatchers,
) : AutoClickerRunnerHandle {

    private val runnerScope = CoroutineScope(SupervisorJob() + dispatchers.main)
    private val humanizer = Humanizer()
    private val scheduler = ClickScheduler(humanizer)
    private val isPausedFlow = MutableStateFlow(false)

    private var activeProfile: ClickProfile? = null
    private var executionJob: Job? = null
    private var shizukuSession: ShizukuInputSession? = null
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                val shouldStop = activeProfile?.stopOnScreenOff ?: true
                if (shouldStop && executionJob?.isActive == true) {
                    stop(StopReason.SCREEN_OFF)
                }
            }
        }
    }

    init {
        AutoClickerRuntimeBridge.attachRunner(this)
    }

    override fun start(profileId: String): Boolean {
        val currentJob = executionJob
        if (currentJob != null && currentJob.isActive) {
            currentJob.cancel()
            executionJob = null
        }
        isPausedFlow.value = false
        registerScreenOffReceiver()

        executionJob = runnerScope.launch {
            val payload = repository.load()
            val chosen = payload.profiles.firstOrNull { it.id == profileId }
                ?: payload.profiles.firstOrNull()
            if (chosen == null) {
                finishIdle(StopReason.NO_ENABLED_STEPS)
                return@launch
            }

            val (startW, startH) = displaySizePx()
            val profile = chosen.copy(
                recordedOrientation = CoordinateMapper.orientationFor(startW, startH),
            )
            activeProfile = profile

            // Open Shizuku input session before countdown so failures surface immediately.
            val session = shizukuBridge.openInputSession().getOrNull()
            if (session == null) {
                finishIdle(StopReason.SHIZUKU_UNAVAILABLE)
                return@launch
            }
            shizukuSession = session

            val targetPkg = profile.targetPackageName
            if (!targetPkg.isNullOrBlank()) {
                try {
                    val launchIntent = application.packageManager.getLaunchIntentForPackage(targetPkg)
                        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (launchIntent != null) {
                        application.startActivity(launchIntent)
                    }
                } catch (_: Exception) {
                    // Best-effort target app launch; user can still switch manually during countdown.
                }
            }

            val stopReason = try {
                val countdown = profile.startDelaySeconds.coerceIn(0, 15)
                if (countdown > 0) {
                    for (sec in countdown downTo 1) {
                        AutoClickerRuntimeBridge.updateState {
                            it.copy(
                                executionMode = ExecutionMode.COUNTDOWN,
                                activeProfileId = profile.id,
                                countdownSeconds = sec,
                                lastStopReason = null,
                                orientationWarning = false,
                            )
                        }
                        delay(1_000L)
                    }
                }

                val (runW, runH) = displaySizePx()
                if (CoordinateMapper.isOrientationMismatch(profile.recordedOrientation, runW, runH)) {
                    AutoClickerRuntimeBridge.updateState { it.copy(orientationWarning = true) }
                    StopReason.ORIENTATION_CHANGED
                } else {
                    AutoClickerRuntimeBridge.updateState {
                        it.copy(
                            executionMode = ExecutionMode.RUNNING,
                            activeProfileId = profile.id,
                            completedCycles = 0,
                            countdownSeconds = 0,
                            lastStopReason = null,
                            orientationWarning = false,
                        )
                    }
                    scheduler.run(
                        profile = profile,
                        isPaused = isPausedFlow,
                        executeStep = { step, _ -> dispatchStep(step, profile, session) },
                        delayFn = { ms -> delay(ms) },
                        onProgress = { progress ->
                            AutoClickerRuntimeBridge.updateState {
                                it.copy(
                                    completedCycles = progress.completedCycles,
                                    activeStepId = progress.activeStepId,
                                    remainingMillis = progress.remainingMillis,
                                )
                            }
                        },
                    )
                }
            } finally {
                val activeSession = shizukuSession
                shizukuSession = null
                activeSession?.close()
                unregisterScreenOffReceiver()
            }

            finishIdle(stopReason)
        }
        return true
    }

    override fun togglePlayPause() {
        val job = executionJob ?: return
        if (!job.isActive) return
        val mode = AutoClickerRuntimeBridge.state.value.executionMode
        if (mode == ExecutionMode.COUNTDOWN) return
        val nextPaused = !isPausedFlow.value
        isPausedFlow.value = nextPaused
        AutoClickerRuntimeBridge.updateState {
            it.copy(executionMode = if (nextPaused) ExecutionMode.PAUSED else ExecutionMode.RUNNING)
        }
    }

    override fun stop(reason: StopReason) {
        val hadJob = executionJob != null
        executionJob?.cancel()
        executionJob = null
        isPausedFlow.value = false
        val session = shizukuSession
        shizukuSession = null
        if (session != null) {
            runnerScope.launch { session.close() }
        }
        unregisterScreenOffReceiver()
        if (hadJob || AutoClickerRuntimeBridge.state.value.isActive) {
            finishIdle(reason)
        }
    }

    override fun refreshActiveProfileFromRepository() {
        val currentId = activeProfile?.id ?: return
        runnerScope.launch {
            val refreshed = repository.readSnapshot().profiles.firstOrNull { it.id == currentId }
                ?: return@launch
            activeProfile = refreshed
        }
    }

    private suspend fun dispatchStep(
        step: ClickStep,
        profile: ClickProfile,
        session: ShizukuInputSession,
    ): Boolean {
        val (widthPx, heightPx) = displaySizePx()
        if (CoordinateMapper.isOrientationMismatch(profile.recordedOrientation, widthPx, heightPx)) {
            AutoClickerRuntimeBridge.updateState { it.copy(orientationWarning = true) }
            stop(StopReason.ORIENTATION_CHANGED)
            return false
        }
        return when (val action = step.action) {
            is ClickAction.Tap -> {
                val pt = humanizer.scatterPoint(
                    CoordinateMapper.toPixel(action.xNorm, action.yNorm, widthPx, heightPx),
                    profile.humanization,
                    widthPx,
                    heightPx,
                )
                session.tap(pt.x.roundToInt(), pt.y.roundToInt())
            }
            is ClickAction.Hold -> {
                val pt = humanizer.scatterPoint(
                    CoordinateMapper.toPixel(action.xNorm, action.yNorm, widthPx, heightPx),
                    profile.humanization,
                    widthPx,
                    heightPx,
                )
                val dur = humanizer.jitterDurationMs(action.holdDurationMs, profile.humanization, minDurationMs = 100L)
                session.swipe(pt.x.roundToInt(), pt.y.roundToInt(), pt.x.roundToInt(), pt.y.roundToInt(), dur.toInt())
            }
            is ClickAction.Swipe -> {
                val p1 = humanizer.scatterPoint(
                    CoordinateMapper.toPixel(action.startXNorm, action.startYNorm, widthPx, heightPx),
                    profile.humanization,
                    widthPx,
                    heightPx,
                )
                val p2 = humanizer.scatterPoint(
                    CoordinateMapper.toPixel(action.endXNorm, action.endYNorm, widthPx, heightPx),
                    profile.humanization,
                    widthPx,
                    heightPx,
                )
                val dur = humanizer.jitterDurationMs(action.swipeDurationMs, profile.humanization, minDurationMs = 50L)
                session.swipe(p1.x.roundToInt(), p1.y.roundToInt(), p2.x.roundToInt(), p2.y.roundToInt(), dur.toInt())
            }
            is ClickAction.MultiTap -> {
                if (action.points.isEmpty()) return true
                var allOk = true
                for (rawPt in action.points) {
                    val pt = humanizer.scatterPoint(
                        CoordinateMapper.toPixel(rawPt.xNorm, rawPt.yNorm, widthPx, heightPx),
                        profile.humanization,
                        widthPx,
                        heightPx,
                    )
                    if (!session.tap(pt.x.roundToInt(), pt.y.roundToInt())) {
                        allOk = false
                    }
                }
                allOk
            }
            is ClickAction.GlobalAction -> {
                val code = when (action.type) {
                    GlobalNavAction.BACK -> KeyEvent.KEYCODE_BACK
                    GlobalNavAction.HOME -> KeyEvent.KEYCODE_HOME
                    GlobalNavAction.RECENTS -> KeyEvent.KEYCODE_APP_SWITCH
                }
                session.keyEvent(code)
            }
            is ClickAction.DelayOnly -> true
        }
    }

    private fun finishIdle(reason: StopReason) {
        executionJob = null
        isPausedFlow.value = false
        AutoClickerRuntimeBridge.updateState {
            it.copy(
                executionMode = ExecutionMode.IDLE,
                activeStepId = null,
                countdownSeconds = 0,
                remainingMillis = null,
                lastStopReason = reason,
            )
        }
    }

    private fun displaySizePx(): Pair<Int, Int> {
        val wm = application.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val dm = application.resources.displayMetrics
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
    }

    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                application.registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                application.registerReceiver(screenOffReceiver, filter)
            }
            screenOffReceiverRegistered = true
        } catch (_: RuntimeException) {
            screenOffReceiverRegistered = false
        }
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenOffReceiverRegistered) return
        try {
            application.unregisterReceiver(screenOffReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        } finally {
            screenOffReceiverRegistered = false
        }
    }
}
