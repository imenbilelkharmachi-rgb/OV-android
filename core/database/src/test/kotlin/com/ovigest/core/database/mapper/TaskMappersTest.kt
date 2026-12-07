package com.ovigest.core.database.mapper

import com.ovigest.core.domain.model.Hemisphere
import com.ovigest.core.domain.model.SeasonAnchor
import com.ovigest.core.domain.model.TaskRecurrence
import com.ovigest.core.domain.model.TaskStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Round-trip du contrat de synchronisation (JSON) + tolérance aux versions futures. */
class TaskMappersTest {

    @Test fun recurrence_roundTrip_allVariants() {
        val variants = listOf(
            TaskRecurrence.Daily,
            TaskRecurrence.Weekly(setOf(1, 3, 7)),
            TaskRecurrence.Monthly(31),
            TaskRecurrence.EveryNMonths(3, 2, 10),
            TaskRecurrence.EveryNMonths(6, 3, 20),
            TaskRecurrence.Yearly(2, 29),
            TaskRecurrence.Seasonal(SeasonAnchor.EID_AL_ADHA, -60, Hemisphere.SOUTH),
            TaskRecurrence.Once(20_000L),
        )
        variants.forEach { assertEquals(it, recurrenceFromJson(it.toJson())) }
    }

    @Test fun unknownRecurrenceType_fallsBackToDaily_withoutCrash() {
        assertEquals(TaskRecurrence.Daily, recurrenceFromJson("""{"type":"future_variant","x":1}"""))
        assertEquals(TaskRecurrence.Daily, recurrenceFromJson("not-json"))
    }

    @Test fun steps_roundTrip_preservesIdsAndOrder() {
        val steps = listOf(TaskStep("ta.cat.water.s1", "Nettoyer"), TaskStep("x", "مرحلة"))
        assertEquals(steps, stepsFromJson(stepsToJson(steps)))
    }

    @Test fun doneStepIds_roundTrip_andToleratesCorruption() {
        val ids = setOf("a.s1", "a.s2")
        assertEquals(ids, idsFromJson(idsToJson(ids)))
        assertTrue(idsFromJson("###").isEmpty())
    }

    @Test fun hemisphere_defaultIsNorth() {
        assertEquals(Hemisphere.NORTH, hemisphereOrDefault("INVALID"))
        assertEquals(Hemisphere.SOUTH, hemisphereOrDefault("SOUTH"))
    }
}