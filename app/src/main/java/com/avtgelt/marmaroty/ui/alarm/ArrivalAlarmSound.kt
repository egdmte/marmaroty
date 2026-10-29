package com.avtgelt.marmaroty.ui.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.avtgelt.marmaroty.R

/**
 * The arrival alarm's sounds ("Alarm Tarzı" in Settings), in the order Settings lists them.
 * Each is zero or more parts played once (an intro, a first pass) followed by a seamless loop
 * that repeats until the alarm is dismissed. The flavours are alarm cuts of the user's own
 * compositions, named by the user; [CHIME] is the journey chime loop.
 * The choice lives in app_prefs under [PREF_KEY]; [DEFAULT] when nothing (or something unknown)
 * is stored.
 */
enum class ArrivalAlarmSound(
    val prefValue: String,
    @StringRes val label: Int,
    @RawRes val once: List<Int>,
    @RawRes val loop: Int
) {
    // Flute, oboe, piano: the motif with the walking bass, then the 16th-note bars
    FLAVOR1("flavor1", R.string.alarm_flavor_halkali, emptyList(), R.raw.sfx_alarm_flavor1_loopseamless),
    // Piano and violin: the left hand and piano first, the violin enters late
    FLAVOR2("flavor2", R.string.alarm_flavor_yenikapilar, listOf(R.raw.sfx_alarm_flavor2_intro), R.raw.sfx_alarm_flavor2_loopseamless),
    // "Ayrılık Çeşmesi'nde Ayrılık" (flavour 3, oboe + piano) joins once its loop-only render is in
    CHIME("chime", R.string.alarm_flavor_chime, emptyList(), R.raw.sfx_journey_arrival_loopseamless);

    companion object {
        const val PREF_KEY = "pref_arrival_alarm_sound"
        val DEFAULT = FLAVOR1

        fun fromPref(value: String?) = entries.firstOrNull { it.prefValue == value } ?: DEFAULT
    }
}

/**
 * Plays an [ArrivalAlarmSound]. The parts are chained with setNextMediaPlayer, so the intro
 * hands over to the loop without a gap.
 * - The alarm ([preview] false): the alarm stream (heard in silent mode, like the ringtone it
 *   replaced), fading in from 15% to full over 10s so it doesn't start at full volume in
 *   someone's headphones.
 * - A preview in Settings ([preview] true): the media stream at full media volume, so the volume
 *   keys control it; it takes transient audio focus (the user's music pauses and resumes after)
 *   and stops if it loses focus.
 */
class ArrivalAlarmPlayer(private val context: Context, private val preview: Boolean = false) {

    private val players = mutableListOf<MediaPlayer>()
    private val handler = Handler(Looper.getMainLooper())
    private var fade: Runnable? = null
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(if (preview) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM)
        .setContentType(if (preview) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0) stop() // any loss: a call, another app's audio
    }
    private var focusRequest: AudioFocusRequest? = null

    /** False if the sound couldn't start (nothing is left playing then). */
    fun start(sound: ArrivalAlarmSound): Boolean {
        stop()
        return try {
            val chain = (sound.once + sound.loop).map { prepare(it) }
            chain.last().isLooping = true
            chain.zipWithNext { current, next -> current.setNextMediaPlayer(next) }
            if (preview && !requestFocus()) {
                stop()
                return false
            }
            setVolume(if (preview) 1f else FADE_FROM)
            chain.first().start()
            if (!preview) {
                val startedAt = SystemClock.uptimeMillis()
                fade = object : Runnable {
                    override fun run() {
                        val t = ((SystemClock.uptimeMillis() - startedAt) / FADE_MS.toFloat()).coerceAtMost(1f)
                        setVolume(FADE_FROM + (1f - FADE_FROM) * t)
                        if (t < 1f) handler.postDelayed(this, FADE_STEP_MS)
                    }
                }.also { handler.postDelayed(it, FADE_STEP_MS) }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            stop()
            false
        }
    }

    fun stop() {
        abandonFocus()
        fade?.let { handler.removeCallbacks(it) }
        fade = null
        players.forEach {
            try {
                if (it.isPlaying) it.stop()
            } catch (_: IllegalStateException) {
                // Already stopped or never started
            }
            it.release()
        }
        players.clear()
    }

    private fun prepare(@RawRes res: Int): MediaPlayer {
        val player = MediaPlayer()
        players += player // added first, so stop() releases it even if preparing fails
        // Attributes only apply when set before prepare(), so no MediaPlayer.create()
        player.setAudioAttributes(attributes)
        context.resources.openRawResourceFd(res).use {
            player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
        player.prepare()
        return player
    }

    private fun setVolume(volume: Float) = players.forEach { it.setVolume(volume, volume) }

    private fun requestFocus(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = request
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        if (!preview) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
    }

    private companion object {
        const val FADE_FROM = 0.15f
        const val FADE_MS = 10_000L
        const val FADE_STEP_MS = 250L
    }
}
