package com.avtgelt.marmaroty.ui.settings

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.databinding.ItemSubscriptionOfferPageBinding

data class SubscriptionOfferPage(
    val badge: String,
    val eyebrow: String,
    val primaryPriceText: String,
    val secondaryPriceText: String?,
    val videoRawRes: Int
)

/**
 * Feeds the ViewPager2 in SubscriptionActivity. Each page owns a dedicated
 * ExoPlayer instance (created/released by the Activity) so its meter video
 * plays from the start every time the page becomes visible, and is left
 * frozen on its last frame otherwise — same pattern as AlarmDistanceAdapter.
 */
class SubscriptionOfferAdapter(
    initialPages: List<SubscriptionOfferPage>,
    private val playerFor: (position: Int) -> ExoPlayer
) : RecyclerView.Adapter<SubscriptionOfferAdapter.ViewHolder>() {

    private var pages: List<SubscriptionOfferPage> = initialPages

    class ViewHolder(val binding: ItemSubscriptionOfferPageBinding) : RecyclerView.ViewHolder(binding.root)

    /**
     * Swaps in fresh text (real prices once Play Billing resolves, replacing
     * the static "loading" placeholders shown immediately on open) without
     * touching playerFor/the ExoPlayer instances, so the already-playing or
     * already-frozen video for the current page isn't restarted.
     */
    fun updatePages(newPages: List<SubscriptionOfferPage>) {
        pages = newPages
        notifyItemRangeChanged(0, pages.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSubscriptionOfferPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val page = pages[position]

        holder.binding.tvOfferBadge.text = page.badge
        holder.binding.tvOfferEyebrow.text = page.eyebrow
        holder.binding.tvOfferEyebrow.visibility = if (page.eyebrow.isBlank()) View.GONE else View.VISIBLE
        holder.binding.tvOfferPrimaryPrice.text = page.primaryPriceText
        holder.binding.tvOfferSecondaryPrice.text = page.secondaryPriceText ?: ""
        holder.binding.tvOfferSecondaryPrice.visibility =
            if (page.secondaryPriceText != null) View.VISIBLE else View.GONE
        holder.binding.playerView.player = playerFor(position)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.binding.playerView.player = null
    }

    override fun getItemCount(): Int = pages.size
}
