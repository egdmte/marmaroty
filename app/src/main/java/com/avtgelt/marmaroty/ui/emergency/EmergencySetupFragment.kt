package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentEmergencySetupBinding

class EmergencySetupFragment : Fragment() {

    private var _binding: FragmentEmergencySetupBinding? = null
    private val binding get() = _binding!!
    private var demoPlayer: ExoPlayer? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencySetupBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // The hero video is deliberately full-bleed under the status bar (see
        // the gradient scrim in the layout for icon legibility), so this
        // screen does not add the usual top inset padding - that would push
        // the video down and break the edge-to-edge look.
        demoPlayer = ExoPlayer.Builder(requireContext()).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://${requireContext().packageName}/${R.raw.demonstration}"))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            prepare()
            playWhenReady = true
        }
        binding.playerViewDemo.player = demoPlayer

        binding.btnEnable.setOnClickListener {
            findNavController().navigate(R.id.action_emergencySetup_to_permissions)
        }
    }

    override fun onDestroyView() {
        demoPlayer?.release()
        demoPlayer = null
        super.onDestroyView()
        _binding = null
    }
}
