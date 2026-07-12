package com.avtgelt.marmaroty.ui.emergency

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentEmergencyCheckServiceBinding

class EmergencyCheckServiceFragment : Fragment() {

    private var _binding: FragmentEmergencyCheckServiceBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencyCheckServiceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applyTopSystemBarPadding()

        // Simulate a check. In a real app, we'd check if the service can run.
        val hasAccelerometer = requireContext().packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_SENSOR_ACCELEROMETER)
        
        if (hasAccelerometer) {
            binding.tvServiceStatus.text = getString(R.string.msg_service_ready)
            binding.btnOk.isEnabled = true
        } else {
            binding.tvServiceStatus.text = getString(R.string.msg_accelerometer_not_found)
            binding.btnOk.isEnabled = false
        }

        binding.btnOk.setOnClickListener {
            findNavController().navigate(R.id.action_emergencyCheckService_to_checkContacts)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
