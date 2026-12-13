package com.avtgelt.marmaroty.ui.onboarding

import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioManager
import androidx.core.animation.doOnEnd
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.avtgelt.marmaroty.R

/**
 * The intro's music (the Hicaz theme, extended): one play across all intro pages, no loop.
 * Process-wide rather than owned by [IntroActivity] so it survives rotation and can keep
 * fading out after the activity has finished into MainActivity.
 *
 * Starts muted when the phone is on silent or vibrate (first launch is often on a train);
 * the toggle's choice is kept in app_prefs [PREF_KEY]. While muted the player is paused,
 * not just silent, so it doesn't take audio focus from other apps.
 */
object IntroMusic {
    const val PREF_KEY = "pref_intro_music"
    private const val VOLUME = 0.6f
    private const val FADE_MS = 900L

    private var player: ExoPlayer? = null
    private var fade: ValueAnimator? = null

    var muted = false
        private set

    fun start(context: Context) {
        if (player != null) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val ringerNormal = app.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL
        muted = !prefs.getBoolean(PREF_KEY, true) || !ringerNormal

        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        // handleAudioFocus: pauses for calls and other apps' audio, and on headphone unplug
        player = ExoPlayer.Builder(app).build().apply {
            setAudioAttributes(attributes, true)
            setHandleAudioBecomingNoisy(true)
            setMediaItem(MediaItem.fromUri("android.resource://${app.packageName}/${R.raw.music_intro_hicaz}"))
            repeatMode = Player.REPEAT_MODE_OFF
            volume = VOLUME
            prepare()
            playWhenReady = !muted
        }
    }

    /** The toggle. Remembered, so a later launch of the intro starts the same way. */
    fun setMuted(context: Context, value: Boolean) {
        muted = value
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit().putBoolean(PREF_KEY, !value).apply()
        player?.playWhenReady = !value
    }

    /** Intro left the screen (home, another app, the Avar login page). */
    fun pause() {
        player?.playWhenReady = false
    }

    fun resume() {
        if (!muted) player?.playWhenReady = true
    }

    /** Intro finished or was closed: fade out, then free the player. */
    fun fadeOutAndRelease() {
        val p = player ?: return
        player = null
        fade?.cancel()
        if (!p.isPlaying) {
            p.release()
            return
        }
        fade = ValueAnimator.ofFloat(p.volume, 0f).apply {
            duration = FADE_MS
            addUpdateListener { p.volume = it.animatedValue as Float }
            doOnEnd { p.release() }
            start()
        }
    }
}
