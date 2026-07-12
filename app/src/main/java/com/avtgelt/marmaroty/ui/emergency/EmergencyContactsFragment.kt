package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.FragmentEmergencyContactsBinding

class EmergencyContactsFragment : Fragment() {

    private var _binding: FragmentEmergencyContactsBinding? = null
    private val binding get() = _binding!!

    private val pickContactLauncher = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri?.let { contactUri ->
            val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            requireContext().contentResolver.query(contactUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                    val name = cursor.getString(nameIndex)
                    
                    // We also need the number for calling
                    var number = "112"
                    val idIndex = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                    val contactId = cursor.getString(idIndex)
                    
                    requireContext().contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        null,
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?",
                        arrayOf(contactId),
                        null
                    )?.use { phoneCursor ->
                        if (phoneCursor.moveToFirst()) {
                            val numIndex = phoneCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                            number = phoneCursor.getString(numIndex)
                        }
                    }

                    saveContact(name, number)
                }
            }
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) {
            pickContactLauncher.launch(null)
        } else {
            Toast.makeText(requireContext(), R.string.msg_location_permission_denied, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmergencyContactsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applyTopSystemBarPadding()

        binding.btnAllowContacts.setOnClickListener {
            requestPermissionLauncher.launch(android.Manifest.permission.READ_CONTACTS)
        }

        binding.btnAddManual.setOnClickListener {
            // In a real app, show a dialog. For now, navigate to next step.
            findNavController().navigate(R.id.action_emergencyContacts_to_medicalInfo)
        }
    }

    private fun saveContact(name: String, number: String) {
        val prefs = requireContext().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        val contacts = prefs.getStringSet("emergency_contacts", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        contacts.add(number) // Store number for calling
        prefs.edit().putStringSet("emergency_contacts", contacts).apply()
        Toast.makeText(requireContext(), "Added: $name ($number)", Toast.LENGTH_SHORT).show()
        
        findNavController().navigate(R.id.action_emergencyContacts_to_medicalInfo)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
