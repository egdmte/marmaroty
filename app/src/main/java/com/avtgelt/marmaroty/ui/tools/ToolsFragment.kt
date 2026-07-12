package com.avtgelt.marmaroty.ui.tools

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.FareCalculator
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.ui.history.SavedJourneysActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

class ToolsFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_tools, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Same status-bar-aware top padding as MainFragment/ProfileFragment, so
        // "Araçlar" sits at the same height as "Good evening" and "Profil"
        // instead of tucking right under the status bar.
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val density = resources.displayMetrics.density
            v.updatePadding(top = insets.top + (24 * density).toInt())
            WindowInsetsCompat.CONSUMED
        }

        view.findViewById<View>(R.id.cardFareGlance).setOnClickListener {
            startActivity(Intent(requireContext(), FareUsageActivity::class.java))
        }

        view.findViewById<View>(R.id.cardSpendingAnalytics).setOnClickListener {
            startActivity(Intent(requireContext(), FareUsageActivity::class.java))
        }

        view.findViewById<View>(R.id.cardSavedJourneys).setOnClickListener {
            startActivity(Intent(requireContext(), SavedJourneysActivity::class.java))
        }

        view.findViewById<View>(R.id.cardGames).setOnClickListener {
            findNavController().navigate(R.id.gamesHubFragment)
        }

        loadFareGlance(view)
    }

    override fun onResume() {
        super.onResume()
        view?.let { loadFareGlance(it) }
    }

    private fun loadFareGlance(view: View) {
        val tvFareTotal = view.findViewById<TextView>(R.id.tvFareTotal)
        val tvFareTripCount = view.findViewById<TextView>(R.id.tvFareTripCount)

        lifecycleScope.launch {
            val dao = AppDatabase.getDatabase(requireContext()).journeyDao()

            val (total, tripCount) = withContext(Dispatchers.IO) {
                val calendar = Calendar.getInstance()
                val currentMonth = calendar.get(Calendar.MONTH)
                val currentYear = calendar.get(Calendar.YEAR)

                val thisMonthJourneys = dao.getAllJourneysSync().filter { journey ->
                    if (journey.status != "COMPLETED") return@filter false
                    val journeyCalendar = Calendar.getInstance().apply { timeInMillis = journey.endTime }
                    journeyCalendar.get(Calendar.MONTH) == currentMonth &&
                        journeyCalendar.get(Calendar.YEAR) == currentYear
                }

                val sum = thisMonthJourneys.sumOf { FareCalculator.resolveFareForJourney(it) }
                sum to thisMonthJourneys.size
            }

            if (!isAdded) return@launch

            if (tripCount == 0) {
                tvFareTotal.text = String.format(Locale.getDefault(), "%.2f₺", 0.0)
                tvFareTripCount.text = getString(R.string.tools_fare_no_trips)
            } else {
                tvFareTotal.text = String.format(Locale.getDefault(), "%.2f₺", total)
                tvFareTripCount.text = getString(R.string.tools_fare_trip_count_format, tripCount)
            }
        }
    }
}
