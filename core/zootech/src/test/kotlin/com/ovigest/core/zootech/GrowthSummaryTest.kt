package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Tests JVM de la synthèse de croissance (LOT 1). Exécution : ./gradlew :core:zootech:test */
class GrowthSummaryTest {

    private fun point(date: LocalDate, kg: Double) = WeightPoint(date, kg)

    @Test
    fun empty_returnsEmptySummary() {
        assertEquals(GrowthSummary(), GrowthMetrics.summarize(emptyList()))
    }

    @Test
    fun singlePoint_latestOnly() {
        val s = GrowthMetrics.summarize(listOf(point(LocalDate.of(2026, 1, 1), 20.0)))
        assertEquals(20.0, s.latestWeightKg!!, 1e-9)
        assertNull(s.overallGmqKgPerDay)
        assertNull(s.recentGmqKgPerDay)
        assertNull(s.commercialDate)
    }

    @Test
    fun twoPoints_nominal() {
        val s = GrowthMetrics.summarize(
            listOf(point(LocalDate.of(2026, 1, 1), 20.0), point(LocalDate.of(2026, 1, 21), 30.0)),
        )
        assertEquals(30.0, s.latestWeightKg!!, 1e-9)
        assertEquals(0.5, s.overallGmqKgPerDay!!, 1e-9)
        assertEquals(0.5, s.recentGmqKgPerDay!!, 1e-9)
        // GMQ 0,5 kg/j ; reste 15 kg → 30 jours après le 21/01 → 20/02/2026.
        assertEquals(LocalDate.of(2026, 2, 20), s.commercialDate)
    }

    @Test
    fun sameDayDuplicates_lastKept_noGmq() {
        val d = LocalDate.of(2026, 1, 1)
        val s = GrowthMetrics.summarize(listOf(point(d, 20.0), point(d, 22.0)))
        assertEquals(22.0, s.latestWeightKg!!, 1e-9)
        assertNull(s.overallGmqKgPerDay)
        assertNull(s.recentGmqKgPerDay)
        assertNull(s.commercialDate)
    }

    @Test
    fun weightLoss_recentNegativeIsValid() {
        val s = GrowthMetrics.summarize(
            listOf(point(LocalDate.of(2026, 1, 1), 30.0), point(LocalDate.of(2026, 1, 11), 28.0)),
        )
        assertEquals(-0.2, s.recentGmqKgPerDay!!, 1e-9)
        assertNull(s.commercialDate) // GMQ ≤ 0 → pas de prévision inventée
    }

    @Test
    fun invalidWeights_ignored() {
        val s = GrowthMetrics.summarize(
            listOf(point(LocalDate.of(2026, 1, 1), 0.0), point(LocalDate.of(2026, 1, 5), 25.0)),
        )
        assertEquals(25.0, s.latestWeightKg!!, 1e-9)
        assertNull(s.overallGmqKgPerDay)
    }

    @Test
    fun toWeightPoint_preservesValueKind() {
        fun weighing(kind: WeightKind) = Weighing(
            id = "w", animalId = "a", weighingDate = LocalDate.of(2026, 1, 1),
            weightKg = 20.0, kind = kind, createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        )
        assertEquals(ValueKind.MEASURED, weighing(WeightKind.MEASURED).toWeightPoint().kind)
        assertEquals(ValueKind.ESTIMATED, weighing(WeightKind.ESTIMATED).toWeightPoint().kind)
        assertEquals(ValueKind.CALCULATED, weighing(WeightKind.CALCULATED).toWeightPoint().kind)
    }
}