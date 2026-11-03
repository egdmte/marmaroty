package com.avtgelt.marmaroty

import com.avtgelt.marmaroty.data.automation.AutomationEvaluator
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.data.automation.AutomationStep
import com.avtgelt.marmaroty.data.automation.AutomationText
import com.avtgelt.marmaroty.data.automation.StepKind
import com.avtgelt.marmaroty.data.automation.TripEvent
import com.avtgelt.marmaroty.data.automation.TripMoment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationEvaluatorTest {

    private fun trigger(type: String, vararg params: Pair<String, String>) = AutomationStep(StepKind.TRIGGER, type, mapOf(*params))
    private fun logic(type: String) = AutomationStep(StepKind.LOGIC, type)
    private fun action(type: String) = AutomationStep(StepKind.ACTION, type)
    private fun arrived(stopId: String, passed: Int = 1, final: Boolean = false, city: Boolean = false) =
        TripMoment(event = TripEvent.Arrived(stopId, passed, final, city))

    private val atSirkeci = trigger("AT_STATION", "stopId" to "TR_IST_MRM_SIR", "lineId" to "marmaray_halkali_gebze")
    private val alarm = action("EXTRA_ALARM_CONTINUE")

    @Test fun atStationFiresOnlyOnThatArrival() {
        val rule = listOf(atSirkeci, alarm)
        assertTrue(AutomationEvaluator.triggersHold(rule, arrived("TR_IST_MRM_SIR")))
        assertFalse(AutomationEvaluator.triggersHold(rule, arrived("TR_IST_MRM_YEN")))
        assertFalse(AutomationEvaluator.triggersHold(rule, TripMoment()))
    }

    @Test fun everyNStations() {
        val rule = listOf(trigger("EVERY_N_STATIONS", "value" to "3"), alarm)
        assertEquals(listOf(3, 6), (1..7).filter { AutomationEvaluator.triggersHold(rule, arrived("X", it)) })
    }

    @Test fun exitBoardingWrongDirectionCity() {
        assertTrue(AutomationEvaluator.triggersHold(listOf(trigger("ON_EXIT"), alarm), arrived("X", 5, final = true)))
        assertFalse(AutomationEvaluator.triggersHold(listOf(trigger("ON_EXIT"), alarm), arrived("X", 5)))
        assertTrue(AutomationEvaluator.triggersHold(listOf(trigger("ON_BOARDING"), alarm), TripMoment(TripEvent.Boarded)))
        assertTrue(AutomationEvaluator.triggersHold(listOf(trigger("WRONG_DIRECTION"), alarm), TripMoment(TripEvent.WrongDirection)))
        assertTrue(AutomationEvaluator.triggersHold(listOf(trigger("CITY_CHANGE"), alarm), arrived("X", city = true)))
    }

    @Test fun measuredTriggersNeedAFix() {
        val near = listOf(trigger("DISTANCE_TO_DESTINATION", "value" to "500"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(near, TripMoment(distanceToFinalMeters = 450f)))
        assertFalse(AutomationEvaluator.triggersHold(near, TripMoment(distanceToFinalMeters = 900f)))
        assertFalse(AutomationEvaluator.triggersHold(near, TripMoment()))
        val fast = listOf(trigger("SPEED_ABOVE", "value" to "80"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(fast, TripMoment(speedKmh = 95f)))
        assertFalse(AutomationEvaluator.triggersHold(fast, TripMoment(speedKmh = 80f)))
        val still = listOf(trigger("IMMOBILE_SECONDS", "value" to "60"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(still, TripMoment(stillForSeconds = 61)))
        assertFalse(AutomationEvaluator.triggersHold(still, TripMoment()))
        val time = listOf(trigger("SPECIFIC_TIME_IN_JOURNEY", "time" to "08:15"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(time, TripMoment(clock = "08:15")))
        assertFalse(AutomationEvaluator.triggersHold(time, TripMoment(clock = "08:16")))
    }

    @Test fun connectorsReadLeftToRight() {
        val fast = trigger("SPEED_ABOVE", "value" to "80")
        val and = listOf(atSirkeci, logic("AND"), fast, alarm)
        assertTrue(AutomationEvaluator.triggersHold(and, arrived("TR_IST_MRM_SIR").copy(speedKmh = 90f)))
        assertFalse(AutomationEvaluator.triggersHold(and, arrived("TR_IST_MRM_SIR").copy(speedKmh = 20f)))

        val or = listOf(atSirkeci, logic("OR"), fast, alarm)
        assertTrue(AutomationEvaluator.triggersHold(or, TripMoment(speedKmh = 90f)))

        val not = listOf(atSirkeci, logic("NOT"), fast, alarm)
        assertTrue(AutomationEvaluator.triggersHold(not, arrived("TR_IST_MRM_SIR").copy(speedKmh = 20f)))
        assertFalse(AutomationEvaluator.triggersHold(not, arrived("TR_IST_MRM_SIR").copy(speedKmh = 90f)))

        // (Sirkeci or fast) and exit
        val mixed = listOf(atSirkeci, logic("OR"), fast, logic("AND"), trigger("ON_EXIT"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(mixed, TripMoment(TripEvent.Arrived("Y", 4, true, false), speedKmh = 90f)))
        assertFalse(AutomationEvaluator.triggersHold(mixed, TripMoment(speedKmh = 90f)))
    }

    @Test fun actionsAfterTheTriggers() {
        val rule = listOf(atSirkeci, alarm, logic("AND"), action("HTTP_WEBHOOK"))
        assertEquals(listOf("EXTRA_ALARM_CONTINUE", "HTTP_WEBHOOK"), AutomationEvaluator.actions(rule).map { it.type })
    }

    @Test fun provinces() {
        assertEquals("IST", AutomationEvaluator.provinceOf("TR_IST_MRM_TUZ"))
        assertEquals("KOC", AutomationEvaluator.provinceOf("TR_IST_MRM_CAY"))
        assertEquals("KOC", AutomationEvaluator.provinceOf("TR_KOC_IZM"))
        assertEquals("ANK", AutomationEvaluator.provinceOf("TR_ANK_YHT_GAR"))
    }

    @Test fun canFireOnTheRoute() {
        val route = listOf("TR_IST_MRM_HAL", "TR_IST_MRM_MUS", "TR_IST_MRM_SIR")
        assertTrue(AutomationEvaluator.canFireOn(listOf(atSirkeci, alarm), route))
        // The start station is never arrived at
        assertFalse(AutomationEvaluator.canFireOn(listOf(atSirkeci, alarm), route.reversed()))
        assertFalse(AutomationEvaluator.canFireOn(listOf(trigger("CITY_CHANGE"), alarm), route))
        assertTrue(AutomationEvaluator.canFireOn(listOf(trigger("CITY_CHANGE"), alarm), listOf("TR_IST_MRM_TUZ", "TR_IST_MRM_CAY")))
        val elsewhere = trigger("AT_STATION", "stopId" to "TR_ANK_A1_KIZ")
        assertTrue(AutomationEvaluator.canFireOn(listOf(elsewhere, logic("OR"), trigger("ON_EXIT"), alarm), route))
        assertFalse(AutomationEvaluator.canFireOn(listOf(elsewhere, logic("AND"), trigger("ON_EXIT"), alarm), route))
        assertFalse(AutomationEvaluator.canFireOn(listOf(trigger("EVERY_N_STATIONS", "value" to "5"), alarm), route))
    }

    @Test fun stopsLeftSignalAndTransfer() {
        val twoLeft = listOf(trigger("STOPS_LEFT", "value" to "2"), alarm)
        fun at(left: Int, transfer: Boolean = false) = TripMoment(event = TripEvent.Arrived("X", 1, left == 0, false, left, transfer))
        assertTrue(AutomationEvaluator.triggersHold(twoLeft, at(2)))
        assertFalse(AutomationEvaluator.triggersHold(twoLeft, at(3)))
        assertFalse(AutomationEvaluator.triggersHold(twoLeft, TripMoment()))

        val signal = listOf(trigger("SIGNAL_LOST", "value" to "60"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(signal, TripMoment(noFixForSeconds = 75)))
        assertFalse(AutomationEvaluator.triggersHold(signal, TripMoment(noFixForSeconds = 20)))

        val transfer = listOf(trigger("AT_TRANSFER"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(transfer, at(4, transfer = true)))
        assertFalse(AutomationEvaluator.triggersHold(transfer, at(4)))
    }

    @Test fun newTriggersOnTheRoute() {
        val route = listOf("TR_IST_MRM_HAL", "TR_IST_MRM_MUS", "TR_IST_MRM_KUC", "TR_IST_MRM_FLO")
        // 3 arrivals leave 2, 1 and 0 stops
        assertTrue(AutomationEvaluator.canFireOn(listOf(trigger("STOPS_LEFT", "value" to "2"), alarm), route))
        assertFalse(AutomationEvaluator.canFireOn(listOf(trigger("STOPS_LEFT", "value" to "3"), alarm), route))
        val transfer = listOf(trigger("AT_TRANSFER"), alarm)
        assertTrue(AutomationEvaluator.canFireOn(transfer, route, setOf("TR_IST_MRM_KUC")))
        // The start station is never arrived at
        assertFalse(AutomationEvaluator.canFireOn(transfer, route, setOf("TR_IST_MRM_HAL")))
        assertTrue(AutomationEvaluator.canFireOn(transfer, route))
    }

    @Test fun plannedTransferAndLegs() {
        val planned = listOf(trigger("PLANNED_TRANSFER"), alarm)
        assertTrue(AutomationEvaluator.triggersHold(planned, TripMoment(event = TripEvent.Arrived("X", 3, false, false, 0, true, isPlannedTransfer = true))))
        assertFalse(AutomationEvaluator.triggersHold(planned, arrived("X", 3, final = true)))
        // "İnerken" waits for the journey's end, not the transfer
        assertFalse(AutomationEvaluator.triggersHold(listOf(trigger("ON_EXIT"), alarm),
            TripMoment(event = TripEvent.Arrived("X", 3, false, false, 0, true, isPlannedTransfer = true))))

        val marmaray = listOf("TR_IST_MRM_HAL", "TR_IST_MRM_MUS", "TR_IST_MRM_SIR")
        val other = listOf("A", "B")
        assertTrue(AutomationEvaluator.canFireOn(planned, marmaray, endsInTransfer = true))
        assertFalse(AutomationEvaluator.canFireOn(planned, marmaray, endsInTransfer = false))

        // Reported only when no leg can fire it
        val atSirkeci = AutomationRule(name = "sirkeci", steps = listOf(atSirkeci, alarm))
        val legs = listOf(
            AutomationEvaluator.Leg(other, null, endsInTransfer = true),
            AutomationEvaluator.Leg(marmaray, null, endsInTransfer = false)
        )
        assertTrue(AutomationEvaluator.unsupportedOn(listOf(atSirkeci), legs).isEmpty())
        assertEquals(listOf("sirkeci"), AutomationEvaluator.unsupportedOn(listOf(atSirkeci), legs.take(1)).map { it.name })
        val plannedRule = AutomationRule(name = "planned", steps = planned)
        assertTrue(AutomationEvaluator.unsupportedOn(listOf(plannedRule), legs).isEmpty())
        assertEquals(1, AutomationEvaluator.unsupportedOn(listOf(plannedRule), legs.drop(1)).size)
    }

    @Test fun logicErrors() {
        val atYenikapi = trigger("AT_STATION", "stopId" to "TR_IST_MRM_YKP")
        fun ok(vararg steps: AutomationStep) = AutomationEvaluator.canEverHold(steps.toList() + alarm)
        // Never true together
        assertFalse(ok(atSirkeci, logic("AND"), atYenikapi))
        assertFalse(ok(trigger("ON_BOARDING"), logic("AND"), trigger("ON_EXIT")))
        assertFalse(ok(trigger("STOPS_LEFT", "value" to "2"), logic("AND"), trigger("ON_EXIT")))
        assertFalse(ok(atSirkeci, logic("NOT"), atSirkeci))
        assertFalse(ok(trigger("SPEED_ABOVE", "value" to "80"), logic("AND"), trigger("IMMOBILE_SECONDS", "value" to "60"),
            logic("AND"), trigger("WRONG_DIRECTION"), logic("AND"), trigger("ON_EXIT")))
        // Can happen
        assertTrue(ok(atSirkeci, logic("OR"), atYenikapi))
        assertTrue(ok(atSirkeci))
        assertTrue(ok(atSirkeci, logic("AND"), atSirkeci))
        assertTrue(ok(atSirkeci, logic("AND"), trigger("ON_EXIT")))
        assertTrue(ok(atSirkeci, logic("AND"), trigger("AT_TRANSFER")))
        assertTrue(ok(trigger("ON_BOARDING"), logic("AND"), trigger("SPEED_ABOVE", "value" to "40")))
        assertTrue(ok(trigger("EVERY_N_STATIONS", "value" to "2"), logic("AND"), trigger("EVERY_N_STATIONS", "value" to "3")))
        assertTrue(ok(trigger("DISTANCE_TO_DESTINATION", "value" to "500"), logic("NOT"), trigger("DISTANCE_TO_DESTINATION", "value" to "200")))
        assertTrue(ok(trigger("PLANNED_TRANSFER"), logic("AND"), trigger("STOPS_LEFT", "value" to "0")))
    }

    @Test fun whereTheLogicErrorIs() {
        val atYenikapi = trigger("AT_STATION", "stopId" to "TR_IST_MRM_YKP")
        fun where(vararg steps: AutomationStep) = AutomationEvaluator.conflictingTriggers(steps.toList() + alarm)
        // No error: nothing marked
        assertEquals(emptyList<Int>(), where(atSirkeci, logic("OR"), atYenikapi))
        // A clash: both sides
        assertEquals(listOf(0, 2), where(atSirkeci, logic("AND"), atYenikapi))
        // The clash among fine triggers: only its two sides, not the moving-train one
        assertEquals(listOf(2, 4), where(trigger("SPEED_ABOVE", "value" to "40"), logic("AND"), trigger("ON_BOARDING"),
            logic("AND"), trigger("ON_EXIT")))
        // Three stations joined by Ve: no single removal helps; it breaks at the second
        assertEquals(listOf(2), where(atSirkeci, logic("AND"), atYenikapi, logic("AND"),
            trigger("AT_STATION", "stopId" to "TR_IST_MRM_USK")))
        // "X Değilse X": either side alone is fine, so both are marked
        assertEquals(listOf(0, 2), where(atSirkeci, logic("NOT"), atSirkeci))
        // Actions after the triggers don't count
        assertEquals(listOf(0, 2), where(atSirkeci, logic("AND"), atYenikapi, logic("AND"), action("STOPWATCH")))
    }

    @Test fun placeholdersInText() {
        val values = AutomationText.Values(stopsLeft = 3, station = "Yenikapı", destination = "Gebze", time = "08:15")
        assertEquals("3 durak kaldı, şu an Yenikapı", AutomationText.fill("{kalan_durak} durak kaldı, şu an {istasyon}", values))
        assertEquals("Gebze at 08:15", AutomationText.fill("{destination} at {time}", values))
        assertEquals("{yanlis} kalsın", AutomationText.fill("{yanlis} kalsın", values))
        assertEquals("""{"left":3}""", AutomationText.fill("""{"left":{stops_left}}""", values))
    }

    @Test fun unsupportedRulesForThePanel() {
        val route = listOf("TR_IST_MRM_HAL", "TR_IST_MRM_MUS", "TR_IST_MRM_SIR")
        val fits = AutomationRule(name = "fits", steps = listOf(atSirkeci, alarm))
        val elsewhere = AutomationRule(name = "elsewhere", steps = listOf(trigger("AT_STATION", "stopId" to "TR_ANK_A1_KIZ"), alarm))
        val muted = elsewhere.copy(id = "muted", reportUnsupported = false)
        val off = elsewhere.copy(id = "off", isEnabled = false)
        val unfinished = AutomationRule(name = "unfinished", steps = listOf(trigger("AT_STATION")))
        val result = AutomationEvaluator.unsupportedOn(listOf(fits, elsewhere, muted, off, unfinished), route)
        assertEquals(listOf("elsewhere"), result.map { it.name })
    }
}
