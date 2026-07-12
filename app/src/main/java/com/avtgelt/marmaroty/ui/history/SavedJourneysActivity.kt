package com.avtgelt.marmaroty.ui.history

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.databinding.ActivitySavedJourneysBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

import com.avtgelt.marmaroty.BaseActivity

class SavedJourneysActivity : BaseActivity() {

    private lateinit var binding: ActivitySavedJourneysBinding
    private val adapter = SavedJourneysAdapter()
    private var emptyStatePlayer: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySavedJourneysBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyTopSystemBarPadding()

        binding.recyclerView.adapter = adapter

        binding.btnBack.setOnClickListener {
            finish()
        }

        emptyStatePlayer = ExoPlayer.Builder(this).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://$packageName/${R.raw.nodata}"))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
        }
        binding.playerViewEmpty.player = emptyStatePlayer

        lifecycleScope.launch {
            val dao = AppDatabase.getDatabase(applicationContext).journeyDao()
            dao.getAllJourneys().collectLatest { list ->
                adapter.submitList(list)
                if (list.isEmpty()) {
                    binding.layoutEmpty.visibility = View.VISIBLE
                    emptyStatePlayer?.seekTo(0)
                    emptyStatePlayer?.playWhenReady = true
                } else {
                    binding.layoutEmpty.visibility = View.GONE
                }
            }
        }
    }

    override fun onDestroy() {
        emptyStatePlayer?.release()
        emptyStatePlayer = null
        super.onDestroy()
    }
}
