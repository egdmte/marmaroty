package com.avtgelt.marmaroty.ui.onboarding

import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding

/**
 * Figma glow pulse: opacity [min] -> [max] -> [min] over [durationMs], looping.
 * [riseStart], [peak] and [fallEnd] are fractions of the loop taken from the
 * Figma motion keyframes; both moves use ease-in-out cubic-bezier(0.5, 0, 0.5, 1)
 * and the glow rests at [min] for the rest of the loop. Cancel it in onStop.
 */
fun pulseGlow(
    view: View,
    durationMs: Long,
    min: Float,
    max: Float,
    riseStart: Float,
    peak: Float,
    fallEnd: Float
): ObjectAnimator {
    val ease = PathInterpolator(0.5f, 0f, 0.5f, 1f)
    val keyframes = arrayOf(
        Keyframe.ofFloat(0f, min),
        Keyframe.ofFloat(riseStart, min),
        // A keyframe's interpolator applies to the stretch that ends at it
        Keyframe.ofFloat(peak, max).apply { interpolator = ease },
        Keyframe.ofFloat(fallEnd, min).apply { interpolator = ease },
        Keyframe.ofFloat(1f, min)
    )
    return ObjectAnimator.ofPropertyValuesHolder(view, PropertyValuesHolder.ofKeyframe(View.ALPHA, *keyframes)).apply {
        duration = durationMs
        interpolator = LinearInterpolator()
        repeatCount = ValueAnimator.INFINITE
        start()
    }
}

/**
 * Intro pages are edge-to-edge with no top padding (the Figma frames include the
 * status bar, so percentage positions are measured from the very top). The bottom
 * button keeps Figma's 31dp from the bottom edge unless the navigation bar needs
 * more room.
 */
fun applyIntroInsets(content: View, bottomButton: View) {
    val density = content.resources.displayMetrics.density
    val minBottomMargin = (31 * density).toInt()
    val navBarGap = (12 * density).toInt()

    ViewCompat.setOnApplyWindowInsetsListener(content) { v, windowInsets ->
        val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
        v.updatePadding(left = bars.left, right = bars.right)
        bottomButton.updateLayoutParams<ConstraintLayout.LayoutParams> {
            bottomMargin = maxOf(minBottomMargin, bars.bottom + navBarGap)
        }
        WindowInsetsCompat.CONSUMED
    }
}
