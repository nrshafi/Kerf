package io.github.nrshafi.kerf.tools.autoclicker.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.toColorInt
import io.github.nrshafi.kerf.R
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

fun dpToPx(context: Context, dp: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), context.resources.displayMetrics).toInt()

/**
 * Compact, edge-dockable, collapsible native floating control pill hosted inside TYPE_ACCESSIBILITY_OVERLAY.
 * Pure Android Views avoid Compose-in-WindowManager lifecycle/crash hazards.
 */
@SuppressLint("ViewConstructor")
class ControlPillView(
    context: Context,
    private val onDragStart: () -> Unit,
    private val onDragBy: (dx: Float, dy: Float) -> Unit,
    private val onDragEnd: () -> Unit,
    private val onPlayPause: () -> Unit,
    private val onAddTap: () -> Unit,
    private val onAddSwipe: () -> Unit,
    private val onToggleTargets: () -> Unit,
    private val onToggleCollapse: () -> Unit,
    private val onClose: () -> Unit,
) : LinearLayout(context) {

    private val playPauseIcon: ImageView
    private val statusBadge: TextView
    private val visibilityIcon: ImageView
    private val collapsibleControls: LinearLayout
    private val expandButton: ImageView

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val pad = dpToPx(context, 6)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(context, 24).toFloat()
            setColor("#E61A1F24".toColorInt())
            setStroke(dpToPx(context, 1), "#FF40484C".toColorInt())
        }
        elevation = dpToPx(context, 6).toFloat()

        // Drag handle bar
        val handle = View(context).apply {
            val w = dpToPx(context, 28)
            val h = dpToPx(context, 5)
            layoutParams = LayoutParams(w, h).apply {
                bottomMargin = dpToPx(context, 4)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = h.toFloat()
                setColor("#FF9DA7AC".toColorInt())
            }
            contentDescription = context.getString(R.string.autoclicker_overlay_drag)
            attachDragListener(this)
        }
        addView(handle)

        // Primary Play / Pause button (always visible even when collapsed)
        playPauseIcon = makeIconButton(
            resId = R.drawable.ic_play,
            desc = context.getString(R.string.autoclicker_overlay_play_pause),
            tint = "#FF00363D".toColorInt(),
            bgColor = "#FF4FD8EB".toColorInt(),
            sizeDp = 40,
            onClick = onPlayPause,
        )
        addView(playPauseIcon)

        statusBadge = TextView(context).apply {
            setTextColor("#FFE1E6EA".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            visibility = GONE
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(context, 2)
            }
        }
        addView(statusBadge)

        collapsibleControls = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        addView(collapsibleControls)

        collapsibleControls.addView(
            makeIconButton(
                resId = R.drawable.ic_add,
                desc = context.getString(R.string.autoclicker_overlay_add_tap),
                tint = "#FFE1E6EA".toColorInt(),
                bgColor = Color.TRANSPARENT,
                sizeDp = 38,
                onClick = onAddTap,
            ),
        )
        collapsibleControls.addView(
            makeIconButton(
                resId = R.drawable.ic_swipe,
                desc = context.getString(R.string.autoclicker_overlay_add_swipe),
                tint = "#FFE1E6EA".toColorInt(),
                bgColor = Color.TRANSPARENT,
                sizeDp = 38,
                onClick = onAddSwipe,
            ),
        )
        visibilityIcon = makeIconButton(
            resId = R.drawable.ic_visibility,
            desc = context.getString(R.string.autoclicker_overlay_toggle_targets),
            tint = "#FFE1E6EA".toColorInt(),
            bgColor = Color.TRANSPARENT,
            sizeDp = 38,
            onClick = onToggleTargets,
        )
        collapsibleControls.addView(visibilityIcon)
        collapsibleControls.addView(
            makeIconButton(
                resId = R.drawable.ic_chevron_left,
                desc = context.getString(R.string.autoclicker_overlay_collapse),
                tint = "#FFBFC8CC".toColorInt(),
                bgColor = Color.TRANSPARENT,
                sizeDp = 36,
                onClick = onToggleCollapse,
            ),
        )
        collapsibleControls.addView(
            makeIconButton(
                resId = R.drawable.ic_close,
                desc = context.getString(R.string.autoclicker_overlay_close),
                tint = "#FFFFB4AB".toColorInt(),
                bgColor = Color.TRANSPARENT,
                sizeDp = 38,
                onClick = onClose,
            ),
        )

        expandButton = makeIconButton(
            resId = R.drawable.ic_chevron_right,
            desc = context.getString(R.string.autoclicker_overlay_expand),
            tint = "#FFBFC8CC".toColorInt(),
            bgColor = Color.TRANSPARENT,
            sizeDp = 34,
            onClick = onToggleCollapse,
        ).apply {
            visibility = GONE
        }
        addView(expandButton)
    }

    fun updateStatus(isRunning: Boolean, badgeText: String?, targetsVisible: Boolean, isCollapsed: Boolean) {
        playPauseIcon.setImageResource(if (isRunning) R.drawable.ic_pause else R.drawable.ic_play)
        (playPauseIcon.background as? GradientDrawable)?.setColor(
            (if (isRunning) "#FFFFB74D" else "#FF4FD8EB").toColorInt(),
        )
        playPauseIcon.setColorFilter((if (isRunning) "#FF3B2000" else "#FF00363D").toColorInt())
        if (badgeText.isNullOrBlank()) {
            statusBadge.visibility = GONE
        } else {
            statusBadge.text = badgeText
            statusBadge.visibility = VISIBLE
        }
        visibilityIcon.setImageResource(if (targetsVisible) R.drawable.ic_visibility else R.drawable.ic_visibility_off)
        collapsibleControls.visibility = if (isCollapsed) GONE else VISIBLE
        expandButton.visibility = if (isCollapsed) VISIBLE else GONE
    }

    private fun makeIconButton(
        @DrawableRes resId: Int,
        desc: String,
        tint: Int,
        bgColor: Int,
        sizeDp: Int,
        onClick: () -> Unit,
    ): ImageView {
        val sz = dpToPx(context, sizeDp)
        val pad = dpToPx(context, 8)
        return ImageView(context).apply {
            layoutParams = LayoutParams(sz, sz).apply {
                topMargin = dpToPx(context, 2)
                bottomMargin = dpToPx(context, 2)
            }
            setPadding(pad, pad, pad, pad)
            setImageResource(resId)
            setColorFilter(tint)
            contentDescription = desc
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun attachDragListener(target: View) {
        var lastRawX = 0f
        var lastRawY = 0f
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    onDragStart()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - lastRawX
                    val dy = event.rawY - lastRawY
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    onDragBy(dx, dy)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.performClick()
                    onDragEnd()
                    true
                }
                else -> false
            }
        }
    }
}

/**
 * Draggable numbered target reticle ("1", "S1", "E1", etc.).
 * Switched to FLAG_NOT_TOUCHABLE + dimmed opacity when clicking starts so gestures pass straight through.
 */
@SuppressLint("ViewConstructor")
class TargetReticleView(
    context: Context,
    private val badgeLabel: String,
    private val accentColor: Int,
    private val sizeDp: Int,
    private val onMoved: (dx: Float, dy: Float) -> Unit,
    private val onMoveFinished: () -> Unit,
    private val onTapped: () -> Unit,
) : View(context) {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(context, 3).toFloat()
        color = accentColor
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = "#E6101316".toColorInt()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, context.resources.displayMetrics)
    }

    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var movedBeyondSlop = false

    init {
        contentDescription = context.getString(R.string.autoclicker_overlay_target)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val sz = dpToPx(context, sizeDp)
        setMeasuredDimension(sz, sz)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outerR = (minOf(width, height) / 2f) - ringPaint.strokeWidth
        canvas.drawCircle(cx, cy, outerR, fillPaint)
        canvas.drawCircle(cx, cy, outerR, ringPaint)
        canvas.drawCircle(cx, cy, outerR * 0.56f, corePaint)
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(badgeLabel, cx, textY, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                movedBeyondSlop = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastRawX
                val dy = event.rawY - lastRawY
                if (abs(event.rawX - downRawX) > 10f || abs(event.rawY - downRawY) > 10f) {
                    movedBeyondSlop = true
                }
                lastRawX = event.rawX
                lastRawY = event.rawY
                if (movedBeyondSlop) {
                    onMoved(dx, dy)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (movedBeyondSlop) {
                    onMoveFinished()
                } else {
                    performClick()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (movedBeyondSlop) onMoveFinished()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        onTapped()
        return true
    }
}

data class SwipeVectorSpec(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
)

/**
 * Non-interactive transparent canvas drawing directional start->end vector arrows for swipe steps.
 */
class SwipePathOverlayView(context: Context) : View(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#CC4FD8EB".toColorInt()
        strokeWidth = dpToPx(context, 4).toFloat()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#FF4FD8EB".toColorInt()
        style = Paint.Style.FILL
    }
    private val arrowPath = Path()
    private var vectors: List<SwipeVectorSpec> = emptyList()

    fun updateVectors(newVectors: List<SwipeVectorSpec>) {
        vectors = newVectors
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val headLen = dpToPx(context, 14).toFloat()
        for (v in vectors) {
            canvas.drawLine(v.startX, v.startY, v.endX, v.endY, linePaint)
            val angle = atan2((v.endY - v.startY).toDouble(), (v.endX - v.startX).toDouble())
            val p1x = (v.endX - headLen * cos(angle - Math.PI / 6.0)).toFloat()
            val p1y = (v.endY - headLen * sin(angle - Math.PI / 6.0)).toFloat()
            val p2x = (v.endX - headLen * cos(angle + Math.PI / 6.0)).toFloat()
            val p2y = (v.endY - headLen * sin(angle + Math.PI / 6.0)).toFloat()
            arrowPath.reset()
            arrowPath.moveTo(v.endX, v.endY)
            arrowPath.lineTo(p1x, p1y)
            arrowPath.lineTo(p2x, p2y)
            arrowPath.close()
            canvas.drawPath(arrowPath, arrowPaint)
        }
    }
}
