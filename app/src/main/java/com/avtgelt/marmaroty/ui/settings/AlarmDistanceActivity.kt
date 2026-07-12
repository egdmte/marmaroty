package com.avtgelt.marmaroty.ui.settings

import android.content.SharedPreferences
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.viewpager2.widget.ViewPager2
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.databinding.ActivityAlarmDistanceBinding

/**
 * Full-screen swipeable "Alarm Distance" picker: one page per distance option,
 * each with a short looping-once motion design that plays from the start
 * whenever its page becomes visible, then freezes on the last frame.
 */
class AlarmDistanceActivity : BaseActivity() {

    private lateinit var binding: ActivityAlarmDistanceBinding
    private lateinit var prefs: SharedPreferences
    private val players = mutableListOf<ExoPlayer>()

    private val options = listOf(
        AlarmDistanceOption(200, R.string.alarm_distance_desc_200, R.raw.thmeter),
        AlarmDistanceOption(500, R.string.alarm_distance_desc_500, R.raw.fhmeter),
        AlarmDistanceOption(700, R.string.alarm_distance_desc_700, R.raw.shmeter)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAlarmDistanceBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyTopSystemBarPadding()

        prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)

        options.forEach { option ->
            players.add(
                ExoPlayer.Builder(this).build().apply {
                    setMediaItem(MediaItem.fromUri("android.resource://$packageName/${option.videoRawRes}"))
                    repeatMode = Player.REPEAT_MODE_OFF
                    prepare()
                }
            )
        }

        binding.pager.adapter = AlarmDistanceAdapter(options) { position -> players[position] }

        val savedDistance = prefs.getInt("pref_alarm_distance", 200)
        val startIndex = options.indexOfFirst { it.distanceMeters == savedDistance }.takeIf { it != -1 } ?: 0
        binding.pager.setCurrentItem(startIndex, false)
        playPage(startIndex)

        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                playPage(position)
            }
        })

        binding.btnBack.setOnClickListener { finish() }

        binding.btnSelect.setOnClickListener {
            val selected = options[binding.pager.currentItem]
            prefs.edit()
                .putInt("pref_alarm_distance", selected.distanceMeters)
                .putLong("prefs_timestamp", System.currentTimeMillis())
                .apply()
            finish()
        }
    }

    private fun playPage(position: Int) {
        players.forEachIndexed { index, player ->
            if (index == position) {
                player.seekTo(0)
                player.playWhenReady = true
            } else {
                player.playWhenReady = false
                player.seekTo(0)
            }
        }
    }

    override fun onDestroy() {
        players.forEach { it.release() }
        players.clear()
        super.onDestroy()
    }
}
