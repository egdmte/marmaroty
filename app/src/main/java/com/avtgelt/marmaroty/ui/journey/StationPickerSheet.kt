package com.avtgelt.marmaroty.ui.journey

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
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
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Station sheet (Figma selectionb 624:317). Lists every station of the offered lines;
 * the chips only mark a line (user decision) - tapping one jumps the list to that
 * line and scrolling the list moves the mark. The pick is returned with
 * setFragmentResult([REQUEST_KEY]) to the fragment that showed the sheet.
 */
class StationPickerSheet : BottomSheetDialogFragment() {

    companion object {
        const val REQUEST_KEY = "station_pick"
        const val RESULT_TARGET = "target"
        const val RESULT_STOP_ID = "stopId"
        const val RESULT_LINE_ID = "lineId"
        const val TAG = "station_sheet"

        private const val ARG_TARGET = "target"
        private const val ARG_LINE_HINT = "lineHint"

        /** Figma: the sheet's top edge is at 456 of the 852dp frame. */
        private const val SHEET_TOP_FRACTION = 456f / 852f

        fun newInstance(target: String, lineHintId: String?) = StationPickerSheet().apply {
            arguments = bundleOf(ARG_TARGET to target, ARG_LINE_HINT to lineHintId)
        }
    }

    private var _binding: SheetStationPickerBinding? = null
    private val binding get() = _binding!!
    private var picked = false
    // Only a finger-driven scroll moves the chip mark; a chip jump near the end of the
    // list can't scroll its section to the top, which would otherwise flip the mark back
    private var userScrolling = false
    private var hasSlidIn = false
    private var leaving = false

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
        binding.stationList.adapter = StationAdapter(StationCatalog.options) { onPicked(it) }
        binding.stationList.addItemDecoration(RowGap((11 * resources.displayMetrics.density).toInt()))

        // The list must end above the system navigation bar
        val navInset = ViewCompat.getRootWindowInsets(requireActivity().window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        binding.stationList.updatePadding(bottom = navInset + (16 * resources.displayMetrics.density).toInt())

        chips.forEach { (line, chip) ->
            chip.setOnClickListener {
                userScrolling = false
                markChip(line)
                layoutManager.scrollToPositionWithOffset(StationCatalog.firstIndexOf(line), 0)
            }
        }
        binding.stationList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) userScrolling = true
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!userScrolling) return
                val first = layoutManager.findFirstVisibleItemPosition()
                StationCatalog.options.getOrNull(first)?.let { markChip(it.pickerLine) }
            }
        })

        val hint = StationCatalog.pickerLineOf(arguments?.getString(ARG_LINE_HINT))
        markChip(hint ?: PickerLine.MARMARAY)
        if (hint != null) layoutManager.scrollToPositionWithOffset(StationCatalog.firstIndexOf(hint), 0)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        object : BottomSheetDialog(requireContext(), theme) {
            // Back, a tap outside and a drag to the bottom all cancel the dialog
            override fun cancel() = slideOutThen { super.cancel() }
        }.apply {
            // The default window slide would run on top of ours. Set before show(),
            // which DialogFragment calls in onStart.
            window?.setWindowAnimations(R.style.Animation_Marmaroty_None)
        }

    /** The sheet slides out with its own curve before the dialog goes away. */
    override fun dismiss() = slideOutThen {
        if (!isAdded) return@slideOutThen
        if (isStateSaved) super.dismissAllowingStateLoss() else super.dismiss()
    }

    override fun onStart() {
        super.onStart()
        // No dim: Figma shows the plan screen unchanged behind the sheet. The sheet is
        // black down to the screen edge, so the dialog's nav bar area must be too.
        dialog?.window?.apply {
            setDimAmount(0f)
            @Suppress("DEPRECATION")
            navigationBarColor = ContextCompat.getColor(requireContext(), R.color.ds_sheet)
        }
        val sheet = sheetView() ?: return
        // The Material container re-applies its surface colour as a tinted shape; a
        // transparent tint keeps only our rounded black background visible
        sheet.background = null
        ViewCompat.setBackgroundTintList(sheet, ColorStateList.valueOf(Color.TRANSPARENT))
        // Keep the sheet off screen until it slides in (only on the first show, not
        // every time the app comes back to the foreground)
        val slideIn = !hasSlidIn
        if (slideIn) sheet.translationY = resources.displayMetrics.heightPixels.toFloat()
        sheet.post {
            // Put the sheet's top edge at the Figma position measured on the whole screen
            val screenHeight = requireActivity().window.decorView.height
            val parent = sheet.parent as View
            val location = IntArray(2)
            parent.getLocationOnScreen(location)
            val parentBottom = location[1] + parent.height
            sheet.layoutParams = sheet.layoutParams.apply {
                height = parentBottom - (screenHeight * SHEET_TOP_FRACTION).toInt()
            }
            BottomSheetBehavior.from(sheet).apply {
                skipCollapsed = true
                state = BottomSheetBehavior.STATE_EXPANDED
            }
            if (slideIn) {
                hasSlidIn = true
                sheet.translationY = sheet.layoutParams.height.toFloat()
                sheet.animate()
                    .translationY(0f)
                    .setDuration(resources.getInteger(R.integer.ds_motion_sheet_in).toLong())
                    .setInterpolator(AnimationUtils.loadInterpolator(requireContext(), R.interpolator.ds_sheet_in))
                    .start()
            }
        }
    }

    private fun sheetView(): FrameLayout? =
        dialog?.findViewById(com.google.android.material.R.id.design_bottom_sheet)

    private fun slideOutThen(done: () -> Unit) {
        if (leaving) return
        val sheet = sheetView()
        // Already off screen (dragged down) or never shown: nothing to animate
        if (sheet == null || !sheet.isLaidOut || BottomSheetBehavior.from(sheet).state == BottomSheetBehavior.STATE_HIDDEN) {
            done()
            return
        }
        leaving = true
        sheet.animate().cancel()
        sheet.animate()
            .translationY(sheet.height.toFloat())
            .setDuration(resources.getInteger(R.integer.ds_motion_sheet_out).toLong())
            .setInterpolator(AnimationUtils.loadInterpolator(requireContext(), R.interpolator.ds_sheet_out))
            .withEndAction(done)
            .start()
    }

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
