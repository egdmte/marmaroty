package com.avtgelt.marmaroty.ui.onboarding

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.media3.exoplayer.ExoPlayer
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentIntroSyncBinding

/**
 * Intro page 2 (Figma "Best Designs" 475:89, introduction2): offers linking an Avar
 * account for device sync. "Devam et" opens the Avar ID login, "Sonra" skips it;
 * both continue to the device check.
 */
class IntroSyncFragment : Fragment() {

    private var _binding: FragmentIntroSyncBinding? = null
    private val binding get() = _binding!!
    private var glowAnimator: ObjectAnimator? = null
    private var player: ExoPlayer? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentIntroSyncBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        applyIntroInsets(binding.content, binding.btnContinue)
        binding.syncVideo.liftBlackToBackground()

        // Each button disables both, so a double tap can't open the login and also
        // move on behind it
        binding.btnContinue.setOnClickListener {
            setButtonsEnabled(false)
            (requireActivity() as IntroActivity).openAvarLogin()
        }
        binding.btnLater.setOnClickListener {
            setButtonsEnabled(false)
            (requireActivity() as IntroActivity).startDeviceCheck()
        }
    }

    override fun onStart() {
        super.onStart()
        // Also re-enables them after the user backs out of the login page
        setButtonsEnabled(true)

        // Figma motion (475:287): 6s loop, opacity 0.2 -> 0.27 -> 0.2, then rests
        glowAnimator = pulseGlow(binding.glowBottom, 6000L, 0.2f, 0.27f, riseStart = 0.04033f, peak = 0.2075f, fallEnd = 0.37333f)
        player = binding.syncVideo.playLoopingRaw(R.raw.vid_onboarding2_sync_loopseamless)
    }

    override fun onStop() {
        glowAnimator?.cancel()
        glowAnimator = null
        binding.syncVideo.player = null
        player?.release()
        player = null
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        binding.btnContinue.isEnabled = enabled
        binding.btnLater.isEnabled = enabled
    }
}
