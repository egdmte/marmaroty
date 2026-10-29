package com.avtgelt.marmaroty.ui.main

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.TextView
import androidx.annotation.IntegerRes
import androidx.annotation.InterpolatorRes
import com.avtgelt.marmaroty.R

/**
 * Small helpers for the user's curves (res/interpolator/ds_*). Several curves overshoot
 * (y below 0 or above 1), so colours can't go through ArgbEvaluator (it wraps around outside 0..1).
 */
object Motion {

    /**
     * [from] → [to] at [fraction], blended as hue / saturation / brightness. The hue and the
     * saturation stay between the two colours; only brightness (and alpha) follow a curve past
     * 0 or 1, so an overshoot reads as darker or brighter, never as another colour. (Per-channel
     * RGB went teal on the device: dark grey ↔ red dips red below 0 while green and blue rise.)
     */
    fun lerpColor(from: Int, to: Int, fraction: Float): Int {
        val a = FloatArray(3).also { Color.colorToHSV(from, it) }
        val b = FloatArray(3).also { Color.colorToHSV(to, it) }
        val inside = fraction.coerceIn(0f, 1f)
        // A grey has no hue of its own: take the other colour's
        if (a[1] < 0.02f) a[0] = b[0]
        if (b[1] < 0.02f) b[0] = a[0]
        var dh = b[0] - a[0]
        if (dh > 180f) dh -= 360f
        if (dh < -180f) dh += 360f
        val hue = (a[0] + dh * inside + 360f) % 360f
        val saturation = a[1] + (b[1] - a[1]) * inside
        val value = (a[2] + (b[2] - a[2]) * fraction).coerceIn(0f, 1f)
        val alpha = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * fraction).toInt().coerceIn(0, 255)
        return Color.HSVToColor(alpha, floatArrayOf(hue, saturation, value))
    }

    /** A 0 → 1 animator on [view]'s curve and duration; [onFrame] gets the curved fraction. */
    fun animator(
        view: View,
        @InterpolatorRes interpolator: Int,
        @IntegerRes duration: Int,
        delay: Long = 0,
        onFrame: (Float) -> Unit
    ): ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        this.interpolator = AnimationUtils.loadInterpolator(view.context, interpolator)
        this.duration = view.resources.getInteger(duration).toLong()
        startDelay = delay
        addUpdateListener { onFrame(it.animatedValue as Float) }
    }

    /**
     * Animates a colour on [view] (one at a time: a new call takes over from the running one).
     * [apply] sets every frame's colour, e.g. a background or a tint.
     */
    fun animateColor(
        view: View,
        from: Int,
        to: Int,
        @InterpolatorRes interpolator: Int,
        @IntegerRes duration: Int,
        apply: (Int) -> Unit
    ) {
        (view.getTag(R.id.motion_color) as? Animator)?.cancel()
        if (from == to) {
            apply(to)
            return
        }
        val animator = animator(view, interpolator, duration) { apply(lerpColor(from, to, it)) }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (view.getTag(R.id.motion_color) === animation) view.setTag(R.id.motion_color, null)
            }
        })
        view.setTag(R.id.motion_color, animator)
        animator.start()
    }

    /**
     * Text change as a little departure board: the old text leaves upward and fades while the
     * new one rises in from [distance] below, both on the curve, after [delay]. The old text is a
     * snapshot drawn in the parent's overlay, so the layout never changes. Without a laid-out view
     * (or the same text) the text is just set.
     */
    fun slideSwap(
        view: TextView,
        text: CharSequence,
        @InterpolatorRes interpolator: Int,
        @IntegerRes duration: Int,
        distance: Float,
        delay: Long = 0
    ) {
        (view.getTag(R.id.motion_swap) as? Animator)?.end() // a running swap finishes first
        if (view.text.toString() == text.toString()) return
        val parent = view.parent as? ViewGroup
        if (parent == null || !view.isLaidOut || view.width == 0 || view.height == 0 || view.visibility != View.VISIBLE) {
            view.text = text
            return
        }
        // The old text keeps its old place and size: a wrap_content view re-measures for the new
        // text (Açık → Kapalı is wider), which stretched the snapshot when read per frame
        val width = view.width
        val height = view.height
        val snapshot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(snapshot))
        val ghost = BitmapDrawable(view.resources, snapshot)
        val left = view.left
        val top = view.top
        ghost.setBounds(left, top, left + width, top + height)
        parent.overlay.add(ghost)

        view.text = text
        view.translationY = distance
        view.alpha = 0f
        val animator = animator(view, interpolator, duration, delay) { f ->
            val y = (-distance * f).toInt()
            ghost.setBounds(left, top + y, left + width, top + y + height)
            ghost.alpha = ((1f - f).coerceIn(0f, 1f) * 255).toInt()
            view.translationY = distance * (1f - f)
            view.alpha = f.coerceIn(0f, 1f)
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                parent.overlay.remove(ghost)
                view.translationY = 0f
                view.alpha = 1f
                if (view.getTag(R.id.motion_swap) === animation) view.setTag(R.id.motion_swap, null)
            }
        })
        view.setTag(R.id.motion_swap, animator)
        animator.start()
    }
}
