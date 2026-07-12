package com.avtgelt.marmaroty.ui.emergency

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentEmergencyMedicalInfoBinding

class EmergencyMedicalInfoFragment : Fragment() {

    private var _binding: FragmentEmergencyMedicalInfoBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencyMedicalInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applyTopSystemBarPadding()

        setupBloodGroupSpinner()

        binding.btnNext.setOnClickListener {
            saveMedicalInfo()
            // Bir sonraki adıma (Tamamlandı ekranına) geçiş yap
            findNavController().navigate(R.id.action_emergencyMedicalInfoFragment_to_emergencyCompleteFragment)
        }
    }

    private fun setupBloodGroupSpinner() {
        val bloodGroups = arrayOf("A+", "A-", "B+", "B-", "AB+", "AB-", "0+", "0-")
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, bloodGroups)
        binding.actvBloodGroup.setAdapter(adapter)
    }

    private fun saveMedicalInfo() {
        val bloodGroup = binding.actvBloodGroup.text.toString()
        val notes = binding.etMedicalNotes.text.toString()

        val prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString("user_blood_group", bloodGroup)
            putString("user_medical_notes", notes)
            apply()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
