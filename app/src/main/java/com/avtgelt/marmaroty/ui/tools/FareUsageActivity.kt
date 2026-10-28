package com.avtgelt.marmaroty.ui.tools

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.FareCalculator
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.data.local.JourneyLog
import com.avtgelt.marmaroty.ui.settings.SubscriptionActivity
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class FareUsageActivity : BaseActivity() {

    private val billingRepository by lazy { BillingRepository(this) }
    private var allCompletedJourneys: List<JourneyLog> = emptyList()
    private var emptyStatePlayer: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fare_usage)
        applyTopSystemBarPadding()

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<MaterialButton>(R.id.btnUpgrade).setOnClickListener {
            startActivity(Intent(this, com.avtgelt.marmaroty.ui.plus.PaywallActivity::class.java))
        }

        findViewById<MaterialButton>(R.id.btnExportCsv).setOnClickListener {
            exportCsv()
        }

        findViewById<MaterialButton>(R.id.btnExportPdf).setOnClickListener {
            exportPdf()
        }

        emptyStatePlayer = ExoPlayer.Builder(this).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://$packageName/${R.raw.nodata}"))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
        }
        findViewById<PlayerView>(R.id.playerViewNoHistory).player = emptyStatePlayer

        loadData()
    }

    private fun loadData() {
        lifecycleScope.launch {
            val dao = AppDatabase.getDatabase(applicationContext).journeyDao()

            val completed = withContext(Dispatchers.IO) {
                dao.getAllJourneysSync().filter { it.status == "COMPLETED" }
            }
            allCompletedJourneys = completed

            renderThisMonthRecap(completed)

            val isPro = billingRepository.getLocalPlan() != "free"
            if (isPro) {
                if (completed.isEmpty()) {
                    findViewById<View>(R.id.layoutLocked).visibility = View.GONE
                    findViewById<View>(R.id.layoutProContent).visibility = View.GONE
                    findViewById<View>(R.id.layoutNoHistory).visibility = View.VISIBLE
                    emptyStatePlayer?.seekTo(0)
                    emptyStatePlayer?.playWhenReady = true
                } else {
                    findViewById<View>(R.id.layoutLocked).visibility = View.GONE
                    findViewById<View>(R.id.layoutNoHistory).visibility = View.GONE
                    findViewById<View>(R.id.layoutProContent).visibility = View.VISIBLE
                    renderProContent(completed)
                }
            } else {
                findViewById<View>(R.id.layoutProContent).visibility = View.GONE
                findViewById<View>(R.id.layoutNoHistory).visibility = View.GONE
                findViewById<View>(R.id.layoutLocked).visibility = View.VISIBLE
            }
        }
    }

    override fun onDestroy() {
        emptyStatePlayer?.release()
        emptyStatePlayer = null
        super.onDestroy()
    }

    private fun renderThisMonthRecap(completed: List<JourneyLog>) {
        val calendar = Calendar.getInstance()
        val currentMonth = calendar.get(Calendar.MONTH)
        val currentYear = calendar.get(Calendar.YEAR)

        val thisMonth = completed.filter { journey ->
            val journeyCalendar = Calendar.getInstance().apply { timeInMillis = journey.endTime }
            journeyCalendar.get(Calendar.MONTH) == currentMonth && journeyCalendar.get(Calendar.YEAR) == currentYear
        }
        val total = thisMonth.sumOf { FareCalculator.resolveFareForJourney(it) }

        findViewById<TextView>(R.id.tvThisMonthTotal).text = String.format(Locale.getDefault(), "%.2f₺", total)
        findViewById<TextView>(R.id.tvThisMonthTrips).text = if (thisMonth.isEmpty()) {
            getString(R.string.tools_fare_no_trips)
        } else {
            getString(R.string.tools_fare_trip_count_format, thisMonth.size)
        }
    }

    private fun renderProContent(completed: List<JourneyLog>) {
        val total = completed.sumOf { FareCalculator.resolveFareForJourney(it) }
        findViewById<TextView>(R.id.tvAllTimeTotal).text = String.format(Locale.getDefault(), "%.2f₺", total)
        findViewById<TextView>(R.id.tvAllTimeTrips).text = completed.size.toString()

        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        val grouped = completed
            .groupBy { monthFormat.format(Date(it.endTime)) }
            .toList()
            .sortedByDescending { (_, journeys) -> journeys.maxOf { it.endTime } }

        val container = findViewById<LinearLayout>(R.id.containerMonthlyBreakdown)
        container.removeAllViews()

        for ((monthLabel, journeys) in grouped) {
            val monthTotal = journeys.sumOf { FareCalculator.resolveFareForJourney(it) }
            val row = layoutInflater.inflate(R.layout.item_fare_month_row, container, false)
            row.findViewById<TextView>(R.id.tvMonthLabel).text = monthLabel
            row.findViewById<TextView>(R.id.tvMonthAmount).text = String.format(Locale.getDefault(), "%.2f₺", monthTotal)
            row.findViewById<TextView>(R.id.tvMonthTripCount).text =
                getString(R.string.tools_fare_trip_count_format, journeys.size)
            container.addView(row)
        }
    }

    private fun exportCsv() {
        if (allCompletedJourneys.isEmpty()) return
        try {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            val fileName = "marmarotay_fare_history_${System.currentTimeMillis()}.csv"
            val file = File(getExternalFilesDir(null), fileName)

            OutputStreamWriter(FileOutputStream(file)).use { writer ->
                writer.write("Date,Start,End,Duration (min),Fare\n")
                for (journey in allCompletedJourneys.sortedByDescending { it.endTime }) {
                    val date = sdf.format(Date(journey.endTime))
                    val durationMin = (journey.endTime - journey.startTime) / (1000 * 60)
                    val fare = FareCalculator.resolveFareForJourney(journey)
                    writer.write("\"$date\",\"${journey.startStation}\",\"${journey.targetStation}\",$durationMin,${String.format(Locale.US, "%.2f", fare)}\n")
                }
            }

            shareFile(file, "text/csv")
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.msg_export_error, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun exportPdf() {
        if (allCompletedJourneys.isEmpty()) return
        try {
            val document = PdfDocument()
            val titlePaint = Paint().apply { textSize = 16f; isFakeBoldText = true }
            val textPaint = Paint().apply { textSize = 11f }

            val pageWidth = 595
            val pageHeight = 842
            val marginLeft = 32f
            val lineHeight = 20f

            var pageNumber = 1
            var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas: Canvas = page.canvas
            var y = 48f

            canvas.drawText(getString(R.string.fare_usage_title), marginLeft, y, titlePaint)
            y += lineHeight * 2

            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            for (journey in allCompletedJourneys.sortedByDescending { it.endTime }) {
                if (y > pageHeight - 48f) {
                    document.finishPage(page)
                    pageNumber++
                    page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = 48f
                }

                val date = sdf.format(Date(journey.endTime))
                val fare = FareCalculator.resolveFareForJourney(journey)
                val line = "$date  •  ${journey.startStation} → ${journey.targetStation}  •  ${String.format(Locale.getDefault(), "%.2f₺", fare)}"
                canvas.drawText(line, marginLeft, y, textPaint)
                y += lineHeight
            }

            document.finishPage(page)

            val fileName = "marmarotay_fare_history_${System.currentTimeMillis()}.pdf"
            val file = File(getExternalFilesDir(null), fileName)
            FileOutputStream(file).use { document.writeTo(it) }
            document.close()

            shareFile(file, "application/pdf")
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.msg_export_error, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareFile(file: File, mimeType: String) {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.provider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = mimeType
        intent.putExtra(Intent.EXTRA_STREAM, uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, getString(R.string.fare_usage_share_chooser_title)))
    }
}
