package com.avtgelt.marmaroty.ui.profile

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.ui.auth.LoginActivity
import com.avtgelt.marmaroty.ui.family.FamilyActivity
import com.avtgelt.marmaroty.ui.settings.SettingsActivity

class ProfileFragment : Fragment() {

    private val avarIdRepo by lazy { AvarIdRepository(requireContext()) }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_profile, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Same status-bar-aware top padding as MainFragment/ToolsFragment, so
        // the "Profil" title sits at the same height as "Good evening" and
        // "Araçlar" instead of tucking right under the status bar.
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val density = resources.displayMetrics.density
            v.updatePadding(top = insets.top + (24 * density).toInt())
            WindowInsetsCompat.CONSUMED
        }

        view.findViewById<View>(R.id.btnLogin).setOnClickListener {
            startActivity(Intent(requireContext(), LoginActivity::class.java))
        }

        view.findViewById<View>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(requireContext(), SettingsActivity::class.java))
        }

        view.findViewById<View>(R.id.btnEmergencySetup).setOnClickListener {
            findNavController().navigate(R.id.emergencySetupFragment)
        }

        view.findViewById<View>(R.id.btnFamily).setOnClickListener {
            startActivity(Intent(requireContext(), FamilyActivity::class.java))
        }

        view.findViewById<View>(R.id.btnLogout).setOnClickListener {
            // Actually clears the real Avar ID session, not a Firebase-only
            // sign-out that leaves the real access token valid in storage.
            avarIdRepo.clearAccessToken()
            updateUI(view)
        }

        updateUI(view)
    }

    override fun onResume() {
        super.onResume()
        view?.let { updateUI(it) }
    }

    private fun updateUI(view: View) {
        val user = avarIdRepo.getSavedUser()
        val layoutLoggedIn  = view.findViewById<View>(R.id.layoutLoggedIn)
        val layoutLoggedOut = view.findViewById<View>(R.id.layoutLoggedOut)
        val tvDisplayName   = view.findViewById<TextView>(R.id.tvDisplayName)
        val tvEmail         = view.findViewById<TextView>(R.id.tvEmail)

        if (user != null) {
            layoutLoggedIn.visibility  = View.VISIBLE
            layoutLoggedOut.visibility = View.GONE
            tvDisplayName.text = user.displayName.takeIf { it.isNotBlank() }
                ?: user.email.substringBefore("@").takeIf { it.isNotBlank() }
                ?: getString(R.string.user_name_placeholder)
            tvEmail.text = user.email
        } else {
            layoutLoggedIn.visibility  = View.GONE
            layoutLoggedOut.visibility = View.VISIBLE
        }
    }
}
