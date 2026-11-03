package com.avtgelt.marmaroty.ui.plus

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.ui.main.DsDialog

/**
 * Marmarotay+ in the F-Droid build: there is no Play Billing, so nothing can be bought here. A plan
 * already on the Avar account (bought on Google Play, or Edu) still unlocks Plus (BillingRepository
 * reads it from the server; user 2026-11-03). Every way into the paywall ends at this notice, then
 * goes back where it came from.
 */
class PaywallFragment : Fragment() {

    companion object {
        const val ARG_STANDALONE = "standalone"

        fun args(standalone: Boolean) = bundleOf(ARG_STANDALONE to standalone)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        View(requireContext())

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState != null) return
        DsDialog(requireActivity())
            .title(R.string.plus_fdroid_title)
            .body(R.string.plus_fdroid_body)
            .cancelable(false)
            .button(R.string.ok, DsDialog.Style.PRIMARY) { close() }
            .show()
    }

    private fun close() {
        if (!isAdded) return
        if (arguments?.getBoolean(ARG_STANDALONE) == true) requireActivity().finish()
        else findNavController().navigateUp()
    }
}
