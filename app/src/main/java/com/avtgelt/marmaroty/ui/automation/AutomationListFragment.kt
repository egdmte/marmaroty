package com.avtgelt.marmaroty.ui.automation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.BuildConfig
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.databinding.FragmentAutomationListBinding
import com.avtgelt.marmaroty.databinding.ItemStationRowBinding
import com.avtgelt.marmaroty.ui.main.bindHomeHeader
import com.avtgelt.marmaroty.ui.main.slideTo
import kotlinx.coroutines.launch

/**
 * Automations tab once there is at least one automation (user's screenshot "Otomasyonlarınız").
 * Rows open the editor; "Otomasyon oluştur" goes through the name page again. With no
 * automations left the tab shows the name page instead.
 */
class AutomationListFragment : Fragment() {

    companion object {
        /**
         * "5 tane daha otomasyon yedekleyebilirsiniz" with none saved: assumed to be a limit of
         * 5 backed-up automations. Backup itself (and the Marmarotay+ upsell when it runs out)
         * comes with the functionality phase.
         */
        const val BACKUP_LIMIT = 5
    }

    private var _binding: FragmentAutomationListBinding? = null
    private val binding get() = _binding!!
    private val adapter = RuleAdapter { rule ->
        startActivity(AutomationEditorActivity.editAutomation(requireContext(), rule.id))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAutomationListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindHomeHeader(view, binding.homeHeader.root)
        binding.ruleList.layoutManager = LinearLayoutManager(requireContext())
        binding.ruleList.adapter = adapter
        binding.btnUpsell.setOnClickListener { findNavController().slideTo(R.id.paywallFragment) }
        binding.btnCreate.setOnClickListener {
            findNavController().slideTo(R.id.automationNameFragment, args = bundleOf(AutomationNameFragment.ARG_ANOTHER to true))
        }

        val repository = AutomationRepository.getInstance(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.rules.collect { rules ->
                    if (rules.isEmpty()) {
                        // The last automation is gone: the tab shows the name page again
                        findNavController().slideTo(R.id.automationNameFragment, popUpToInclusive = R.id.automationListFragment)
                        return@collect
                    }
                    adapter.submitList(rules)
                    val left = (BACKUP_LIMIT - rules.size).coerceAtLeast(0)
                    // Plus members: the free limit doesn't apply (their limit isn't known yet)
                    val plus = BillingRepository(requireContext()).getLocalPlan() != "free"
                    binding.tvBackupLeft.isVisible = !plus && left > 0
                    binding.tvBackupLeft.text = resources.getQuantityString(R.plurals.automa_backup_left, left, left)
                    // No buying in the F-Droid build, so no upsell there
                    binding.btnUpsell.isVisible = BuildConfig.DISTRIBUTION == "play" && !plus && left == 0
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    /** Figma Group 57: the station-row build with the automations icon and "Düzenle →". */
    private class RuleAdapter(
        private val onClick: (AutomationRule) -> Unit
    ) : ListAdapter<AutomationRule, RuleAdapter.Holder>(Diff) {

        class Holder(val binding: ItemStationRowBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemStationRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val rule = getItem(position)
            val density = holder.itemView.resources.displayMetrics.density
            (holder.itemView.layoutParams as RecyclerView.LayoutParams).topMargin =
                if (position == 0) 0 else (11 * density).toInt()
            with(holder.binding) {
                ivIcon.setImageResource(R.drawable.ic_automations)
                tvTitle.text = rule.name
                tvSubtitle.setText(R.string.automa_list_edit)
                root.setOnClickListener { onClick(rule) }
            }
        }

        private object Diff : DiffUtil.ItemCallback<AutomationRule>() {
            override fun areItemsTheSame(old: AutomationRule, new: AutomationRule) = old.id == new.id
            override fun areContentsTheSame(old: AutomationRule, new: AutomationRule) = old == new
        }
    }
}
