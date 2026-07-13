package com.avtgelt.marmaroty.ui.emergency

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.databinding.ItemEmergencyNotificationPageBinding

data class EmergencyNotificationPage(
    val detailLevel: String,
    val title: String,
    val description: String,
    val videoRawRes: Int
)

/**
 * Feeds the ViewPager2 in EmergencyNotificationSettingsFragment. Same pattern
 * as SubscriptionOfferAdapter - each page owns a dedicated ExoPlayer instance
 * (created/released by the Fragment) so its preview video plays from the
 * start every time the page becomes visible, and is left frozen on its last
 * frame otherwise. Unlike Subscription's pages, the title/description here
 * are static per page (no live data to refresh in place), so there's no
 * updatePages() equivalent.
 */
class EmergencyNotificationAdapter(
    private val pages: List<EmergencyNotificationPage>,
    private val playerFor: (position: Int) -> ExoPlayer
) : RecyclerView.Adapter<EmergencyNotificationAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemEmergencyNotificationPageBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemEmergencyNotificationPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val page = pages[position]
        holder.binding.tvPageTitle.text = page.title
        holder.binding.tvPageDescription.text = page.description
        holder.binding.playerView.player = playerFor(position)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.binding.playerView.player = null
    }

    override fun getItemCount(): Int = pages.size
}
