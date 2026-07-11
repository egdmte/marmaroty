package com.avtgelt.marmaroty.ui.settings

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.ItemAlarmDistancePageBinding

data class AlarmDistanceOption(
    val distanceMeters: Int,
    val descriptionRes: Int,
    val videoRawRes: Int
)

/**
 * Feeds the ViewPager2 in AlarmDistanceActivity. Each page owns a dedicated
 * ExoPlayer instance (created/released by the Activity) so it can be played
 * from the start every time the page becomes visible, and left frozen on its
 * last frame otherwise.
 */
class AlarmDistanceAdapter(
    private val options: List<AlarmDistanceOption>,
    private val playerFor: (position: Int) -> ExoPlayer
) : RecyclerView.Adapter<AlarmDistanceAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemAlarmDistancePageBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAlarmDistancePageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val option = options[position]
        val context = holder.binding.root.context

        holder.binding.txtTitle.text = context.getString(R.string.alarm_distance_meters_format, option.distanceMeters)
        holder.binding.txtDesc.text = context.getString(option.descriptionRes)
        holder.binding.playerView.player = playerFor(position)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.binding.playerView.player = null
    }

    override fun getItemCount(): Int = options.size
}
