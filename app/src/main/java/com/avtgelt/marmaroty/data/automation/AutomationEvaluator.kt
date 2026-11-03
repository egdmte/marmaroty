package com.avtgelt.marmaroty.data.automation

import com.avtgelt.marmaroty.ui.automation.AutomationBlocks

/** What just happened on a trip; the engine checks the rules once per moment. */
sealed class TripEvent {
    object None : TripEvent()
    /** Moved away from the start station (or reached the first stop without a fix). */
    object Boarded : TripEvent()
    object WrongDirection : TripEvent()
    /**
     * [stopsPassed]: the stop's place on the route, 1 = the first stop after the start;
     * [stopsLeft]: stops still to come after this one (0 at the last stop); [isTransfer]: other
     * lines can be reached from this stop; [isPlannedTransfer]: the end of a trip leg that the
     * user's planned transfer continues from ([isFinal] is then false: the journey goes on).
     */
    data class Arrived(
        val stopId: String,
        val stopsPassed: Int,
        val isFinal: Boolean,
        val cityChanged: Boolean,
        val stopsLeft: Int = -1,
        val isTransfer: Boolean = false,
        val isPlannedTransfer: Boolean = false
    ) : TripEvent()
}

/** A trip moment. Measurements are null when there's no recent location fix (e.g. in a tunnel). */
data class TripMoment(
    val event: TripEvent = TripEvent.None,
    val distanceToFinalMeters: Float? = null,
    val speedKmh: Float? = null,
    val stillForSeconds: Long? = null,
    /** Local time "HH:mm", as the time picker saves it. */
    val clock: String = "",
    /** Seconds since the last location fix (or since the trip started, before the first one). */
    val noFixForSeconds: Long? = null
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
     * start station first; [transferStopIds] are its stops with other lines (null: not known, so
     * "Aktarma istasyonunda" counts as possible); [endsInTransfer]: the route is a trip leg that a
     * planned transfer continues (null: not known).
     */
    fun canFireOn(
        steps: List<AutomationStep>,
        routeStopIds: List<String>,
        transferStopIds: Set<String>? = null,
        endsInTransfer: Boolean? = null
    ): Boolean {
        val arrivals = routeStopIds.drop(1).toSet()
        val provinces = routeStopIds.map { provinceOf(it) }.toSet()
        return combine(steps) { step ->
            when (triggerType(step)) {
                TriggerType.AT_STATION -> step.params[AutomationBlocks.PARAM_STOP_ID] in arrivals
                TriggerType.CITY_CHANGE -> provinces.size > 1
                TriggerType.EVERY_N_STATIONS ->
                    (step.params[AutomationBlocks.PARAM_VALUE]?.toIntOrNull() ?: 0) in 1..arrivals.size
                // Arriving at stop k of n leaves n - k: 1 .. n - 1 can be met on the way
                TriggerType.STOPS_LEFT ->
                    (step.params[AutomationBlocks.PARAM_VALUE]?.toIntOrNull() ?: 0) in 1 until arrivals.size
                TriggerType.AT_TRANSFER -> transferStopIds?.let { ids -> arrivals.any { it in ids } } ?: true
                TriggerType.PLANNED_TRANSFER -> endsInTransfer ?: true
                else -> true
            }
        }
    }

    /**
     * The rules the trip panel warns about (Figma 523:1313): enabled and complete, so they would
     * run, but they can never fire on this route, and the user hasn't turned the warning off.
     */
    fun unsupportedOn(rules: List<AutomationRule>, routeStopIds: List<String>, transferStopIds: Set<String>? = null): List<AutomationRule> =
        unsupportedOn(rules, listOf(Leg(routeStopIds, transferStopIds, endsInTransfer = false)))

    /** One leg of a journey for [unsupportedOn]: its stops (start first) and transfer stops. */
    class Leg(val routeStopIds: List<String>, val transferStopIds: Set<String>?, val endsInTransfer: Boolean)

    /** With planned transfers: reported when the rule can fire on none of the legs. */
    fun unsupportedOn(rules: List<AutomationRule>, legs: List<Leg>): List<AutomationRule> =
        rules.filter { rule ->
            val steps = rule.steps ?: return@filter false
            rule.isEnabled && rule.reportsUnsupported &&
                AutomationChain.isComplete(steps) &&
                steps.none { AutomationBlocks.isMissingSetting(it) } &&
                legs.none { canFireOn(steps, it.routeStopIds, it.transferStopIds, it.endsInTransfer) }
        }

    /**
     * False when the triggers can never all hold in one moment of any trip, e.g. "Şu istasyonda X
     * Ve Şu istasyonda Y": a logic error the editor warns about before saving (user, 2026-11-01).
     * Tries every kind of moment the triggers can tell apart: each event (the stations they name or
     * another one, first/last stop, transfers, the stop counts they use) with each measured value
     * just on either side of the numbers they use. A chain without triggers isn't judged here.
     */
    fun canEverHold(steps: List<AutomationStep>): Boolean {
        val triggers = steps.takeWhile { it.kind != StepKind.ACTION }.filter { it.kind == StepKind.TRIGGER }
        if (triggers.isEmpty()) return true
        fun values(type: TriggerType) = triggers.filter { triggerType(it) == type }
            .mapNotNull { it.params[AutomationBlocks.PARAM_VALUE]?.toIntOrNull() }

        val stations = triggers.filter { triggerType(it) == TriggerType.AT_STATION }
            .mapNotNull { it.params[AutomationBlocks.PARAM_STOP_ID] }.distinct() + OTHER_STOP
        // "Every 2 Ve every 3" meets at 6: the common multiple too
        val everyN = values(TriggerType.EVERY_N_STATIONS).filter { it > 0 }
        val passed = (everyN + 1 + everyN.fold(1) { a, b -> a / gcd(a, b) * b }).distinct()
        val left = (values(TriggerType.STOPS_LEFT) + 0 + UNCOUNTED).distinct()
        val events = mutableListOf<TripEvent>(TripEvent.None, TripEvent.Boarded, TripEvent.WrongDirection)
        for (stop in stations) for (n in passed) for (l in left) for (city in listOf(false, true)) for (transfer in listOf(false, true)) {
            // The last stop of the journey, the end of a leg with a transfer next, or a stop on the way
            val ends = if (l == 0) listOf(true to false, false to true) else listOf(false to false)
            for ((final, planned) in ends) events += TripEvent.Arrived(stop, n, final, city, l, transfer, planned)
        }

        fun around(numbers: List<Int>) = numbers.flatMap { listOf(it - 1, it, it + 1) }.distinct()
        val distances = listOf<Float?>(null) + around(values(TriggerType.DISTANCE_TO_DESTINATION)).map { it.toFloat() } + 0f
        val speeds = listOf<Float?>(null, 0f) + around(values(TriggerType.SPEED_ABOVE)).map { it.toFloat() }
        val still = listOf<Long?>(null, 0L) + around(values(TriggerType.IMMOBILE_SECONDS)).map { it.toLong() }
        val noFix = listOf<Long?>(0L) + around(values(TriggerType.SIGNAL_LOST)).map { it.toLong() }
        val clocks = listOf("") + triggers.filter { triggerType(it) == TriggerType.SPECIFIC_TIME_IN_JOURNEY }
            .mapNotNull { it.params[AutomationBlocks.PARAM_TIME] }.distinct()

        for (event in events) for (d in distances) for (s in speeds) for (st in still) for (nf in noFix) for (c in clocks) {
            if (triggersHold(steps, TripMoment(event, d, s, st, c, nf))) return true
        }
        return false
    }

    /**
     * Where a logic error is ([canEverHold] false), as indices into [steps], for the editor to mark
     * (user, 2026-11-01: "there might be 50 items in an automation"). First the triggers whose
     * removal alone makes the rest possible: usually both sides of a clash, like two stations
     * joined by Ve. When no single one does, the trigger from which every longer start of the
     * chain stays impossible (connectors read left to right). Empty when there is no error.
     */
    fun conflictingTriggers(steps: List<AutomationStep>): List<Int> {
        val chain = steps.takeWhile { it.kind != StepKind.ACTION }
        if (canEverHold(chain)) return emptyList()
        val triggers = chain.indices.filter { chain[it].kind == StepKind.TRIGGER }

        // A trigger leaves with the connector that joins it (the one before it, or after the first)
        fun without(i: Int): List<AutomationStep> {
            val joint = if (chain.getOrNull(i - 1)?.kind == StepKind.LOGIC) i - 1
            else if (chain.getOrNull(i + 1)?.kind == StepKind.LOGIC) i + 1 else null
            return chain.filterIndexed { j, _ -> j != i && j != joint }
        }
        val single = triggers.filter { canEverHold(without(it)) }
        if (single.isNotEmpty()) return single

        val possible = triggers.map { canEverHold(chain.subList(0, it + 1)) }
        return listOfNotNull(triggers.getOrNull(possible.lastIndexOf(true) + 1))
    }

    private const val OTHER_STOP = "__other__"
    private const val UNCOUNTED = 99

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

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
            TriggerType.STOPS_LEFT -> arrived != null && value != null && arrived.stopsLeft == value
            TriggerType.SIGNAL_LOST -> value != null && m.noFixForSeconds?.let { it >= value } == true
            TriggerType.AT_TRANSFER -> arrived?.isTransfer == true
            TriggerType.PLANNED_TRANSFER -> arrived?.isPlannedTransfer == true
            null -> false
        }
    }
}
