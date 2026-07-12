package com.avtgelt.marmaroty.util

import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer

/**
 * One-shot MP4 illustrations across the app (permission screens, empty
 * states, the subscription/alarm-distance video pagers) visibly clipped
 * their first ~500ms when playback started right after prepare() /
 * seekTo(0) - the player hadn't finished warming up its surface/decoder
 * yet, so the opening frames of the animation were skipped.
 *
 * This delays the actual start of playback by a short fixed amount so the
 * player has settled before anything is shown moving, without delaying
 * when the (static) first frame itself becomes visible.
 */
fun ExoPlayer.playFromStartAfterDelay(delayMs: Long = 500L) {
    playWhenReady = false
    seekTo(0)
    Handler(Looper.getMainLooper()).postDelayed({
        seekTo(0)
        playWhenReady = true
    }, delayMs)
}
