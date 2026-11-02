package com.avtgelt.marmaroty.ui.automation

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.text.InputType
import android.util.Patterns
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.SheetAutomationSettingBinding
import com.avtgelt.marmaroty.ui.main.DsBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

/**
 * The automation setting pickers (user's cards, 2026-10-28), one sheet with a mode per card:
 * - number with − / + (stations, metres, seconds, km/h; seconds and speed use this card
 *   with their unit, user decision),
 * - HH:MM:SS wheel (Zamanlayıcı), ÖÖ/ÖS time wheel (belirli zamanda),
 * - contacts list with "Elle gir" (Numara ara; manual entry uses the endpoint card's pill field),
 * - web request: endpoint + method, then the "Yönerge" box for the body (POST/PUT/PATCH).
 * The result goes back with setFragmentResult([REQUEST_KEY]): the step index and its params.
 * Motion is plain for now; the user will send bezier curves for the micro-interactions.
 */
class AutomationSettingSheet : DsBottomSheet() {

    companion object {
        const val REQUEST_KEY = "automation_setting_pick"
        const val RESULT_INDEX = "index"
        const val RESULT_PARAMS = "params"
        const val TAG = "automation_setting_sheet"

        private const val ARG_INDEX = "index"
        private const val ARG_SETTING = "setting"
        private const val ARG_PARAMS = "params"

        /** Design frame: 345dp tall, button 19dp above its bottom edge. */
        private const val DESIGN_HEIGHT_DP = 345
        private const val BUTTON_BOTTOM_DP = 19

        /** Date wheel (Takvim card): 60dp rows, 45sp (32dp digits), middle digits at 162dp. */
        private const val DATE_ROW_DP = 60
        private const val DATE_TEXT_SP = 45f
        private const val DATE_MIDDLE_DP = 162

        /** Methods with a request body go on to the "Yönerge" box. */
        private val BODY_METHODS = setOf("POST", "PUT", "PATCH")

        fun newInstance(index: Int, setting: BlockSetting, params: Map<String, String>) =
            AutomationSettingSheet().apply {
                arguments = bundleOf(
                    ARG_INDEX to index,
                    ARG_SETTING to setting.name,
                    ARG_PARAMS to Bundle().apply { params.forEach { (k, v) -> putString(k, v) } }
                )
            }
    }

    private class NumberSpec(@StringRes val title: Int, @StringRes val format: Int?, val min: Int, val max: Int, val step: Int, val default: Int)

    private var _binding: SheetAutomationSettingBinding? = null
    private val binding get() = _binding!!
    private val setting by lazy { BlockSetting.valueOf(requireArguments().getString(ARG_SETTING)!!) }
    private val initial: Map<String, String> by lazy {
        val b = requireArguments().getBundle(ARG_PARAMS) ?: Bundle()
        b.keySet().associateWith { b.getString(it).orEmpty() }
    }
    private var finished = false
    private var onAction: () -> Unit = {}

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (_binding != null) {
            if (granted) loadContacts() else showContactsMessage(R.string.automa_set_no_contacts)
        }
    }

    /**
     * The design's 345dp of content. Material pads the sheet's bottom by the nav bar when the
     * sheet runs behind it (seen on the Infinix: 40dp), so that padding is added on top and
     * only a nav bar overlap it doesn't cover moves the button up.
     */
    override fun sheetHeight(parentBottom: Int, screenHeight: Int, navInset: Int): Int {
        val padding = (_binding?.root?.parent as? View)?.paddingBottom ?: 0
        val navUnderContent = maxOf(0, navInset - (screenHeight - parentBottom) - padding)
        val buttonBottom = maxOf(dp(BUTTON_BOTTOM_DP), navUnderContent + dp(12))
        _binding?.btnAction?.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = buttonBottom }
        contentHeight = dp(DESIGN_HEIGHT_DP) + buttonBottom - dp(BUTTON_BOTTOM_DP)
        return contentHeight + padding
    }

    /** The sheet's height without Material's bottom padding (set by sheetHeight). */
    private var contentHeight = 0

    /** Keeps the card at full size when Material's bottom padding grows for the keyboard. */
    private fun followPadding() {
        val sheet = _binding?.root?.parent as? View ?: return
        var lastPadding = -1
        sheet.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (contentHeight == 0 || v.paddingBottom == lastPadding) return@addOnLayoutChangeListener
            lastPadding = v.paddingBottom
            v.post { v.updateLayoutParams<ViewGroup.LayoutParams> { height = contentHeight + v.paddingBottom } }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetAutomationSettingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnAction.setOnClickListener { onAction() }

        when (setting) {
            BlockSetting.EVERY_N, BlockSetting.DISTANCE, BlockSetting.SECONDS, BlockSetting.SPEED,
            BlockSetting.STOPS_LEFT, BlockSetting.SIGNAL_SECONDS -> showNumber()
            BlockSetting.NOTIFY_TEXT -> textBox(R.string.automa_set_notify_hint, initial[AutomationBlocks.PARAM_TEXT]) { text ->
                if (text.isNotBlank()) finish(mapOf(AutomationBlocks.PARAM_TEXT to text.trim()))
            }
            BlockSetting.DURATION -> showDuration()
            BlockSetting.TIME -> showTime()
            BlockSetting.CONTACT -> showContacts()
            BlockSetting.WEB -> showWebRequest()
            BlockSetting.CALENDAR -> showDate()
            BlockSetting.READ_ALOUD -> showReadAloud()
            else -> dismiss()
        }
    }

    override fun onStart() {
        super.onStart()
        // The web and phone fields need the keyboard. In "resize" mode Material adds the keyboard
        // to the sheet's bottom padding; the sheet grows by that padding (followPadding) so the
        // card rises above the keyboard at full size instead of being squeezed (seen on device).
        @Suppress("DEPRECATION")
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        followPadding()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ---------------------------------------------------------------- number card

    private fun numberSpec(): NumberSpec = when (setting) {
        BlockSetting.EVERY_N -> NumberSpec(R.string.automa_set_title_every_n, null, 1, 20, 1, 1)
        BlockSetting.DISTANCE -> NumberSpec(R.string.automa_set_title_distance, R.string.automa_unit_m, 50, 5000, 50, 500)
        BlockSetting.SECONDS -> NumberSpec(R.string.automa_set_title_seconds, R.string.automa_unit_s, 10, 600, 10, 60)
        BlockSetting.STOPS_LEFT -> NumberSpec(R.string.automa_set_title_stops_left, null, 1, 20, 1, 2)
        // Steps of 15 s: the engine looks every 15 s while there's no fix
        BlockSetting.SIGNAL_SECONDS -> NumberSpec(R.string.automa_set_title_signal, R.string.automa_unit_s, 15, 600, 15, 60)
        else -> NumberSpec(R.string.automa_set_title_speed, R.string.automa_unit_kmh, 10, 250, 10, 80)
    }

    /** Card "Question integer" / "Question meter": title, then "− value +" centred at 171dp. */
    private fun showNumber() {
        val spec = numberSpec()
        binding.tvTitle.setText(spec.title)
        binding.tvTitle.visibility = View.VISIBLE
        var value = initial[AutomationBlocks.PARAM_VALUE]?.toIntOrNull()?.coerceIn(spec.min, spec.max) ?: spec.default

        val valueView = TextView(requireContext()).apply {
            typeface = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, WheelColumn.TEXT_SP)
            setTextColor(ContextCompat.getColor(context, R.color.ds_text_primary))
            includeFontPadding = false
        }
        val digitCurve = AnimationUtils.loadInterpolator(requireContext(), R.interpolator.ds_digit_change)
        val digitDuration = resources.getInteger(R.integer.ds_motion_digit).toLong()
        /** [direction] +1 / -1: the new value rolls in from below / above (user's digit-change curve). */
        fun show(direction: Int = 0) {
            val text = spec.format?.let { getString(it, value) } ?: value.toString()
            if (text == valueView.text.toString()) return
            valueView.text = text
            if (direction == 0) return
            valueView.animate().cancel()
            valueView.translationY = direction * dp(20).toFloat()
            valueView.alpha = 0.4f
            valueView.animate().translationY(0f).alpha(1f)
                .setInterpolator(digitCurve).setDuration(digitDuration).start()
        }
        show()
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(stepperButton("−", R.string.automa_cd_decrease) { value = (value - spec.step).coerceAtLeast(spec.min); show(-1) })
            addView(valueView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(24); marginEnd = dp(24)
            })
            addView(stepperButton("+", R.string.automa_cd_increase) { value = (value + spec.step).coerceAtMost(spec.max); show(+1) })
        }
        binding.content.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP))
        // Design: the value's digits are centred 171dp below the sheet top
        row.doOnLayout {
            val bounds = Rect().also { valueView.paint.getTextBounds("0", 0, 1, it) }
            row.translationY = dp(171) - (valueView.top + valueView.baseline + bounds.exactCenterY())
        }

        binding.btnAction.setText(R.string.automa_set_continue)
        onAction = { finish(mapOf(AutomationBlocks.PARAM_VALUE to value.toString())) }
    }

    /** 30dp #4C4C4C circle with "−"/"+"; holding it keeps stepping. */
    @SuppressLint("ClickableViewAccessibility")
    private fun stepperButton(label: String, @StringRes description: Int, onStep: () -> Unit) =
        TextView(requireContext()).apply {
            text = label
            gravity = Gravity.CENTER
            includeFontPadding = false
            typeface = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(ContextCompat.getColor(context, R.color.ds_on_stepper))
            setBackgroundResource(R.drawable.bg_ds_stepper)
            contentDescription = getString(description)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            val handler = Handler(Looper.getMainLooper())
            val repeat = object : Runnable {
                override fun run() {
                    onStep()
                    handler.postDelayed(this, 80)
                }
            }
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        onStep()
                        handler.postDelayed(repeat, 400)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        handler.removeCallbacks(repeat)
                        if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                    }
                }
                true
            }
            // TalkBack sends a click action instead of touches
            ViewCompat.setAccessibilityDelegate(this, object : androidx.core.view.AccessibilityDelegateCompat() {
                override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                    if (action == androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_CLICK) {
                        onStep(); return true
                    }
                    return super.performAccessibilityAction(host, action, args)
                }
            })
        }

    // ---------------------------------------------------------------- wheels

    /** Card "00:00:01": hours, minutes, seconds; colons only on the middle row. */
    private fun showDuration() {
        val total = initial[AutomationBlocks.PARAM_VALUE]?.toIntOrNull() ?: 300
        val values = intArrayOf(total / 3600 % 24, total / 60 % 60, total % 60)
        val ranges = listOf(0..23, 0..59, 0..59)
        val columns = ranges.mapIndexed { i, range ->
            WheelColumn(requireContext(), range.map { "%02d".format(it) }, values[i]) { index ->
                values[i] = index
                binding.btnAction.isEnabled = values.any { it > 0 }
            }
        }
        showWheel(columns, separators = listOf(":", ":"))
        binding.btnAction.setText(R.string.automa_set_continue)
        binding.btnAction.isEnabled = values.any { it > 0 }
        onAction = {
            val seconds = columns[0].selected * 3600 + columns[1].selected * 60 + columns[2].selected
            if (seconds > 0) finish(mapOf(AutomationBlocks.PARAM_VALUE to seconds.toString()))
        }
    }

    /** Card "ÖS 12:01": ÖÖ/ÖS, hour 1-12, minute; a space after ÖÖ/ÖS, a colon before the minutes. */
    private fun showTime(onPicked: ((String) -> Unit)? = null) {
        val (h24, minute) = initial[AutomationBlocks.PARAM_TIME]?.split(":")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
            ?: Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) }
        val half = WheelColumn(requireContext(), listOf(getString(R.string.automa_am), getString(R.string.automa_pm)), if (h24 >= 12) 1 else 0) {}
        val hour = WheelColumn(requireContext(), (1..12).map { it.toString() }, (if (h24 % 12 == 0) 12 else h24 % 12) - 1, Gravity.END) {}
        val minutes = WheelColumn(requireContext(), (0..59).map { "%02d".format(it) }, minute) {}
        showWheel(listOf(half, hour, minutes), separators = listOf(" ", ":"))
        binding.btnAction.setText(R.string.automa_set_continue)
        onAction = {
            val hour12 = hour.selected + 1
            val hour24 = (hour12 % 12) + if (half.selected == 1) 12 else 0
            val time = "%02d:%02d".format(Locale.ROOT, hour24, minutes.selected)
            if (onPicked != null) onPicked(time) else finish(mapOf(AutomationBlocks.PARAM_TIME to time))
        }
    }

    // ---------------------------------------------------------------- Takvim

    /**
     * Takvim (user's card "12 Şubat 2021", then the ÖÖ/ÖS wheel and the event name): the step
     * adds that event to the calendar (user decision; delete / mark done were dropped).
     */
    private fun showDate() {
        val today = Calendar.getInstance()
        val saved = initial[AutomationBlocks.PARAM_DATE]?.split("-")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }
        val year0 = minOf(today.get(Calendar.YEAR), saved?.get(0) ?: Int.MAX_VALUE)
        val years = (year0..today.get(Calendar.YEAR) + 10).toList()
        val locale = resources.configuration.locales[0]
        val months = java.text.DateFormatSymbols.getInstance(locale).months.filter { it.isNotEmpty() }
            .map { name -> name.replaceFirstChar { it.titlecase(locale) } }

        // Design: 45sp; long month names ("Ağustos", "September") would overflow a narrow phone
        val paint = android.graphics.Paint().apply { typeface = ResourcesCompat.getFont(requireContext(), R.font.haskoy_semibold) }
        fun widthAt(sp: Float): Float {
            paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
            return paint.measureText("31") + months.maxOf { paint.measureText(it) } + paint.measureText("2036") + 2 * paint.measureText(" ")
        }
        val available = resources.displayMetrics.widthPixels - dp(48)
        val textSp = DATE_TEXT_SP * minOf(1f, available / widthAt(DATE_TEXT_SP))

        fun column(items: List<String>, initial: Int) = WheelColumn(
            requireContext(), items, initial, rowDp = DATE_ROW_DP, textSp = textSp, dimColor = R.color.ds_wheel_dim_date
        ) {}
        val day = column((1..31).map { it.toString() }, (saved?.get(2) ?: today.get(Calendar.DAY_OF_MONTH)) - 1)
        val month = column(months, (saved?.get(1) ?: (today.get(Calendar.MONTH) + 1)) - 1)
        val year = column(years.map { it.toString() }, years.indexOf(saved?.get(0) ?: today.get(Calendar.YEAR)).coerceAtLeast(0))
        showWheel(listOf(day, month, year), separators = listOf(" ", " "), middleY = DATE_MIDDLE_DP)
        binding.btnAction.setText(R.string.automa_set_continue)
        onAction = {
            val y = years[year.selected]
            val m = month.selected + 1
            // 31 Şubat -> the month's last day
            val last = Calendar.getInstance().apply { set(y, m - 1, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)
            val date = "%04d-%02d-%02d".format(Locale.ROOT, y, m, minOf(day.selected + 1, last))
            binding.content.removeAllViews()
            showTime { time -> showEventName(date, time) }
        }
    }

    private fun showEventName(date: String, time: String) {
        binding.content.removeAllViews()
        val field = pillField(R.string.automa_set_event_hint, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        field.setText(initial[AutomationBlocks.PARAM_TITLE])
        binding.btnAction.setText(R.string.automa_set_continue)
        fun valid() = field.text.isNotBlank()
        binding.btnAction.isEnabled = valid()
        field.doAfterTextChanged { binding.btnAction.isEnabled = valid() }
        onAction = {
            if (valid()) finish(mapOf(
                AutomationBlocks.PARAM_DATE to date,
                AutomationBlocks.PARAM_TIME to time,
                AutomationBlocks.PARAM_TITLE to field.text.toString().trim()
            ))
        }
        field.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { onAction(); true } else false }
        field.requestFocus()
    }

    // ---------------------------------------------------------------- Sesli oku

    /**
     * Sesli oku (user's card): three rows, no button. The weather reads a station's weather: the
     * editor opens the station sheet next. "Herhangi bir şey" opens the Yönerge box for the text.
     */
    private fun showReadAloud() {
        binding.btnAction.visibility = View.GONE
        val rows = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        listOf(
            Triple(R.string.automa_tts_weather, R.string.automa_tts_weather_d, AutomationBlocks.MODE_WEATHER),
            Triple(R.string.automa_tts_last, R.string.automa_tts_last_d, AutomationBlocks.MODE_LAST_STATION),
            Triple(R.string.automa_tts_text, R.string.automa_tts_text_d, AutomationBlocks.MODE_TEXT)
        ).forEachIndexed { i, (title, subtitle, mode) ->
            val row = com.avtgelt.marmaroty.databinding.ItemStationRowBinding.inflate(layoutInflater, rows, false)
            row.ivIcon.setImageResource(R.drawable.ic_readaloud)
            row.tvTitle.setText(title)
            row.tvSubtitle.setText(subtitle)
            row.tvSubtitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ds_text_body))
            row.root.setOnClickListener {
                if (mode == AutomationBlocks.MODE_TEXT) showReadText()
                else finish(mapOf(AutomationBlocks.PARAM_MODE to mode))
            }
            // Design: rows 66dp apart
            rows.addView(row.root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (i > 0) topMargin = dp(14)
            })
        }
        // Design: first row at +43, circles 22dp from the left
        binding.content.addView(rows, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(43); marginStart = dp(22); marginEnd = dp(24)
        })
    }

    private fun showReadText() {
        binding.content.removeAllViews()
        binding.btnAction.visibility = View.VISIBLE
        textBox(R.string.automa_set_read_hint, initial[AutomationBlocks.PARAM_TEXT]) { text ->
            if (text.isNotBlank()) finish(mapOf(AutomationBlocks.PARAM_MODE to AutomationBlocks.MODE_TEXT, AutomationBlocks.PARAM_TEXT to text.trim()))
        }
    }

    /** Lines the columns up with separators and puts the middle row's digits at [middleY]dp. */
    private fun showWheel(columns: List<WheelColumn>, separators: List<String>, middleY: Int = 158) {
        val rowHeight = dp(columns.first().rowDp)
        val wheel = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            columns.forEachIndexed { i, column ->
                addView(column, LinearLayout.LayoutParams(column.columnWidth, rowHeight * 3))
                separators.getOrNull(i)?.let { sep ->
                    addView(TextView(context).apply {
                        text = sep
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        typeface = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, columns.first().textSp)
                        setTextColor(ContextCompat.getColor(context, R.color.ds_text_primary))
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, rowHeight * 3))
                }
            }
        }
        binding.content.addView(wheel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, rowHeight * 3, Gravity.CENTER_HORIZONTAL or Gravity.TOP))
        // Design: the middle row's digits are centred [middleY]dp below the sheet top
        wheel.translationY = dp(middleY) - columns.first().middleGlyphCentre()
    }

    // ---------------------------------------------------------------- contacts

    /** Card "Contacts placeholder →" rows with "Elle gir". */
    private fun showContacts() {
        binding.btnAction.setText(R.string.automa_set_manual)
        onAction = { showPhoneField() }
        val granted = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) loadContacts() else contactsPermission.launch(Manifest.permission.READ_CONTACTS)
    }

    private class Contact(val name: String, val phone: String)

    /** Phone numbers from the device's contacts; read only here to pick one, never sent anywhere. */
    private fun loadContacts() {
        viewLifecycleOwner.lifecycleScope.launch {
            val contacts = withContext(Dispatchers.IO) {
                val list = mutableListOf<Contact>()
                requireContext().contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null, null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC"
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(0).orEmpty()
                        val phone = cursor.getString(1).orEmpty()
                        if (phone.isNotBlank()) list += Contact(name.ifBlank { phone }, phone)
                    }
                }
                list.distinctBy { it.name to it.phone.filter(Char::isDigit) }
            }
            if (_binding == null) return@launch
            if (contacts.isEmpty()) {
                showContactsMessage(R.string.automa_set_empty_contacts)
                return@launch
            }
            // The same name twice (several numbers): show the number too
            val repeated = contacts.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys
            val list = RecyclerView(requireContext()).apply {
                layoutManager = LinearLayoutManager(context)
                adapter = ArrowRowAdapter(contacts.map { if (it.name in repeated) "${it.name} · ${it.phone}" else it.name }) { i ->
                    finish(mapOf(AutomationBlocks.PARAM_PHONE to contacts[i].phone, AutomationBlocks.PARAM_NAME to contacts[i].name))
                }
                setPadding(dp(47), 0, dp(65), dp(8))
                clipToPadding = false
            }
            // Design: rows 30dp apart, the first one's text centred at about 86dp
            binding.content.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                topMargin = dp(71)
            })
        }
    }

    private fun showContactsMessage(@StringRes message: Int) {
        binding.content.addView(TextView(requireContext()).apply {
            setText(message)
            typeface = ResourcesCompat.getFont(context, R.font.haskoy_regular)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(ContextCompat.getColor(context, R.color.ds_text_dim))
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(79); marginStart = dp(24); marginEnd = dp(24)
        })
    }

    /** "Elle gir": the endpoint card's pill field, for a phone number. */
    private fun showPhoneField() {
        binding.content.removeAllViews()
        val field = pillField(R.string.automa_set_phone_hint, InputType.TYPE_CLASS_PHONE)
        field.setText(initial[AutomationBlocks.PARAM_PHONE].takeIf { initial[AutomationBlocks.PARAM_NAME].isNullOrEmpty() })
        binding.btnAction.setText(R.string.automa_set_continue)
        fun valid() = field.text.count(Char::isDigit) >= 3 && Patterns.PHONE.matcher(field.text.toString().trim()).matches()
        binding.btnAction.isEnabled = valid()
        field.doAfterTextChanged { binding.btnAction.isEnabled = valid() }
        onAction = { if (valid()) finish(mapOf(AutomationBlocks.PARAM_PHONE to field.text.toString().trim(), AutomationBlocks.PARAM_NAME to "")) }
        field.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { onAction(); true } else false }
        field.requestFocus()
    }

    // ---------------------------------------------------------------- web request

    /** Card "Site/endpoint" + POST / GET / …; methods with a body continue to "Yönerge". */
    private fun showWebRequest() {
        val field = pillField(R.string.automa_set_endpoint_hint, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        field.setText(initial[AutomationBlocks.PARAM_URL])
        var method: String? = initial[AutomationBlocks.PARAM_METHOD]
        val methods = mutableListOf("POST", "GET")
        if (method != null && method !in methods) methods += listOf("PUT", "PATCH", "DELETE")

        val rows = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        fun url(): String? {
            val raw = field.text.toString().trim()
            if (raw.isEmpty()) return null
            val withScheme = if (raw.contains("://")) raw else "https://$raw"
            return withScheme.takeIf { Patterns.WEB_URL.matcher(it).matches() && (it.startsWith("https://") || it.startsWith("http://")) }
        }
        fun refresh() {
            binding.btnAction.isEnabled = url() != null && method != null
            rows.removeAllViews()
            methods.forEach { m ->
                rows.addView(arrowRow(m, 13f, dp(26)) { method = m; refresh() }.apply {
                    // Once one is chosen the others step back
                    alpha = if (method == null || method == m) 1f else 0.4f
                })
            }
            if (methods.size == 2) {
                rows.addView(TextView(requireContext()).apply {
                    text = getString(R.string.automa_set_more)
                    gravity = Gravity.CENTER
                    typeface = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(ContextCompat.getColor(context, R.color.ds_text_primary))
                    setOnClickListener { methods += listOf("PUT", "PATCH", "DELETE"); refresh() }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(26)))
            }
        }
        field.doAfterTextChanged { binding.btnAction.isEnabled = url() != null && method != null }
        // Design: POST's text centred at about 135dp, rows 26dp apart
        binding.content.addView(rows, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(122); marginStart = dp(29); marginEnd = dp(34)
        })
        refresh()
        binding.btnAction.setText(R.string.automa_set_continue)
        onAction = {
            val u = url(); val m = method
            if (u != null && m != null) {
                if (m in BODY_METHODS) showBody(u, m)
                else finish(mapOf(AutomationBlocks.PARAM_URL to u, AutomationBlocks.PARAM_METHOD to m, AutomationBlocks.PARAM_BODY to ""))
            }
        }
    }

    /** Card "Yönerge" + "Tamam": the request body. */
    private fun showBody(url: String, method: String) {
        binding.content.removeAllViews()
        textBox(R.string.automa_set_body_hint, initial[AutomationBlocks.PARAM_BODY]) { body ->
            finish(mapOf(AutomationBlocks.PARAM_URL to url, AutomationBlocks.PARAM_METHOD to method, AutomationBlocks.PARAM_BODY to body))
        }
    }

    /** Card "Yönerge" + "Tamam": a 202dp multi-line box (web request body, Sesli oku's own text). */
    private fun textBox(@StringRes hint: Int, text: String?, onDone: (String) -> Unit) {
        val box = EditText(requireContext()).apply {
            setBackgroundResource(R.drawable.bg_ds_input_box)
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(10), dp(9), dp(10), dp(9))
            typeface = ResourcesCompat.getFont(context, R.font.haskoy_regular)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(ContextCompat.getColor(context, R.color.ds_text_secondary))
            setHintTextColor(ContextCompat.getColor(context, R.color.ds_text_placeholder))
            setHint(hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            isSingleLine = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setText(text)
            textCursorDrawable(this)
        }
        // Design: 202dp box at +55, 28/30dp from the edges
        binding.content.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(202)).apply {
            topMargin = dp(55); marginStart = dp(28); marginEnd = dp(30)
        })
        binding.btnAction.setText(R.string.automa_set_done)
        binding.btnAction.isEnabled = true
        onAction = { onDone(box.text.toString()) }
    }

    // ---------------------------------------------------------------- shared pieces

    /** The 44dp pill field at +63 (endpoint card), 28/30dp from the edges. */
    private fun pillField(@StringRes hint: Int, type: Int): EditText {
        val field = EditText(requireContext()).apply {
            setBackgroundResource(R.drawable.bg_ds_input_pill)
            gravity = Gravity.CENTER
            setPadding(dp(20), 0, dp(20), 0)
            isSingleLine = true
            typeface = ResourcesCompat.getFont(context, R.font.haskoy_regular)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(ContextCompat.getColor(context, R.color.ds_text_secondary))
            setHintTextColor(ContextCompat.getColor(context, R.color.ds_text_placeholder))
            setHint(hint)
            inputType = type
            imeOptions = EditorInfo.IME_ACTION_DONE
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            textCursorDrawable(this)
        }
        binding.content.addView(field, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).apply {
            topMargin = dp(63); marginStart = dp(28); marginEnd = dp(30)
        })
        return field
    }

    private fun textCursorDrawable(field: EditText) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            field.setTextCursorDrawable(R.drawable.bg_ds_cursor)
        }
    }

    /** A "label →" row (contacts, methods): SemiBold white, the arrow at the end. */
    private fun arrowRow(label: String, textSp: Float, height: Int, onClick: () -> Unit): View =
        LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
            val font = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
            val white = ContextCompat.getColor(context, R.color.ds_text_primary)
            addView(TextView(context).apply {
                text = label
                typeface = font
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
                setTextColor(white)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = "→"
                typeface = font
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
                setTextColor(white)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            setOnClickListener { onClick() }
        }

    private inner class ArrowRowAdapter(
        private val labels: List<String>,
        private val onClick: (Int) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = labels.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            object : RecyclerView.ViewHolder(FrameLayout(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30))
            }) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val frame = holder.itemView as FrameLayout
            frame.removeAllViews()
            frame.addView(arrowRow(labels[position], 14f, dp(30)) { onClick(position) })
        }
    }

    private fun finish(params: Map<String, String>) {
        if (finished) return
        finished = true
        parentFragmentManager.setFragmentResult(
            REQUEST_KEY,
            bundleOf(
                RESULT_INDEX to requireArguments().getInt(ARG_INDEX),
                RESULT_PARAMS to Bundle().apply { params.forEach { (k, v) -> putString(k, v) } }
            )
        )
        dismiss()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
