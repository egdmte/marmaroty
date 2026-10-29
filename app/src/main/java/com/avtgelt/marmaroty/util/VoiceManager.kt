package com.avtgelt.marmaroty.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.avtgelt.marmaroty.R
import java.util.LinkedList
import java.util.Locale
import java.util.Queue
import kotlin.math.max

class VoiceManager(private val context: Context) {

    private val activePlayers = mutableListOf<MediaPlayer>()
    private val playbackQueue: Queue<VoiceItem> = LinkedList()
    private val handler = Handler(Looper.getMainLooper())
    private var isProcessing = false
    private var hasShownMissingSoundWarning = false

    data class VoiceItem(val resId: Int, val overlapDuration: Long)

    // Starting announcement for a non-Ankara line (basl_voc, or intro_voc in English)
    fun playStart() = playStart(null)

    // Overload for specific line prefixes (e.g. Ankara)
    fun playStart(lineId: String?) {
        // Reset warning flag for new journey
        hasShownMissingSoundWarning = false
        // Determine start prefix
        val isAnkara = lineId != null && isAnkaraLine(lineId)
        val prefix = when {
            isAnkara -> "baslangic_ankara"
            isEnglish() -> "intro_voc"
            else -> "basl_voc"
        }
        val resId = getResId(prefix)
        // Ankara/YHT starts: 200ms overlap. Others: 1500ms
        val overlap = if (isAnkara) 200L else 1500L
        enqueue(resId, overlap)
    }

    fun playNextStation(stationId: String, lineId: String?, order: Int, stationName: String = "") {
        // Play "Next Station" (siradaki_voc)
        // Overlap for the station name coming after
        val isAnkara = lineId != null && isAnkaraLine(lineId)
        val english = !isAnkara && isEnglish()
        val prefixName = when {
            isAnkara -> "siradaki_ankara"
            english -> "next_voc"
            else -> "siradaki_voc"
        }
        val prefixId = getResId(prefixName)
        // Ankara announcements: 200ms overlap. Others: 2500ms. "next_voc" is shorter than
        // "siradaki_voc", so 2400ms keeps the same ~0.1s gap before the station name.
        val overlap = when {
            isAnkara -> 200L
            english -> 2400L
            else -> 2500L
        }
        enqueue(prefixId, overlap)

        // Determine sound file
        val soundName = if (lineId == "marmaray_halkali_gebze") {
            "station_$order"
        } else {
            // Try ID first, then Name
            val idRes = getResId(stationId.lowercase())
            if (idRes != 0) stationId.lowercase() else slugify(stationName)
        }

        // Play Station Name
        // Standard overlap 1.5s for whatever comes after (if anything)
        val stationResId = getResId(soundName)
        if (stationResId == 0) {
            showMissingSoundWarning()
        }
        enqueue(stationResId, 0L)
    }

    fun playArrival(stationId: String, lineId: String?, order: Int, isFinalDestination: Boolean, stationName: String = "") {
        // "Bitiş anonsu kullanıcının kendi ineceği son durak için"
        val isAnkara = lineId != null && isAnkaraLine(lineId)
        val prefixName = when {
            isAnkara -> "bu_ankara" // "Bu istasyon..." as user requested
            isEnglish() -> "end_voc" // "Please disembark"
            else -> "son_voc" // "Geldiniz/Bu istasyon"
        }

        // Ankara için: Her durak varışında "Bu istasyon..." çalsın. Varış istasyonu ayrımı yok.
        // Diğerleri için: Sadece son durakta prefix çalsın.
        val shouldPlayPrefix = if (isAnkara) true else isFinalDestination

        if (shouldPlayPrefix) {
            // Play prefix
            val prefixId = getResId(prefixName)
            // Ankara arrivals ("Bu istasyon"): 100ms overlap. Others: 1500ms
            val overlap = if (isAnkara) 100L else 1500L
            enqueue(prefixId, overlap)
        }

        // Determine sound file
        val soundName = if (lineId == "marmaray_halkali_gebze") {
            "station_$order"
        } else {
            // Try ID first, then Name
            val idRes = getResId(stationId.lowercase())
            if (idRes != 0) stationId.lowercase() else slugify(stationName)
        }

        // Play Station Name
        val stationResId = getResId(soundName)
        if (stationResId == 0) {
            showMissingSoundWarning()
        }
        val stationOverlap = if (isAnkara) 0L else 1500L
        enqueue(stationResId, stationOverlap)
    }

    private fun showMissingSoundWarning() {
        if (!hasShownMissingSoundWarning) {
            hasShownMissingSoundWarning = true
            handler.post {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.voice_missing_line_warning),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // The app language (Settings) picks the user's English prefixes: intro_voc "Welcome",
    // next_voc "Next station", end_voc "Please disembark". Station names stay Turkish, and Ankara
    // lines keep their own Turkish set because there is no English one. Read here, not from the
    // context's locale: the service context doesn't get the language BaseActivity applies.
    private fun isEnglish(): Boolean =
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getString("language_preference", "tr") == "en"

    private fun isAnkaraLine(lineId: String?): Boolean {
        // Simple check for Ankara lines
        return lineId?.contains("ankara", ignoreCase = true) == true ||
               lineId?.contains("baskentray", ignoreCase = true) == true ||
               lineId?.startsWith("yht", ignoreCase = true) == true
    }

    private fun slugify(name: String): String {
        return name.lowercase(Locale("tr"))
            .replace("ç", "c")
            .replace("ğ", "g")
            .replace("ı", "i")
            .replace("ö", "o")
            .replace("ş", "s")
            .replace("ü", "u")
            .replace(" ", "_")
            .replace("-", "_")
            .replace(".", "")
    }

    private fun getResId(name: String): Int {
        return try {
            val id = context.resources.getIdentifier(name, "raw", context.packageName)
            // if (id == 0) log error
            id
        } catch (e: Exception) {
            e.printStackTrace()
            0
        }
    }

    private fun enqueue(resId: Int, overlap: Long) {
        if (resId == 0) return
        playbackQueue.add(VoiceItem(resId, overlap))
        if (!isProcessing) {
            processQueue()
        }
    }

    private fun processQueue() {
        val item = playbackQueue.poll()
        if (item == null) {
            isProcessing = false
            return
        }
        isProcessing = true

        // Check if sound is enabled in preferences
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val soundEnabled = prefs.getBoolean("pref_sound", true)

        if (!soundEnabled) {
            // Skip playing, but move to next instantly? or simulate delay?
            // Usually skip instantly
            processQueue()
            return
        }

        try {
            val mediaPlayer = MediaPlayer.create(context, item.resId)
            if (mediaPlayer == null) {
                processQueue()
                return
            }

            val attr = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            mediaPlayer.setAudioAttributes(attr)


            activePlayers.add(mediaPlayer)
            mediaPlayer.setOnCompletionListener { mp ->
                mp.release()
                activePlayers.remove(mp)
            }
            mediaPlayer.setOnErrorListener { mp, _, _ ->
                mp.release()
                activePlayers.remove(mp)
                true
            }

            mediaPlayer.start()

            // Schedule next item
            val duration = mediaPlayer.duration
            val delay = max(0L, duration - item.overlapDuration)

            handler.postDelayed({
                processQueue()
            }, delay)

        } catch (e: Exception) {
            e.printStackTrace()
            processQueue()
        }
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        playbackQueue.clear()
        isProcessing = false
        // Using toList to avoid ConcurrentModificationException while iterating and removing
        activePlayers.toList().forEach { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            } catch (e: IllegalStateException) {
                // Can happen if player is already released, ignore
            }
        }
        activePlayers.clear()
    }
}
