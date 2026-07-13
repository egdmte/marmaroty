package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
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
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch

/**
 * Stage 6 of the emergency setup flow - notification detail-level picker.
 * Same mechanics as SubscriptionActivity's offer carousel: one dedicated
 * ExoPlayer per page (minimal / standart / full), each page laid out like
 * EmergencySetupFragment (stage 1) - hero video up top, scrollable
 * title/description below - played from the start whenever that page
 * becomes current and left frozen on its last frame otherwise.
 *
 * Whichever page is showing when the user taps Continue is the detail level
 * that gets saved. "Send test" fires the exact same push a real contact
 * would receive, to this device, so there's no guessing what it'll look like.
 */
class EmergencyNotificationSettingsFragment : Fragment() {

    private var _binding: FragmentEmergencyNotificationSettingsBinding? = null
    private val binding get() = _binding!!

    private var currentPageIndex = 1
    private var hintDismissed = false
    private val players = mutableListOf<ExoPlayer>()

    private val repository by lazy { EmergencyContactRepository(requireContext()) }

    private fun buildPages(): List<EmergencyNotificationPage> = listOf(
        EmergencyNotificationPage(
            "minimal",
            getString(R.string.emergency_notification_level_minimal_title),
            getString(R.string.emergency_notification_level_minimal_desc),
            R.raw.minimal
        ),
        EmergencyNotificationPage(
            "standart",
            getString(R.string.emergency_notification_level_standart_title),
            getString(R.string.emergency_notification_level_standart_desc),
            R.raw.standart
        ),
        EmergencyNotificationPage(
            "full",
            getString(R.string.emergency_notification_level_full_title),
            getString(R.string.emergency_notification_level_full_desc),
            R.raw.full
        )
    )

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

        // Covers installs where the FCM token was already issued before this
        // feature existed - onNewToken() (MyFirebaseMessagingService) only
        // fires on a genuinely new/rotated token, so an existing token would
        // otherwise never get registered with the emergency-contacts backend.
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            lifecycleScope.launch { repository.registerPushToken(token) }
        }

        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentPageIndex = position
                playPage(position)
                dismissHint()
            }
        })

        setUpPagerShell()

        // Preselect whatever's already saved, if anything, once it resolves -
        // shown as soon as it arrives rather than blocking the pager on it.
        lifecycleScope.launch {
            when (val result = repository.getNotificationSettings()) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    val pages = buildPages()
                    val index = pages.indexOfFirst { it.detailLevel == result.data }
                    if (index >= 0 && index != currentPageIndex) {
                        binding.pager.setCurrentItem(index, false)
                        currentPageIndex = index
                        playPage(index)
                    }
                }
                is EmergencyContactRepository.EmergencyResult.Error -> { /* keep the default */ }
            }
        }
    }

    private fun setUpPagerShell() {
        releasePlayers()

        val pages = buildPages()
        pages.forEach { page ->
            players.add(
                ExoPlayer.Builder(requireContext()).build().apply {
                    setMediaItem(MediaItem.fromUri("android.resource://${requireContext().packageName}/${page.videoRawRes}"))
                    repeatMode = Player.REPEAT_MODE_OFF
                    prepare()
                }
            )
        }

        binding.pager.adapter = EmergencyNotificationAdapter(pages) { position -> players[position] }
        binding.pager.setCurrentItem(currentPageIndex, false)
        playPage(currentPageIndex)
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

    private fun dismissHint() {
        if (hintDismissed) return
        hintDismissed = true
        binding.tvSwipeHint.animate().alpha(0f).setDuration(200).withEndAction {
            binding.tvSwipeHint.visibility = View.GONE
        }.start()
    }

    private fun currentDetailLevel(): String = buildPages()[currentPageIndex].detailLevel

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

    private fun releasePlayers() {
        players.forEach { it.release() }
        players.clear()
    }

    override fun onDestroyView() {
        releasePlayers()
        super.onDestroyView()
        _binding = null
    }
}
