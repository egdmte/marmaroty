package com.avtgelt.marmaroty

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.SavedJourney
import com.avtgelt.marmaroty.databinding.ItemHomeRouteBinding
import com.avtgelt.marmaroty.ui.main.pressScale
import kotlin.math.abs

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

            // "Halkalı - Gebze · 9 durak": the line, and how many stops the ride is (when both
            // stations are found on it)
            val context = binding.root.context
            val line = AppData.getLineById(journey.lineId)
            val from = line?.stops?.indexOfFirst { it.name.equals(journey.startStation, ignoreCase = true) } ?: -1
            val to = line?.stops?.indexOfFirst { it.name.equals(journey.endStation, ignoreCase = true) } ?: -1
            val stops = if (from >= 0 && to >= 0 && from != to) abs(to - from) else 0
            val stopsText = if (stops > 0) context.resources.getQuantityString(R.plurals.route_stops, stops, stops) else null
            binding.tvRouteDetails.text = when {
                line != null && stopsText != null -> context.getString(R.string.home_route_meta, line.name, stopsText)
                line != null -> line.name
                else -> stopsText.orEmpty()
            }
            binding.tvRouteDetails.visibility = if (binding.tvRouteDetails.text.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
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
