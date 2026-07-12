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
import com.avtgelt.marmaroty.databinding.FragmentEmergencyCheckContactsBinding

class EmergencyCheckContactsFragment : Fragment() {

    private var _binding: FragmentEmergencyCheckContactsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencyCheckContactsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applyTopSystemBarPadding()

        val prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val contacts = prefs.getStringSet("emergency_contacts", emptySet())
        
        if (contacts.isNullOrEmpty()) {
            binding.tvDescription.text = getString(R.string.msg_no_contacts)
        } else {
            binding.tvDescription.text = getString(R.string.msg_checking_contacts, contacts.joinToString(", "))
        }

        binding.btnOk.setOnClickListener {
            findNavController().navigate(R.id.action_emergencyCheckContacts_to_complete)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
