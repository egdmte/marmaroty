package com.avtgelt.marmaroty

import com.avtgelt.marmaroty.data.automation.AutomationEvaluator
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.data.automation.AutomationStep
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
