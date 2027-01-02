package io.github.nrshafi.kerf.tools.autoclicker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import io.github.nrshafi.kerf.tools.autoclicker.engine.ClickRateMath
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private data class CanvasHandleRef(
    val stepId: String,
    val stepOrder: Int,
    val kind: CanvasHandleKind,
    val pointIndex: Int,
    val xNorm: Float,
    val yNorm: Float,
    val label: String,
)

@Composable
fun VisualTargetCanvas(
    steps: List<ClickStep>,
    selectedStepId: String?,
    humanization: HumanizationConfig,
    displayWidthPx: Int,
    displayHeightPx: Int,
    backdropBitmap: ImageBitmap?,
    showGrid: Boolean,
    snapToGrid: Boolean,
    isPreviewPlaying: Boolean,
    placeNewTapMode: Boolean,
    onSelectStep: (String) -> Unit,
    onCommitHandleMove: (stepId: String, kind: CanvasHandleKind, pointIndex: Int, xNorm: Float, yNorm: Float) -> Unit,
    onPlaceNewTap: (xNorm: Float, yNorm: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val monoStyle = LocalKerfTypography.current.monoPath
    val textMeasurer = rememberTextMeasurer()
    val sortedSteps = remember(steps) { steps.sortedBy { it.order } }
    val latestSteps by rememberUpdatedState(sortedSteps)
    val latestSelectedId by rememberUpdatedState(selectedStepId)
    val latestSnap by rememberUpdatedState(snapToGrid)
    val latestPlaceNew by rememberUpdatedState(placeNewTapMode)
    val latestSelectStep by rememberUpdatedState(onSelectStep)
    val latestCommitMove by rememberUpdatedState(onCommitHandleMove)
    val latestPlaceTap by rememberUpdatedState(onPlaceNewTap)

    var activeDrag by remember { mutableStateOf<CanvasHandleRef?>(null) }
    var dragNormX by remember { mutableFloatStateOf(0.5f) }
    var dragNormY by remember { mutableFloatStateOf(0.5f) }

    var previewStepId by remember { mutableStateOf<String?>(null) }
    var previewProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPreviewPlaying, sortedSteps) {
        if (!isPreviewPlaying) {
            previewStepId = null
            previewProgress = 0f
            return@LaunchedEffect
        }
        val enabled = sortedSteps.filter { it.enabled }
        if (enabled.isEmpty()) {
            previewStepId = null
            return@LaunchedEffect
        }
        var idx = 0
        while (true) {
            val step = enabled[idx % enabled.size]
            previewStepId = step.id
            val stepsCount = 16
            for (tick in 0..stepsCount) {
                previewProgress = tick.toFloat() / stepsCount.toFloat()
                delay(32L)
            }
            delay(220L)
            idx++
        }
    }

    val safeW = displayWidthPx.coerceAtLeast(1)
    val safeH = displayHeightPx.coerceAtLeast(1)
    val aspect = (safeW.toFloat() / safeH.toFloat()).coerceIn(0.42f, 1.85f)

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.tertiary
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val frameBg = MaterialTheme.colorScheme.surfaceContainerHighest

    val hudText = remember(activeDrag, dragNormX, dragNormY, sortedSteps, selectedStepId, safeW, safeH) {
        val current = activeDrag
        if (current != null) {
            val px = (dragNormX * safeW).roundToInt()
            val py = (dragNormY * safeH).roundToInt()
            String.format(Locale.US, "%s • %d × %d px • %.1f%%, %.1f%%", current.label, px, py, dragNormX * 100f, dragNormY * 100f)
        } else {
            val sel = sortedSteps.firstOrNull { it.id == selectedStepId } ?: sortedSteps.firstOrNull()
            val coords = sel?.let { primaryCoordsOf(it.action) }
            if (coords != null) {
                val px = (coords.first * safeW).roundToInt()
                val py = (coords.second * safeH).roundToInt()
                String.format(Locale.US, "#%d • %d × %d px • %.1f%%, %.1f%%", sel.order + 1, px, py, coords.first * 100f, coords.second * 100f)
            } else {
                "Tap or drag markers to aim"
            }
        }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(
                width = if (activeDrag != null) 2.dp else 1.5.dp,
                color = if (activeDrag != null) primaryColor else outlineColor,
            ),
            color = frameBg,
            modifier = Modifier
                .heightIn(min = 280.dp, max = 420.dp)
                .aspectRatio(aspect),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp)),
            ) {
                if (backdropBitmap != null) {
                    Image(
                        bitmap = backdropBitmap,
                        contentDescription = "Target app screenshot",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.14f)),
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            val hitRadiusPx = 28.dp.toPx()
                            val touchSlop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val h = size.height.coerceAtLeast(1).toFloat()
                                val handles = collectHandles(latestSteps)
                                val selId = latestSelectedId
                                val hit = handles
                                    .sortedBy { if (it.stepId == selId) 0 else 1 }
                                    .minByOrNull { ref ->
                                        val hx = ref.xNorm * w
                                        val hy = ref.yNorm * h
                                        hypot(down.position.x - hx, down.position.y - hy)
                                    }
                                    ?.takeIf { ref ->
                                        hypot(down.position.x - ref.xNorm * w, down.position.y - ref.yNorm * h) <= hitRadiusPx
                                    }

                                if (hit != null) {
                                    down.consume()
                                    latestSelectStep(hit.stepId)
                                    activeDrag = hit
                                    dragNormX = hit.xNorm
                                    dragNormY = hit.yNorm

                                    var pointerActive = true
                                    while (pointerActive) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null || !change.pressed) {
                                            pointerActive = false
                                        } else {
                                            change.consume()
                                            dragNormX = ClickRateMath.snapNormalized(
                                                value = change.position.x / w,
                                                snapEnabled = latestSnap,
                                            )
                                            dragNormY = ClickRateMath.snapNormalized(
                                                value = change.position.y / h,
                                                snapEnabled = latestSnap,
                                            )
                                        }
                                    }
                                    val committed = activeDrag
                                    if (committed != null) {
                                        latestCommitMove(
                                            committed.stepId,
                                            committed.kind,
                                            committed.pointIndex,
                                            dragNormX,
                                            dragNormY,
                                        )
                                    }
                                    activeDrag = null
                                } else {
                                    var movedBeyondSlop = false
                                    var lastPos = down.position
                                    var pointerActive = true
                                    while (pointerActive) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null) {
                                            pointerActive = false
                                        } else {
                                            lastPos = change.position
                                            if (hypot(lastPos.x - down.position.x, lastPos.y - down.position.y) > touchSlop) {
                                                movedBeyondSlop = true
                                            }
                                            if (!change.pressed) {
                                                pointerActive = false
                                            }
                                        }
                                    }
                                    if (!movedBeyondSlop) {
                                        val nx = ClickRateMath.snapNormalized(lastPos.x / w, latestSnap)
                                        val ny = ClickRateMath.snapNormalized(lastPos.y / h, latestSnap)
                                        if (latestPlaceNew) {
                                            latestPlaceTap(nx, ny)
                                        } else {
                                            val sel = latestSteps.firstOrNull { it.id == latestSelectedId }
                                            if (sel != null && (sel.action is ClickAction.Tap || sel.action is ClickAction.Hold)) {
                                                latestCommitMove(sel.id, CanvasHandleKind.PRIMARY, 0, nx, ny)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    val w = size.width
                    val h = size.height

                    // Safe-zone guides when no backdrop screenshot is active.
                    if (backdropBitmap == null) {
                        val safeBandH = h * 0.04f
                        drawRect(
                            color = Color.White.copy(alpha = 0.06f),
                            topLeft = Offset.Zero,
                            size = Size(w, safeBandH),
                        )
                        drawRect(
                            color = Color.White.copy(alpha = 0.06f),
                            topLeft = Offset(0f, h - safeBandH),
                            size = Size(w, safeBandH),
                        )
                    }

                    // Optional 4x4 grid overlay + center crosshairs.
                    if (showGrid) {
                        val gridColor = if (backdropBitmap != null) {
                            Color.White.copy(alpha = 0.28f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        }
                        for (i in 1..3) {
                            val gx = w * (i / 4f)
                            val gy = h * (i / 4f)
                            val strokeW = if (i == 2) 1.5.dp.toPx() else 0.8.dp.toPx()
                            drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = strokeW)
                            drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = strokeW)
                        }
                    }

                    val scatterRadiusPx = (humanization.positionScatterPx.coerceAtLeast(0).toFloat() / safeW.toFloat()) * w
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    val labelStyle = TextStyle(
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )

                    for (step in sortedSteps) {
                        val isSelected = step.id == selectedStepId
                        val isDimmed = !step.enabled
                        val isPreviewActive = previewStepId == step.id
                        val baseAlpha = if (isDimmed) 0.42f else 1f
                        val markerColor = (if (isSelected) primaryColor else secondaryColor).copy(alpha = baseAlpha)

                        fun resolvedPos(kind: CanvasHandleKind, pointIndex: Int, fallbackX: Float, fallbackY: Float): Offset {
                            val d = activeDrag
                            val nx = if (d != null && d.stepId == step.id && d.kind == kind && d.pointIndex == pointIndex) {
                                dragNormX
                            } else {
                                fallbackX
                            }
                            val ny = if (d != null && d.stepId == step.id && d.kind == kind && d.pointIndex == pointIndex) {
                                dragNormY
                            } else {
                                fallbackY
                            }
                            return Offset(nx * w, ny * h)
                        }

                        fun drawScatterIfSelected(center: Offset) {
                            if (isSelected && scatterRadiusPx > 1f) {
                                drawCircle(
                                    color = primaryColor.copy(alpha = 0.22f),
                                    radius = scatterRadiusPx,
                                    center = center,
                                )
                                drawCircle(
                                    color = primaryColor.copy(alpha = 0.65f),
                                    radius = scatterRadiusPx,
                                    center = center,
                                    style = Stroke(width = 1.dp.toPx(), pathEffect = dashEffect),
                                )
                            }
                        }

                        fun drawBadge(center: Offset, text: String, radiusDp: Float, doubleRing: Boolean = false) {
                            val r = radiusDp.dp.toPx()
                            drawCircle(
                                color = Color.White.copy(alpha = baseAlpha),
                                radius = r + 2.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = markerColor,
                                radius = r,
                                center = center,
                            )
                            if (doubleRing) {
                                drawCircle(
                                    color = Color.White.copy(alpha = baseAlpha),
                                    radius = r + 5.dp.toPx(),
                                    center = center,
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }
                            if (isSelected) {
                                val tick = r + 9.dp.toPx()
                                val tickColor = Color.White.copy(alpha = 0.85f)
                                drawLine(tickColor, Offset(center.x - tick, center.y), Offset(center.x - r - 3.dp.toPx(), center.y), 1.5.dp.toPx())
                                drawLine(tickColor, Offset(center.x + r + 3.dp.toPx(), center.y), Offset(center.x + tick, center.y), 1.5.dp.toPx())
                                drawLine(tickColor, Offset(center.x, center.y - tick), Offset(center.x, center.y - r - 3.dp.toPx()), 1.5.dp.toPx())
                                drawLine(tickColor, Offset(center.x, center.y + r + 3.dp.toPx()), Offset(center.x, center.y + tick), 1.5.dp.toPx())
                            }
                            if (isPreviewActive) {
                                val rippleR = r + (22.dp.toPx() * previewProgress)
                                drawCircle(
                                    color = primaryColor.copy(alpha = (1f - previewProgress) * 0.85f),
                                    radius = rippleR,
                                    center = center,
                                    style = Stroke(width = 3.dp.toPx()),
                                )
                            }
                            val layout = textMeasurer.measure(text, style = labelStyle)
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(
                                    center.x - layout.size.width / 2f,
                                    center.y - layout.size.height / 2f,
                                ),
                            )
                        }

                        when (val action = step.action) {
                            is ClickAction.Tap -> {
                                val pt = resolvedPos(CanvasHandleKind.PRIMARY, 0, action.xNorm, action.yNorm)
                                drawScatterIfSelected(pt)
                                drawBadge(pt, "${step.order + 1}", if (isSelected) 14f else 12f)
                            }
                            is ClickAction.Hold -> {
                                val pt = resolvedPos(CanvasHandleKind.PRIMARY, 0, action.xNorm, action.yNorm)
                                drawScatterIfSelected(pt)
                                drawBadge(pt, "${step.order + 1}", if (isSelected) 14f else 12f, doubleRing = true)
                            }
                            is ClickAction.Swipe -> {
                                val start = resolvedPos(CanvasHandleKind.SWIPE_START, 0, action.startXNorm, action.startYNorm)
                                val end = resolvedPos(CanvasHandleKind.SWIPE_END, 0, action.endXNorm, action.endYNorm)
                                drawScatterIfSelected(start)
                                drawScatterIfSelected(end)
                                drawLine(
                                    color = Color.White.copy(alpha = 0.8f * baseAlpha),
                                    start = start,
                                    end = end,
                                    strokeWidth = 6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = markerColor,
                                    start = start,
                                    end = end,
                                    strokeWidth = 3.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                val angle = atan2(end.y - start.y, end.x - start.x)
                                val arrowLen = 13.dp.toPx()
                                val arrowSpread = 0.52f
                                val arrowBase = Offset(
                                    end.x - cos(angle) * 14.dp.toPx(),
                                    end.y - sin(angle) * 14.dp.toPx(),
                                )
                                val arrowPath = Path().apply {
                                    moveTo(arrowBase.x, arrowBase.y)
                                    lineTo(
                                        arrowBase.x - cos(angle - arrowSpread) * arrowLen,
                                        arrowBase.y - sin(angle - arrowSpread) * arrowLen,
                                    )
                                    lineTo(
                                        arrowBase.x - cos(angle + arrowSpread) * arrowLen,
                                        arrowBase.y - sin(angle + arrowSpread) * arrowLen,
                                    )
                                    close()
                                }
                                drawPath(arrowPath, color = markerColor)
                                if (isPreviewActive) {
                                    val traveler = Offset(
                                        start.x + (end.x - start.x) * previewProgress,
                                        start.y + (end.y - start.y) * previewProgress,
                                    )
                                    drawCircle(Color.White, radius = 7.dp.toPx(), center = traveler)
                                    drawCircle(primaryColor, radius = 5.dp.toPx(), center = traveler)
                                }
                                drawBadge(start, "${step.order + 1}A", 12f)
                                drawBadge(end, "${step.order + 1}B", 12f)
                            }
                            is ClickAction.MultiTap -> {
                                val resolvedPoints = action.points.mapIndexed { idx, p ->
                                    resolvedPos(CanvasHandleKind.MULTI_POINT, idx, p.xNorm, p.yNorm)
                                }
                                for (i in 0 until resolvedPoints.lastIndex) {
                                    drawLine(
                                        color = markerColor.copy(alpha = 0.7f * baseAlpha),
                                        start = resolvedPoints[i],
                                        end = resolvedPoints[i + 1],
                                        strokeWidth = 2.dp.toPx(),
                                        pathEffect = dashEffect,
                                    )
                                }
                                resolvedPoints.forEachIndexed { idx, pt ->
                                    drawScatterIfSelected(pt)
                                    drawBadge(pt, "${step.order + 1}.${idx + 1}", 12f)
                                }
                            }
                            is ClickAction.GlobalAction, is ClickAction.DelayOnly -> Unit
                        }
                    }
                }

                // Floating tabular pixel + percentage HUD pill.
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp, start = 8.dp, end = 8.dp),
                ) {
                    Text(
                        text = hudText,
                        style = monoStyle.copy(color = Color.White, fontSize = 11.sp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

private fun collectHandles(steps: List<ClickStep>): List<CanvasHandleRef> {
    val result = mutableListOf<CanvasHandleRef>()
    for (step in steps) {
        when (val a = step.action) {
            is ClickAction.Tap -> result.add(
                CanvasHandleRef(step.id, step.order, CanvasHandleKind.PRIMARY, 0, a.xNorm, a.yNorm, "#${step.order + 1} Tap"),
            )
            is ClickAction.Hold -> result.add(
                CanvasHandleRef(step.id, step.order, CanvasHandleKind.PRIMARY, 0, a.xNorm, a.yNorm, "#${step.order + 1} Hold"),
            )
            is ClickAction.Swipe -> {
                result.add(
                    CanvasHandleRef(step.id, step.order, CanvasHandleKind.SWIPE_START, 0, a.startXNorm, a.startYNorm, "#${step.order + 1}A Start"),
                )
                result.add(
                    CanvasHandleRef(step.id, step.order, CanvasHandleKind.SWIPE_END, 0, a.endXNorm, a.endYNorm, "#${step.order + 1}B End"),
                )
            }
            is ClickAction.MultiTap -> {
                a.points.forEachIndexed { idx, p ->
                    result.add(
                        CanvasHandleRef(step.id, step.order, CanvasHandleKind.MULTI_POINT, idx, p.xNorm, p.yNorm, "#${step.order + 1}.${idx + 1}"),
                    )
                }
            }
            is ClickAction.GlobalAction, is ClickAction.DelayOnly -> Unit
        }
    }
    return result
}

private fun primaryCoordsOf(action: ClickAction): Pair<Float, Float>? = when (action) {
    is ClickAction.Tap -> action.xNorm to action.yNorm
    is ClickAction.Hold -> action.xNorm to action.yNorm
    is ClickAction.Swipe -> action.startXNorm to action.startYNorm
    is ClickAction.MultiTap -> action.points.firstOrNull()?.let { it.xNorm to it.yNorm }
    is ClickAction.GlobalAction, is ClickAction.DelayOnly -> null
}
