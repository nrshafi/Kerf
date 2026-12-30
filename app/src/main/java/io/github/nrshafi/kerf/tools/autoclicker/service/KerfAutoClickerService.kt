package io.github.nrshafi.kerf.tools.autoclicker.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.PixelFormat
import androidx.core.graphics.toColorInt
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import io.github.nrshafi.kerf.core.shizuku.ShizukuInputSession
import io.github.nrshafi.kerf.shell.KerfApplication
import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileJson
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickBackend
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.GlobalNavAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.NormalizedPoint
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import io.github.nrshafi.kerf.tools.autoclicker.engine.ClickScheduler
import io.github.nrshafi.kerf.tools.autoclicker.engine.CoordinateMapper
import io.github.nrshafi.kerf.tools.autoclicker.engine.Humanizer
import io.github.nrshafi.kerf.tools.autoclicker.overlay.ControlPillView
import io.github.nrshafi.kerf.tools.autoclicker.overlay.SwipePathOverlayView
import io.github.nrshafi.kerf.tools.autoclicker.overlay.SwipeVectorSpec
import io.github.nrshafi.kerf.tools.autoclicker.overlay.TargetReticleView
import io.github.nrshafi.kerf.tools.autoclicker.overlay.dpToPx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Gesture-only AccessibilityService for Kerf Auto Clicker.
 * canRetrieveWindowContent="false", accessibilityEventTypes="", zero screen reading.
 * Handles TYPE_ACCESSIBILITY_OVERLAY windows, pass-through touch switching, screen-off safety,
 * orientation-change stop, and optional Volume Down emergency kill switch while running.
 */
class KerfAutoClickerService : AccessibilityService(), AutoClickerServiceHandle {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val humanizer = Humanizer()
    private val scheduler = ClickScheduler(humanizer)
    private val isPausedFlow = MutableStateFlow(false)

    private var windowManager: WindowManager? = null
    private var pillView: ControlPillView? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var swipeOverlayView: SwipePathOverlayView? = null
    private val reticleEntries = mutableListOf<ReticleEntry>()

    private var activeProfile: ClickProfile? = null
    private var executionJob: Job? = null
    private var shizukuSession: ShizukuInputSession? = null
    private var targetsVisible = true
    private var pillCollapsed = false
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                val shouldStop = activeProfile?.stopOnScreenOff ?: true
                if (shouldStop && executionJob != null) {
                    stopExecution(StopReason.SCREEN_OFF)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WindowManager::class.java)
        registerScreenOffReceiver()
        AutoClickerRuntimeBridge.attachService(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: zero event snooping or screen reading.
    }

    override fun onInterrupt() {
        stopExecution(StopReason.USER_STOPPED)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val profile = activeProfile
        val running = executionJob?.isActive == true
        if (running && profile?.volumeKeyStopEnabled == true && event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                stopExecution(StopReason.VOLUME_KEY_STOP)
            }
            return true
        }
        return false
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val profile = activeProfile ?: return
        val (w, h) = displaySizePx()
        val mismatch = CoordinateMapper.isOrientationMismatch(profile.recordedOrientation, w, h)
        AutoClickerRuntimeBridge.updateState { it.copy(orientationWarning = mismatch) }
        if (mismatch && executionJob?.isActive == true) {
            stopExecution(StopReason.ORIENTATION_CHANGED)
        } else if (pillView != null) {
            rebuildTargetOverlays()
        }
    }

    override fun onDestroy() {
        stopExecution(StopReason.USER_STOPPED)
        removeAllOverlays()
        unregisterScreenOffReceiver()
        AutoClickerRuntimeBridge.detachService(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun showOverlay(profileId: String) {
        serviceScope.launch {
            val container = (application as? KerfApplication)?.appContainer ?: return@launch
            val payload = container.clickProfileRepository.load()
            val chosen = payload.profiles.firstOrNull { it.id == profileId }
                ?: payload.profiles.firstOrNull()
                ?: return@launch
            val (w, h) = displaySizePx()
            activeProfile = chosen.copy(
                recordedOrientation = CoordinateMapper.orientationFor(w, h),
            )
            ensureOverlayMounted()
            rebuildTargetOverlays()
            AutoClickerRuntimeBridge.updateState {
                it.copy(
                    isOverlayVisible = true,
                    activeProfileId = chosen.id,
                    executionMode = ExecutionMode.IDLE,
                    orientationWarning = false,
                )
            }
            updatePillUi()
        }
    }

    override fun hideOverlay() {
        stopExecution(StopReason.USER_STOPPED)
        removeAllOverlays()
        AutoClickerRuntimeBridge.updateState {
            it.copy(
                isOverlayVisible = false,
                executionMode = ExecutionMode.IDLE,
                activeStepId = null,
            )
        }
    }

    override fun refreshActiveProfileFromRepository() {
        val currentId = activeProfile?.id ?: return
        serviceScope.launch {
            val container = (application as? KerfApplication)?.appContainer ?: return@launch
            val refreshed = container.clickProfileRepository.readSnapshot().profiles.firstOrNull { it.id == currentId }
                ?: return@launch
            activeProfile = refreshed
            if (pillView != null) {
                rebuildTargetOverlays()
                applyOverlayTouchability(running = executionJob?.isActive == true && !isPausedFlow.value)
                updatePillUi()
            }
        }
    }

    override fun togglePlayPause() {
        val runningJob = executionJob
        if (runningJob == null || !runningJob.isActive) {
            startExecution()
        } else {
            val nextPaused = !isPausedFlow.value
            isPausedFlow.value = nextPaused
            applyOverlayTouchability(running = !nextPaused)
            AutoClickerRuntimeBridge.updateState {
                it.copy(executionMode = if (nextPaused) ExecutionMode.PAUSED else ExecutionMode.RUNNING)
            }
            updatePillUi()
        }
    }

    override fun stopExecution(reason: StopReason) {
        executionJob?.cancel()
        executionJob = null
        isPausedFlow.value = false
        val session = shizukuSession
        shizukuSession = null
        if (session != null) {
            serviceScope.launch { session.close() }
        }
        applyOverlayTouchability(running = false)
        AutoClickerRuntimeBridge.updateState {
            it.copy(
                executionMode = ExecutionMode.IDLE,
                activeStepId = null,
                remainingMillis = null,
                lastStopReason = reason,
            )
        }
        updatePillUi()
    }

    private fun startExecution() {
        val profile = activeProfile ?: return
        val (w, h) = displaySizePx()
        if (CoordinateMapper.isOrientationMismatch(profile.recordedOrientation, w, h)) {
            AutoClickerRuntimeBridge.updateState {
                it.copy(orientationWarning = true, lastStopReason = StopReason.ORIENTATION_CHANGED)
            }
            return
        }

        isPausedFlow.value = false
        // Immediately switch all reticles to FLAG_NOT_TOUCHABLE + dimmed alpha so clicks pass straight through.
        applyOverlayTouchability(running = true)
        AutoClickerRuntimeBridge.updateState {
            it.copy(
                executionMode = ExecutionMode.RUNNING,
                completedCycles = 0,
                lastStopReason = null,
                orientationWarning = false,
            )
        }
        updatePillUi()

        executionJob = serviceScope.launch {
            var openedSession: ShizukuInputSession? = null
            if (profile.backend == ClickBackend.SHIZUKU) {
                val container = (application as? KerfApplication)?.appContainer
                openedSession = container?.shizukuBridge?.openInputSession()?.getOrNull()
                shizukuSession = openedSession
            }

            val stopReason = try {
                scheduler.run(
                    profile = profile,
                    isPaused = isPausedFlow,
                    executeStep = { step, _ -> dispatchStep(step, profile, openedSession) },
                    delayFn = { ms -> delay(ms) },
                    onProgress = { progress ->
                        AutoClickerRuntimeBridge.updateState {
                            it.copy(
                                completedCycles = progress.completedCycles,
                                activeStepId = progress.activeStepId,
                                remainingMillis = progress.remainingMillis,
                            )
                        }
                        updatePillUi()
                    },
                )
            } finally {
                val s = shizukuSession
                shizukuSession = null
                s?.close()
            }

            executionJob = null
            isPausedFlow.value = false
            applyOverlayTouchability(running = false)
            AutoClickerRuntimeBridge.updateState {
                it.copy(
                    executionMode = ExecutionMode.IDLE,
                    activeStepId = null,
                    remainingMillis = null,
                    lastStopReason = stopReason,
                )
            }
            updatePillUi()
        }
    }

    private suspend fun dispatchStep(
        step: ClickStep,
        profile: ClickProfile,
        session: ShizukuInputSession?,
    ): Boolean {
        val (widthPx, heightPx) = displaySizePx()
        val useShizuku = profile.backend == ClickBackend.SHIZUKU && session != null
        return when (val action = step.action) {
            is ClickAction.Tap -> {
                val pt = humanizer.scatterPoint(
                    CoordinateMapper.toPixel(action.xNorm, action.yNorm, widthPx, heightPx),
                    profile.humanization,
                    widthPx,
                    heightPx,
                )
                if (useShizuku) {
                    session.tap(pt.x.roundToInt(), pt.y.roundToInt())
                } else {
                    val dur = humanizer.jitterDurationMs(action.pressDurationMs, profile.humanization)
                    dispatchStrokeGesture(
                        listOf(makeLineStroke(pt.x, pt.y, pt.x, pt.y, dur)),
                        timeoutMs = dur + 1_500L,
                    )
                }
            }
            is ClickAction.Hold -> {
                val pt = humanizer.scatterPoint(
                    CoordinateMapper.toPixel(action.xNorm, action.yNorm, widthPx, heightPx),
                    profile.humanization,
                    widthPx,
                    heightPx,
                )
                val dur = humanizer.jitterDurationMs(action.holdDurationMs, profile.humanization, minDurationMs = 100L)
                if (useShizuku) {
                    session.swipe(pt.x.roundToInt(), pt.y.roundToInt(), pt.x.roundToInt(), pt.y.roundToInt(), dur.toInt())
                } else {
                    dispatchStrokeGesture(
                        listOf(makeLineStroke(pt.x, pt.y, pt.x, pt.y, dur)),
                        timeoutMs = dur + 1_500L,
                    )
                }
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
                if (useShizuku) {
                    session.swipe(p1.x.roundToInt(), p1.y.roundToInt(), p2.x.roundToInt(), p2.y.roundToInt(), dur.toInt())
                } else {
                    dispatchStrokeGesture(
                        listOf(makeLineStroke(p1.x, p1.y, p2.x, p2.y, dur)),
                        timeoutMs = dur + 1_500L,
                    )
                }
            }
            is ClickAction.MultiTap -> {
                val maxStrokes = GestureDescription.getMaxStrokeCount().coerceAtLeast(1)
                val pts = action.points.take(maxStrokes).map {
                    humanizer.scatterPoint(
                        CoordinateMapper.toPixel(it.xNorm, it.yNorm, widthPx, heightPx),
                        profile.humanization,
                        widthPx,
                        heightPx,
                    )
                }
                if (pts.isEmpty()) return true
                val dur = humanizer.jitterDurationMs(action.pressDurationMs, profile.humanization)
                val strokes = pts.map { makeLineStroke(it.x, it.y, it.x, it.y, dur) }
                dispatchStrokeGesture(strokes, timeoutMs = dur + 1_500L)
            }
            is ClickAction.GlobalAction -> {
                if (useShizuku) {
                    val code = when (action.type) {
                        GlobalNavAction.BACK -> KeyEvent.KEYCODE_BACK
                        GlobalNavAction.HOME -> KeyEvent.KEYCODE_HOME
                        GlobalNavAction.RECENTS -> KeyEvent.KEYCODE_APP_SWITCH
                    }
                    session.keyEvent(code)
                } else {
                    val globalId = when (action.type) {
                        GlobalNavAction.BACK -> GLOBAL_ACTION_BACK
                        GlobalNavAction.HOME -> GLOBAL_ACTION_HOME
                        GlobalNavAction.RECENTS -> GLOBAL_ACTION_RECENTS
                    }
                    performGlobalAction(globalId)
                }
            }
            is ClickAction.DelayOnly -> true
        }
    }

    private fun makeLineStroke(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Long,
    ): GestureDescription.StrokeDescription {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(if (x1 == x2 && y1 == y2) x2 + 0.5f else x2, y2)
        }
        return GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L))
    }

    private suspend fun dispatchStrokeGesture(
        strokes: List<GestureDescription.StrokeDescription>,
        timeoutMs: Long,
    ): Boolean {
        val builder = GestureDescription.Builder()
        strokes.forEach { builder.addStroke(it) }
        val gesture = builder.build()
        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val callback = object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
                val accepted = dispatchGesture(gesture, callback, mainHandler)
                if (!accepted && cont.isActive) {
                    cont.resume(false)
                }
            }
        }
        // Treat timeout as false so the scheduler stops cleanly rather than piling up gestures.
        return result == true
    }

    private fun ensureOverlayMounted() {
        val wm = windowManager ?: return
        if (swipeOverlayView == null) {
            val view = SwipePathOverlayView(this)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            )
            wm.addView(view, lp)
            swipeOverlayView = view
        }
        if (pillView == null) {
            val (_, h) = displaySizePx()
            val (initialMinY, initialMaxY) = safeVerticalBoundsPx()
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dpToPx(this@KerfAutoClickerService, 8)
                y = (h * 0.25f).roundToInt().coerceIn(initialMinY, initialMaxY)
            }
            val view = ControlPillView(
                context = this,
                onDragStart = {},
                onDragBy = { dx, dy ->
                    val current = pillParams ?: return@ControlPillView
                    val (curW, _) = displaySizePx()
                    val (minY, maxY) = safeVerticalBoundsPx()
                    current.x = (current.x + dx.roundToInt()).coerceIn(0, (curW - dpToPx(this, 56)).coerceAtLeast(0))
                    current.y = (current.y + dy.roundToInt()).coerceIn(minY, maxY)
                    pillView?.let { wm.updateViewLayout(it, current) }
                },
                onDragEnd = { snapPillToEdge() },
                onPlayPause = { togglePlayPause() },
                onAddTap = { addQuickStep(isSwipe = false) },
                onAddSwipe = { addQuickStep(isSwipe = true) },
                onToggleTargets = {
                    targetsVisible = !targetsVisible
                    AutoClickerRuntimeBridge.updateState { it.copy(targetsVisible = targetsVisible) }
                    applyTargetVisibility()
                    updatePillUi()
                },
                onToggleCollapse = {
                    pillCollapsed = !pillCollapsed
                    updatePillUi()
                    snapPillToEdge()
                },
                onClose = { hideOverlay() },
            )
            pillParams = lp
            pillView = view
            wm.addView(view, lp)
        }
    }

    private fun snapPillToEdge() {
        val wm = windowManager ?: return
        val view = pillView ?: return
        val params = pillParams ?: return
        val (w, _) = displaySizePx()
        val (minY, maxY) = safeVerticalBoundsPx()
        val margin = dpToPx(this, 8)
        val viewWidth = view.width.takeIf { it > 0 } ?: dpToPx(this, 56)
        params.x = if (params.x + viewWidth / 2 < w / 2) margin else (w - viewWidth - margin).coerceAtLeast(margin)
        params.y = params.y.coerceIn(minY, maxY)
        wm.updateViewLayout(view, params)
    }

    private fun addQuickStep(isSwipe: Boolean) {
        val profile = activeProfile ?: return
        val nextIndex = profile.steps.size
        val offset = ((nextIndex % 5) * 0.06f)
        val action = if (isSwipe) {
            ClickAction.Swipe(
                startXNorm = (0.35f + offset).coerceAtMost(0.75f),
                startYNorm = 0.62f,
                endXNorm = (0.35f + offset).coerceAtMost(0.75f),
                endYNorm = 0.34f,
                swipeDurationMs = 280L,
            )
        } else {
            ClickAction.Tap(
                xNorm = (0.42f + offset).coerceAtMost(0.85f),
                yNorm = (0.46f + offset).coerceAtMost(0.82f),
                pressDurationMs = 35L,
            )
        }
        val newStep = ClickStep(
            id = UUID.randomUUID().toString(),
            order = nextIndex,
            label = ClickProfileJson.defaultStepLabel(action, nextIndex),
            action = action,
            delayAfterMs = 250L,
            repeatCount = 1,
            enabled = true,
        )
        activeProfile = profile.copy(steps = profile.steps + newStep)
        persistActiveProfile()
        rebuildTargetOverlays()
    }

    private fun rebuildTargetOverlays() {
        val wm = windowManager ?: return
        removeTargetReticlesOnly()
        val profile = activeProfile ?: return
        val (w, h) = displaySizePx()
        val sizeDp = profile.overlaySizeDp.coerceIn(36, 60)
        val halfPx = dpToPx(this, sizeDp) / 2
        val tapAccent = "#FF4FD8EB".toColorInt()
        val swipeStartAccent = "#FF7DDA8B".toColorInt()
        val swipeEndAccent = "#FFFFB74D".toColorInt()

        profile.steps.filter { it.enabled }.forEachIndexed { idx, step ->
            when (val action = step.action) {
                is ClickAction.Tap -> {
                    val px = CoordinateMapper.toPixel(action.xNorm, action.yNorm, w, h)
                    addReticle(
                        stepId = step.id,
                        endpoint = EndpointKind.PRIMARY,
                        label = (idx + 1).toString(),
                        accentColor = tapAccent,
                        sizeDp = sizeDp,
                        centerX = px.x,
                        centerY = px.y,
                        halfPx = halfPx,
                    )
                }
                is ClickAction.Hold -> {
                    val px = CoordinateMapper.toPixel(action.xNorm, action.yNorm, w, h)
                    addReticle(
                        stepId = step.id,
                        endpoint = EndpointKind.PRIMARY,
                        label = "H${idx + 1}",
                        accentColor = swipeEndAccent,
                        sizeDp = sizeDp,
                        centerX = px.x,
                        centerY = px.y,
                        halfPx = halfPx,
                    )
                }
                is ClickAction.Swipe -> {
                    val sPx = CoordinateMapper.toPixel(action.startXNorm, action.startYNorm, w, h)
                    val ePx = CoordinateMapper.toPixel(action.endXNorm, action.endYNorm, w, h)
                    addReticle(step.id, EndpointKind.SWIPE_START, "S${idx + 1}", swipeStartAccent, sizeDp, sPx.x, sPx.y, halfPx)
                    addReticle(step.id, EndpointKind.SWIPE_END, "E${idx + 1}", swipeEndAccent, sizeDp, ePx.x, ePx.y, halfPx)
                }
                is ClickAction.MultiTap -> {
                    action.points.forEachIndexed { ptIdx, pt ->
                        val px = CoordinateMapper.toPixel(pt.xNorm, pt.yNorm, w, h)
                        addReticle(step.id, EndpointKind.MULTI_POINT, "${idx + 1}.${ptIdx + 1}", tapAccent, sizeDp, px.x, px.y, halfPx, multiIndex = ptIdx)
                    }
                }
                is ClickAction.GlobalAction, is ClickAction.DelayOnly -> Unit
            }
        }
        refreshSwipeVectors()
        applyTargetVisibility()
        applyOverlayTouchability(running = executionJob?.isActive == true && !isPausedFlow.value)
        // Keep control pill above reticles.
        pillView?.let { pill ->
            pillParams?.let { lp ->
                try {
                    wm.removeView(pill)
                    wm.addView(pill, lp)
                } catch (_: IllegalArgumentException) {
                    // Ignore if already detached.
                }
            }
        }
    }

    private fun addReticle(
        stepId: String,
        endpoint: EndpointKind,
        label: String,
        accentColor: Int,
        sizeDp: Int,
        centerX: Float,
        centerY: Float,
        halfPx: Int,
        multiIndex: Int = 0,
    ) {
        val wm = windowManager ?: return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (centerX - halfPx).roundToInt()
            y = (centerY - halfPx).roundToInt()
        }
        lateinit var entry: ReticleEntry
        val view = TargetReticleView(
            context = this,
            badgeLabel = label,
            accentColor = accentColor,
            sizeDp = sizeDp,
            onMoved = { dx, dy ->
                val (w, h) = displaySizePx()
                val newCenterX = (params.x + halfPx + dx).coerceIn(4f, (w - 4).toFloat())
                val newCenterY = (params.y + halfPx + dy).coerceIn(4f, (h - 4).toFloat())
                params.x = (newCenterX - halfPx).roundToInt()
                params.y = (newCenterY - halfPx).roundToInt()
                wm.updateViewLayout(entry.view, params)
                val (xn, yn) = CoordinateMapper.toNormalized(newCenterX, newCenterY, w, h)
                updateStepCoordinate(stepId, endpoint, multiIndex, xn, yn)
                refreshSwipeVectors()
            },
            onMoveFinished = { persistActiveProfile() },
            onTapped = { showQuickEditDialog(stepId) },
        )
        entry = ReticleEntry(stepId, endpoint, multiIndex, view, params, halfPx)
        reticleEntries.add(entry)
        wm.addView(view, params)
    }

    private fun updateStepCoordinate(
        stepId: String,
        endpoint: EndpointKind,
        multiIndex: Int,
        xNorm: Float,
        yNorm: Float,
    ) {
        val profile = activeProfile ?: return
        val updatedSteps = profile.steps.map { step ->
            if (step.id != stepId) return@map step
            val newAction = when (val a = step.action) {
                is ClickAction.Tap -> a.copy(xNorm = xNorm, yNorm = yNorm)
                is ClickAction.Hold -> a.copy(xNorm = xNorm, yNorm = yNorm)
                is ClickAction.Swipe -> when (endpoint) {
                    EndpointKind.SWIPE_START -> a.copy(startXNorm = xNorm, startYNorm = yNorm)
                    EndpointKind.SWIPE_END -> a.copy(endXNorm = xNorm, endYNorm = yNorm)
                    else -> a
                }
                is ClickAction.MultiTap -> {
                    val pts = a.points.toMutableList()
                    if (multiIndex in pts.indices) pts[multiIndex] = NormalizedPoint(xNorm, yNorm)
                    a.copy(points = pts)
                }
                else -> a
            }
            step.copy(action = newAction)
        }
        activeProfile = profile.copy(steps = updatedSteps)
    }

    private fun refreshSwipeVectors() {
        val view = swipeOverlayView ?: return
        val profile = activeProfile ?: return
        val (w, h) = displaySizePx()
        val vectors = profile.steps
            .filter { it.enabled }
            .mapNotNull { step ->
                val swipe = step.action as? ClickAction.Swipe ?: return@mapNotNull null
                val p1 = CoordinateMapper.toPixel(swipe.startXNorm, swipe.startYNorm, w, h)
                val p2 = CoordinateMapper.toPixel(swipe.endXNorm, swipe.endYNorm, w, h)
                SwipeVectorSpec(p1.x, p1.y, p2.x, p2.y)
            }
        view.updateVectors(vectors)
    }

    private fun applyTargetVisibility() {
        val vis = if (targetsVisible) View.VISIBLE else View.GONE
        reticleEntries.forEach { it.view.visibility = vis }
        swipeOverlayView?.visibility = vis
    }

    /**
     * Critical safety switch: while running, mark EVERY reticle FLAG_NOT_TOUCHABLE and dim alpha
     * so dispatched gestures pass cleanly through Kerf's overlay to the target app underneath.
     */
    private fun applyOverlayTouchability(running: Boolean) {
        val wm = windowManager ?: return
        val opacity = (activeProfile?.overlayOpacity ?: 0.72f).coerceIn(0.2f, 1.0f)
        val flags = if (running) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        reticleEntries.forEach { entry ->
            entry.params.flags = flags
            entry.view.alpha = if (running) opacity * 0.65f else opacity
            try {
                wm.updateViewLayout(entry.view, entry.params)
            } catch (_: IllegalArgumentException) {
                // Ignore if view removed concurrently.
            }
        }
        swipeOverlayView?.alpha = if (running) opacity * 0.55f else opacity
    }

    private fun updatePillUi() {
        val pill = pillView ?: return
        val rt = AutoClickerRuntimeBridge.state.value
        val running = rt.executionMode == ExecutionMode.RUNNING
        val badge = when {
            running && rt.remainingMillis != null -> "${((rt.remainingMillis + 999L) / 1000L)}s"
            running && rt.completedCycles > 0 -> rt.completedCycles.toString()
            rt.executionMode == ExecutionMode.PAUSED -> "||"
            else -> null
        }
        pill.updateStatus(
            isRunning = running,
            badgeText = badge,
            targetsVisible = targetsVisible,
            isCollapsed = pillCollapsed,
        )
    }

    private fun showQuickEditDialog(stepId: String) {
        val profile = activeProfile ?: return
        val step = profile.steps.firstOrNull { it.id == stepId } ?: return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dpToPx(this@KerfAutoClickerService, 18)
            setPadding(pad, pad / 2, pad, 0)
        }
        val delayLabel = TextView(this).apply {
            text = getString(io.github.nrshafi.kerf.R.string.autoclicker_delay_label)
        }
        val delayInput = EditText(this).apply {
            setText(String.format(Locale.US, "%d", step.delayAfterMs))
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        val repeatLabel = TextView(this).apply {
            text = getString(io.github.nrshafi.kerf.R.string.autoclicker_repeat_label)
        }
        val repeatInput = EditText(this).apply {
            setText(String.format(Locale.US, "%d", step.repeatCount))
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        container.addView(delayLabel)
        container.addView(delayInput)
        container.addView(repeatLabel)
        container.addView(repeatInput)

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(step.label)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val newDelay = delayInput.text.toString().toLongOrNull()?.coerceAtLeast(15L) ?: step.delayAfterMs
                val newRepeat = repeatInput.text.toString().toIntOrNull()?.coerceIn(1, 999) ?: step.repeatCount
                activeProfile = profile.copy(
                    steps = profile.steps.map {
                        if (it.id == stepId) it.copy(delayAfterMs = newDelay, repeatCount = newRepeat) else it
                    },
                )
                persistActiveProfile()
            }
            .setNeutralButton(io.github.nrshafi.kerf.R.string.autoclicker_delete_step) { _, _ ->
                activeProfile = profile.copy(steps = profile.steps.filterNot { it.id == stepId })
                persistActiveProfile()
                rebuildTargetOverlays()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        dialog.show()
    }

    private fun persistActiveProfile() {
        val profile = activeProfile ?: return
        serviceScope.launch {
            val container = (application as? KerfApplication)?.appContainer ?: return@launch
            container.clickProfileRepository.upsertProfile(profile, makeActive = true)
        }
    }

    private fun removeTargetReticlesOnly() {
        val wm = windowManager ?: return
        reticleEntries.forEach { entry ->
            try {
                wm.removeView(entry.view)
            } catch (_: IllegalArgumentException) {
                // Already detached.
            }
        }
        reticleEntries.clear()
    }

    private fun removeAllOverlays() {
        val wm = windowManager ?: return
        removeTargetReticlesOnly()
        swipeOverlayView?.let { v ->
            try {
                wm.removeView(v)
            } catch (_: IllegalArgumentException) {
                // Already detached.
            }
        }
        swipeOverlayView = null
        pillView?.let { v ->
            try {
                wm.removeView(v)
            } catch (_: IllegalArgumentException) {
                // Already detached.
            }
        }
        pillView = null
        pillParams = null
    }

    private fun displaySizePx(): Pair<Int, Int> {
        val wm = windowManager ?: return 1080 to 2400
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels.coerceAtLeast(1) to metrics.heightPixels.coerceAtLeast(1)
        }
    }

    private fun safeVerticalBoundsPx(): Pair<Int, Int> {
        val wm = windowManager ?: return dpToPx(this, 36) to dpToPx(this, 600)
        val (_, h) = displaySizePx()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or
                    WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.navigationBars(),
            )
            val minY = insets.top + dpToPx(this, 8)
            val maxY = (h - insets.bottom - dpToPx(this, 80)).coerceAtLeast(minY)
            minY to maxY
        } else {
            val minY = dpToPx(this, 36)
            val maxY = (h - dpToPx(this, 120)).coerceAtLeast(minY)
            minY to maxY
        }
    }

    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenOffReceiver, filter)
        }
        screenOffReceiverRegistered = true
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenOffReceiverRegistered) return
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        screenOffReceiverRegistered = false
    }

    private enum class EndpointKind {
        PRIMARY,
        SWIPE_START,
        SWIPE_END,
        MULTI_POINT,
    }

    private data class ReticleEntry(
        val stepId: String,
        val endpoint: EndpointKind,
        val multiIndex: Int,
        val view: TargetReticleView,
        val params: WindowManager.LayoutParams,
        val halfPx: Int,
    )
}
