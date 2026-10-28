package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.EmergencyContactRepository
import com.avtgelt.marmaroty.databinding.FragmentEmergencyCompleteBinding
import kotlinx.coroutines.launch

/**
 * Stage 7 (final) of the emergency setup flow. Recaps what was actually
 * configured in stages 3/4/6 instead of just showing a static "OK" -
 * contact count and notification tier come from the backend
 * (EmergencyContactRepository), medical info status from the local prefs
 * stage 4 currently writes to (that stage isn't backend-synced yet).
 */
class EmergencyCompleteFragment : Fragment() {

    private var _binding: FragmentEmergencyCompleteBinding? = null
    private val binding get() = _binding!!

    private val repository by lazy { EmergencyContactRepository(requireContext()) }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencyCompleteBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applyTopSystemBarPadding()

        loadSummary()

        binding.btnOk.setOnClickListener {
            // Save the setting
            val prefs = requireActivity().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
            prefs.edit().putBoolean("emergency_enabled", true).apply()

            findNavController().navigate(R.id.mainFragment)
        }
    }

    private fun loadSummary() {
        showMedicalInfoSummary()

        lifecycleScope.launch {
            when (val result = repository.getContacts()) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    val count = result.data.first.size
                    binding.tvSummaryContactsValue.text = if (count > 0) {
                        getString(R.string.emergency_summary_contacts_count, count)
                    } else {
                        getString(R.string.emergency_summary_contacts_empty)
                    }
                }
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    binding.tvSummaryContactsValue.text = getString(R.string.emergency_summary_contacts_empty)
                }
            }
        }

        lifecycleScope.launch {
            when (val result = repository.getNotificationSettings()) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    binding.tvSummaryNotificationValue.text = notificationTierLabel(result.data)
                }
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    binding.tvSummaryNotificationValue.text = notificationTierLabel("standart")
                }
            }
        }
    }

    private fun showMedicalInfoSummary() {
        val hasMedicalInfo = com.avtgelt.marmaroty.data.MedicalInfoStore(requireContext()).hasInfo()

        binding.tvSummaryMedicalValue.text = if (hasMedicalInfo) {
            getString(R.string.emergency_summary_medical_added)
        } else {
            getString(R.string.emergency_summary_medical_not_added)
        }
    }

    private fun notificationTierLabel(detailLevel: String): String = when (detailLevel) {
        "minimal" -> getString(R.string.emergency_notification_level_minimal_title)
        "full" -> getString(R.string.emergency_notification_level_full_title)
        else -> getString(R.string.emergency_notification_level_standart_title)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
