package com.avtgelt.marmaroty

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.data.DeviceInfo
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceAdapter(
    private var devices: List<DeviceInfo>,
    private val onRemoveClick: (DeviceInfo) -> Unit = {}
) : RecyclerView.Adapter<DeviceAdapter.DeviceViewHolder>() {

    class DeviceViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val txtDeviceName: TextView = view.findViewById(R.id.txtDeviceName)
        val txtLastSeen: TextView = view.findViewById(R.id.txtLastSeen)
        val txtCurrentDevice: TextView = view.findViewById(R.id.txtCurrentDevice)
        val btnRemoveDevice: MaterialButton = view.findViewById(R.id.btnRemoveDevice)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_device, parent, false)
        return DeviceViewHolder(view)
    }

    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        val device = devices[position]
        val context = holder.itemView.context

        holder.txtDeviceName.text = device.label

        val dateFormat = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
        val ipSuffix = device.ipAddress?.let { " — $it" } ?: ""
        holder.txtLastSeen.text = context.getString(R.string.device_last_seen_format, dateFormat.format(Date(device.lastSeen))) + ipSuffix

        if (device.isCurrentDevice) {
            holder.txtCurrentDevice.visibility = View.VISIBLE
            holder.btnRemoveDevice.visibility = View.GONE

            val typedArray = context.obtainStyledAttributes(null, intArrayOf(R.attr.positiveActionColor))
            val positiveColor = typedArray.getColor(0, 0)
            typedArray.recycle()
            holder.txtDeviceName.setTextColor(positiveColor)
        } else {
            holder.txtCurrentDevice.visibility = View.GONE
            holder.btnRemoveDevice.visibility = View.VISIBLE
            holder.btnRemoveDevice.setOnClickListener { onRemoveClick(device) }

            val typedArray = context.obtainStyledAttributes(null, intArrayOf(android.R.attr.textColorPrimary))
            val primaryTextColor = typedArray.getColor(0, 0)
            typedArray.recycle()
            holder.txtDeviceName.setTextColor(primaryTextColor)
        }
    }

    override fun getItemCount() = devices.size

    fun updateList(newList: List<DeviceInfo>) {
        devices = newList
        notifyDataSetChanged()
    }

    fun removeItem(deviceId: String) {
        devices = devices.filter { it.id != deviceId }
        notifyDataSetChanged()
    }
}
