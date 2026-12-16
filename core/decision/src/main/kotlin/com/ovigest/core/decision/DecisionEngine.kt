package com.ovigest.core.decision

import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.zootech.GeneticsMetrics
import com.ovigest.core.zootech.GrowthMetrics
import com.ovigest.core.zootech.PedigreeAnimal
import com.ovigest.core.zootech.toWeightPoint
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Point d'entrée du moteur décisionnel — PUR, déterministe, sans horloge ni I/O.
 * Construit les index une seule fois, évalue chaque animal vivant, planifie les actions,
 * agrège les indicateurs de troupeau. Recalculé à chaque émission Room (réactivité) :
 * une recommandation disparaît d'elle-même quand la donnée est corrigée.
 */
object DecisionEngine {

    fun analyze(input: DecisionInput): DecisionReport {
        val today = input.today
        val alive = input.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val breedNames = input.breeds.filter { it.deletedAt == null }.associate { it.id to it.name }
        val gestationByBreed = input.breeds.associate { it.id to it.gestationLengthDays }

        val pedigreeLinks = input.pedigree.associateBy { it.id }
        val pedigreeMap = input.pedigree.associate { it.id to PedigreeAnimal(it.id, it.fatherId, it.motherId) }

        val weighings = input.weighings.filter { it.deletedAt == null && it.animalId != null }
        val weighingsByAnimal = weighings.groupBy { it.animalId!! }
        val kindlings = input.kindlings.filter { it.deletedAt == null }
        val kindlingsByMother = kindlings.groupBy { it.motherId }
        val kindlingDates = kindlings.associate { it.id to it.kindlingDate }
        val lambs = input.lambs.filter { it.deletedAt == null }
        val lambsByKindling = lambs.groupBy { it.kindlingId }
        val matings = input.matings.filter { it.deletedAt == null }
        val checks = input.pregnancyChecks.filter { it.deletedAt == null }
        val treatments = input.treatments.filter { it.deletedAt == null }
        val records = input.healthRecords.filter { it.deletedAt == null }
        val copro = input.coprology.filter { it.deletedAt == null }
        val transactions = input.transactions.filter { it.deletedAt == null && it.animalId != null }

        // Consanguinité : solveur tabulaire PARTAGÉ de GeneticsMetrics (aucune duplication).
        // Calcul limité aux reproducteurs et candidats au renouvellement (coût O(n·p) documenté).
        val inbreeding = alive.filter {
            it.category in setOf(
                com.ovigest.core.domain.model.AnimalCategory.BREEDING_EWE,
                com.ovigest.core.domain.model.AnimalCategory.RAM,
                com.ovigest.core.domain.model.AnimalCategory.EWE_LAMB,
                com.ovigest.core.domain.model.AnimalCategory.RAM_LAMB,
            )
        }.mapNotNull { a ->
            GeneticsMetrics.inbreedingCoefficient(a.id, pedigreeMap).valueOrNull()?.let { a.id to it }
        }.toMap()

        val eweCycles = computeEweCycles(input, alive, matings, kindlings, gestationByBreed)

        val herdMedianGmq = median(
            alive.mapNotNull { a ->
                val w = weighingsByAnimal[a.id].orEmpty()
                if (w.size >= 2) GrowthMetrics.summarize(w.map { it.toWeightPoint() }).recentGmqKgPerDay else null
            },
        )
        val nets = transactions.groupBy { it.animalId!! }.mapValues { (_, tx) ->
            tx.filter { !it.transactionDate.isBefore(today.minusDays(365)) }.sumOf {
                if (it.type == com.ovigest.core.domain.model.TransactionType.INCOME) it.amount else -it.amount
            }
        }.values.filter { it != 0.0 }.map { kotlin.math.abs(it) }

        val activeQ = input.quarantines.filter {
            it.deletedAt == null && it.status == com.ovigest.core.domain.model.QuarantineStatus.ACTIVE
        }.map { it.animalId }.toSet()
        val activeW = input.withdrawals.filter { it.deletedAt == null }.map { it.animalId }.toSet()

        // Agneaux dépendants (<60 j, vivants, non sevrés) → garde-fou allaitement.
        val dependent = lambs.filter { l ->
            l.outcome == com.ovigest.core.domain.model.LambOutcome.LIVE && l.deathDate == null && l.weaningDate == null &&
                kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, today) < 60 } == true
        }.mapNotNull { l -> kindlings.firstOrNull { it.id == l.kindlingId }?.motherId }.toSet()

        val offspring = alive.flatMap { a ->
            listOfNotNull(
                a.motherId?.let { it to a.id },
                a.fatherId?.let { it to a.id },
            )
        }.groupBy({ it.first }, { it.second })

        // Score maternel des mères (passe 1) pour la composante « dam » des agnelles.
        val damScores = kindlingsByMother.keys.mapNotNull { motherId ->
            val ks = kindlingsByMother[motherId].orEmpty()
            val born = ks.sumOf { it.bornAliveCount }
            if (born == 0) return@mapNotNull null
            val ls = ks.flatMap { lambsByKindling[it.id].orEmpty() }
                .filter { it.outcome == com.ovigest.core.domain.model.LambOutcome.LIVE }
            val survived = ls.count { l ->
                l.weaningDate != null || (l.deathDate == null && kindlingDates[l.kindlingId]?.let { !today.isBefore(it.plusDays(90)) } == true)
            }
            motherId to (survived.toDouble() / born * 100.0)
        }.toMap()

        val ctx = ScoringContext(
            today = today,
            breedNames = breedNames,
            pedigreeById = pedigreeLinks,
            inbreeding = inbreeding,
            weighingsByAnimal = weighingsByAnimal,
            growthTargets = input.growthTargets.filter { it.deletedAt == null },
            kindlingsByMother = kindlingsByMother,
            kindlingDates = kindlingDates,
            lambsByKindling = lambsByKindling,
            eweCycles = eweCycles,
            matings = matings,
            pregnancyChecks = checks,
            pregnancyChecksByAnimal = checks.groupBy { it.animalId },
            treatmentsByAnimal = treatments.groupBy { it.animalId },
            recordsByAnimal = records.groupBy { it.animalId },
            coprologyByAnimal = copro.groupBy { it.animalId },
            transactionsByAnimal = transactions.groupBy { it.animalId!! },
            offspringIds = offspring,
            herdMedianGmq = herdMedianGmq,
            herdMedianAbsNet = median(nets),
            activeQuarantineIds = activeQ,
            activeWithdrawalIds = activeW,
            dependentLambs = dependent.associateWith { true },
            damScores = damScores,
        )

        val evaluations = alive.map { AnimalScoring.evaluate(it, ctx) }
            .sortedWith(compareByDescending<AnimalEvaluation> { it.globalScore ?: -1.0 }.thenBy { it.code })
        val recommendations = ActionPlanner.plan(input, evaluations, ctx)

        // ---- KPIs de troupeau (null = insuffisant, jamais 0 inventé) ----
        val cycles = eweCycles.values.filter { it.exposed > 0 }
        val fertility = if (cycles.isNotEmpty())
            com.ovigest.core.zootech.ReproductionMetrics.fertilityPercent(cycles.count { it.lambed > 0 }, cycles.size).valueOrNull()
        else null
        val prolificacy = if (kindlings.isNotEmpty())
            com.ovigest.core.zootech.ReproductionMetrics.prolificacy(kindlings.sumOf { it.bornAliveCount }, kindlings.size).valueOrNull()
        else null
        val bornAlive = kindlings.sumOf { it.bornAliveCount }
        val neonatalDeaths = lambs.count { l ->
            l.deathDate != null && kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, l.deathDate) in 0..7 } == true
        }
        val neonatal = if (bornAlive >= 5)
            com.ovigest.core.zootech.MortalityMetrics.neonatalMortalityPercent(neonatalDeaths, bornAlive).valueOrNull()
        else null
        val meanF = inbreeding.values.takeIf { it.isNotEmpty() }?.average()?.times(100.0)
        val pedigreeComplete = if (alive.isNotEmpty())
            alive.count { it.motherId != null && it.fatherId != null }.toDouble() / alive.size * 100.0
        else null
        val ewes = evaluations.filter { it.sex == Sex.FEMALE && it.category == com.ovigest.core.domain.model.AnimalCategory.BREEDING_EWE }
        val agedKnown = ewes.mapNotNull { it.ageDays }
        val agedPct = if (agedKnown.size >= 10) agedKnown.count { it >= AnimalScoring.AGED_EWE_DAYS }.toDouble() / agedKnown.size * 100.0 else null

        val from90 = today.minusDays(90)
        val tx90 = input.transactions.filter { it.deletedAt == null && !it.transactionDate.isBefore(from90) && !it.transactionDate.isAfter(today) }
        val revenue = tx90.filter { it.type == com.ovigest.core.domain.model.TransactionType.INCOME }.sumOf { it.amount }
        val expenses = tx90.filter { it.type == com.ovigest.core.domain.model.TransactionType.EXPENSE }.sumOf { it.amount }
        val margin90 = if (tx90.isNotEmpty()) com.ovigest.core.zootech.EconomicsMetrics.margin(revenue, expenses).valueOrNull() else null
        val feedCost = tx90.filter { it.type == com.ovigest.core.domain.model.TransactionType.EXPENSE && it.category == com.ovigest.core.domain.model.TransactionCategory.FEED }.sumOf { it.amount }
        val feedShare = if (expenses > 0.0) com.ovigest.core.zootech.EconomicsMetrics.feedCostSharePercent(feedCost, expenses).valueOrNull() else null
        val pipeline = com.ovigest.core.zootech.DashboardIntelligence.commercialPipeline(alive, weighings, today)

        val herdGaps = buildList {
            if (alive.isEmpty()) add("herd_gap_empty")
            if (alive.isNotEmpty() && alive.count { it.birthDate == null } > 0) add("herd_gap_birthdates")
            if (matings.isEmpty() && kindlings.isEmpty()) add("herd_gap_repro")
            if (weighings.isEmpty()) add("herd_gap_weights")
            if (transactions.isEmpty()) add("herd_gap_economics")
            if (input.campaigns.none { it.deletedAt == null }) add("herd_gap_campaigns")
        }

        val kpis = HerdKpis(
            aliveCount = alive.size,
            fertilityPercent = fertility,
            prolificacy = prolificacy,
            neonatalMortalityPercent = neonatal,
            meanInbreedingPercent = meanF,
            pedigreeCompletenessPercent = pedigreeComplete,
            agedEwePercent = agedPct,
            margin90 = margin90,
            feedSharePercent90 = feedShare,
            commercialReady30 = pipeline.ready30,
            commercialReady60 = pipeline.ready60,
            keepCount = evaluations.count { it.classification == AnimalClass.KEEP },
            watchCount = evaluations.count { it.classification == AnimalClass.WATCH },
            cullCount = evaluations.count { it.classification == AnimalClass.SELL_OR_CULL },
            meanCoveragePercent = evaluations.map { it.coverage }.takeIf { it.isNotEmpty() }?.average()?.times(100.0),
        )

        return DecisionReport(today, evaluations, recommendations, kpis, herdGaps, input.currency)
    }

    /**
     * Cycles de lutte par brebis.
     *  - Méthode EXACTE (ESTABLISHED) si des campagnes sont enregistrées : exposition =
     *    ≥1 saillie rattachée à la campagne (campaignId ou fenêtre de dates) ; agnelage =
     *    mise bas liée par matingId OU fenêtre [début+gestation−20, fin+gestation+20].
     *    Seules les campagnes terminées depuis ≥ gestation+20 j sont comptées (cycles clos).
     *  - Repli ESTIMATED documenté : sans campagne, regroupement des saillies en cycles
     *    (rupture si >150 j entre saillies) ; même fenêtre d'agnelage.
     *  - Sans saillie ni agnelage : aucun cycle (composante null, lacune signalée).
     */
    private fun computeEweCycles(
        input: DecisionInput,
        alive: List<com.ovigest.core.domain.model.Animal>,
        matings: List<com.ovigest.core.domain.model.Mating>,
        kindlings: List<com.ovigest.core.domain.model.Kindling>,
        gestationByBreed: Map<String, Int>,
    ): Map<String, EweCycles> {
        val today = input.today
        val breedOf = alive.associate { it.id to it.breedId }
        fun gestation(eweId: String): Int = breedOf[eweId]?.let { gestationByBreed[it] } ?: 150
        val campaigns = input.campaigns.filter { it.deletedAt == null }
        val result = mutableMapOf<String, EweCycles>()
        val eweIds = (matings.map { it.eweId } + kindlings.map { it.motherId }).distinct()

        for (eweId in eweIds) {
            val g = gestation(eweId).toLong()
            val eweMatings = matings.filter { it.eweId == eweId }.sortedBy { it.matingDate }
            val eweKindlings = kindlings.filter { it.motherId == eweId }
            val closedCampaigns = campaigns.filter { !today.isBefore(it.startDate.plusDays(g + 20)) && (it.endDate == null || !today.isBefore(it.endDate!!.plusDays(g + 20))) }
            if (closedCampaigns.isNotEmpty()) {
                var exposed = 0; var lambed = 0
                for (c in closedCampaigns) {
                    val end = c.endDate ?: c.startDate.plusDays(60)
                    val cm = eweMatings.filter { m ->
                        m.campaignId == c.id || (!m.matingDate.isBefore(c.startDate) && !m.matingDate.isAfter(end))
                    }
                    if (cm.isEmpty()) continue
                    exposed++
                    val matingIds = cm.map { it.id }.toSet()
                    val ok = eweKindlings.any { k ->
                        k.matingId in matingIds ||
                            (!k.kindlingDate.isBefore(c.startDate.plusDays(g - 20)) && !k.kindlingDate.isAfter(end.plusDays(g + 20)))
                    }
                    if (ok) lambed++
                }
                if (exposed > 0) result[eweId] = EweCycles(exposed, lambed, fromCampaigns = true)
                continue
            }
            if (eweMatings.isNotEmpty()) {
                val clusters = mutableListOf<MutableList<com.ovigest.core.domain.model.Mating>>()
                for (m in eweMatings) {
                    val last = clusters.lastOrNull()
                    if (last == null || ChronoUnit.DAYS.between(last.last().matingDate, m.matingDate) > 150) {
                        clusters += mutableListOf(m)
                    } else last += m
                }
                var exposed = 0; var lambed = 0
                for (cluster in clusters) {
                    val first = cluster.first().matingDate
                    val last = cluster.last().matingDate
                    if (today.isBefore(last.plusDays(g + 20))) continue // cycle non clos
                    exposed++
                    val ids = cluster.map { it.id }.toSet()
                    val ok = eweKindlings.any { k ->
                        k.matingId in ids ||
                            (!k.kindlingDate.isBefore(first.plusDays(g - 20)) && !k.kindlingDate.isAfter(last.plusDays(g + 20)))
                    }
                    if (ok) lambed++
                }
                if (exposed > 0) result[eweId] = EweCycles(exposed, lambed, fromCampaigns = false)
            }
        }
        return result
    }
}