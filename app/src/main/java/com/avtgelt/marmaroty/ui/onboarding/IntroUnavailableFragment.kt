package com.avtgelt.marmaroty.ui.onboarding

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.databinding.FragmentIntroUnavailableBinding

/**
 * Intro page i4 (Figma "Best Designs" 475:839): "Some features are unavailable."
 * Shown when [IntroCheckFragment] finds a missing capability. "Tamam" finishes the intro.
 */
class IntroUnavailableFragment : Fragment() {

    private var _binding: FragmentIntroUnavailableBinding? = null
    private val binding get() = _binding!!
    private var glowAnimator: ObjectAnimator? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentIntroUnavailableBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        applyIntroInsets(binding.content, binding.btnOk, minBottomDp = 24)

        binding.btnOk.setOnClickListener {
            it.isEnabled = false
            (requireActivity() as IntroActivity).finishIntro()
        }
    }

    override fun onStart() {
        super.onStart()
        // Figma motion (475:840): same 5s loop as i3
        glowAnimator = pulseGlow(binding.glowBottom, 5000L, 0.2f, 0.27f, riseStart = 0.0484f, peak = 0.249f, fallEnd = 0.448f)
    }

    override fun onStop() {
        glowAnimator?.cancel()
        glowAnimator = null
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
