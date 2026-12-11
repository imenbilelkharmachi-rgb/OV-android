package com.ovigest.feature.flock

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.PedigreeLink
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class FlockAnalyticsTest {

    private fun animal(
        id: String,
        code: String = id,
        lotId: String? = null,
        lifeStatus: LifeStatus = LifeStatus.ALIVE,
        sex: Sex = Sex.FEMALE,
        birth: LocalDate? = null,
        deleted: Boolean = false,
    ) = Animal(
        id = id, internalCode = code, sex = sex, birthDate = birth, lifeStatus = lifeStatus,
        lotId = lotId, createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        deletedAt = if (deleted) Instant.EPOCH else null,
    )

    private fun lot(id: String, capacity: Int? = null) =
        Lot(id = id, name = id, capacity = capacity, createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH)

    // ---- Occupation des lots ----

    @Test
    fun occupancy_countsAliveSeparatelyFromAssigned() {
        val animals = listOf(
            animal("a1", lotId = "L1"),
            animal("a2", lotId = "L1", lifeStatus = LifeStatus.SOLD),
            animal("a3", lotId = "L1", lifeStatus = LifeStatus.DEAD),
            animal("a4", lotId = "L2"),
        )
        val result = FlockAnalytics.lotOccupancies(listOf(lot("L1", 10), lot("L2")), animals)
        assertEquals(3, result[0].assigned)
        assertEquals(1, result[0].alive)
        assertEquals(1, result[1].alive)
    }

    @Test
    fun occupancy_percentAndFlags() {
        val lots = listOf(lot("A", 20), lot("B", 20), lot("C", 20))
        val animals = (1..12).map { animal("a$it", lotId = "A") } +
            (1..18).map { animal("b$it", lotId = "B") } +
            (1..21).map { animal("c$it", lotId = "C") }
        val result = FlockAnalytics.lotOccupancies(lots, animals)
        assertEquals(60.0, result[0].occupancyPercent!!, 1e-9)
        assertFalse(result[0].nearCapacity)
        assertFalse(result[0].overCapacity)
        assertEquals(90.0, result[1].occupancyPercent!!, 1e-9)
        assertTrue(result[1].nearCapacity)
        assertFalse(result[1].overCapacity)
        assertEquals(105.0, result[2].occupancyPercent!!, 1e-9)
        assertTrue(result[2].overCapacity)
        assertFalse(result[2].nearCapacity)
    }

    @Test
    fun occupancy_noCapacityOrNullPercent() {
        val result = FlockAnalytics.lotOccupancies(
            listOf(lot("A", null), lot("B", 0)),
            listOf(animal("a1", lotId = "A"), animal("b1", lotId = "B")),
        )
        assertNull(result[0].occupancyPercent)
        assertNull(result[1].occupancyPercent)
        assertFalse(result[0].overCapacity)
        assertFalse(result[1].nearCapacity)
    }

    @Test
    fun occupancy_excludesDeletedAndCountsSexAmongAlive() {
        val animals = listOf(
            animal("a1", lotId = "L", sex = Sex.FEMALE),
            animal("a2", lotId = "L", sex = Sex.MALE),
            animal("a3", lotId = "L", sex = Sex.MALE, lifeStatus = LifeStatus.SOLD),
            animal("a4", lotId = "L", deleted = true),
        )
        val result = FlockAnalytics.lotOccupancies(listOf(lot("L", 5)), animals)
        assertEquals(3, result[0].assigned)
        assertEquals(2, result[0].alive)
        assertEquals(1, result[0].females)
        assertEquals(1, result[0].males)
    }

    @Test
    fun unassignedAlive_countsOnlyAliveWithoutLot() {
        val animals = listOf(
            animal("a1"),
            animal("a2", lotId = "L"),
            animal("a3", lifeStatus = LifeStatus.SOLD),
            animal("a4", deleted = true),
        )
        assertEquals(1, FlockAnalytics.unassignedAlive(animals))
    }

    // ---- Synthèse de liste ----

    @Test
    fun listSummary_countsVisibleScope() {
        val animals = listOf(
            animal("a1", sex = Sex.FEMALE),
            animal("a2", sex = Sex.MALE),
            animal("a3", sex = Sex.FEMALE, lifeStatus = LifeStatus.SOLD),
            animal("a4", deleted = true),
        )
        val summary = FlockAnalytics.listSummary(animals)
        assertEquals(3, summary.total)
        assertEquals(2, summary.alive)
        assertEquals(1, summary.females)
        assertEquals(1, summary.males)
    }

    // ---- Descendants ----

    @Test
    fun progeny_viaMotherAndFather_sortedByBirthDescThenCode() {
        val links = listOf(
            PedigreeLink("ewe", "EWE", null, null),
            PedigreeLink("c1", "C1", "ewe", null),
            PedigreeLink("c2", "C2", null, "ewe"),
            PedigreeLink("c3", "C3", "ewe", "ewe"),
            PedigreeLink("other", "OTHER", "x", "y"),
        )
        val animals = listOf(
            animal("c1", "C1", birth = LocalDate.of(2024, 1, 1)),
            animal("c2", "C2", birth = LocalDate.of(2025, 1, 1)),
            animal("c3", "C3", birth = null),
        )
        val result = FlockAnalytics.progeny("ewe", links, animals)
        assertEquals(listOf("c2", "c1", "c3"), result.map { it.id })
        assertTrue(result.first { it.id == "c1" }.viaMother)
        assertFalse(result.first { it.id == "c1" }.viaFather)
        assertTrue(result.first { it.id == "c3" }.viaMother)
        assertTrue(result.first { it.id == "c3" }.viaFather)
    }

    @Test
    fun progeny_deletedChildKeptWithCodeOnly_selfExcluded() {
        val links = listOf(
            PedigreeLink("m", "M", "m", null), // auto-référence défensive : exclue
            PedigreeLink("dead", "DEAD", "m", null),
        )
        val animals = listOf(animal("dead", "DEAD", deleted = true))
        val result = FlockAnalytics.progeny("m", links, animals)
        assertEquals(1, result.size)
        assertEquals("DEAD", result[0].code)
        assertNull(result[0].sex)
        assertNull(result[0].lifeStatus)
    }

    // ---- Âge calendaire ----

    @Test
    fun ageParts_exactCalendarPeriod() {
        val parts = FlockAnalytics.ageParts(LocalDate.of(2020, 1, 15), LocalDate.of(2023, 3, 20))!!
        assertEquals(3, parts.years)
        assertEquals(2, parts.months)
        assertEquals(5, parts.days)
    }

    @Test
    fun ageParts_unknownOrFutureBirthReturnsNull() {
        assertNull(FlockAnalytics.ageParts(null, LocalDate.of(2026, 1, 1)))
        assertNull(FlockAnalytics.ageParts(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 1)))
    }

    @Test
    fun ageParts_sameDayIsZero() {
        val parts = FlockAnalytics.ageParts(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1))!!
        assertEquals(0, parts.years)
        assertEquals(0, parts.months)
        assertEquals(0, parts.days)
    }
}