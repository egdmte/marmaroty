package com.avtgelt.marmaroty.ui.automation

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.databinding.FragmentAutomationNameBinding
import com.avtgelt.marmaroty.ui.main.bindHomeHeader
import com.avtgelt.marmaroty.ui.main.slideTo
import com.avtgelt.marmaroty.ui.onboarding.playRawOnce

/**
 * Automations tab while there are no automations (user's screenshot; replaces Figma
 * 486:167 "Otomasyon oluştur"), and the first step of "Otomasyon oluştur" on the list
 * ([ARG_ANOTHER], with a title that doesn't say "first"). The user names the automation,
 * then "İleri" opens the editor. Nothing is saved here: the editor saves the automation
 * under this name on "Kaydet", so backing out leaves no empty automation behind.
 */
class AutomationNameFragment : Fragment() {

    companion object {
        const val ARG_ANOTHER = "another"
    }

    private var _binding: FragmentAutomationNameBinding? = null
    private val binding get() = _binding!!
    private var player: ExoPlayer? = null
    private var opening = false
    private val another get() = arguments?.getBoolean(ARG_ANOTHER) == true

    // Saved in the editor: show the list (back to it when it opened this page)
    private val editorLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val nav = findNavController()
        if (another) nav.popBackStack()
        else nav.slideTo(R.id.automationListFragment, popUpToInclusive = R.id.automationNameFragment)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAutomationNameBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindHomeHeader(view, binding.homeHeader.root)
        if (another) binding.tvTitle.setText(R.string.automation_name_title_another)
        binding.etName.hint = defaultName()

        // Plays once per visit of the page and stays on its last frame
        player = binding.nameVideo.playRawOnce(R.raw.vid_automa_namefirstone)

        followKeyboard()
        binding.btnNext.setOnClickListener { openBuilder() }
        binding.etName.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                openBuilder()
                true
            } else {
                false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        opening = false
    }

    override fun onPause() {
        super.onPause()
        // Switching tabs must not leave the keyboard open over the next page
        hideKeyboard()
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroyView() {
        binding.nameVideo.player = null
        player?.release()
        player = null
        super.onDestroyView()
        _binding = null
    }

    private fun openBuilder() {
        // A double tap (or Done + button) must not open the builder twice
        if (opening) return
        opening = true
        val name = binding.etName.text.toString().trim().ifEmpty { defaultName() }
        hideKeyboard()
        editorLauncher.launch(AutomationEditorActivity.newAutomation(requireContext(), name))
    }

    /** "Benim ilk otomasyonum" for the first one; "Otomasyon N" (as Figma names them) after that. */
    private fun defaultName(): String {
        val count = AutomationRepository.getInstance(requireContext()).rules.value.size
        return if (count == 0) getString(R.string.automation_name_default)
        else getString(R.string.automation_name_numbered, count + 1)
    }

    private fun hideKeyboard() {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etName.windowToken, 0)
        binding.etName.clearFocus()
    }

    /**
     * The page is edge-to-edge, so Android doesn't move it for the keyboard and the
     * field ends up under it. Lift the title-to-field block until the field is 16dp
     * above the keyboard; if the title would then run into the header (short screens),
     * it fades out while the keyboard is open.
     */
    private fun followKeyboard() {
        val density = resources.displayMetrics.density
        val interpolator = AnimationUtils.loadInterpolator(requireContext(), R.interpolator.ds_sheet_in)
        ViewCompat.setOnApplyWindowInsetsListener(binding.content) { content, insets ->
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            content.post {
                val b = _binding ?: return@post
                val root = b.root
                val location = IntArray(2)
                root.getLocationOnScreen(location)
                // The nav host ends above the floating nav bar; only the part of the
                // keyboard above the nav host's bottom covers this page
                val belowRoot = root.rootView.height - (location[1] + root.height)
                val keyboardTop = root.height - maxOf(0, imeBottom - belowRoot)
                val fieldBottom = content.top + b.etName.bottom
                val shift = if (imeBottom == 0) 0f
                else maxOf(0f, fieldBottom + 16 * density - keyboardTop)
                val titleHitsHeader = content.top - shift < b.homeHeader.root.bottom + 8 * density
                content.animate().translationY(-shift).setDuration(250).setInterpolator(interpolator).start()
                b.tvTitle.animate().alpha(if (titleHitsHeader) 0f else 1f).setDuration(150).start()
            }
            insets
        }
    }
}
