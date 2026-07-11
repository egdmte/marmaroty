package com.avtgelt.marmaroty.ui.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.FareCalculator
import com.avtgelt.marmaroty.data.local.JourneyLog
import com.avtgelt.marmaroty.databinding.ItemSavedJourneyBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SavedJourneysAdapter : ListAdapter<JourneyLog, SavedJourneysAdapter.ViewHolder>(JourneyDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSavedJourneyBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ViewHolder(private val binding: ItemSavedJourneyBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: JourneyLog) {
            val context = binding.root.context
            binding.tvStartStation.text = item.startStation
            binding.tvEndStation.text = item.targetStation

            val sdf = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
            val dateStr = sdf.format(Date(item.startTime))
            val durationMin = (item.endTime - item.startTime) / (1000 * 60)

            // Calculate Fare - Fallback to searching all cities/systems
            val allStops = AppData.cities.flatMap { it.transportSystems }.flatMap { it.lines }.flatMap { it.stops }
            val startStation = allStops.find { it.name.equals(item.startStation, ignoreCase = true) }
            
            // For targetStation, it might be a comma-separated list. We calculate fare to the last one.
            val lastTargetName = item.targetStation.split(",").last().trim()
            val endStation = allStops.find { it.name.equals(lastTargetName, ignoreCase = true) }

            var fareText = "0.00"
            if (startStation != null && endStation != null) {
                val fare = FareCalculator.calculateFare(startStation, endStation)
                fareText = String.format(Locale.getDefault(), "%.2f", fare)
            }

            binding.tvRouteDetails.text = context.getString(R.string.history_details_format, dateStr, durationMin.toInt(), fareText)
        }
    }

    class JourneyDiffCallback : DiffUtil.ItemCallback<JourneyLog>() {
        override fun areItemsTheSame(oldItem: JourneyLog, newItem: JourneyLog): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: JourneyLog, newItem: JourneyLog): Boolean {
            return oldItem == newItem
        }
    }
}
