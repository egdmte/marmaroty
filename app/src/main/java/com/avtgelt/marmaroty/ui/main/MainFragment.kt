package com.avtgelt.marmaroty.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.SavedJourneyAdapter
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.SavedJourney
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.journey.CreateJourneyActivity
import com.avtgelt.marmaroty.ui.journey.JourneyTrackingActivity
import com.avtgelt.marmaroty.ui.settings.SettingsActivity
import com.avtgelt.marmaroty.util.ShakeDetector
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch

class MainFragment : Fragment() {

    private lateinit var viewModel: MainViewModel
    private lateinit var adapter: SavedJourneyAdapter
    private var shakeDetector: ShakeDetector? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_main, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        setupUI(view)
        setupObservers(view)
        checkNavigation()
    }

    private fun checkNavigation() {
        val navigateTo = activity?.intent?.getStringExtra("navigate_to")
        if (navigateTo == "emergency_setup") {
            activity?.intent?.removeExtra("navigate_to")
            findNavController().navigate(R.id.emergencySetupFragment)
        }
    }

    private fun setupUI(view: View) {
        // Figma puts the header 36dp from the top of the screen; keep that unless the
        // status bar is taller, then sit 8dp below it
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, windowInsets ->
            val statusTop = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()).top
            val density = resources.displayMetrics.density
            view.findViewById<View>(R.id.pillProfileStatus)?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = maxOf((36 * density).toInt(), statusTop + (8 * density).toInt())
            }
            windowInsets
        }

        adapter = SavedJourneyAdapter { journey -> startSavedJourney(journey) }

        view.findViewById<RecyclerView>(R.id.recyclerSavedJourneys)?.let {
            // Material Carousel's MultiBrowseCarouselStrategy masks items into
            // large/medium/small keyline states and visually crops part of the
            // MaskableFrameLayout to create a peeking effect - with only a
            // couple of saved routes this made station names look clipped,
            // independent of any ellipsize/maxLines set on the TextViews
            // inside. This is just a simple preview row, not a hero carousel,
            // so a plain horizontal layout with no masking is the right fit.
            it.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            LinearSnapHelper().attachToRecyclerView(it)
            it.adapter = adapter
        }

        view.findViewById<View>(R.id.pillProfileStatus)?.setOnClickListener {
            findNavController().navigate(R.id.profileFragment)
        }

        view.findViewById<View>(R.id.btnSettings)?.setOnClickListener {
            startActivity(Intent(requireContext(), SettingsActivity::class.java))
        }

        val onActionClick = View.OnClickListener {
            viewModel.onActionButtonClick()
        }
        view.findViewById<MaterialButton>(R.id.btnStartTrip)?.setOnClickListener(onActionClick)
        view.findViewById<MaterialButton>(R.id.btnAction)?.setOnClickListener(onActionClick)

        val prefs = requireContext().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("pref_shake_to_report", true)) {
            shakeDetector = ShakeDetector(requireContext())
            shakeDetector?.start { /* feedback logic */ }
        }
    }

    private fun setupObservers(view: View) {
        viewModel.greetingText.observe(viewLifecycleOwner) { greeting ->
            view.findViewById<TextView>(R.id.tvGreeting)?.text = greeting
        }

        viewModel.savedJourneys.observe(viewLifecycleOwner) { journeys ->
            adapter.submitList(journeys)
            val hasJourneys = !journeys.isNullOrEmpty()
            view.findViewById<View>(R.id.layoutEmptyState)?.visibility = if (hasJourneys) View.GONE else View.VISIBLE
            // "You have no saved routes..." would be wrong next to a list of routes
            view.findViewById<View>(R.id.tvDescription)?.visibility = if (hasJourneys) View.GONE else View.VISIBLE
            view.findViewById<View>(R.id.recyclerSavedJourneys)?.visibility = if (hasJourneys) View.VISIBLE else View.GONE
        }

        viewModel.journeyActive.observe(viewLifecycleOwner) { active ->
            if (!active) {
                stopTrackingService()
                Toast.makeText(requireContext(), getString(R.string.msg_journey_stopped), Toast.LENGTH_SHORT).show()
            }
        }

        viewModel.analyticsConsentNeeded.observe(viewLifecycleOwner) { needed ->
            if (needed) showAnalyticsConsentDialog()
        }

        viewModel.navigateToCreateJourney.observe(viewLifecycleOwner) { navigate ->
            if (navigate) {
                startActivity(Intent(requireContext(), CreateJourneyActivity::class.java))
                viewModel.onCreateJourneyNavigated()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadJourneys()
        viewModel.checkAnalyticsConsent()
        shakeDetector?.start { /* feedback logic */ }
    }

    override fun onPause() {
        super.onPause()
        shakeDetector?.stop()
    }

    private fun showAnalyticsConsentDialog() {
        startActivity(Intent(requireContext(), AnalyticsConsentActivity::class.java))
    }

    private fun startSavedJourney(journey: SavedJourney) {
        val intent = Intent(requireContext(), JourneyTrackingActivity::class.java).apply {
            putExtra(JourneyService.EXTRA_START_STATION, journey.startStation)
            val allTargets = mutableListOf<String>()
            allTargets.addAll(journey.extraStops)
            allTargets.add(journey.endStation)
            putExtra(JourneyService.EXTRA_TARGET_STATION, allTargets.toTypedArray())
            putExtra("EXTRA_LINE_ID", journey.lineId)
            putExtra("EXTRA_CITY_ID", AppData.getCityIdByLineId(journey.lineId))
        }
        startActivity(intent)
    }

    private fun stopTrackingService() {
        requireActivity().stopService(Intent(requireContext(), JourneyService::class.java))
    }
}
