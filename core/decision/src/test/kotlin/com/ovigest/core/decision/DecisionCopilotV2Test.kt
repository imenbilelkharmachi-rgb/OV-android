package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.HealthRecordType
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PedigreeLink
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT COPILOT v2 — régressions des correctifs A1/A2/A3/A5/A6/A9 + classement béliers. */
class DecisionCopilotV2Test {

    private val today: LocalDate = LocalDate.of(2026, 12, 17)
    private val now: Instant = Instant.parse("2026-12-17T08:00:00Z")

    private fun animal(
        id: String, sex: Sex = Sex.FEMALE, category: AnimalCategory = AnimalCategory.BREEDING_EWE,
        birth: LocalDate? = today.minusYears(3), status: PhysiologicalStatus = PhysiologicalStatus.OPEN,
        life: LifeStatus = LifeStatus.ALIVE,
    ) = Animal(
        id = id, internalCode = id, sex = sex, category = category, birthDate = birth,
        physiologicalStatus = status, lifeStatus = life, createdAt = now, updatedAt = now,
    )

    private fun weighing(id: String, animalId: String, date: LocalDate, kg: Double) = Weighing(
        id = id, animalId = animalId, weighingDate = date, weightKg = kg,
        kind = WeightKind.MEASURED, createdAt = now, updatedAt = now,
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

    @Test
    fun `A1 action court terme sans echeance entre dans le programme du jour`() {
        val a = animal("F1", category = AnimalCategory.FATTENING, birth = today.minusDays(300), status = PhysiologicalStatus.FATTENING)
        val report = DecisionEngine.analyze(base(listOf(a)))
        assertTrue(report.recommendations.any { it.kind == ActionKind.WEIGHING_STALE })
        assertTrue(report.program!!.today.any { it.recommendation?.kind == ActionKind.WEIGHING_STALE })
    }

    @Test
    fun `A2 brebis ayant agnelé après diagnostic positif n est plus gestante`() {
        val ewe = animal("B1")
        val check = PregnancyCheck(id = "C1", animalId = "B1", checkDate = today.minusDays(220),
            result = PregnancyResult.DOUBLE, expectedKindlingDate = today.minusDays(70), createdAt = now, updatedAt = now)
        val kindling = Kindling(id = "K1", motherId = "B1", kindlingDate = today.minusDays(70),
            bornAliveCount = 2, createdAt = now, updatedAt = now)
        val report = DecisionEngine.analyze(base(listOf(ewe)).copy(pregnancyChecks = listOf(check), kindlings = listOf(kindling)))
        assertTrue(AnimalFlag.PREGNANT !in report.evaluations.single().flags)
    }

    @Test
    fun `A2 diagnostic positif sans agnelage et echeance future protege la brebis`() {
        val ewe = animal("B2")
        val check = PregnancyCheck(id = "C2", animalId = "B2", checkDate = today.minusDays(100),
            result = PregnancyResult.DOUBLE, expectedKindlingDate = today.plusDays(50), createdAt = now, updatedAt = now)
        val report = DecisionEngine.analyze(base(listOf(ewe)).copy(pregnancyChecks = listOf(check)))
        assertTrue(AnimalFlag.PREGNANT in report.evaluations.single().flags)
    }

    @Test
    fun `A2 diagnostic positif ancien sans agnelage ne protege plus indefiniment`() {
        val ewe = animal("B3")
        val check = PregnancyCheck(id = "C3", animalId = "B3", checkDate = today.minusDays(300),
            result = PregnancyResult.DOUBLE, expectedKindlingDate = today.minusDays(150), createdAt = now, updatedAt = now)
        val report = DecisionEngine.analyze(base(listOf(ewe)).copy(pregnancyChecks = listOf(check)))
        assertTrue(AnimalFlag.PREGNANT !in report.evaluations.single().flags)
    }

    @Test
    fun `A3 revenus d un agneau VENDU attribues a la mere via la genealogie`() {
        val ewe = animal("E1")
        val soldLamb = animal("L1", sex = Sex.MALE, category = AnimalCategory.LAMB,
            birth = today.minusDays(150), life = LifeStatus.SOLD)
        val tx = FinancialTransaction(id = "t1", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
            transactionDate = today.minusDays(5), amount = 400.0, currency = "TND", label = "vente",
            animalId = "L1", createdAt = now, updatedAt = now)
        val input = base(listOf(ewe, soldLamb)).copy(
            pedigree = listOf(PedigreeLink(id = "L1", code = "L1", motherId = "E1", fatherId = null)),
            transactions = listOf(tx),
        )
        val e = DecisionEngine.analyze(input).evaluations.first { it.animalId == "E1" }
        val eco = e.components.first { it.key == "economics" }
        assertTrue("Part descendance (200) attendue", eco.score != null && eco.score!! > 50.0)
    }

    @Test
    fun `A5 stock deja commande ne produit plus d alerte de rupture redondante`() {
        val a = animal("F2", category = AnimalCategory.FATTENING, birth = today.minusDays(300), status = PhysiologicalStatus.FATTENING)
        val feed = Feedstuff(id = "foin", name = "foin", category = FeedCategory.FORAGE,
            dryMatterPct = 90.0, energyMeMjPerKgDm = 7.0, crudeProteinPctDm = 8.0,
            calciumPctDm = 0.5, phosphorusPctDm = 0.3, pricePerKgAsFed = 0.35, createdAt = now, updatedAt = now)
        val stock = FeedStock(id = "s1", feedstuffId = "foin", quantityKg = 8.0, createdAt = now, updatedAt = now)
        val dists = (1..10).map { i ->
            FeedDistribution(id = "d$i", feedStockId = "s1", distributionDate = today.minusDays(i.toLong()),
                quantityKg = 4.0, createdAt = now, updatedAt = now)
        }
        val report = DecisionEngine.analyze(
            base(listOf(a)).copy(feedstuffs = listOf(feed), stocks = listOf(stock), distributions = dists, lowStockIds = setOf("s1")),
        )
        assertTrue(report.recommendations.any { it.kind == ActionKind.STOCK_ORDER })
        assertTrue(report.recommendations.none { it.kind == ActionKind.STOCK_RUNOUT })
    }

    @Test
    fun `A6 aucun animal a la fois pret a vendre et propose a la reforme`() {
        val a = animal("C1", category = AnimalCategory.FATTENING, birth = today.minusDays(500), status = PhysiologicalStatus.FATTENING)
        val weights = listOf(
            weighing("wC1a", "C1", today.minusDays(150), 20.0),
            weighing("wC1b", "C1", today.minusDays(75), 21.0),
            weighing("wC1c", "C1", today.minusDays(1), 22.0),
        )
        val treatments = (1..3).map { Treatment(id = "T$it", animalId = "C1", medicationName = "X",
            startDate = today.minusDays((30 * it).toLong()), createdAt = now, updatedAt = now) }
        val report = DecisionEngine.analyze(base(listOf(a)).copy(weighings = weights, treatments = treatments))
        val commercial = report.recommendations.filter { it.kind == ActionKind.COMMERCIAL_READY }.flatMap { it.animalIds }.toSet()
        val cull = report.recommendations.filter { it.kind == ActionKind.CULL_REVIEW }.flatMap { it.animalIds }.toSet()
        assertTrue(commercial.intersect(cull).isEmpty())
    }

    @Test
    fun `A9 naissance future produit une action de correction avec animal cible`() {
        val a = animal("D1", birth = today.plusDays(3))
        val report = DecisionEngine.analyze(base(listOf(a)))
        val rec = report.recommendations.first { it.kind == ActionKind.DATA_ANOMALY }
        assertTrue("D1" in rec.animalIds)
        assertTrue(rec.materials.isNotEmpty())
    }

    @Test
    fun `v2 classement des beliers expose une recommandation multicritere`() {
        val young = (1..8).map { animal("E$it") }
        val ram = animal("R1", sex = Sex.MALE, category = AnimalCategory.RAM)
        val report = DecisionEngine.analyze(base(young + listOf(ram)))
        val sire = report.strategy!!.sireEvaluations.single()
        assertEquals("R1", sire.ramId)
        assertTrue(sire.recommendationKey in setOf("sire_keep", "sire_watch", "sire_rotate"))
        assertEquals(EvidenceLevel.ESTIMATED, sire.evidence)
    }

    @Test
    fun `v2 agnelle bien notee mais fiabilite limitee proposee a confirmer`() {
        val agnelle = animal("A1", category = AnimalCategory.EWE_LAMB, birth = today.minusDays(200))
        val weights = listOf(
            weighing("wA1a", "A1", today.minusDays(90), 12.0),
            weighing("wA1b", "A1", today.minusDays(45), 16.0),
            weighing("wA1c", "A1", today.minusDays(1), 20.0),
        )
        val record = HealthRecord(id = "H1", animalId = "A1", recordDate = today.minusDays(10),
            type = HealthRecordType.OBSERVATION, createdAt = now, updatedAt = now)
        val input = base(listOf(agnelle)).copy(
            weighings = weights, healthRecords = listOf(record),
            pedigree = listOf(PedigreeLink(id = "A1", code = "A1", motherId = "M1", fatherId = null)),
        )
        val report = DecisionEngine.analyze(input)
        assertTrue("A1" in report.strategy!!.watchCandidateIds)
    }

    @Test
    fun `ids de recommandation restent uniques apres les nouveaux lots`() {
        val a = animal("U1", birth = today.plusDays(2))
        val report = DecisionEngine.analyze(base(listOf(a)))
        val ids = report.recommendations.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }
}