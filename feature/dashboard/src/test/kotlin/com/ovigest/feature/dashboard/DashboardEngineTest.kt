package com.ovigest.feature.dashboard

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.zootech.AgeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Tests JVM du moteur PUR du centre de pilotage (aucun Android, aucune coroutine).
 * Couvre le contrat de filtrage/portées extrait du ViewModel : filtres combinables,
 * scopes par dimension (chaque graphe ignore son propre filtre), animalPass/recordPass,
 * exclusion des tombstones, âges inconnus, période précédente, séries, gestantes/agnelages.
 * Exécution : ./gradlew :feature:dashboard:testDebugUnitTest
 */
class DashboardEngineTest {

    private val now: Instant = Instant.EPOCH
    private val today: LocalDate = LocalDate.of(2026, 6, 15)

    private fun animal(
        id: String,
        sex: Sex = Sex.FEMALE,
        category: AnimalCategory = AnimalCategory.BREEDING_EWE,
        breedId: String? = null,
        lotId: String? = null,
        birthDate: LocalDate? = today.minusDays(800),
        lifeStatus: LifeStatus = LifeStatus.ALIVE,
        status: PhysiologicalStatus = PhysiologicalStatus.OPEN,
        deletedAt: Instant? = null,
    ) = Animal(
        id = id, internalCode = id, sex = sex, category = category, breedId = breedId,
        lotId = lotId, birthDate = birthDate, lifeStatus = lifeStatus, physiologicalStatus = status,
        createdAt = now, updatedAt = now, deletedAt = deletedAt,
    )

    private fun tx(
        id: String,
        type: TransactionType,
        category: TransactionCategory,
        amount: Double,
        date: LocalDate = today,
        animalId: String? = null,
        lotId: String? = null,
        deletedAt: Instant? = null,
    ) = FinancialTransaction(
        id = id, type = type, category = category, transactionDate = date, amount = amount,
        currency = "TND", label = id, animalId = animalId, lotId = lotId,
        createdAt = now, updatedAt = now, deletedAt = deletedAt,
    )

    private fun check(id: String, animalId: String, expected: LocalDate) = PregnancyCheck(
        id = id, animalId = animalId, checkDate = today, result = PregnancyResult.SINGLE,
        expectedKindlingDate = expected, createdAt = now, updatedAt = now,
    )

    @Test
    fun `empty farm produces a loaded honest state`() {
        val state = DashboardEngine.buildState(DashboardInput(today = today))
        assertFalse(state.loading)
        assertEquals(0, state.structure!!.total)
        assertEquals(0, state.totalRegistered)
        assertNotNull(state.intelligence)
        assertNotNull(state.period)
        assertNotNull(state.previousPeriod)
        assertNull(state.economics!!.margin) // revenus = dépenses = 0 → marge calculable 0 ; % null
        assertNull(state.economics!!.marginPercent)
    }

    @Test
    fun `no filter aggregates structure and economics`() {
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("e1", sex = Sex.FEMALE), animal("r1", sex = Sex.MALE, category = AnimalCategory.RAM)),
            transactions = listOf(
                tx("s1", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 100.0),
                tx("f1", TransactionType.EXPENSE, TransactionCategory.FEED, 40.0),
            ),
        )
        val state = DashboardEngine.buildState(input)
        assertEquals(2, state.structure!!.total)
        assertEquals(2, state.totalRegistered)
        assertEquals(mapOf(Sex.FEMALE to 1, Sex.MALE to 1), state.sexCounts)
        assertEquals(100.0, state.economics!!.income, 0.0)
        assertEquals(40.0, state.economics!!.expenses, 0.0)
        assertEquals(60.0, state.economics!!.margin!!, 0.0)
    }

    @Test
    fun `sex filter scopes linked records but sex chart ignores its own dimension`() {
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("e1", sex = Sex.FEMALE), animal("r1", sex = Sex.MALE)),
            transactions = listOf(
                tx("s1", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 100.0, animalId = "r1"),
                tx("s2", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 30.0, animalId = "e1"),
            ),
            filter = DashboardFilter(sex = Sex.FEMALE),
        )
        val state = DashboardEngine.buildState(input)
        // Seule la brebis est dans la sélection : la recette liée au bélier est exclue.
        assertEquals(30.0, state.economics!!.income, 0.0)
        assertEquals(1, state.structure!!.total)
        // Le graphe « sexe » ignore le filtre sexe : il voit toujours les deux sexes.
        assertEquals(mapOf(Sex.FEMALE to 1, Sex.MALE to 1), state.sexCounts)
        assertEquals(2, state.sexScopeTotal)
    }

    @Test
    fun `lot filter admits matching lot records and excludes unlinked ones`() {
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("e1", lotId = "L1"), animal("e2", lotId = "L2")),
            transactions = listOf(
                tx("a", TransactionType.INCOME, TransactionCategory.MILK_SALE, 10.0, lotId = "L1"),
                tx("b", TransactionType.INCOME, TransactionCategory.MILK_SALE, 20.0, lotId = "L2"),
                tx("c", TransactionType.INCOME, TransactionCategory.MILK_SALE, 40.0),
            ),
            filter = DashboardFilter(lotId = "L1"),
        )
        val state = DashboardEngine.buildState(input)
        assertEquals(10.0, state.economics!!.income, 0.0)
        assertEquals(1, state.structure!!.total)
    }

    @Test
    fun `animal level filter dominates lot only records`() {
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("e1", sex = Sex.FEMALE, lotId = "L1"), animal("r1", sex = Sex.MALE, lotId = "L1")),
            transactions = listOf(
                tx("a", TransactionType.INCOME, TransactionCategory.MILK_SALE, 10.0, lotId = "L1"),
                tx("b", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 25.0, animalId = "e1"),
            ),
            filter = DashboardFilter(lotId = "L1", sex = Sex.FEMALE),
        )
        val state = DashboardEngine.buildState(input)
        // Filtre au niveau animal : l'enregistrement lié au lot seul (a) est exclu.
        assertEquals(25.0, state.economics!!.income, 0.0)
        assertEquals(1, state.structure!!.total)
    }

    @Test
    fun `tombstones are excluded from structure and economics`() {
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("e1"), animal("dead", deletedAt = now)),
            transactions = listOf(
                tx("ok", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 50.0),
                tx("gone", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 999.0, deletedAt = now),
            ),
        )
        val state = DashboardEngine.buildState(input)
        assertEquals(1, state.structure!!.total)
        assertEquals(50.0, state.economics!!.income, 0.0)
    }

    @Test
    fun `unknown age is counted honestly`() {
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("known", birthDate = today.minusDays(800)), animal("unknown", birthDate = null)),
        )
        val state = DashboardEngine.buildState(input)
        assertEquals(1, state.ageUnknownCount)
        assertEquals(2, state.ageScopeTotal)
        assertEquals(1, state.ageCounts[AgeClass.ADULT])
    }

    @Test
    fun `previous period is computed with the same length`() {
        val period = DashboardPeriod(today.withDayOfMonth(1), today, DashboardPeriod.Preset.MONTH)
        val prev = period.range().previous()
        val input = DashboardInput(
            today = today,
            period = period,
            transactions = listOf(tx("old", TransactionType.INCOME, TransactionCategory.ANIMAL_SALE, 70.0, date = prev.from)),
        )
        val state = DashboardEngine.buildState(input)
        assertEquals(0.0, state.economics!!.income, 0.0)
        assertEquals(70.0, state.economicsPrev!!.income, 0.0)
        assertEquals(prev, state.previousPeriod)
    }

    @Test
    fun `monthly series always span twelve months`() {
        val state = DashboardEngine.buildState(DashboardInput(today = today))
        assertEquals(12, state.birthsSeries.size)
        assertEquals(12, state.incomeSeries.size)
        assertEquals(12, state.expenseSeries.size)
        assertEquals(12, state.weighingsSeries.size)
        assertEquals(12, state.treatmentsSeries.size)
        assertEquals(12, state.distributedSeries.size)
    }

    @Test
    fun `pregnant and upcoming kindlings are surfaced`() {
        val expected = today.plusDays(10)
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("e1", status = PhysiologicalStatus.PREGNANT)),
            upcoming = listOf(check("c1", "e1", expected)),
        )
        val state = DashboardEngine.buildState(input)
        assertEquals(1, state.pregnantCount)
        assertEquals(1, state.upcomingCount)
        assertEquals(expected, state.upcomingNext)
    }

    @Test
    fun `upcoming checks outside the selection are excluded`() {
        val input = DashboardInput(
            today = today,
            animals = listOf(animal("e1", sex = Sex.FEMALE), animal("r1", sex = Sex.MALE)),
            upcoming = listOf(check("c1", "r1", today.plusDays(5))),
            filter = DashboardFilter(sex = Sex.FEMALE),
        )
        val state = DashboardEngine.buildState(input)
        assertEquals(0, state.upcomingCount)
        assertNull(state.upcomingNext)
        assertTrue(state.structure!!.total == 1)
    }
}