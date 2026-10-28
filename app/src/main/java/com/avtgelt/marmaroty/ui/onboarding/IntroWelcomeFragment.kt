package com.avtgelt.marmaroty.ui.onboarding

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentIntroWelcomeBinding
import com.avtgelt.marmaroty.util.textWithBoldFont

/** Intro page 1 (Figma "Best Designs" 475:40, introduction1): welcome + terms acceptance. */
class IntroWelcomeFragment : Fragment() {

    private var _binding: FragmentIntroWelcomeBinding? = null
    private val binding get() = _binding!!
    private val glowAnimators = mutableListOf<ObjectAnimator>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentIntroWelcomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvLegal.text = requireContext().textWithBoldFont(R.string.intro_welcome_legal, R.font.haskoy_semibold)
        applyIntroInsets(binding.content, binding.btnContinue)

        binding.btnContinue.setOnClickListener {
            // One tap only: a second tap would run the next step twice
            it.isEnabled = false
            (requireActivity() as IntroActivity).onTermsAccepted()
        }
    }

    override fun onStart() {
        super.onStart()
        // Re-enable after coming back from the next page
        binding.btnContinue.isEnabled = true
        // Figma motion: 2.5s loop, opacity 0.2 -> 0.35 -> 0.2;
        // Ellipse 2 runs the same curve ~0.22s earlier than Ellipse 1.
        glowAnimators += pulseGlow(binding.glowTop, 2500L, 0.2f, 0.35f, riseStart = 0.18536f, peak = 0.58656f, fallEnd = 0.98456f)
        glowAnimators += pulseGlow(binding.glowBottom, 2500L, 0.2f, 0.35f, riseStart = 0.0968f, peak = 0.498f, fallEnd = 0.896f)
    }

    override fun onStop() {
        glowAnimators.forEach { it.cancel() }
        glowAnimators.clear()
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
