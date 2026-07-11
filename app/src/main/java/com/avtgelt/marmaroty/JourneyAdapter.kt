package com.avtgelt.marmaroty

import android.graphics.Color
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.data.Station
import com.avtgelt.marmaroty.ui.station_status.StationStatusBottomSheet
import androidx.appcompat.app.AppCompatActivity

class JourneyAdapter(private var stations: List<Station>, private var targetStations: List<String>) : RecyclerView.Adapter<JourneyAdapter.ViewHolder>() {

    private var currentStationName: String? = null
    private var nextStationName: String? = null
    private var listener: OnStationChangedListener? = null
    private var clickListener: OnStationClickListener? = null

    interface OnStationChangedListener {
        fun onStationChanged(stationName: String)
    }

    interface OnStationClickListener {
        fun onStationClick(station: Station)
    }

    fun setOnStationChangedListener(listener: OnStationChangedListener) {
        this.listener = listener
    }

    fun setOnStationClickListener(listener: OnStationClickListener) {
        this.clickListener = listener
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val stationName: TextView = view.findViewById(R.id.stationName)
        val dot: View = view.findViewById(R.id.timelineDot)
        val line: View = view.findViewById(R.id.timelineLine)
        val transferBadgeContainer: LinearLayout = view.findViewById(R.id.transferBadgeContainer)
        val innerDot: View = view.findViewById(R.id.innerDot)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_tracking_station, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val station = stations[position]
        holder.itemView.setOnClickListener {
            val context = holder.itemView.context
            if (context is AppCompatActivity) {
                StationStatusBottomSheet.newInstance(station.id, station.name)
                    .show(context.supportFragmentManager, "station_status")
            }
            clickListener?.onStationClick(station)
        }
        holder.stationName.text = station.name

        // Transfer badges
        holder.transferBadgeContainer.removeAllViews()
        val context = holder.itemView.context
        val density = context.resources.displayMetrics.density
        val heightPx = (20 * density).toInt()
        val marginPx = (4 * density).toInt()
        var hasBadges = false

        for (line in station.transferLines) {
             var resName = line.lowercase()
             if (resName == "u3") {
                 resName = "t6u3"
             }
             val resId = context.resources.getIdentifier(resName, "drawable", context.packageName)
             if (resId != 0) {
                 val imageView = ImageView(context)
                 val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, heightPx)
                 params.marginEnd = marginPx
                 imageView.layoutParams = params
                 imageView.adjustViewBounds = true
                 imageView.setImageResource(resId)
                 holder.transferBadgeContainer.addView(imageView)
                 hasBadges = true
             }
        }

        holder.transferBadgeContainer.visibility = if (hasBadges) View.VISIBLE else View.GONE

        val typedArray = holder.itemView.context.obtainStyledAttributes(null, intArrayOf(android.R.attr.textColorPrimary, android.R.attr.textColorSecondary))
        val primaryTextColor = typedArray.getColor(0, 0)
        val subtleTextColor = typedArray.getColor(1, 0)
        typedArray.recycle()

        if (targetStations.any { it.equals(station.name, ignoreCase = true) }) {
            holder.innerDot.visibility = View.VISIBLE
        } else {
            holder.innerDot.visibility = View.GONE
        }

        when (station.name) {
            currentStationName -> {
                holder.dot.setBackgroundResource(R.drawable.bg_circle_green)
                holder.stationName.setTextColor(primaryTextColor)
                holder.stationName.typeface = Typeface.DEFAULT_BOLD
                holder.dot.alpha = 1.0f
            }
            nextStationName -> {
                 holder.dot.setBackgroundResource(R.drawable.bg_circle_gray)
                 holder.stationName.setTextColor(primaryTextColor)
                 holder.stationName.typeface = Typeface.DEFAULT
                 holder.dot.alpha = 1.0f
            }
            else -> {
                val currentIndex = stations.indexOfFirst { it.name == currentStationName }
                if (currentIndex != -1 && position < currentIndex) {
                    holder.dot.setBackgroundResource(R.drawable.bg_circle_gray)
                    holder.stationName.setTextColor(subtleTextColor)
                    holder.stationName.typeface = Typeface.DEFAULT
                } else {
                    holder.dot.setBackgroundResource(R.drawable.bg_circle_gray)
                    holder.stationName.setTextColor(primaryTextColor)
                    holder.stationName.typeface = Typeface.DEFAULT
                }
            }
        }

        if (position == stations.size - 1) {
            holder.line.visibility = View.INVISIBLE
        } else {
            holder.line.visibility = View.VISIBLE
        }
    }

    override fun getItemCount() = stations.size

    fun updateProgress(current: String?, next: String?) {
        val oldStation = currentStationName
        currentStationName = current
        nextStationName = next
        if (current != null && oldStation != current) {
            listener?.onStationChanged(current)
        }
        notifyDataSetChanged()
    }
}