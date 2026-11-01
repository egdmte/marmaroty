package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.Manifest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentEmergencyPermissionsBinding
import com.avtgelt.marmaroty.ui.main.DsDialog

class EmergencyPermissionsFragment : Fragment() {

    private var _binding: FragmentEmergencyPermissionsBinding? = null
    private val binding get() = _binding!!
    private var infoPlayer: ExoPlayer? = null

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            findNavController().navigate(R.id.action_emergencyPermissions_to_contacts)
        } else {
            DsDialog.notice(requireContext(), R.string.emergency_permissions_partial, warning = true) {
                if (isAdded) findNavController().navigate(R.id.action_emergencyPermissions_to_contacts)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencyPermissionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Same full-bleed hero treatment as EmergencySetupFragment - no top
        // inset padding here on purpose, the video is meant to run under the
        // status bar.
        infoPlayer = ExoPlayer.Builder(requireContext()).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://${requireContext().packageName}/${R.raw.info}"))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            prepare()
            playWhenReady = true
        }
        binding.playerViewInfo.player = infoPlayer

        binding.btnYes.setOnClickListener {
            // SEND_SMS dropped: emergency contacts are now real Avar ID accounts
            // notified by push, not raw phone numbers texted directly.
            // CALL_PHONE stays - it's what lets us auto-dial 112 without the
            // user needing to tap through the dialer.
            val permissions = mutableListOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
            
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }

            requestPermissionLauncher.launch(permissions.toTypedArray())
        }

        binding.btnNo.setOnClickListener {
            findNavController().navigate(R.id.action_emergencyPermissions_to_contacts)
        }
    }

    override fun onDestroyView() {
        infoPlayer?.release()
        infoPlayer = null
        super.onDestroyView()
        _binding = null
    }
}
