package io.github.nrshafi.kerf.tools.light.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.plugin.LocalVolumeKeyRegistry
import io.github.nrshafi.kerf.core.plugin.VolumeKeyDirection
import io.github.nrshafi.kerf.core.plugin.VolumeKeyHandler
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun FullScreenLightOverlay(
    colorArgb: Int,
    brightness: Float,
    displayOnFactor: Float,
    isSignalScreenFlash: Boolean,
    signalFlashOn: Boolean,
    onBrightnessChange: (Float) -> Unit,
    onNudgeBrightness: (Float) -> Unit,
    onCyclePreset: (Int) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val volumeRegistry = LocalVolumeKeyRegistry.current
    var controlsLocked by remember { mutableStateOf(false) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var horizontalSwiped by remember { mutableStateOf(false) }
    val latestNudge by rememberUpdatedState(onNudgeBrightness)
    val latestExit by rememberUpdatedState(onExit)

    BackHandler {
        if (!controlsLocked) {
            onExit()
        }
    }

    // Immersive bars + FLAG_KEEP_SCREEN_ON + screenBrightness override cleanly restored on exit.
    DisposableEffect(context) {
        val activity = context as? Activity
        val window = activity?.window
        val previousBrightness = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val previousBehavior = insetsController?.systemBarsBehavior
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = window.attributes
                lp.screenBrightness = previousBrightness
                window.attributes = lp
                insetsController?.show(WindowInsetsCompat.Type.systemBars())
                if (previousBehavior != null) {
                    insetsController.systemBarsBehavior = previousBehavior
                }
            }
        }
    }

    DisposableEffect(context, brightness, isSignalScreenFlash, signalFlashOn) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = if (isSignalScreenFlash && !signalFlashOn) 0.05f else brightness.coerceIn(0.05f, 1.0f)
            window.attributes = lp
        }
        onDispose {}
    }

    DisposableEffect(volumeRegistry, controlsLocked) {
        val handler = VolumeKeyHandler { direction ->
            if (!controlsLocked) {
                latestNudge(if (direction == VolumeKeyDirection.UP) 0.08f else -0.08f)
                true
            } else {
                false
            }
        }
        volumeRegistry?.register(handler)
        onDispose { volumeRegistry?.unregister(handler) }
    }

    val effectiveColor = if (isSignalScreenFlash && !signalFlashOn) {
        Color.Black
    } else {
        val base = Color(colorArgb)
        Color(
            red = (base.red * displayOnFactor).coerceIn(0f, 1f),
            green = (base.green * displayOnFactor).coerceIn(0f, 1f),
            blue = (base.blue * displayOnFactor).coerceIn(0f, 1f),
            alpha = 1f,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(effectiveColor)
            .pointerInput(controlsLocked, brightness) {
                detectTapGestures(
                    onDoubleTap = {
                        if (!controlsLocked) latestExit()
                    },
                )
            }
            .pointerInput(controlsLocked) {
                detectDragGestures(
                    onDragStart = {
                        dragAccumX = 0f
                        horizontalSwiped = false
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (controlsLocked) return@detectDragGestures
                        if (abs(dragAmount.y) >= abs(dragAmount.x)) {
                            val delta = -dragAmount.y / 900f
                            onNudgeBrightness(delta)
                        } else if (!horizontalSwiped) {
                            dragAccumX += dragAmount.x
                            if (abs(dragAccumX) > 120f) {
                                horizontalSwiped = true
                                onCyclePreset(if (dragAccumX > 0f) 1 else -1)
                            }
                        }
                    },
                )
            },
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.42f),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp, start = 24.dp, end = 24.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = "${(brightness * 100f).roundToInt()}% brightness",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                    Text(
                        text = if (controlsLocked) "Controls locked" else "Drag up/down • Swipe preset • 2× tap exit",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(onClick = { controlsLocked = !controlsLocked }) {
                    Icon(
                        painter = painterResource(if (controlsLocked) R.drawable.ic_lock else R.drawable.ic_lock_open),
                        contentDescription = if (controlsLocked) "Unlock controls" else "Lock controls",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (!controlsLocked) {
                    IconButton(onClick = onExit) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Exit full screen light",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}
