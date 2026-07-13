package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.widget.ViewPager2
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.EmergencyContactRepository
import com.avtgelt.marmaroty.databinding.FragmentEmergencyNotificationSettingsBinding
import kotlinx.coroutines.launch

/**
 * Stage 6 of the emergency setup flow. intro.mp4 plays once and pauses at
 * 0:02; at that point it's done for good and a swipeable pager (minimal /
 * standart / full) takes over completely, same mechanics as
 * SubscriptionActivity's offer carousel - one dedicated ExoPlayer per page,
 * played from the start whenever that page becomes current.
 *
 * Whichever page is showing when the user taps Continue is the detail level
 * that gets saved. "Send test" fires the exact same push a real contact
 * would receive, to this device, so there's no guessing what it'll look like.
 */
class EmergencyNotificationSettingsFragment : Fragment() {

    private var _binding: FragmentEmergencyNotificationSettingsBinding? = null
    private val binding get() = _binding!!

    private var introPlayer: ExoPlayer? = null
    private val introPauseHandler = Handler(Looper.getMainLooper())
    private var introPauseCheckRunnable: Runnable? = null
    private val introPauseAtMs = 2000L

    private val pagePlayers = mutableListOf<ExoPlayer>()
    private var currentPageIndex = 0
    private var hintDismissed = false

    private val pages = listOf(
        EmergencyNotificationPage("minimal", "Minimal", R.raw.minimal),
        EmergencyNotificationPage("standart", "Standart", R.raw.standart),
        EmergencyNotificationPage("full", "Full", R.raw.full)
    )

    private val repository by lazy { EmergencyContactRepository(requireContext()) }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencyNotificationSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnSendTest.setOnClickListener { sendTest() }
        binding.btnContinueNotif.setOnClickListener { saveAndContinue() }

        // Fetch the saved preference in parallel with the intro playing, so
        // the correct starting page is already known by the time the pager
        // is built - no flash of the wrong page.
        var savedLevel: String? = null
        lifecycleScope.launch {
            when (val result = repository.getNotificationSettings()) {
                is EmergencyContactRepository.EmergencyResult.Success -> savedLevel = result.data
                is EmergencyContactRepository.EmergencyResult.Error -> { /* keep default */ }
            }
        }

        playIntro { setupPager(savedLevel) }
    }

    private fun playIntro(onPausedAt2s: () -> Unit) {
        introPlayer = ExoPlayer.Builder(requireContext()).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://${requireContext().packageName}/${R.raw.intro}"))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
            playWhenReady = true
        }
        binding.playerViewIntro.player = introPlayer

        val runnable = object : Runnable {
            override fun run() {
                val player = introPlayer ?: return
                if (player.currentPosition >= introPauseAtMs) {
                    player.pause()
                    binding.introContainer.visibility = View.GONE
                    binding.contentGroup.visibility = View.VISIBLE
                    onPausedAt2s()
                } else {
                    introPauseHandler.postDelayed(this, 50)
                }
            }
        }
        introPauseCheckRunnable = runnable
        introPauseHandler.postDelayed(runnable, 50)
    }

    private fun setupPager(savedLevel: String?) {
        releasePagePlayers()

        pages.forEach { page ->
            pagePlayers.add(
                ExoPlayer.Builder(requireContext()).build().apply {
                    setMediaItem(MediaItem.fromUri("android.resource://${requireContext().packageName}/${page.videoRawRes}"))
                    repeatMode = Player.REPEAT_MODE_OFF
                    prepare()
                }
            )
        }

        currentPageIndex = pages.indexOfFirst { it.detailLevel == savedLevel }.takeIf { it >= 0 } ?: 1

        binding.pager.adapter = EmergencyNotificationAdapter(pages) { position -> pagePlayers[position] }
        binding.pager.setCurrentItem(currentPageIndex, false)
        playPage(currentPageIndex)

        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentPageIndex = position
                playPage(position)
                dismissHint()
            }
        })
    }

    private fun playPage(position: Int) {
        pagePlayers.forEachIndexed { index, player ->
            if (index == position) {
                player.seekTo(0)
                player.playWhenReady = true
            } else {
                player.playWhenReady = false
                player.seekTo(0)
            }
        }
        binding.tvFullWarning.visibility = if (pages[position].detailLevel == "full") View.VISIBLE else View.GONE
    }

    private fun dismissHint() {
        if (hintDismissed) return
        hintDismissed = true
        binding.tvSwipeHint.animate().alpha(0f).setDuration(200).withEndAction {
            binding.tvSwipeHint.visibility = View.GONE
        }.start()
    }

    private fun currentDetailLevel(): String = pages[currentPageIndex].detailLevel

    private fun sendTest() {
        binding.btnSendTest.isEnabled = false
        lifecycleScope.launch {
            when (val result = repository.sendTestNotification(currentDetailLevel())) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    Toast.makeText(requireContext(), R.string.emergency_test_notification_sent, Toast.LENGTH_SHORT).show()
                }
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.family_error_format, result.message),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            binding.btnSendTest.isEnabled = true
        }
    }

    private fun saveAndContinue() {
        binding.btnContinueNotif.isEnabled = false
        lifecycleScope.launch {
            when (val result = repository.updateNotificationSettings(currentDetailLevel())) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    findNavController().navigate(R.id.action_emergencyNotificationSettings_to_complete)
                }
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.family_error_format, result.message),
                        Toast.LENGTH_SHORT
                    ).show()
                    binding.btnContinueNotif.isEnabled = true
                }
            }
        }
    }

    private fun releasePagePlayers() {
        pagePlayers.forEach { it.release() }
        pagePlayers.clear()
    }

    override fun onDestroyView() {
        introPauseCheckRunnable?.let { introPauseHandler.removeCallbacks(it) }
        introPauseCheckRunnable = null
        introPlayer?.release()
        introPlayer = null
        releasePagePlayers()
        super.onDestroyView()
        _binding = null
    }
}
