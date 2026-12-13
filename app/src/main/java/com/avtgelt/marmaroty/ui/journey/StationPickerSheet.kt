package com.avtgelt.marmaroty.ui.journey

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.ItemStationRowBinding
import com.avtgelt.marmaroty.databinding.SheetStationPickerBinding
import com.avtgelt.marmaroty.ui.main.DsBottomSheet
import com.avtgelt.marmaroty.ui.main.smoothScrollToTop

/**
 * Station sheet (Figma selectionb 624:317). Lists every station of the offered lines;
 * the chips only mark a line (user decision) - tapping one jumps the list to that
 * line and scrolling the list moves the mark. The pick is returned with
 * setFragmentResult([REQUEST_KEY]) to the fragment that showed the sheet.
 * For a planned transfer ([newTransfer]) it lists only where the transfer can go, and only
 * those lines' chips.
 */
class StationPickerSheet : DsBottomSheet() {

    companion object {
        const val REQUEST_KEY = "station_pick"
        const val RESULT_TARGET = "target"
        const val RESULT_STOP_ID = "stopId"
        const val RESULT_LINE_ID = "lineId"
        const val TAG = "station_sheet"

        private const val ARG_TARGET = "target"
        private const val ARG_LINE_HINT = "lineHint"
        private const val ARG_TRANSFER_FROM = "transferFrom"
        private const val ARG_EXCLUDE_LINE = "excludeLine"

        fun newInstance(target: String, lineHintId: String?) = StationPickerSheet().apply {
            arguments = bundleOf(ARG_TARGET to target, ARG_LINE_HINT to lineHintId)
        }

        /** Stations reachable by changing trains at [fromName], off the line [fromLineId]. */
        fun newTransfer(target: String, fromName: String, fromLineId: String, lineHintId: String?) = StationPickerSheet().apply {
            arguments = bundleOf(ARG_TARGET to target, ARG_LINE_HINT to lineHintId, ARG_TRANSFER_FROM to fromName, ARG_EXCLUDE_LINE to fromLineId)
        }
    }

    private val items: List<StationOption> by lazy {
        val from = arguments?.getString(ARG_TRANSFER_FROM)
        if (from == null) StationCatalog.options else StationCatalog.transferOptions(from, arguments?.getString(ARG_EXCLUDE_LINE))
    }

    /** Figma: the sheet's top edge is at 456 of the 852dp frame. */
    override val topFraction = 456f / 852f

    private var _binding: SheetStationPickerBinding? = null
    private val binding get() = _binding!!
    private var picked = false
    // Only a finger-driven scroll moves the chip mark; a chip jump near the end of the
    // list can't scroll its section to the top, which would otherwise flip the mark back
    private var userScrolling = false

    private val chips: Map<PickerLine, TextView>
        get() = mapOf(
            PickerLine.MARMARAY to binding.chipMarmaray,
            PickerLine.YHT to binding.chipYht,
            PickerLine.BASKENTRAY to binding.chipBaskentray
        )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetStationPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val layoutManager = LinearLayoutManager(requireContext())
        binding.stationList.layoutManager = layoutManager
        binding.stationList.adapter = StationAdapter(items) { onPicked(it) }
        binding.stationList.addItemDecoration(RowGap((11 * resources.displayMetrics.density).toInt()))

        // The list must end above the system navigation bar
        val navInset = ViewCompat.getRootWindowInsets(requireActivity().window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        binding.stationList.updatePadding(bottom = navInset + (16 * resources.displayMetrics.density).toInt())

        val lines = items.map { it.pickerLine }.toSet()
        chips.forEach { (line, chip) ->
            // A transfer list shows only the lines it has
            chip.visibility = if (line in lines) View.VISIBLE else View.GONE
            chip.setOnClickListener {
                userScrolling = false
                markChip(line)
                binding.stationList.smoothScrollToTop(firstIndexOf(line))
            }
        }
        binding.stationList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) userScrolling = true
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!userScrolling) return
                val first = layoutManager.findFirstVisibleItemPosition()
                items.getOrNull(first)?.let { markChip(it.pickerLine) }
            }
        })

        val hint = StationCatalog.pickerLineOf(arguments?.getString(ARG_LINE_HINT))?.takeIf { it in lines }
        markChip(hint ?: items.firstOrNull()?.pickerLine ?: PickerLine.MARMARAY)
        if (hint != null) layoutManager.scrollToPositionWithOffset(firstIndexOf(hint), 0)
    }

    private fun firstIndexOf(line: PickerLine) = items.indexOfFirst { it.pickerLine == line }.coerceAtLeast(0)

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun markChip(line: PickerLine) {
        val regular = ResourcesCompat.getFont(requireContext(), R.font.haskoy_regular)
        val semibold = ResourcesCompat.getFont(requireContext(), R.font.haskoy_semibold)
        chips.forEach { (chipLine, chip) ->
            val selected = chipLine == line
            chip.isSelected = selected
            chip.typeface = if (selected) semibold else regular
        }
    }

    private fun onPicked(option: StationOption) {
        if (picked) return
        picked = true
        parentFragmentManager.setFragmentResult(
            REQUEST_KEY,
            bundleOf(
                RESULT_TARGET to arguments?.getString(ARG_TARGET),
                RESULT_STOP_ID to option.stop.id,
                RESULT_LINE_ID to option.line.id
            )
        )
        dismiss()
    }

    private class StationAdapter(
        private val items: List<StationOption>,
        private val onClick: (StationOption) -> Unit
    ) : RecyclerView.Adapter<StationAdapter.Holder>() {

        class Holder(val binding: ItemStationRowBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemStationRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            val context = holder.itemView.context
            holder.binding.ivIcon.setImageResource(item.pickerLine.icon)
            holder.binding.tvTitle.text = item.stop.name
            holder.binding.tvSubtitle.text = context.getString(item.pickerLine.viaLabel)
            holder.binding.tvSubtitle.setTextColor(ContextCompat.getColor(context, R.color.ds_text_body))
            holder.itemView.setOnClickListener { onClick(item) }
        }
    }

    /** 11dp between the 52dp rows (Figma rows are 63dp apart). */
    private class RowGap(private val gap: Int) : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            if (parent.getChildAdapterPosition(view) > 0) outRect.top = gap
        }
    }
}
