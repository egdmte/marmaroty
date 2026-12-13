package com.avtgelt.marmaroty.ui.main

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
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
 * Motion pieces left from the 2026-11-10 build after its revert (2026-11-11): the press
 * shrink and the home trip card's live dot, plus loopsAllowed() for the alarm's rings.
 * The rail views (RailLinkView, RailDotView) went with the reverted screens.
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
