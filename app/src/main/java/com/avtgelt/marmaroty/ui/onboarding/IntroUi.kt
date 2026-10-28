package com.avtgelt.marmaroty.ui.onboarding

import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.TextureView
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.annotation.RawRes
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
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
 * button keeps its Figma distance from the bottom edge ([minBottomDp]: 31 on pages
 * 1-2, 24 on the check pages) unless the navigation bar needs more room.
 */
fun applyIntroInsets(content: View, bottomButton: View, minBottomDp: Int = 31) {
    val density = content.resources.displayMetrics.density
    val minBottomMargin = (minBottomDp * density).toInt()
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

/**
 * The supplied videos are exported on pure black, the pages are #060606
 * (ds_background), so they showed as darker boxes. Maps 0 -> 6 and keeps
 * 255 -> 255 on the video's TextureView: every other colour moves by under 6/255.
 * Needs app:surface_type="texture_view". Drop it for a video re-exported on #060606.
 */
fun PlayerView.liftBlackToBackground() {
    val lift = 6f
    val scale = (255f - lift) / 255f
    val matrix = ColorMatrix(floatArrayOf(
        scale, 0f, 0f, 0f, lift,
        0f, scale, 0f, 0f, lift,
        0f, 0f, scale, 0f, lift,
        0f, 0f, 0f, 1f, 0f
    ))
    (videoSurfaceView as? TextureView)?.setLayerPaint(Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
}

/**
 * Muted player that plays a raw "vid_*" resource without the loop flag once and stays
 * on its last frame. Release it with the view.
 */
fun PlayerView.playRawOnce(@RawRes resId: Int): ExoPlayer {
    val exoPlayer = ExoPlayer.Builder(context).build().apply {
        setMediaItem(MediaItem.fromUri("android.resource://${context.packageName}/$resId"))
        repeatMode = Player.REPEAT_MODE_OFF
        volume = 0f
        prepare()
        playWhenReady = true
    }
    player = exoPlayer
    return exoPlayer
}

/** Muted, gapless-looping player for a raw "vid_*_loopseamless" resource. Release it in onStop. */
fun PlayerView.playLoopingRaw(@RawRes resId: Int): ExoPlayer {
    val exoPlayer = ExoPlayer.Builder(context).build().apply {
        setMediaItem(MediaItem.fromUri("android.resource://${context.packageName}/$resId"))
        repeatMode = Player.REPEAT_MODE_ONE
        volume = 0f
        prepare()
        playWhenReady = true
    }
    player = exoPlayer
    return exoPlayer
}
