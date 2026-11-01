package com.avtgelt.marmaroty.ui.station_status

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.ReportRepository
import com.avtgelt.marmaroty.data.ReportType
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.avtgelt.marmaroty.ui.main.DsDialog

class StationStatusBottomSheet : BottomSheetDialogFragment() {

    private var stationId: String = ""
    private var stationName: String = ""
    private lateinit var repository: ReportRepository

    companion object {
        fun newInstance(stationId: String, stationName: String): StationStatusBottomSheet {
            val fragment = StationStatusBottomSheet()
            val args = Bundle()
            args.putString("station_id", stationId)
            args.putString("station_name", stationName)
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stationId = arguments?.getString("station_id") ?: ""
        stationName = arguments?.getString("station_name") ?: ""
        repository = ReportRepository(requireContext())
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.fragment_station_status_bottom_sheet, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.findViewById<TextView>(R.id.tvStationName).text = stationName

        loadStatus(view)

        setupReportButton(view, R.id.btnReportCrowded, ReportType.CROWDED)
        setupReportButton(view, R.id.btnReportNormal, ReportType.NORMAL)
        setupReportButton(view, R.id.btnReportEmpty, ReportType.EMPTY)
        setupReportButton(view, R.id.btnReportElevator, ReportType.ELEVATOR_BROKEN)
        setupReportButton(view, R.id.btnReportEscalator, ReportType.ESCALATOR_BROKEN)
        setupReportButton(view, R.id.btnReportSecurity, ReportType.SECURITY)
    }

    private fun loadStatus(view: View) {
        val progressBar = view.findViewById<ProgressBar>(R.id.loadingIndicator)
        val tvStatus = view.findViewById<TextView>(R.id.tvStatusSummary)

        CoroutineScope(Dispatchers.IO).launch {
            val reports = repository.getLiveReports(stationId)

            withContext(Dispatchers.Main) {
                progressBar.visibility = View.GONE

                if (reports.isEmpty()) {
                    tvStatus.text = getString(R.string.no_saved_journeys) // Fallback or new string
                } else {
                    val maxReport = reports.maxByOrNull { it.value }
                    if (maxReport != null) {
                        // Find enum to get readable title
                        val type = ReportType.values().find { it.name == maxReport.key }
                        val label = type?.localizedTitle(requireContext()) ?: maxReport.key
                        tvStatus.text = getString(R.string.station_status_most_reported_format, label, maxReport.value)
                    }
                }
            }
        }
    }

    private fun setupReportButton(view: View, btnId: Int, type: ReportType) {
        view.findViewById<Button>(btnId).setOnClickListener {
            val user = FirebaseAuth.getInstance().currentUser
            val userId = user?.uid ?: "anonymous"

            val host = activity ?: return@setOnClickListener
            Toast.makeText(host, R.string.msg_sending_notif, Toast.LENGTH_SHORT).show()
            dismiss() // Close sheet immediately (its own context is gone by the time the answer comes)

            CoroutineScope(Dispatchers.IO).launch {
                val success = repository.addReport(stationId, type, userId)
                withContext(Dispatchers.Main) {
                    if (success) {
                        Toast.makeText(host, R.string.msg_thanks_feedback, Toast.LENGTH_SHORT).show()
                    } else {
                        DsDialog.notice(host, R.string.msg_slow_down, warning = true)
                    }
                }
            }
        }
    }
}
