package com.avtgelt.marmaroty.ui.emergency

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.provider.ContactsContract
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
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
            showManualAddDialog()
        }
    }

    /**
     * Typing a number in yourself — e.g. your own, for testing the alert
     * flow — instead of only being able to pick from the device's contact
     * list. This used to just skip straight to the next screen with no
     * dialog at all.
     */
    private fun showManualAddDialog() {
        val input = EditText(requireContext())
        input.hint = getString(R.string.emergency_manual_contact_hint)
        input.inputType = InputType.TYPE_CLASS_PHONE

        val container = FrameLayout(requireContext())
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val margin16dp = (16 * resources.displayMetrics.density).toInt()
        params.leftMargin = margin16dp
        params.rightMargin = margin16dp
        input.layoutParams = params
        container.addView(input)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.emergency_manual_contact_dialog_title)
            .setView(container)
            .setPositiveButton(R.string.btn_add_manual) { _, _ ->
                val number = input.text.toString().trim()
                if (number.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.emergency_manual_contact_empty, Toast.LENGTH_SHORT).show()
                } else {
                    saveContact(getString(R.string.emergency_manual_contact_label), number)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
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
