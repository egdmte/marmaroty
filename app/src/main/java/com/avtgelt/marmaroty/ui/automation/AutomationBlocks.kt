package com.avtgelt.marmaroty.ui.automation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.automation.ActionType
import com.avtgelt.marmaroty.data.automation.AutomationStep
import com.avtgelt.marmaroty.data.automation.LogicOperatorType
import com.avtgelt.marmaroty.data.automation.StepKind
import com.avtgelt.marmaroty.data.automation.TriggerType
import com.avtgelt.marmaroty.data.automation.VariableType

/** Sheet sections, in the user's catalogue order. [kind] is null for variables (not addable yet). */
enum class BlockSection(@StringRes val label: Int, val kind: StepKind?) {
    TRIGGERS(R.string.automa_cat_triggers, StepKind.TRIGGER),
    LOGIC(R.string.automa_cat_logic, StepKind.LOGIC),
    ACTIONS(R.string.automa_cat_actions, StepKind.ACTION),
    VARIABLES(R.string.automa_cat_variables, null)
}

/**
 * What a step needs before the automation can be saved, and which picker sets it
 * (AutomationSettingSheet; stations use the station sheet). UNDESIGNED = no picker design yet.
 */
enum class BlockSetting { NONE, STATION, EVERY_N, DISTANCE, SECONDS, SPEED, DURATION, TIME, CONTACT, WEB, CALENDAR, READ_ALOUD, STOPS_LEFT, SIGNAL_SECONDS, NOTIFY_TEXT, UNDESIGNED }

class BlockInfo(
    val section: BlockSection,
    val type: String,
    @DrawableRes val icon: Int,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val setting: BlockSetting = BlockSetting.NONE,
    // A block listed but not usable yet is drawn dimmed (35%), as the catalogue drew "Ekranı yönet"
    val available: Boolean = true
)

/**
 * The step catalogue (user's screenshot "Tetikleyiciler / Karşılaştırma / Eylemler /
 * Değişkenler"). Icons are the user's exports named after their row; the train rows share
 * ic_automa_train. Every setting has a picker (AutomationSettingSheet, or the station sheet).
 */
object AutomationBlocks {

    val all: List<BlockInfo> = listOf(
        BlockInfo(BlockSection.TRIGGERS, TriggerType.AT_STATION.name, R.drawable.ic_automa_train, R.string.automa_t_at_station, R.string.automa_t_at_station_d, BlockSetting.STATION),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.EVERY_N_STATIONS.name, R.drawable.ic_automa_train, R.string.automa_t_every_n, R.string.automa_t_every_n_d, BlockSetting.EVERY_N),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.ON_EXIT.name, R.drawable.ic_automa_train, R.string.automa_t_on_exit, R.string.automa_t_on_exit_d),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.ON_BOARDING.name, R.drawable.ic_automa_train, R.string.automa_t_on_boarding, R.string.automa_t_on_boarding_d),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.DISTANCE_TO_DESTINATION.name, R.drawable.ic_xmeterfromendstation, R.string.automa_t_distance, R.string.automa_t_distance_d, BlockSetting.DISTANCE),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.CITY_CHANGE.name, R.drawable.ic_intercity, R.string.automa_t_city, R.string.automa_t_city_d),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.WRONG_DIRECTION.name, R.drawable.ic_reversed, R.string.automa_t_wrong_dir, R.string.automa_t_wrong_dir_d),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.IMMOBILE_SECONDS.name, R.drawable.ic_stationary, R.string.automa_t_immobile, R.string.automa_t_immobile_d, BlockSetting.SECONDS),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.SPECIFIC_TIME_IN_JOURNEY.name, R.drawable.ic_clock_duringtimeinjourney, R.string.automa_t_time, R.string.automa_t_time_d, BlockSetting.TIME),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.SPEED_ABOVE.name, R.drawable.ic_speedtrig, R.string.automa_t_speed, R.string.automa_t_speed_d, BlockSetting.SPEED),
        // 2026-11-01: icons from Reicon except the train rows' shared one
        BlockInfo(BlockSection.TRIGGERS, TriggerType.STOPS_LEFT.name, R.drawable.ic_automa_train, R.string.automa_t_stops_left, R.string.automa_t_stops_left_d, BlockSetting.STOPS_LEFT),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.SIGNAL_LOST.name, R.drawable.ic_automa_signal_lost, R.string.automa_t_signal_lost, R.string.automa_t_signal_lost_d, BlockSetting.SIGNAL_SECONDS),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.AT_TRANSFER.name, R.drawable.ic_automa_transfer, R.string.automa_t_transfer, R.string.automa_t_transfer_d),
        BlockInfo(BlockSection.TRIGGERS, TriggerType.PLANNED_TRANSFER.name, R.drawable.ic_transfer_leg, R.string.automa_t_planned_transfer, R.string.automa_t_planned_transfer_d),

        BlockInfo(BlockSection.LOGIC, LogicOperatorType.OR.name, R.drawable.ic_logic_or, R.string.automa_l_or, R.string.automa_l_or_d),
        BlockInfo(BlockSection.LOGIC, LogicOperatorType.AND.name, R.drawable.ic_logic_and, R.string.automa_l_and, R.string.automa_l_and_d),
        BlockInfo(BlockSection.LOGIC, LogicOperatorType.NOT.name, R.drawable.ic_logic_not, R.string.automa_l_not, R.string.automa_l_not_d),

        // "Ekranı yönet" (MANAGE_SCREEN) is dropped: the user doesn't want it (2026-10-29)
        BlockInfo(BlockSection.ACTIONS, ActionType.CALL_NUMBER.name, R.drawable.ic_callnum, R.string.automa_a_call, R.string.automa_a_call_d, BlockSetting.CONTACT),
        BlockInfo(BlockSection.ACTIONS, ActionType.EDIT_CALENDAR.name, R.drawable.ic_calendar, R.string.automa_a_calendar, R.string.automa_a_calendar_d, BlockSetting.CALENDAR),
        BlockInfo(BlockSection.ACTIONS, ActionType.TTS_SPEAK.name, R.drawable.ic_readaloud, R.string.automa_a_tts, R.string.automa_a_tts_d, BlockSetting.READ_ALOUD),
        BlockInfo(BlockSection.ACTIONS, ActionType.EARLY_ALARM_STOP.name, R.drawable.ic_dismiss, R.string.automa_a_early_alarm, R.string.automa_a_early_alarm_d),
        BlockInfo(BlockSection.ACTIONS, ActionType.EXTRA_ALARM_CONTINUE.name, R.drawable.ic_addmore, R.string.automa_a_extra_alarm, R.string.automa_a_extra_alarm_d),
        BlockInfo(BlockSection.ACTIONS, ActionType.HTTP_WEBHOOK.name, R.drawable.ic_post, R.string.automa_a_webhook, R.string.automa_a_webhook_d, BlockSetting.WEB),
        BlockInfo(BlockSection.ACTIONS, ActionType.START_STOPWATCH.name, R.drawable.ic_clock, R.string.automa_a_stopwatch, R.string.automa_a_stopwatch_d),
        BlockInfo(BlockSection.ACTIONS, ActionType.START_TIMER.name, R.drawable.ic_clock, R.string.automa_a_timer, R.string.automa_a_timer_d, BlockSetting.DURATION),
        BlockInfo(BlockSection.ACTIONS, ActionType.SHOW_NOTIFICATION.name, R.drawable.ic_automa_notify, R.string.automa_a_notify, R.string.automa_a_notify_d, BlockSetting.NOTIFY_TEXT),
        BlockInfo(BlockSection.ACTIONS, ActionType.PAUSE_MEDIA.name, R.drawable.ic_automa_pause, R.string.automa_a_pause, R.string.automa_a_pause_d),
        BlockInfo(BlockSection.ACTIONS, ActionType.FLASHLIGHT.name, R.drawable.ic_automa_torch, R.string.automa_a_torch, R.string.automa_a_torch_d),

        BlockInfo(BlockSection.VARIABLES, VariableType.TRANSFER_DEPARTURE_TIME.name, R.drawable.ic_automa_train, R.string.automa_v_transfer, R.string.automa_v_transfer_d),
        BlockInfo(BlockSection.VARIABLES, VariableType.NEXT_TRAIN_TIME.name, R.drawable.ic_automa_train, R.string.automa_v_next_train, R.string.automa_v_next_train_d),
        BlockInfo(BlockSection.VARIABLES, VariableType.CUSTOM_TIME.name, R.drawable.ic_automa_train, R.string.automa_v_custom, R.string.automa_v_custom_d)
    )

    fun of(step: AutomationStep): BlockInfo? =
        all.firstOrNull { it.section.kind == step.kind && it.type == step.type }

    /** A step whose setting is still empty (shown red; the automation can't be saved). */
    fun isMissingSetting(step: AutomationStep): Boolean = when (of(step)?.setting) {
        null, BlockSetting.NONE -> false
        BlockSetting.STATION -> step.params[PARAM_STOP_ID].isNullOrEmpty()
        BlockSetting.EVERY_N, BlockSetting.DISTANCE, BlockSetting.SECONDS, BlockSetting.SPEED,
        BlockSetting.DURATION, BlockSetting.STOPS_LEFT, BlockSetting.SIGNAL_SECONDS -> step.params[PARAM_VALUE]?.toIntOrNull() == null
        BlockSetting.NOTIFY_TEXT -> step.params[PARAM_TEXT].isNullOrBlank()
        BlockSetting.TIME -> step.params[PARAM_TIME].isNullOrEmpty()
        BlockSetting.CONTACT -> step.params[PARAM_PHONE].isNullOrEmpty()
        BlockSetting.WEB -> step.params[PARAM_URL].isNullOrEmpty() || step.params[PARAM_METHOD].isNullOrEmpty()
        BlockSetting.CALENDAR -> listOf(PARAM_DATE, PARAM_TIME, PARAM_TITLE).any { step.params[it].isNullOrBlank() }
        BlockSetting.READ_ALOUD -> when (step.params[PARAM_MODE]) {
            MODE_WEATHER -> step.params[PARAM_STOP_ID].isNullOrEmpty()
            MODE_LAST_STATION -> false
            MODE_TEXT -> step.params[PARAM_TEXT].isNullOrBlank()
            else -> true
        }
        BlockSetting.UNDESIGNED -> true
    }

    const val PARAM_STOP_ID = "stopId"
    const val PARAM_LINE_ID = "lineId"
    /** Whole number: stations, metres, seconds, km/h, or the timer length in seconds. */
    const val PARAM_VALUE = "value"
    /** Time of day, "HH:mm" (24h). */
    const val PARAM_TIME = "time"
    const val PARAM_PHONE = "phone"
    /** Contact name shown in the editor; empty when the number was typed in. */
    const val PARAM_NAME = "name"
    const val PARAM_URL = "url"
    const val PARAM_METHOD = "method"
    const val PARAM_BODY = "body"
    /** Takvim: the event's day "yyyy-MM-dd" (with [PARAM_TIME] and its [PARAM_TITLE]). */
    const val PARAM_DATE = "date"
    const val PARAM_TITLE = "title"
    /** Sesli oku: what to read ([MODE_WEATHER] uses the station params, [MODE_TEXT] [PARAM_TEXT]). */
    const val PARAM_MODE = "mode"
    const val PARAM_TEXT = "text"
    const val MODE_WEATHER = "weather"
    const val MODE_LAST_STATION = "last_station"
    const val MODE_TEXT = "text"
}
