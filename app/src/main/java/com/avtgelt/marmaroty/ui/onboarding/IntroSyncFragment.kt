package com.avtgelt.marmaroty.ui.onboarding

import android.animation.ObjectAnimator
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Bundle
import android.view.TextureView
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentIntroSyncBinding

/**
 * Intro page 2 (Figma "Best Designs" 475:89, introduction2): offers linking an Avar
 * account for device sync. "Devam et" opens the Avar ID login, "Sonra" skips it.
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
        liftVideoBlackToBackground()

        // Each button disables both, so a double tap can't open the login and also
        // finish the intro behind it
        binding.btnContinue.setOnClickListener {
            setButtonsEnabled(false)
            (requireActivity() as IntroActivity).openAvarLogin()
        }
        binding.btnLater.setOnClickListener {
            setButtonsEnabled(false)
            (requireActivity() as IntroActivity).finishIntro()
        }
    }

    override fun onStart() {
        super.onStart()
        // Also re-enables them after the user backs out of the login page
        setButtonsEnabled(true)

        // Figma motion (475:287): 6s loop, opacity 0.2 -> 0.27 -> 0.2, then rests
        glowAnimator = pulseGlow(binding.glowBottom, 6000L, 0.2f, 0.27f, riseStart = 0.04033f, peak = 0.2075f, fallEnd = 0.37333f)

        // vid_onboarding2_sync_loopseamless: authored to loop seamlessly, so
        // REPEAT_MODE_ONE (gapless repeat of the same item) is all it needs
        player = ExoPlayer.Builder(requireContext()).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://${requireContext().packageName}/${R.raw.vid_onboarding2_sync_loopseamless}"))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            prepare()
            playWhenReady = true
        }
        binding.syncVideo.player = player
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

    /**
     * The video was exported on pure black, the page is #060606 (ds_background), so it
     * showed as a darker box. Map 0 -> 6 and keep 255 -> 255 on the video surface:
     * every other colour moves by under 6/255. Remove this if the video is re-exported
     * on a #060606 background.
     */
    private fun liftVideoBlackToBackground() {
        val lift = 6f
        val scale = (255f - lift) / 255f
        val matrix = ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, lift,
            0f, scale, 0f, 0f, lift,
            0f, 0f, scale, 0f, lift,
            0f, 0f, 0f, 1f, 0f
        ))
        (binding.syncVideo.videoSurfaceView as? TextureView)
            ?.setLayerPaint(Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        binding.btnContinue.isEnabled = enabled
        binding.btnLater.isEnabled = enabled
    }
}
