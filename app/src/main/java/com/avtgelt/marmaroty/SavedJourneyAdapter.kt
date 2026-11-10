package com.avtgelt.marmaroty

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.data.SavedJourney
import com.avtgelt.marmaroty.databinding.ItemHomeRouteBinding
import com.avtgelt.marmaroty.ui.main.pressScale

/** Saved routes on Home: full-width rows (item_home_route) since the 2026-11-10 build. */
class SavedJourneyAdapter(
    private val onItemClick: (SavedJourney) -> Unit
) : ListAdapter<SavedJourney, SavedJourneyAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemHomeRouteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.root.pressScale()
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val journey = getItem(position)
        holder.bind(journey)
        holder.itemView.setOnClickListener { onItemClick(journey) }
    }

    inner class ViewHolder(private val binding: ItemHomeRouteBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(journey: SavedJourney) {
            binding.tvStartStation.text = journey.startStation

            val allEnds = if (journey.extraStops.isNotEmpty()) {
                journey.extraStops.joinToString(", ") + ", " + journey.endStation
            } else {
                journey.endStation
            }
            binding.tvEndStation.text = allEnds

            val context = binding.root.context
            binding.root.contentDescription = context.getString(R.string.home_route_cd, journey.startStation, allEnds)
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<SavedJourney>() {
        override fun areItemsTheSame(oldItem: SavedJourney, newItem: SavedJourney): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: SavedJourney, newItem: SavedJourney): Boolean {
            return oldItem == newItem
        }
    }
}
