package com.avtgelt.marmaroty.ui.main

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.avtgelt.marmaroty.R

/*
 * The "rail" pieces of the 2026-11-10 build: one line that joins two stations, used on
 * "Nereye?" (RailLinkView), the trip panel's station list (RailDotView), the home trip card
 * (TripProgressView, LiveDotView). All drawn in code so they follow the user's curves.
 */

/** True unless the phone has "Remove animations" on: looping pieces then show a still frame. */
internal fun loopsAllowed(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

/**
 * Pills, rows and chips shrink to 97% under a finger and spring back (ds_selection, 120 ms).
 * Never consumes the touch, so clicks and ripples behave as before.
 */
@SuppressLint("ClickableViewAccessibility")
fun View.pressScale() {
    val length = resources.getInteger(R.integer.ds_motion_press).toLong()
    val curve = AnimationUtils.loadInterpolator(context, R.interpolator.ds_selection)
    setOnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN ->
                if (view.isEnabled) view.animate().scaleX(0.97f).scaleY(0.97f).setInterpolator(curve).setDuration(length).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                view.animate().scaleX(1f).scaleY(1f).setInterpolator(curve).setDuration(length).start()
        }
        false
    }
}

/**
 * The link between the From and To circles on "Nereye?": dashed grey until a destination is
 * chosen, then drawn solid white from the top (ds_item_add, 500 ms).
 */
class RailLinkView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_rail_idle)
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        pathEffect = DashPathEffect(floatArrayOf(4 * density, 4 * density), 0f)
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_text_primary)
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private val path = Path()
    private var fraction = 0f
    private var animator: ValueAnimator? = null

    fun setLinked(linked: Boolean, animate: Boolean) {
        val target = if (linked) 1f else 0f
        animator?.cancel()
        if (!animate || !isLaidOut || fraction == target) {
            fraction = target
            invalidate()
            return
        }
        val from = fraction
        animator = Motion.animator(this, R.interpolator.ds_item_add, R.integer.ds_motion_item_add) {
            fraction = from + (target - from) * it
            invalidate()
        }.also { it.start() }
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val end = height * fraction.coerceIn(0f, 1f)
        if (end < height) {
            path.reset()
            path.moveTo(x, end)
            path.lineTo(x, height.toFloat())
            canvas.drawPath(path, dashed)
        }
        if (end > 0f) canvas.drawLine(x, 0f, x, end, solid)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}

/** One cell of the trip panel's rail: the line through it and the mark of its station. */
class RailDotView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    enum class Kind { TRAIN, NEXT, AHEAD, ALARM }

    var kind = Kind.AHEAD
        set(value) {
            field = value
            invalidate()
        }
    var lineAbove = true
    var lineBelow = true

    private val density = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_rail_track)
        strokeWidth = 2 * density
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private val white = ContextCompat.getColor(context, R.color.ds_text_primary)
    private val ahead = ContextCompat.getColor(context, R.color.ds_rail_ahead)
    private val background = ContextCompat.getColor(context, R.color.ds_background)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        if (lineAbove) canvas.drawLine(cx, 0f, cx, cy, line)
        if (lineBelow) canvas.drawLine(cx, cy, cx, height.toFloat(), line)
        when (kind) {
            Kind.TRAIN -> {
                fill.color = white
                fill.alpha = 36
                canvas.drawCircle(cx, cy, 12 * density, fill)
                fill.alpha = 255
                canvas.drawCircle(cx, cy, 7 * density, fill)
            }
            Kind.NEXT -> {
                fill.color = white
                canvas.drawCircle(cx, cy, 6 * density, fill)
            }
            Kind.AHEAD, Kind.ALARM -> {
                fill.color = background
                canvas.drawCircle(cx, cy, 5 * density, fill)
                ring.color = if (kind == Kind.ALARM) white else ahead
                canvas.drawCircle(cx, cy, 4 * density, ring)
            }
        }
    }
}

/** Home trip card: how far along the route the train is, with the destination ring at the end. */
class TripProgressView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_rail_track)
        strokeWidth = 2 * density
    }
    private val done = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_text_primary)
        strokeWidth = 2 * density
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ds_text_primary)
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private val white = ContextCompat.getColor(context, R.color.ds_text_primary)
    private val card = ContextCompat.getColor(context, R.color.ds_card)
    private var shown = 0f
    private var animator: ValueAnimator? = null

    /** 0 = at the start station, 1 = at the destination. Changes glide on the page-slide curve. */
    fun setFraction(value: Float, animate: Boolean) {
        val target = value.coerceIn(0f, 1f)
        animator?.cancel()
        if (!animate || !isLaidOut || target == shown) {
            shown = target
            invalidate()
            return
        }
        val from = shown
        animator = Motion.animator(this, R.interpolator.ds_page_slide, R.integer.ds_motion_page) {
            shown = from + (target - from) * it
            invalidate()
        }.also { it.start() }
    }

    override fun onDraw(canvas: Canvas) {
        val cy = height / 2f
        val start = 12 * density
        val end = width - 5 * density
        val x = start + (end - start) * shown.coerceIn(0f, 1f)
        canvas.drawLine(start, cy, end, cy, track)
        canvas.drawLine(start, cy, x, cy, done)
        fill.color = card
        canvas.drawCircle(end, cy, 5 * density, fill)
        canvas.drawCircle(end, cy, 4 * density, ring)
        fill.color = white
        fill.alpha = 36
        canvas.drawCircle(x, cy, 12 * density, fill)
        fill.alpha = 255
        canvas.drawCircle(x, cy, 7 * density, fill)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}

/**
 * "Seyahat sürüyor" dot: one soft beat (ds_attention, 400 ms), then a 1000 ms rest: the same
 * rhythm as the wrong-direction pulse. A steady dot when animations are off.
 */
class LiveDotView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.ds_text_primary) }
    private val curve: Interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.ds_attention)
    private val beat = resources.getInteger(R.integer.ds_motion_attention).toFloat()
    private val rest = resources.getInteger(R.integer.ds_motion_attention_rest).toFloat()
    private var clock = 1f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!loopsAllowed()) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (beat + rest).toLong()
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
        val dot = 4 * density
        val part = clock * (beat + rest) / beat
        if (part < 1f) {
            val f = curve.getInterpolation(part).coerceIn(0f, 1.2f)
            paint.alpha = (150 * (1f - f).coerceIn(0f, 1f)).toInt()
            canvas.drawCircle(cx, cy, dot * (1f + 1.6f * f), paint)
        }
        paint.alpha = 255
        canvas.drawCircle(cx, cy, dot, paint)
    }
}
