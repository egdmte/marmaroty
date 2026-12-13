package com.avtgelt.marmaroty.ui.onboarding

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.exoplayer.ExoPlayer
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentIntroCheckBinding
import com.avtgelt.marmaroty.util.DeviceCapabilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Intro page i3 (Figma "Best Designs" 475:578): checks what the phone supports while a
 * loading animation plays. Today the only check is fall detection (an accelerometer);
 * a missing capability leads to [IntroUnavailableFragment]. "Atla" skips the check.
 */
class IntroCheckFragment : Fragment() {

    private var _binding: FragmentIntroCheckBinding? = null
    private val binding get() = _binding!!
    private var glowAnimator: ObjectAnimator? = null
    private var player: ExoPlayer? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentIntroCheckBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        applyIntroInsets(binding.content, binding.btnSkip, minBottomDp = 24)
        binding.loadingVideo.liftBlackToBackground()

        binding.btnSkip.setOnClickListener {
            it.isEnabled = false
            (requireActivity() as IntroActivity).finishIntro()
        }

        // Only while visible: the result navigates, which must not happen after
        // onSaveInstanceState. Coming back to the page simply runs the check again.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val canDetectFalls = DeviceCapabilities.canDetectFalls(requireContext())
                // The check itself is instant; keep the page up long enough to be read
                // instead of flashing past
                delay(MIN_VISIBLE_MS)
                if (binding.btnSkip.isEnabled) {
                    (requireActivity() as IntroActivity).onDeviceCheckFinished(canDetectFalls)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Figma motion (475:579): 5s loop, opacity 0.2 -> 0.27 -> 0.2, then rests
        glowAnimator = pulseGlow(binding.glowBottom, 5000L, 0.2f, 0.27f, riseStart = 0.0484f, peak = 0.249f, fallEnd = 0.448f)
        player = binding.loadingVideo.playLoopingRaw(R.raw.vid_general_loading_loopseamless)
    }

    override fun onStop() {
        glowAnimator?.cancel()
        glowAnimator = null
        binding.loadingVideo.player = null
        player?.release()
        player = null
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val MIN_VISIBLE_MS = 2000L
    }
}
