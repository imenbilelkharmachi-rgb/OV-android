package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** LOT DECISION COPILOT — scénarios, stratégie, prévisions + régressions A1/A2/A3. */
class DecisionCopilotTest {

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

    private fun weighing(id: String, animalId: String, date: LocalDate, kg: Double, stage: WeightStage = WeightStage.GROWTH) =
        Weighing(id = id, animalId = animalId, weighingDate = date, weightKg = kg,
            kind = WeightKind.MEASURED, stage = stage, createdAt = now, updatedAt = now)

    private fun sale(id: String, animalId: String, amount: Double, kg: Double): Pair<FinancialTransaction, Weighing> {
        val date = today.minusDays(10)
        return FinancialTransaction(
            id = "tx-$id", type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
            transactionDate = date, amount = amount, currency = "TND", label = "vente", animalId = animalId,
            createdAt = now, updatedAt = now,
        ) to weighing("w-$id", animalId, date, kg, WeightStage.SALE)
    }

    private fun feed(id: String, cat: FeedCategory, me: Double, cp: Double, price: Double) = Feedstuff(
        id = id, name = id, category = cat, dryMatterPct = 90.0, energyMeMjPerKgDm = me,
        crudeProteinPctDm = cp, calciumPctDm = 0.5, phosphorusPctDm = 0.3,
        pricePerKgAsFed = price, createdAt = now, updatedAt = now,
    )

    private fun stock(id: String, feedId: String, kg: Double) = FeedStock(
        id = id, feedstuffId = feedId, quantityKg = kg, createdAt = now, updatedAt = now,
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

    private fun marketFixture(): Pair<List<FinancialTransaction>, List<Weighing>> {
        val sales = listOf(sale("S1", "SOLD1", 400.0, 40.0), sale("S2", "SOLD2", 450.0, 45.0), sale("S3", "SOLD3", 500.0, 50.0))
        return sales.map { it.first } to sales.map { it.second }
    }

    @Test
    fun `prix de marche observe median sur echantillon suffisant`() {
        val (tx, w) = marketFixture()
        val report = DecisionEngine.analyze(base(emptyList()).copy(transactions = tx, weighings = w))
        val market = report.market!!
        assertEquals(10.0, market.pricePerKgLive!!, 1e-9)
        assertEquals(3, market.priceSampleSize)
        assertEquals(EvidenceLevel.ESTIMATED, market.evidence)
    }

    @Test
    fun `echantillon de ventes insuffisant ne produit aucun prix utilisable`() {
        val (tx, w) = marketFixture()
        val report = DecisionEngine.analyze(base(emptyList()).copy(transactions = tx.take(2), weighings = w.take(2)))
        val market = report.market!!
        assertNull(market.pricePerKgLive)
        assertEquals(EvidenceLevel.INSUFFICIENT, market.evidence)
    }

    @Test
    fun `scenario de vente compare vendre maintenant et engraisser avec marge`() {
        val (tx, w) = marketFixture()
        val f1 = animal("F1", category = AnimalCategory.FATTENING, birth = today.minusDays(300), status = PhysiologicalStatus.FATTENING)
        val input = base(listOf(f1)).copy(
            transactions = tx,
            weighings = w + listOf(weighing("wF1a", "F1", today.minusDays(20), 38.0), weighing("wF1b", "F1", today, 42.0)),
            feedstuffs = listOf(feed("foin", FeedCategory.FORAGE, 7.0, 8.0, 0.10), feed("orge", FeedCategory.ENERGY, 12.5, 11.0, 0.10)),
            stocks = listOf(stock("s1", "foin", 500.0), stock("s2", "orge", 500.0)),
        )
        val report = DecisionEngine.analyze(input)
        val sc = report.scenarios.first { it.animalId == "F1" }
        assertEquals(ScenarioKind.SELL_TIMING, sc.kind)
        assertEquals(2, sc.options.size)
        assertEquals(420.0, sc.options.first { it.kind == ScenarioOptionKind.SELL_NOW }.net!!, 1e-6)
        assertEquals(15, sc.daysToTarget)
        assertEquals(ScenarioOptionKind.FINISH_TO_TARGET, sc.bestOption)
        assertTrue(sc.netAdvantage!! > 10.0)
        assertTrue(!sc.blocked)
    }

    @Test
    fun `delai d attente bloque le scenario et retire l animal du pipeline commercial`() {
        val (tx, w) = marketFixture()
        val f1 = animal("F1", category = AnimalCategory.FATTENING, birth = today.minusDays(300), status = PhysiologicalStatus.FATTENING)
        val withdrawal = Treatment(id = "WD", animalId = "F1", medicationName = "X", startDate = today.minusDays(2),
            withdrawalMeatUntil = today.plusDays(15), createdAt = now, updatedAt = now)
        val input = base(listOf(f1)).copy(
            transactions = tx,
            weighings = w + listOf(weighing("wF1a", "F1", today.minusDays(20), 38.0), weighing("wF1b", "F1", today, 42.0)),
            withdrawals = listOf(withdrawal),
            feedstuffs = listOf(feed("foin", FeedCategory.FORAGE, 7.0, 8.0, 0.10)),
            stocks = listOf(stock("s1", "foin", 500.0)),
        )
        val report = DecisionEngine.analyze(input)
        val sc = report.scenarios.first { it.animalId == "F1" }
        assertTrue(sc.blocked)
        assertNull(sc.bestOption)
        assertNull(sc.netAdvantage)
        assertEquals(today.plusDays(15), sc.blockedUntil)
        // A2 : aucune recommandation « prêt à vendre » ne contredit le délai d'attente.
        assertTrue(report.recommendations.none { it.kind == ActionKind.COMMERCIAL_READY && "F1" in it.animalIds })
    }

    @Test
    fun `reforme comparee economiquement et sans doublon avec la fenetre de vente`() {
        val (tx, w) = marketFixture()
        val a = animal("C1", category = AnimalCategory.FATTENING, birth = today.minusDays(500), status = PhysiologicalStatus.FATTENING)
        val weights = listOf(
            weighing("wC1a", "C1", today.minusDays(150), 20.0),
            weighing("wC1b", "C1", today.minusDays(75), 21.0),
            weighing("wC1c", "C1", today.minusDays(1), 22.0),
        )
        val treatments = (1..3).map { Treatment(id = "T$it", animalId = "C1", medicationName = "X",
            startDate = today.minusDays((30 * it).toLong()), createdAt = now, updatedAt = now) }
        val input = base(listOf(a)).copy(
            transactions = tx, weighings = w + weights, treatments = treatments,
            feedstuffs = listOf(feed("foin", FeedCategory.FORAGE, 7.0, 8.0, 1.0), feed("orge", FeedCategory.ENERGY, 12.5, 11.0, 1.0)),
            stocks = listOf(stock("s1", "foin", 500.0), stock("s2", "orge", 500.0)),
        )
        val report = DecisionEngine.analyze(input)
        assertEquals(AnimalClass.SELL_OR_CULL, report.evaluations.single { it.animalId == "C1" }.classification)
        val sc = report.scenarios.first { it.animalId == "C1" }
        assertEquals(ScenarioKind.CULL_TIMING, sc.kind)
        assertEquals(ScenarioOptionKind.REFORM_NOW, sc.bestOption)
        assertTrue(report.scenarios.none { it.animalId == "C1" && it.kind == ScenarioKind.SELL_TIMING })
    }

    @Test
    fun `strategie chiffre le besoin de renouvellement le deficit et les accouplements`() {
        val young = (1..8).map { animal("E$it") }
        val aged = (9..12).map { animal("E$it", birth = today.minusYears(8)) }
        val ram = animal("R1", sex = Sex.MALE, category = AnimalCategory.RAM)
        val report = DecisionEngine.analyze(base(young + aged + ram))
        val s = report.strategy!!
        assertEquals(12, s.replacement.eweCount)
        assertEquals(4, s.replacement.agedEweCount)
        assertEquals(4, s.replacement.replacementNeed)
        assertEquals(4, s.replacement.deficit)
        assertTrue("gap_replacement_candidates" in s.dataGapKeys)
        assertTrue("herd_gap_pedigree" in s.dataGapKeys)
        assertEquals(8, s.openEweCount)
        assertEquals(8, s.assignments.size)
        assertEquals(1, s.ramCapacityNeeded)
        assertEquals(EvidenceLevel.ESTIMATED, s.evidence)
    }

    @Test
    fun `previsions 90 jours agregent agnelage sevrage et rappel vaccinal`() {
        val ewe = animal("B1", status = PhysiologicalStatus.PREGNANT)
        val lambAnimal = animal("L1", category = AnimalCategory.LAMB, birth = today.minusDays(70))
        val kindling = Kindling(id = "K1", motherId = "B1", kindlingDate = today.minusDays(70),
            bornAliveCount = 1, createdAt = now, updatedAt = now)
        val lamb = LambBirth(id = "LB1", kindlingId = "K1", animalId = "L1", outcome = LambOutcome.LIVE,
            createdAt = now, updatedAt = now)
        val check = PregnancyCheck(id = "C1", animalId = "B1", checkDate = today.minusDays(60),
            result = PregnancyResult.DOUBLE, expectedKindlingDate = today.plusDays(20), createdAt = now, updatedAt = now)
        val vax = Vaccination(id = "V1", animalId = "B1", vaccineId = "vac", vaccinationDate = today.minusDays(335),
            nextDueDate = today.plusDays(30), createdAt = now, updatedAt = now)
        val report = DecisionEngine.analyze(
            base(listOf(ewe, lambAnimal)).copy(
                kindlings = listOf(kindling), lambs = listOf(lamb),
                pregnancyChecks = listOf(check), latestVaccinations = listOf(vax),
            ),
        )
        val f = report.forecast!!
        assertEquals(1, f.expectedKindlings)
        assertEquals(2, f.expectedLambs)
        assertEquals(1, f.expectedWeanings)
        assertNotNull(f.peakWeekStart)
        val kinds = f.weeks.flatMap { it.events }.map { it.kind }
        assertTrue(ForecastKind.KINDLING in kinds)
        assertTrue(ForecastKind.WEANING in kinds)
        assertTrue(ForecastKind.VACCINE_BOOSTER in kinds)
    }

    @Test
    fun `A1 deux rappels vaccinaux sur le meme animal gardent des identifiants uniques`() {
        val ewe = animal("B2")
        val v1 = Vaccination(id = "V1", animalId = "B2", vaccineId = "a", vaccinationDate = today.minusDays(355),
            nextDueDate = today.plusDays(10), createdAt = now, updatedAt = now)
        val v2 = Vaccination(id = "V2", animalId = "B2", vaccineId = "b", vaccinationDate = today.minusDays(320),
            nextDueDate = today.plusDays(45), createdAt = now, updatedAt = now)
        val report = DecisionEngine.analyze(base(listOf(ewe)).copy(latestVaccinations = listOf(v1, v2)))
        val due = report.recommendations.filter { it.kind == ActionKind.VACCINE_DUE }
        assertEquals(2, due.size)
        val ids = report.recommendations.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test
    fun `A3 la requete de donnees de pesee ne double pas l action pesee perimee`() {
        val a = animal("F3", category = AnimalCategory.FATTENING, birth = today.minusDays(300), status = PhysiologicalStatus.FATTENING)
        val report = DecisionEngine.analyze(base(listOf(a)))
        assertTrue(report.recommendations.any { it.kind == ActionKind.WEIGHING_STALE })
        assertTrue(report.recommendations.none { it.kind == ActionKind.DATA_WEIGHING })
    }
}