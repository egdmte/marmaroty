package com.avtgelt.marmaroty.ui.emergency

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.EmergencyContactRepository
import com.avtgelt.marmaroty.databinding.FragmentEmergencyContactsBinding
import kotlinx.coroutines.launch

/**
 * Stage 3 of the emergency setup flow — linking emergency contacts.
 *
 * This used to be a raw phone-number picker that fed straight SMS sends
 * (see FallAlertActivity's old sendSmsToContacts). It's now an invite-link
 * flow, same mechanism as the family invite: create a link, hand it off
 * through the native share sheet, the other person accepts it while
 * logged into their own Avar ID. That's what makes push delivery possible
 * at all — there's no phone number here anymore, only linked accounts.
 */
class EmergencyContactsFragment : Fragment() {

    private var _binding: FragmentEmergencyContactsBinding? = null
    private val binding get() = _binding!!
    private var contactsPlayer: ExoPlayer? = null

    private val repository by lazy { EmergencyContactRepository(requireContext()) }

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

        // Full-bleed hero, same reasoning as EmergencySetupFragment - no top
        // inset padding here, the video runs under the status bar.
        contactsPlayer = ExoPlayer.Builder(requireContext()).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://${requireContext().packageName}/${R.raw.demonstration}"))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            prepare()
            playWhenReady = true
        }
        binding.playerViewContacts.player = contactsPlayer

        binding.btnShareInvite.setOnClickListener { createAndShareInvite() }
        binding.btnContinueContacts.setOnClickListener {
            findNavController().navigate(R.id.action_emergencyContacts_to_medicalInfo)
        }

        loadContacts()
    }

    override fun onResume() {
        super.onResume()
        // Someone could have accepted an already-sent invite while this
        // screen wasn't on top.
        loadContacts()
    }

    private fun loadContacts() {
        lifecycleScope.launch {
            when (val result = repository.getContacts()) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    val (contacts, _) = result.data
                    renderContacts(contacts)
                }
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    // Quietly leave whatever was already rendered - this runs
                    // on every resume, so a transient network error here
                    // shouldn't nag the user with a toast each time.
                }
            }
        }
    }

    private fun renderContacts(contacts: List<EmergencyContactRepository.EmergencyContact>) {
        val container = binding.containerContacts
        container.removeAllViews()
        binding.tvEmptyState.visibility = if (contacts.isEmpty()) View.VISIBLE else View.GONE

        for (contact in contacts) {
            val row = layoutInflater.inflate(R.layout.item_emergency_contact, container, false)

            val label = contact.displayName?.takeIf { it.isNotBlank() }
                ?: contact.handle?.takeIf { it.isNotBlank() }
                ?: getString(R.string.user_name_placeholder)

            row.findViewById<TextView>(R.id.tvInitial).text =
                label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            row.findViewById<TextView>(R.id.tvContactName).text = label
            row.findViewById<TextView>(R.id.tvContactMeta).text =
                getString(R.string.emergency_contact_linked_label)

            row.findViewById<View>(R.id.btnRemoveContact).setOnClickListener {
                confirmRemoveContact(contact.userId, label)
            }

            container.addView(row)
        }
    }

    private fun createAndShareInvite() {
        binding.btnShareInvite.isEnabled = false
        lifecycleScope.launch {
            when (val result = repository.createInvite()) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    shareInviteLink(result.data)
                }
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.family_error_format, result.message),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            binding.btnShareInvite.isEnabled = true
        }
    }

    private fun shareInviteLink(inviteUrl: String) {
        val shareText = getString(R.string.emergency_invite_share_text, inviteUrl)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        startActivity(Intent.createChooser(sendIntent, getString(R.string.emergency_share_invite_button)))
    }

    private fun confirmRemoveContact(userId: String, label: String) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.emergency_remove_contact_title)
            .setMessage(getString(R.string.emergency_remove_contact_message, label))
            .setPositiveButton(R.string.emergency_remove_contact_button) { _, _ -> removeContact(userId) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun removeContact(userId: String) {
        lifecycleScope.launch {
            when (val result = repository.removeContact(userId)) {
                is EmergencyContactRepository.EmergencyResult.Success -> loadContacts()
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.family_error_format, result.message),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    override fun onDestroyView() {
        contactsPlayer?.release()
        contactsPlayer = null
        super.onDestroyView()
        _binding = null
    }
}
