package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * LOT 1 — exactitude des indicateurs de structure du cheptel.
 * Exécution : ./gradlew :core:zootech:test
 */
class FlockMetricsTest {

    private val today: LocalDate = LocalDate.of(2026, 11, 29)

    private fun animal(
        id: String,
        sex: Sex = Sex.FEMALE,
        category: AnimalCategory = AnimalCategory.BREEDING_EWE,
        status: LifeStatus = LifeStatus.ALIVE,
        breedId: String? = "B1",
        birth: LocalDate? = null,
        deleted: Boolean = false,
    ) = Animal(
        id = id, internalCode = id, sex = sex, category = category, lifeStatus = status,
        breedId = breedId, birthDate = birth,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        deletedAt = if (deleted) Instant.EPOCH else null,
    )

    // ---- Âge ----

    @Test fun ageDays_nominal() {
        val result = FlockMetrics.ageDays(LocalDate.of(2026, 9, 30), today)
        assertTrue(result is ZootechResult.Calculated)
        assertEquals(60, (result as ZootechResult.Calculated).value)
        assertEquals(Units.DAYS, result.unit)
    }

    @Test fun ageDays_sameDay_zero() {
        assertEquals(0, FlockMetrics.ageDays(today, today).valueOrNull())
    }

    @Test fun ageDays_future_negativeInterval() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL),
            FlockMetrics.ageDays(today.plusDays(1), today),
        )
    }

    @Test fun ageClass_boundaries_areExact() {
        val cases = listOf(
            0 to AgeClass.SUCKLING, 90 to AgeClass.SUCKLING,
            91 to AgeClass.WEANED, 180 to AgeClass.WEANED,
            181 to AgeClass.HOGGET, 365 to AgeClass.HOGGET,
            366 to AgeClass.YEARLING, 730 to AgeClass.YEARLING,
            731 to AgeClass.ADULT, 2190 to AgeClass.ADULT,
            2191 to AgeClass.AGED, 4000 to AgeClass.AGED,
        )
        cases.forEach { (days, expected) ->
            assertEquals("borne $days jours", expected, FlockMetrics.ageClass(today.minusDays(days.toLong()), today))
        }
    }

    @Test fun ageClass_nullOrFuture_isUnknown() {
        assertNull(FlockMetrics.ageClass(null, today))
        assertNull(FlockMetrics.ageClass(today.plusDays(1), today))
    }

    // ---- Parts ----

    @Test fun share_nominal() {
        val result = FlockMetrics.sharePercent(25, 100)
        assertEquals(25.0, result.valueOrNull()!!, 1e-9)
        assertEquals(Units.PERCENT, (result as ZootechResult.Calculated).unit)
    }

    @Test fun share_zeroTotal_zeroDenominator() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.ZERO_DENOMINATOR), FlockMetrics.sharePercent(0, 0))
    }

    @Test fun share_invalidInputs() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), FlockMetrics.sharePercent(5, 3))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), FlockMetrics.sharePercent(-1, 10))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), FlockMetrics.sharePercent(1, -1))
    }

    @Test fun share_zeroPart_isValidZero() {
        assertEquals(0.0, FlockMetrics.sharePercent(0, 10).valueOrNull()!!, 1e-9)
    }

    // ---- Âge moyen ----

    @Test fun meanAge_ignoresNullAndFuture() {
        val result = FlockMetrics.meanAgeDays(
            listOf(today.minusDays(100), today.minusDays(200), null, today.plusDays(5)), today,
        )
        assertEquals(150.0, result.valueOrNull()!!, 1e-9)
    }

    @Test fun meanAge_insufficient() {
        assertEquals(ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA), FlockMetrics.meanAgeDays(emptyList(), today))
        assertEquals(ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA), FlockMetrics.meanAgeDays(listOf(null), today))
    }

    @Test fun daysToYears_julianYear() {
        assertEquals(2.0, FlockMetrics.daysToYears(730.5), 1e-9)
    }

    // ---- Synthèse ----

    @Test fun summarize_empty_isAllZero_noCrash() {
        val s = FlockMetrics.summarize(emptyList(), today)
        assertEquals(0, s.total)
        assertEquals(0, s.alive)
        assertTrue(s.byBreed.isEmpty())
        assertNull(s.meanAgeDays)
        assertEquals(0, s.ageSampleSize)
    }

    private fun mixedFixture(): List<Animal> = listOf(
        animal("a1", sex = Sex.FEMALE, category = AnimalCategory.BREEDING_EWE, breedId = "B1", birth = today.minusDays(800)),
        animal("a2", sex = Sex.MALE, category = AnimalCategory.RAM, breedId = "B1", birth = today.minusDays(400)),
        animal("a3", sex = Sex.FEMALE, category = AnimalCategory.EWE_LAMB, breedId = "B2", birth = today.minusDays(100)),
        animal("a4", sex = Sex.UNKNOWN, category = AnimalCategory.LAMB, status = LifeStatus.SOLD, breedId = null, birth = null),
        animal("a5", sex = Sex.FEMALE, category = AnimalCategory.BREEDING_EWE, status = LifeStatus.DEAD, breedId = "B1", birth = today.minusDays(3000)),
        animal("a6", deleted = true), // supprimé logiquement : JAMAIS compté
    )

    @Test fun summarize_counts_areExact() {
        val s = FlockMetrics.summarize(mixedFixture(), today)
        assertEquals(5, s.total)
        assertEquals(3, s.alive)
        assertEquals(3, s.bySex[Sex.FEMALE])
        assertEquals(1, s.bySex[Sex.MALE])
        assertEquals(1, s.bySex[Sex.UNKNOWN])
        assertEquals(3, s.byStatus[LifeStatus.ALIVE])
        assertEquals(1, s.byStatus[LifeStatus.SOLD])
        assertEquals(1, s.byStatus[LifeStatus.DEAD])
        assertEquals(1, s.byAgeClass[AgeClass.ADULT])
        assertEquals(1, s.byAgeClass[AgeClass.YEARLING])
        assertEquals(1, s.byAgeClass[AgeClass.WEANED])
        assertEquals(1, s.byAgeClass[AgeClass.AGED])
        assertEquals(1, s.unknownAgeCount)
        // Âge moyen sur les 4 dates valides : (800+400+100+3000)/4 = 1075.
        assertEquals(1075.0, s.meanAgeDays!!, 1e-9)
        assertEquals(4, s.ageSampleSize)
        // Reproducteurs comptés parmi les VIVANTS (a5 morte exclue).
        assertEquals(1, s.breedingEwes)
        assertEquals(1, s.rams)
    }

    @Test fun summarize_breedGroups_exactAndOrdered_unknownLast() {
        val s = FlockMetrics.summarize(mixedFixture(), today)
        assertEquals(listOf("B1", "B2", null), s.byBreed.map { it.breedId })
        val b1 = s.byBreed.first()
        assertEquals(3, b1.total)
        assertEquals(2, b1.alive)
        assertEquals(2, b1.females)
        assertEquals(1, b1.males)
        assertEquals(1400.0, b1.meanAgeDays!!, 1e-9) // (800+400+3000)/3
        assertEquals(60.0, b1.sharePercent!!, 1e-9)
        assertEquals(20.0, s.byBreed[1].sharePercent!!, 1e-9)
        assertEquals(20.0, s.byBreed[2].sharePercent!!, 1e-9)
    }

    @Test fun summarize_breedShares_sumTo100() {
        val s = FlockMetrics.summarize(mixedFixture(), today)
        assertEquals(100.0, s.byBreed.sumOf { it.sharePercent!! }, 1e-9)
    }

    @Test fun summarize_futureBirth_countsAsUnknown_notNegativeAge() {
        val s = FlockMetrics.summarize(listOf(animal("x", birth = today.plusDays(10))), today)
        assertEquals(1, s.unknownAgeCount)
        assertNull(s.meanAgeDays)
        assertEquals(0, s.ageSampleSize)
    }
}