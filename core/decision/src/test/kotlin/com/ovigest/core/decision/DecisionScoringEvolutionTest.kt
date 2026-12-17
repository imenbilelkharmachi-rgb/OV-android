package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.Breed
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.PedigreeLink
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Garde-fous et évolutions scientifiques du lot DECISION INTELLIGENCE. */
class DecisionScoringEvolutionTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 17)
    private val now: Instant = Instant.parse("2026-12-17T08:00:00Z")

    private fun ewe(id: String, breedId: String? = null, lotId: String? = null) = Animal(
        id = id, internalCode = id, sex = Sex.FEMALE, category = AnimalCategory.BREEDING_EWE,
        breedId = breedId, lotId = lotId, birthDate = today.minusYears(3),
        lifeStatus = LifeStatus.ALIVE, createdAt = now, updatedAt = now,
    )

    private fun base(animals: List<Animal>) = DecisionInput(
        today = today, animals = animals, breeds = emptyList(), lots = emptyList(), pedigree = emptyList(),
        campaigns = emptyList(), matings = emptyList(), kindlings = emptyList(), lambs = emptyList(),
        pregnancyChecks = emptyList(), weighings = emptyList(), growthTargets = emptyList(),
        treatments = emptyList(), healthRecords = emptyList(), coprology = emptyList(),
        latestVaccinations = emptyList(), vaccinesDue = emptyList(), withdrawals = emptyList(),
        quarantines = emptyList(), stocks = emptyList(), lowStockIds = emptySet(), distributions = emptyList(),
        transactions = emptyList(), milkRecords = emptyList(), currency = "TND",
        country = FarmCountry.TUNISIA, milkEnabled = false,
    )

    private fun kindling(id: String, mother: String, date: LocalDate, born: Int) = Kindling(
        id = id, motherId = mother, kindlingDate = date, bornAliveCount = born,
        createdAt = now, updatedAt = now,
    )

    @Test
    fun `prolificite jugee relativement a la race`() {
        val breeds = listOf(
            Breed(id = "b1", name = "Barbarine", createdAt = now, updatedAt = now),
            Breed(id = "b2", name = "D'man", createdAt = now, updatedAt = now),
        )
        val input = base(listOf(ewe("E1", "b1"), ewe("E2", "b2"))).copy(
            breeds = breeds,
            kindlings = listOf(
                kindling("k1", "E1", today.minusDays(400), 2), kindling("k2", "E1", today.minusDays(200), 1),
                kindling("k3", "E2", today.minusDays(400), 2), kindling("k4", "E2", today.minusDays(200), 1),
            ),
        )
        val report = DecisionEngine.analyze(input)
        val s1 = report.evaluations.first { it.animalId == "E1" }.components.first { it.key == "repro" }.score!!
        val s2 = report.evaluations.first { it.animalId == "E2" }.components.first { it.key == "repro" }.score!!
        // Prolificité 1,5 : excellente pour Barbarine (≈1,15), médiocre pour D'man (≈2,1).
        assertTrue("Barbarine ($s1) doit être mieux notée que D'man ($s2)", s1 > s2)
    }

    @Test
    fun `cout aliment seul ne condamne jamais un reproducteur`() {
        val input = base(listOf(ewe("E3", lotId = "L1"))).copy(
            lots = listOf(Lot(id = "L1", name = "Lot 1", createdAt = now, updatedAt = now)),
            feedstuffs = listOf(Feedstuff(id = "f1", name = "Orge", category = FeedCategory.ENERGY,
                dryMatterPct = 90.0, energyMeMjPerKgDm = 12.0, crudeProteinPctDm = 11.0,
                pricePerKgAsFed = 0.5, createdAt = now, updatedAt = now)),
            stocks = listOf(FeedStock(id = "s1", feedstuffId = "f1", quantityKg = 100.0, createdAt = now, updatedAt = now)),
            distributions = listOf(FeedDistribution(id = "d1", feedStockId = "s1", lotId = "L1",
                distributionDate = today.minusDays(10), quantityKg = 10.0, createdAt = now, updatedAt = now)),
        )
        val e = DecisionEngine.analyze(input).evaluations.single()
        assertTrue(NegativeSignal.NEGATIVE_ANIMAL_MARGIN !in e.negativeSignals)
        assertNull(e.components.first { it.key == "economics" }.score)
        assertTrue("gap_economics" in e.dataGapKeys)
        assertTrue(e.classification != AnimalClass.SELL_OR_CULL)
    }

    @Test
    fun `revenus des descendants valorisent la brebis`() {
        val lamb = Animal(id = "C4", internalCode = "C4", sex = Sex.MALE, category = AnimalCategory.LAMB,
            motherId = "E4", birthDate = today.minusDays(120), lifeStatus = LifeStatus.ALIVE,
            createdAt = now, updatedAt = now)
        val tx = FinancialTransaction(id = "t1", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
            transactionDate = today.minusDays(5), amount = 300.0, currency = "TND", label = "Vente agneau",
            animalId = "C4", createdAt = now, updatedAt = now)
        val input = base(listOf(ewe("E4"), lamb)).copy(
            pedigree = listOf(PedigreeLink(id = "C4", code = "C4", motherId = "E4", fatherId = null)),
            transactions = listOf(tx),
        )
        val e = DecisionEngine.analyze(input).evaluations.first { it.animalId == "E4" }
        val eco = e.components.first { it.key == "economics" }
        assertTrue("La part de revenu (150) doit donner un score > 50", eco.score != null && eco.score!! > 50.0)
        assertTrue(NegativeSignal.NEGATIVE_ANIMAL_MARGIN !in e.negativeSignals)
    }

    @Test
    fun `agnelages sans fiches agneaux ne produisent pas une survie nulle inventee`() {
        val input = base(listOf(ewe("E5"))).copy(
            kindlings = listOf(kindling("k5", "E5", today.minusDays(300), 2), kindling("k6", "E5", today.minusDays(100), 1)),
        )
        val e = DecisionEngine.analyze(input).evaluations.single()
        assertTrue(NegativeSignal.LOW_MATERNAL_PERFORMANCE !in e.negativeSignals)
        assertNull(e.components.first { it.key == "maternal" }.score)
        assertTrue("gap_maternal" in e.dataGapKeys)
    }
}