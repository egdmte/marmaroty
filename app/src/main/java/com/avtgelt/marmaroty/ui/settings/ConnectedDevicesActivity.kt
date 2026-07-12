package com.avtgelt.marmaroty.ui.settings

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.DeviceAdapter
import com.avtgelt.marmaroty.data.DeviceInfo
import com.avtgelt.marmaroty.data.DeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ConnectedDevicesActivity : BaseActivity() {

    private lateinit var repository: DeviceRepository
    private lateinit var adapter: DeviceAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_connected_devices)
        applyTopSystemBarPadding()

        val btnBack = findViewById<android.view.View>(R.id.btnBack)
        btnBack.setOnClickListener { finish() }

        repository = DeviceRepository(this)

        val recyclerView = findViewById<RecyclerView>(R.id.recyclerViewDevices)
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = DeviceAdapter(emptyList(), onRemoveClick = ::confirmRemoveDevice)
        recyclerView.adapter = adapter

        loadDevices()
    }

    private fun loadDevices() {
        CoroutineScope(Dispatchers.IO).launch {
            val devices = repository.getConnectedDevices()
            withContext(Dispatchers.Main) {
                if (devices.isEmpty()) {
                    Toast.makeText(this@ConnectedDevicesActivity, R.string.msg_device_not_found, Toast.LENGTH_SHORT).show()
                }
                adapter.updateList(devices)
            }
        }
    }

    private fun confirmRemoveDevice(device: DeviceInfo) {
        AlertDialog.Builder(this)
            .setTitle(R.string.device_sign_out)
            .setMessage(device.label)
            .setPositiveButton(R.string.device_sign_out) { _, _ -> removeDevice(device) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun removeDevice(device: DeviceInfo) {
        CoroutineScope(Dispatchers.IO).launch {
            // This actually revokes the session server-side — the device's
            // real access token stops working immediately, not just a local
            // list update.
            val success = repository.removeDevice(device.id)
            withContext(Dispatchers.Main) {
                if (success) {
                    adapter.removeItem(device.id)
                } else {
                    Toast.makeText(this@ConnectedDevicesActivity, R.string.msg_sync_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
