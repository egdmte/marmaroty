package com.avtgelt.marmaroty.data.automation

import com.avtgelt.marmaroty.ui.automation.AutomationBlocks

/** What just happened on a trip; the engine checks the rules once per moment. */
sealed class TripEvent {
    object None : TripEvent()
    /** Moved away from the start station (or reached the first stop without a fix). */
    object Boarded : TripEvent()
    object WrongDirection : TripEvent()
    /** [stopsPassed]: the stop's place on the route, 1 = the first stop after the start. */
    data class Arrived(
        val stopId: String,
        val stopsPassed: Int,
        val isFinal: Boolean,
        val cityChanged: Boolean
    ) : TripEvent()
}

/** A trip moment. Measurements are null when there's no recent location fix (e.g. in a tunnel). */
data class TripMoment(
    val event: TripEvent = TripEvent.None,
    val distanceToFinalMeters: Float? = null,
    val speedKmh: Float? = null,
    val stillForSeconds: Long? = null,
    /** Local time "HH:mm", as the time picker saves it. */
    val clock: String = ""
)

/**
 * Decides when a saved automation fires. Triggers are read left to right: Ve = and,
 * Veya = or, Değilse = and not ("Bu şart sağlanmıyorsa"); there's no precedence, so
 * "A Veya B Ve C" is (A or B) and C, the order the chain is read in the editor.
 */
object AutomationEvaluator {

    /** Kocaeli's Marmaray stations; every other stop id carries its province (TR_IST_…, TR_KOC_…). */
    private val KOCAELI_MARMARAY = setOf(
        "TR_IST_MRM_CAY", "TR_IST_MRM_FAT", "TR_IST_MRM_OSM", "TR_IST_MRM_DAR", "TR_IST_MRM_GEB"
    )

    fun provinceOf(stopId: String): String =
        if (stopId in KOCAELI_MARMARAY) "KOC" else stopId.split('_').getOrNull(1).orEmpty()

    fun triggersHold(steps: List<AutomationStep>, moment: TripMoment): Boolean =
        combine(steps) { holds(it, moment) }

    fun actions(steps: List<AutomationStep>): List<AutomationStep> =
        steps.dropWhile { it.kind != StepKind.ACTION }.filter { it.kind == StepKind.ACTION }

    /**
     * False when the rule can never fire on a route (its station isn't on it, or it waits for a
     * city change on a route inside one province). [routeStopIds] is the route in travel order,
     * start station first.
     */
    fun canFireOn(steps: List<AutomationStep>, routeStopIds: List<String>): Boolean {
        val arrivals = routeStopIds.drop(1).toSet()
        val provinces = routeStopIds.map { provinceOf(it) }.toSet()
        return combine(steps) { step ->
            when (triggerType(step)) {
                TriggerType.AT_STATION -> step.params[AutomationBlocks.PARAM_STOP_ID] in arrivals
                TriggerType.CITY_CHANGE -> provinces.size > 1
                TriggerType.EVERY_N_STATIONS ->
                    (step.params[AutomationBlocks.PARAM_VALUE]?.toIntOrNull() ?: 0) in 1..arrivals.size
                else -> true
            }
        }
    }

    /**
     * The rules the trip panel warns about (Figma 523:1313): enabled and complete, so they would
     * run, but they can never fire on this route, and the user hasn't turned the warning off.
     */
    fun unsupportedOn(rules: List<AutomationRule>, routeStopIds: List<String>): List<AutomationRule> =
        rules.filter { rule ->
            val steps = rule.steps ?: return@filter false
            rule.isEnabled && rule.reportsUnsupported &&
                AutomationChain.isComplete(steps) &&
                steps.none { AutomationBlocks.isMissingSetting(it) } &&
                !canFireOn(steps, routeStopIds)
        }

    private fun combine(steps: List<AutomationStep>, value: (AutomationStep) -> Boolean): Boolean {
        var result: Boolean? = null
        var operator: LogicOperatorType? = null
        for (step in steps) {
            when (step.kind) {
                StepKind.ACTION -> break
                StepKind.LOGIC -> operator = runCatching { LogicOperatorType.valueOf(step.type) }.getOrNull()
                StepKind.TRIGGER -> {
                    val v = value(step)
                    result = when {
                        result == null -> v
                        operator == LogicOperatorType.OR -> result || v
                        operator == LogicOperatorType.NOT -> result && !v
                        else -> result && v
                    }
                    operator = null
                }
            }
        }
        return result ?: false
    }

    private fun triggerType(step: AutomationStep): TriggerType? =
        runCatching { TriggerType.valueOf(step.type) }.getOrNull()

    private fun holds(step: AutomationStep, m: TripMoment): Boolean {
        val arrived = m.event as? TripEvent.Arrived
        val value = step.params[AutomationBlocks.PARAM_VALUE]?.toIntOrNull()
        return when (triggerType(step)) {
            TriggerType.AT_STATION -> arrived != null && arrived.stopId == step.params[AutomationBlocks.PARAM_STOP_ID]
            TriggerType.EVERY_N_STATIONS -> arrived != null && value != null && value > 0 && arrived.stopsPassed % value == 0
            TriggerType.ON_EXIT -> arrived?.isFinal == true
            TriggerType.ON_BOARDING -> m.event == TripEvent.Boarded
            TriggerType.DISTANCE_TO_DESTINATION -> value != null && m.distanceToFinalMeters?.let { it <= value } == true
            TriggerType.CITY_CHANGE -> arrived?.cityChanged == true
            TriggerType.WRONG_DIRECTION -> m.event == TripEvent.WrongDirection
            TriggerType.IMMOBILE_SECONDS -> value != null && m.stillForSeconds?.let { it >= value } == true
            TriggerType.SPECIFIC_TIME_IN_JOURNEY ->
                step.params[AutomationBlocks.PARAM_TIME].let { !it.isNullOrEmpty() && it == m.clock }
            TriggerType.SPEED_ABOVE -> value != null && m.speedKmh?.let { it > value } == true
            null -> false
        }
    }
}
