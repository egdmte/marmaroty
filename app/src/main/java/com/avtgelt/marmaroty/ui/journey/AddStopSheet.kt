package com.avtgelt.marmaroty.ui.journey

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.ItemStationRowBinding
import com.avtgelt.marmaroty.databinding.SheetAddStopBinding
import com.avtgelt.marmaroty.ui.main.DsBottomSheet

/**
 * "Durak/aktarma ekle" (user's design, 2026-11-01): "Durak ekle" adds another alarm stop on the
 * same line, "Aktarma ekle" a further leg from the stop the trip ends at. The choice goes back
 * with setFragmentResult([REQUEST_KEY]); the plan screen opens the station sheet for it.
 */
class AddStopSheet : DsBottomSheet() {

    companion object {
        const val REQUEST_KEY = "add_stop_kind"
        const val RESULT_KIND = "kind"
        const val KIND_STOP = "stop"
        const val KIND_TRANSFER = "transfer"
        const val TAG = "add_stop_sheet"
    }

    /** The design's sheet top sits where the station sheet's does (456 of 852). */
    override val topFraction = 456f / 852f

    private var _binding: SheetAddStopBinding? = null
    private val binding get() = _binding!!
    private var picked = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetAddStopBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setUp(binding.rowAddStop, R.drawable.ic_automa_train, R.string.plan_add_sheet_stop, R.string.plan_add_sheet_stop_d, KIND_STOP)
        setUp(binding.rowAddTransfer, R.drawable.ic_transfer_leg, R.string.plan_add_sheet_transfer, R.string.plan_add_sheet_transfer_d, KIND_TRANSFER)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setUp(row: ItemStationRowBinding, icon: Int, title: Int, subtitle: Int, kind: String) {
        row.ivIcon.setImageResource(icon)
        row.tvTitle.setText(title)
        row.tvSubtitle.setText(subtitle)
        row.tvSubtitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ds_text_body))
        // Haskoy sets wider on the phone than in Figma: the transfer text needs a third line, not "…"
        row.tvSubtitle.maxLines = 3
        row.root.setOnClickListener {
            if (picked) return@setOnClickListener
            picked = true
            parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_KIND to kind))
            dismiss()
        }
    }
}
