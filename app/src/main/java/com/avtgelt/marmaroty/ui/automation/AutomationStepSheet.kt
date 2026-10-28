package com.avtgelt.marmaroty.ui.automation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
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
import com.avtgelt.marmaroty.data.automation.LogicOperatorType
import com.avtgelt.marmaroty.data.automation.StepKind
import com.avtgelt.marmaroty.databinding.ItemStationRowBinding
import com.avtgelt.marmaroty.databinding.SheetAutomationStepsBinding
import com.avtgelt.marmaroty.ui.main.DsBottomSheet

/**
 * Step sheet of the automation editor. Lists every block of the catalogue under its section;
 * blocks that can't come next (chain rules in AutomationChain, "Ekranı yönet", variables)
 * are dimmed to 35% like "Ekranı yönet" in the catalogue and can't be picked. Sections that
 * can come next are put first (the screenshot after a trigger: Karşılaştırma, Eylemler,
 * Tetikleyiciler, Değişkenler). Chips only mark a section: tapping one jumps the list there,
 * scrolling moves the mark. The pick is returned with setFragmentResult([REQUEST_KEY]).
 */
class AutomationStepSheet : DsBottomSheet() {

    companion object {
        const val REQUEST_KEY = "automation_step_pick"
        const val RESULT_KIND = "kind"
        const val RESULT_TYPE = "type"
        const val TAG = "automation_step_sheet"

        private const val ARG_ALLOWED = "allowed"
        private const val ARG_ALLOW_NOT = "allowNot"

        fun newInstance(allowed: Set<StepKind>, allowNot: Boolean) = AutomationStepSheet().apply {
            arguments = bundleOf(
                ARG_ALLOWED to allowed.map { it.name }.toTypedArray(),
                ARG_ALLOW_NOT to allowNot
            )
        }
    }

    /** Screenshot: the sheet's top edge is at 508 of the 852dp frame. */
    override val topFraction = 508f / 852f

    private var _binding: SheetAutomationStepsBinding? = null
    private val binding get() = _binding!!
    private var picked = false
    private var userScrolling = false
    private val chips = mutableMapOf<BlockSection, TextView>()

    private val allowed: Set<StepKind> by lazy {
        arguments?.getStringArray(ARG_ALLOWED)?.map { StepKind.valueOf(it) }?.toSet().orEmpty()
    }
    private val allowNot by lazy { arguments?.getBoolean(ARG_ALLOW_NOT) ?: false }

    /** Sections that can come next first, each group in the catalogue order. */
    private val sections: List<BlockSection> by lazy {
        BlockSection.entries.sortedBy { if (it.kind in allowed) 0 else 1 }
    }

    private sealed class Item {
        data class Header(val section: BlockSection) : Item()
        data class Block(val info: BlockInfo, val enabled: Boolean) : Item()
    }

    private val items: List<Item> by lazy {
        sections.flatMap { section ->
            listOf<Item>(Item.Header(section)) + AutomationBlocks.all.filter { it.section == section }.map {
                Item.Block(it, isPickable(it))
            }
        }
    }

    private fun isPickable(info: BlockInfo): Boolean =
        info.available && info.section.kind in allowed &&
            !(info.type == LogicOperatorType.NOT.name && !allowNot)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetAutomationStepsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        buildChips()

        val layoutManager = LinearLayoutManager(requireContext())
        binding.blockList.layoutManager = layoutManager
        binding.blockList.adapter = BlockAdapter(items) { onPicked(it) }

        // The list must end above the system navigation bar
        val navInset = ViewCompat.getRootWindowInsets(requireActivity().window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        binding.blockList.updatePadding(bottom = navInset + dp(16))

        binding.blockList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) userScrolling = true
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!userScrolling) return
                sectionAt(layoutManager.findFirstVisibleItemPosition())?.let { markChip(it) }
            }
        })
        markChip(sections.first())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun buildChips() {
        sections.forEachIndexed { i, section ->
            val chip = TextView(requireContext(), null, 0, R.style.Widget_Marmaroty_BlockChip).apply {
                setText(section.label)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(32)).apply {
                    if (i > 0) marginStart = dp(8)
                }
                setOnClickListener {
                    userScrolling = false
                    markChip(section)
                    (binding.blockList.layoutManager as LinearLayoutManager)
                        .scrollToPositionWithOffset(items.indexOf(Item.Header(section)), 0)
                }
            }
            chips[section] = chip
            binding.chipsRow.addView(chip)
        }
    }

    private fun sectionAt(position: Int): BlockSection? =
        items.take(position + 1).lastOrNull { it is Item.Header }?.let { (it as Item.Header).section }

    private fun markChip(section: BlockSection) {
        val regular = ResourcesCompat.getFont(requireContext(), R.font.haskoy_regular)
        val semibold = ResourcesCompat.getFont(requireContext(), R.font.haskoy_semibold)
        chips.forEach { (chipSection, chip) ->
            val selected = chipSection == section
            chip.isSelected = selected
            chip.typeface = if (selected) semibold else regular
        }
    }

    private fun onPicked(info: BlockInfo) {
        if (picked) return
        picked = true
        parentFragmentManager.setFragmentResult(
            REQUEST_KEY,
            bundleOf(RESULT_KIND to info.section.kind?.name, RESULT_TYPE to info.type)
        )
        dismiss()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class BlockAdapter(
        private val items: List<Item>,
        private val onClick: (BlockInfo) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        class HeaderHolder(val view: TextView) : RecyclerView.ViewHolder(view)
        class BlockHolder(val binding: ItemStationRowBinding) : RecyclerView.ViewHolder(binding.root)

        override fun getItemViewType(position: Int) = if (items[position] is Item.Header) 0 else 1

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val context = parent.context
            val density = context.resources.displayMetrics.density
            return if (viewType == 0) {
                // Section heading (catalogue: 13sp grey above each column)
                HeaderHolder(TextView(context).apply {
                    textSize = 13f
                    typeface = ResourcesCompat.getFont(context, R.font.haskoy_regular)
                    setTextColor(ContextCompat.getColor(context, R.color.ds_text_dim))
                    includeFontPadding = false
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setPadding(0, 0, 0, (2 * density).toInt())
                })
            } else {
                BlockHolder(ItemStationRowBinding.inflate(LayoutInflater.from(context), parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val context = holder.itemView.context
            val density = context.resources.displayMetrics.density
            // 11dp between rows, 24dp above each heading but the first
            (holder.itemView.layoutParams as RecyclerView.LayoutParams).topMargin = when {
                position == 0 -> 0
                items[position] is Item.Header -> (24 * density).toInt()
                else -> (11 * density).toInt()
            }
            when (val item = items[position]) {
                is Item.Header -> (holder as HeaderHolder).view.setText(item.section.label)
                is Item.Block -> with((holder as BlockHolder).binding) {
                    ivIcon.setImageResource(item.info.icon)
                    tvTitle.setText(item.info.title)
                    // Long block names ("Alarmı erkenden çal (seyahati durdur)") wrap instead of "…"
                    tvTitle.maxLines = 2
                    tvSubtitle.setText(item.info.description)
                    tvSubtitle.setTextColor(ContextCompat.getColor(context, R.color.ds_text_body))
                    root.alpha = if (item.enabled) 1f else 0.35f
                    root.isEnabled = item.enabled
                    root.setOnClickListener(if (item.enabled) View.OnClickListener { onClick(item.info) } else null)
                    root.isClickable = item.enabled
                }
            }
        }
    }
}
