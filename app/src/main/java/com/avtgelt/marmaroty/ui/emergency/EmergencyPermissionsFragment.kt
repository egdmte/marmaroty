package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.Manifest
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentEmergencyPermissionsBinding

class EmergencyPermissionsFragment : Fragment() {

    private var _binding: FragmentEmergencyPermissionsBinding? = null
    private val binding get() = _binding!!

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            findNavController().navigate(R.id.action_emergencyPermissions_to_contacts)
        } else {
            Toast.makeText(requireContext(), "Some permissions were denied. Emergency system may not work fully.", Toast.LENGTH_LONG).show()
            findNavController().navigate(R.id.action_emergencyPermissions_to_contacts)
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
        view.applyTopSystemBarPadding()

        binding.btnYes.setOnClickListener {
            val permissions = mutableListOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.SEND_SMS,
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
        super.onDestroyView()
        _binding = null
    }
}
