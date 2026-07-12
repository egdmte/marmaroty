package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentEmergencySetupBinding

class EmergencySetupFragment : Fragment() {

    private var _binding: FragmentEmergencySetupBinding? = null
    private val binding get() = _binding!!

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
        view.applyTopSystemBarPadding()

        binding.btnEnable.setOnClickListener {
            findNavController().navigate(R.id.action_emergencySetup_to_permissions)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
