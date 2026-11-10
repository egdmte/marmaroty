package com.avtgelt.marmaroty.ui.alarm

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.widget.Button
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.ui.main.Motion
import com.avtgelt.marmaroty.ui.main.loopsAllowed

/**
 * Arrival alarm: the destination ring from the rail knocks once per beat (ds_attention, 400 ms,
 * then a 1000 ms rest) and sends three rings outward (ds_sheet_in over 1400 ms, 220 ms apart).
 * One still ring when the phone has animations off.
 */
class ArrivalRingsView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_text_primary)
        style = Paint.Style.STROKE
    }
    private val spread: Interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.ds_sheet_in)
    private val knock: Interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.ds_attention)
    private val period = resources.getInteger(R.integer.ds_motion_alarm_ring).toFloat()
    private val beat = resources.getInteger(R.integer.ds_motion_attention).toFloat()
    private var clock = -1f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!loopsAllowed()) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = period.toLong()
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                clock = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outer = minOf(width, height) / 2f - 2 * density
        val core = 32 * density
        paint.strokeWidth = 2 * density
        if (clock < 0f) {
            // Still frame
            paint.alpha = 110
            canvas.drawCircle(cx, cy, outer * 0.7f, paint)
            paint.alpha = 255
            paint.strokeWidth = 8 * density
            canvas.drawCircle(cx, cy, core, paint)
            return
        }
        for (i in 0 until 3) {
            var p = clock - i * 220f / period
            if (p < 0f) p += 1f
            if (p > 0.7f) continue
            val grown = spread.getInterpolation(p / 0.7f)
            val alpha = if (p < 0.08f) p / 0.08f else 1f - spread.getInterpolation((p - 0.08f) / 0.62f)
            paint.alpha = (230 * alpha.coerceIn(0f, 1f)).toInt()
            canvas.drawCircle(cx, cy, outer * (0.25f + 0.75f * grown), paint)
        }
        // The knock: up for half a beat, back for the other half, then rest
        val t = clock * period / beat
        val scale = when {
            t < 0.5f -> 1f + 0.22f * knock.getInterpolation(t / 0.5f)
            t < 1f -> 1f + 0.22f * (1f - knock.getInterpolation((t - 0.5f) / 0.5f))
            else -> 1f
        }
        paint.alpha = 255
        paint.strokeWidth = 8 * density
        canvas.drawCircle(cx, cy, core * scale.coerceIn(0.9f, 1.4f), paint)
    }
}

/**
 * "Durdurmak için kaydırın": the white thumb is dragged to the right. Let go past 60% and it
 * finishes by itself (ds_page_slide), before that it springs back (ds_selection). Every 2800 ms the
 * thumb nudges right and a light runs over the label, to show the way.
 *
 * A slide is hard for some hands and impossible with a screen reader or a switch, so the control
 * is also a button: TalkBack's double tap, Enter and Space stop the alarm ([performClick]). A plain
 * tap on the screen does not: that is what keeps a pocket from silencing it.
 */
class SlideToStopView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var onStopped: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val trackFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.ds_slider_track) }
    private val trackLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_border)
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.ds_button_primary) }
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_on_button_primary)
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val labelColor = ContextCompat.getColor(context, R.color.ds_text_label)
    private val labelLight = ContextCompat.getColor(context, R.color.ds_text_primary)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
        textAlign = Paint.Align.CENTER
    }
    private val text = context.getString(R.string.alarm_slide)
    private val rect = RectF()
    private val arrowPath = Path()
    private val shaderMatrix = Matrix()
    private var shader: LinearGradient? = null

    private val pad = 7 * density
    private var progress = 0f
    private var nudge = 0f
    private var clock = 0f
    private var dragging = false
    private var done = false
    private var downX = 0f
    private var downProgress = 0f
    private var settle: ValueAnimator? = null
    private var hint: ValueAnimator? = null
    private val nudgeCurve: Interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.ds_selection)

    init {
        isFocusable = true
        isClickable = true
        contentDescription = context.getString(R.string.alarm_slide_cd)
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    private val radius get() = (height - 2 * pad) / 2f
    private val travel get() = (width - 2 * pad - 2 * radius).coerceAtLeast(1f)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        label.textSize = 14 * resources.displayMetrics.scaledDensity
        // Long translations (or a large font setting) shrink to fit beside the thumb
        val room = w - h - 28 * density
        val wide = label.measureText(text)
        if (wide > room && room > 0) label.textSize = label.textSize * room / wide
        // The thumb starts near the screen edge: keep the system back gesture off the control
        androidx.core.view.ViewCompat.setSystemGestureExclusionRects(this, listOf(android.graphics.Rect(0, 0, w, h)))
        val band = w * 0.35f
        shader = LinearGradient(0f, 0f, band, 0f, intArrayOf(labelColor, labelLight, labelColor), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!loopsAllowed()) return
        hint = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = resources.getInteger(R.integer.ds_motion_slide_hint).toLong()
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                clock = it.animatedValue as Float
                // Rest, out by 12dp, back: the last 30% of each round
                nudge = when {
                    dragging || done || progress > 0f -> 0f
                    clock < 0.55f || clock > 0.85f -> 0f
                    clock < 0.70f -> nudgeCurve.getInterpolation((clock - 0.55f) / 0.15f)
                    else -> 1f - nudgeCurve.getInterpolation((clock - 0.70f) / 0.15f)
                }
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        hint?.cancel()
        hint = null
        settle?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val r = height / 2f
        rect.set(density / 2, density / 2, width - density / 2, height - density / 2)
        canvas.drawRoundRect(rect, r, r, trackFill)
        canvas.drawRoundRect(rect, r, r, trackLine)

        val shownProgress = progress.coerceIn(0f, 1f)
        val cx = pad + radius + travel * shownProgress + 12 * density * nudge
        val cy = height / 2f

        // The label fades as the thumb covers it
        val labelAlpha = (1f - shownProgress * 2.5f).coerceIn(0f, 1f)
        if (labelAlpha > 0f) {
            val left = pad + 2 * radius
            val centre = left + (width - left - 14 * density) / 2f
            if (hint != null && shader != null) {
                shaderMatrix.setTranslate(width * 1.4f - clock * width * 2.2f, 0f)
                shader?.setLocalMatrix(shaderMatrix)
                label.shader = shader
            } else {
                label.shader = null
                label.color = labelColor
            }
            label.alpha = (255 * labelAlpha).toInt()
            canvas.drawText(text, centre, cy - (label.descent() + label.ascent()) / 2f, label)
        }

        canvas.drawCircle(cx, cy, radius, thumb)
        val a = 7 * density
        arrowPath.reset()
        arrowPath.moveTo(cx - a, cy)
        arrowPath.lineTo(cx + a, cy)
        arrowPath.moveTo(cx + a * 0.15f, cy - a * 0.85f)
        arrowPath.lineTo(cx + a, cy)
        arrowPath.lineTo(cx + a * 0.15f, cy + a * 0.85f)
        canvas.drawPath(arrowPath, arrow)
    }

    @SuppressLint("ClickableViewAccessibility") // a tap must not stop the alarm; see performClick
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (done || !isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val thumbCentre = pad + radius + travel * progress
                // Only a grab that starts on (or just around) the thumb counts
                if (kotlin.math.abs(event.x - thumbCentre) > radius + 16 * density) return false
                settle?.cancel()
                dragging = true
                downX = event.x
                downProgress = progress
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                progress = (downProgress + (event.x - downX) / travel).coerceIn(0f, 1f)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                if (event.actionMasked == MotionEvent.ACTION_UP && progress >= 0.6f) finish() else springBack()
                return true
            }
        }
        return false
    }

    /** Screen readers, switches and keyboards: activating the control stops the alarm. */
    override fun performClick(): Boolean {
        super.performClick()
        if (!done) finish()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_SPACE) {
            return performClick()
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun finish() {
        done = true
        settle?.cancel()
        val from = progress
        performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        )
        if (from >= 1f) {
            onStopped?.invoke()
            return
        }
        settle = Motion.animator(this, R.interpolator.ds_page_slide, R.integer.ds_motion_page) {
            progress = from + (1f - from) * it
            invalidate()
        }.apply {
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!cancelled) onStopped?.invoke()
                }
            })
            start()
        }
    }

    private fun springBack() {
        val from = progress
        settle = Motion.animator(this, R.interpolator.ds_selection, R.integer.ds_motion_selection) {
            progress = (from * (1f - it)).coerceAtLeast(0f)
            invalidate()
        }.also { it.start() }
    }
}
