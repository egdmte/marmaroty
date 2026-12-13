package com.avtgelt.marmaroty

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.SavedJourney
import com.avtgelt.marmaroty.databinding.ItemSavedJourneyBinding

class SavedJourneyAdapter(
    private val onItemClick: (SavedJourney) -> Unit
) : ListAdapter<SavedJourney, SavedJourneyAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSavedJourneyBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val journey = getItem(position)
        holder.bind(journey)
        holder.itemView.setOnClickListener { onItemClick(journey) }
    }

    inner class ViewHolder(private val binding: ItemSavedJourneyBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(journey: SavedJourney) {
            binding.tvStartStation.text = journey.startStation

            val allEnds = if (journey.extraStops.isNotEmpty()) {
                journey.extraStops.joinToString(", ") + ", " + journey.endStation
            } else {
                journey.endStation
            }
            binding.tvEndStation.text = allEnds

            // Previously always blank - show which line this route runs on
            // (e.g. "Marmaray") instead of leaving an empty line on the card.
            binding.tvRouteDetails.text = AppData.getLineById(journey.lineId)?.name ?: ""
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
