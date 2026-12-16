package com.ovigest.core.decision

import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.zootech.BodyConditionMetrics
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.EconomicsMetrics
import com.ovigest.core.zootech.HerdGenetics
import com.ovigest.core.zootech.MortalityMetrics
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal object ActionPlanner {

    fun plan(input: DecisionInput, evals: List<AnimalEvaluation>, ctx: ScoringContext): List<Recommendation> {
        val today = input.today
        val out = mutableListOf<Recommendation>()
        val alive = input.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val aliveIds = alive.map { it.id }.toSet()
        val evalById = evals.associateBy { it.animalId }

        // ── IMMÉDIAT : délais d'attente ──
        val withdrawalAnimals = input.withdrawals.filter { it.deletedAt == null && it.animalId in aliveIds }
        if (withdrawalAnimals.isNotEmpty()) {
            val until = withdrawalAnimals.mapNotNull { t -> listOfNotNull(t.withdrawalMeatUntil, t.withdrawalMilkUntil).maxOrNull() }.maxOrNull()
            out += Recommendation(ActionKind.WITHDRAWAL_ACTIVE, DecisionHorizon.IMMEDIATE, DecisionPriority.CRITICAL, DecisionDomain.HEALTH,
                animalIds = withdrawalAnimals.map { it.animalId }.distinct(), dueDate = until, evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.MERCK, DecisionSourceIds.PUGH, DecisionSourceIds.WOAH),
                params = mapOf("count" to withdrawalAnimals.map { it.animalId }.distinct().size.toString()))
        }

        // ── IMMÉDIAT : quarantaines dépassées ──
        val overdueQ = input.quarantines.filter {
            it.deletedAt == null && it.status == QuarantineStatus.ACTIVE && it.plannedEndDate?.isBefore(today) == true && it.animalId in aliveIds
        }
        if (overdueQ.isNotEmpty()) out += Recommendation(ActionKind.QUARANTINE_OVERDUE, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH, DecisionDomain.HEALTH,
            animalIds = overdueQ.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.WOAH, DecisionSourceIds.SARGISON), params = mapOf("count" to overdueQ.size.toString()))

        // ── IMMÉDIAT : foyer sanitaire ──
        input.healthRecords.filter { it.deletedAt == null && !it.recordDate.isBefore(today.minusDays(30)) && !it.diagnosis.isNullOrBlank() && it.animalId in aliveIds }
            .groupBy { it.diagnosis!!.trim().lowercase() }
            .filterValues { recs -> recs.map { it.animalId }.distinct().size >= 3 }
            .forEach { (diag, recs) ->
                out += Recommendation(ActionKind.DISEASE_CLUSTER, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH, DecisionDomain.HEALTH,
                    animalIds = recs.map { it.animalId }.distinct(), evidence = EvidenceLevel.ESTABLISHED,
                    sourceIds = listOf(DecisionSourceIds.SARGISON, DecisionSourceIds.MERCK),
                    params = mapOf("count" to recs.map { it.animalId }.distinct().size.toString(), "label" to diag))
            }

        // ── IMMÉDIAT : pertes de poids ──
        val losing = evals.filter { AnimalFlag.WEIGHT_LOSS in it.flags }
        if (losing.isNotEmpty()) out += Recommendation(ActionKind.WEIGHT_LOSS, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH, DecisionDomain.GROWTH,
            animalIds = losing.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.SARGISON), params = mapOf("count" to losing.size.toString()))

        // ── NEC : maigreur en fin de gestation (toxémie) — IMMÉDIAT CRITIQUE ──
        val thinLate = evals.filter { AnimalFlag.LOW_BCS in it.flags && it.animalId in ctx.lateGestationIds }
        if (thinLate.isNotEmpty()) out += Recommendation(ActionKind.BCS_LOW_LATE_GESTATION, DecisionHorizon.IMMEDIATE, DecisionPriority.CRITICAL, DecisionDomain.NUTRITION,
            animalIds = thinLate.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.PUGH, DecisionSourceIds.BCS_OSU), params = mapOf("count" to thinLate.size.toString()))
        val thinOther = evals.filter { AnimalFlag.LOW_BCS in it.flags && it.animalId !in ctx.lateGestationIds }
        if (thinOther.isNotEmpty()) out += Recommendation(ActionKind.BCS_LOW, DecisionHorizon.SHORT_TERM, DecisionPriority.HIGH, DecisionDomain.NUTRITION,
            animalIds = thinOther.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.BCS_OSU), params = mapOf("count" to thinOther.size.toString()))
        val bcsLoss = evals.filter { e ->
            val ordered = BodyConditionMetrics.orderedScores(ctx.bcsByAnimal[e.animalId].orEmpty())
            val delta = if (ordered.size >= 2) ordered.last().score - ordered[ordered.size - 2].score else null
            delta != null && delta <= -0.5
        }
        if (bcsLoss.isNotEmpty()) out += Recommendation(ActionKind.BCS_LOSS, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH, DecisionDomain.NUTRITION,
            animalIds = bcsLoss.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.SARGISON, DecisionSourceIds.BCS_OSU), params = mapOf("count" to bcsLoss.size.toString()))
        val reproIds = alive.filter { it.category in setOf(AnimalCategory.BREEDING_EWE, AnimalCategory.RAM) }.map { it.id }.toSet()
        val bcsStale = evals.filter { AnimalFlag.BCS_STALE in it.flags && it.animalId in reproIds }
        if (bcsStale.isNotEmpty()) out += Recommendation(ActionKind.BCS_SCORING_DUE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.DATA,
            animalIds = bcsStale.map { it.animalId }, evidence = EvidenceLevel.INSUFFICIENT,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.BCS_OSU), params = mapOf("count" to bcsStale.size.toString()))

        // ── Parasitisme ciblé (OPG / FAMACHA) ──
        val parasiteAnimals = input.coprology.filter { it.deletedAt == null && it.animalId in aliveIds }
            .groupBy { it.animalId }
            .mapNotNull { (id, tests) ->
                val last = tests.maxByOrNull { it.testDate }
                val epg = last?.epg
                val fam = last?.famachaScore
                if ((epg != null && epg >= AnimalScoring.HIGH_EPG) || (fam != null && fam >= AnimalScoring.HIGH_FAMACHA)) id else null
            }
        if (parasiteAnimals.size >= 3) out += Recommendation(ActionKind.PARASITE_CLUSTER, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH, DecisionDomain.HEALTH,
            animalIds = parasiteAnimals, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.KAPLAN, DecisionSourceIds.FAMACHA, DecisionSourceIds.SARGISON), params = mapOf("count" to parasiteAnimals.size.toString()))
        else if (parasiteAnimals.isNotEmpty()) out += Recommendation(ActionKind.PARASITE_WATCH, DecisionHorizon.SHORT_TERM, DecisionPriority.HIGH, DecisionDomain.HEALTH,
            animalIds = parasiteAnimals, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.KAPLAN, DecisionSourceIds.FAMACHA), params = mapOf("count" to parasiteAnimals.size.toString()))

        // ── Stocks ──
        DashboardIntelligence.stockForecasts(input.stocks, input.distributions, today).forEach { f ->
            val cover = f.daysOfCover ?: return@forEach
            if (cover > DashboardIntelligence.RUNOUT_WARN_DAYS) return@forEach
            out += Recommendation(ActionKind.STOCK_RUNOUT,
                if (cover <= DashboardIntelligence.RUNOUT_CRITICAL_DAYS) DecisionHorizon.IMMEDIATE else DecisionHorizon.SHORT_TERM,
                if (cover <= DashboardIntelligence.RUNOUT_CRITICAL_DAYS) DecisionPriority.CRITICAL else DecisionPriority.HIGH,
                DecisionDomain.NUTRITION, lotId = f.stockId, dueDate = f.runOutDate, evidence = EvidenceLevel.ESTIMATED,
                sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO), params = mapOf("days" to cover.toInt().toString()))
        }
        val lowStocks = input.stocks.filter { it.deletedAt == null && it.id in input.lowStockIds }
        if (lowStocks.isNotEmpty()) out += Recommendation(ActionKind.LOW_STOCK, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.NUTRITION,
            evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA), params = mapOf("count" to lowStocks.size.toString()))

        // ── Vaccins ──
        val latest = input.latestVaccinations.filter { it.deletedAt == null && it.animalId in aliveIds }
        val overdueV = latest.filter { it.nextDueDate?.isBefore(today) == true }
        if (overdueV.isNotEmpty()) out += Recommendation(ActionKind.VACCINE_OVERDUE, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH, DecisionDomain.HEALTH,
            animalIds = overdueV.map { it.animalId }.distinct(), dueDate = overdueV.mapNotNull { it.nextDueDate }.minOrNull(),
            evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.WOAH, DecisionSourceIds.PUGH), params = mapOf("count" to overdueV.size.toString()))
        val dueV = latest.filter { v -> val due = v.nextDueDate ?: return@filter false; !due.isBefore(today) && !due.isAfter(today.plusDays(30)) }
        if (dueV.isNotEmpty()) out += Recommendation(ActionKind.VACCINE_DUE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.HEALTH,
            animalIds = dueV.map { it.animalId }.distinct(), dueDate = dueV.mapNotNull { it.nextDueDate }.minOrNull(),
            evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.WOAH, DecisionSourceIds.PUGH), params = mapOf("count" to dueV.size.toString()))
        // Fenêtre 30–60 j (vaccinesDue déjà chargé, enfin exploité) → moyen terme.
        val midV = input.vaccinesDue.filter { v -> val due = v.nextDueDate ?: return@filter false; due.isAfter(today.plusDays(30)) && !due.isAfter(today.plusDays(60)) && v.animalId in aliveIds }
        if (midV.isNotEmpty()) out += Recommendation(ActionKind.VACCINE_DUE, DecisionHorizon.MEDIUM_TERM, DecisionPriority.LOW, DecisionDomain.HEALTH,
            animalIds = midV.map { it.animalId }.distinct(), dueDate = midV.mapNotNull { it.nextDueDate }.minOrNull(),
            evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.WOAH, DecisionSourceIds.PUGH), params = mapOf("count" to midV.size.toString()))

        // ── Agnelages imminents (diagnostics) ──
        val upcoming = input.pregnancyChecks.filter { c ->
            c.deletedAt == null && c.animalId in aliveIds && c.result != PregnancyResult.NEGATIVE &&
                c.expectedKindlingDate?.let { !it.isBefore(today) && !it.isAfter(today.plusDays(DashboardIntelligence.KINDLING_PREP_DAYS)) } == true
        }
        if (upcoming.isNotEmpty()) {
            val minDate = upcoming.mapNotNull { it.expectedKindlingDate }.minOrNull()!!
            val days = ChronoUnit.DAYS.between(today, minDate)
            out += Recommendation(ActionKind.KINDLING_SOON, if (days <= 3) DecisionHorizon.IMMEDIATE else DecisionHorizon.SHORT_TERM,
                if (days <= 3) DecisionPriority.HIGH else DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
                animalIds = upcoming.map { it.animalId }.distinct(), dueDate = minDate, evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.PUGH, DecisionSourceIds.FAO),
                params = mapOf("count" to upcoming.size.toString(), "days" to days.toString()))
        }
        // Agnelage ESTIMÉ depuis saillie sans diagnostic.
        val checkedIds = input.pregnancyChecks.filter { it.deletedAt == null }.map { it.animalId }.toSet()
        val gestationByBreed = input.breeds.associate { it.id to it.gestationLengthDays }
        val breedOf = alive.associate { it.id to it.breedId }
        val estimatedKindling = input.matings.filter { m ->
            m.deletedAt == null && m.eweId in aliveIds && m.eweId !in checkedIds
        }.mapNotNull { m ->
            val g = (breedOf[m.eweId]?.let { gestationByBreed[it] } ?: 150).toLong()
            val ekd = m.expectedKindlingDate ?: m.matingDate.plusDays(g)
            if (!ekd.isBefore(today) && !ekd.isAfter(today.plusDays(DashboardIntelligence.KINDLING_PREP_DAYS))) m.eweId to ekd else null
        }
        if (estimatedKindling.isNotEmpty()) {
            val minDate = estimatedKindling.minOf { it.second }
            out += Recommendation(ActionKind.KINDLING_ESTIMATED, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
                animalIds = estimatedKindling.map { it.first }.distinct(), dueDate = minDate, evidence = EvidenceLevel.ESTIMATED,
                sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.PUGH),
                params = mapOf("count" to estimatedKindling.map { it.first }.distinct().size.toString(), "days" to ChronoUnit.DAYS.between(today, minDate).toString()))
        }

        // ── Diagnostic de gestation (45–120 j) + en retard (>120 j) ──
        val checkDue = input.matings.filter { m ->
            m.deletedAt == null && m.eweId in aliveIds && m.eweId !in checkedIds &&
                !m.matingDate.isAfter(today.minusDays(45)) && !m.matingDate.isBefore(today.minusDays(120))
        }.map { it.eweId }.distinct()
        if (checkDue.isNotEmpty()) out += Recommendation(ActionKind.PREGNANCY_CHECK_DUE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
            animalIds = checkDue, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.MERCK, DecisionSourceIds.PUGH), params = mapOf("count" to checkDue.size.toString()))
        val kindledMothers = input.kindlings.filter { it.deletedAt == null }.map { it.motherId }.toSet()
        val checkOverdue = input.matings.filter { m ->
            m.deletedAt == null && m.eweId in aliveIds && m.eweId !in checkedIds && m.eweId !in kindledMothers &&
                m.matingDate.isBefore(today.minusDays(120))
        }.map { it.eweId }.distinct()
        if (checkOverdue.isNotEmpty()) out += Recommendation(ActionKind.PREGNANCY_CHECK_OVERDUE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
            animalIds = checkOverdue, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.MERCK, DecisionSourceIds.PUGH), params = mapOf("count" to checkOverdue.size.toString()))

        // ── Rappel pré-agnelage (entérotoxémie) : agnelage ≤42 j, pas de vaccin depuis 180 j ──
        val soonMothers = input.pregnancyChecks.filter { c ->
            c.deletedAt == null && c.result != PregnancyResult.NEGATIVE &&
                c.expectedKindlingDate?.let { !it.isBefore(today) && !it.isAfter(today.plusDays(42)) } == true
        }.map { it.animalId }.distinct()
        val vaxByAnimal = latest.groupBy { it.animalId }
        val preLambVax = soonMothers.filter { id ->
            vaxByAnimal[id].orEmpty().none { !it.vaccinationDate.isBefore(today.minusDays(180)) }
        }
        if (preLambVax.isNotEmpty()) out += Recommendation(ActionKind.PRE_LAMBING_VACCINE, DecisionHorizon.SHORT_TERM, DecisionPriority.HIGH, DecisionDomain.HEALTH,
            animalIds = preLambVax, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.PUGH, DecisionSourceIds.WOAH, DecisionSourceIds.INRA),
            params = mapOf("count" to preLambVax.size.toString()))

        // ── Pesées périmées ──
        val growingCategories = setOf(AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.FATTENING, AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB)
        val stale = alive.filter { a ->
            a.category in growingCategories &&
                (ctx.weighingsByAnimal[a.id].orEmpty().maxOfOrNull { it.weighingDate }?.isBefore(today.minusDays(DashboardIntelligence.STALE_WEIGHING_DAYS)) ?: true)
        }
        if (stale.isNotEmpty()) out += Recommendation(ActionKind.WEIGHING_STALE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.GROWTH,
            animalIds = stale.map { it.id }, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO), params = mapOf("count" to stale.size.toString()))

        // ── Sevrage 60–90 j + en retard >90 j ──
        val weanCandidates = input.lambs.filter { l ->
            l.deletedAt == null && l.outcome == LambOutcome.LIVE && l.weaningDate == null && l.deathDate == null && l.animalId in aliveIds &&
                ctx.kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, today) in 60..90 } == true
        }
        if (weanCandidates.isNotEmpty()) out += Recommendation(ActionKind.WEAN_PLAN, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
            animalIds = weanCandidates.mapNotNull { it.animalId }, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC), params = mapOf("count" to weanCandidates.size.toString()))
        val weanOverdue = input.lambs.filter { l ->
            l.deletedAt == null && l.outcome == LambOutcome.LIVE && l.weaningDate == null && l.deathDate == null && l.animalId in aliveIds &&
                ctx.kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, today) > 90 } == true
        }
        if (weanOverdue.isNotEmpty()) out += Recommendation(ActionKind.WEAN_OVERDUE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
            animalIds = weanOverdue.mapNotNull { it.animalId }, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC), params = mapOf("count" to weanOverdue.size.toString()))

        // ── Pipeline commercial ──
        val pipeline = DashboardIntelligence.commercialPipeline(alive, input.weighings.filter { it.deletedAt == null }, today)
        if (pipeline.items.isNotEmpty()) out += Recommendation(ActionKind.COMMERCIAL_READY, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.ECONOMICS,
            animalIds = pipeline.items.map { it.animalId }, dueDate = pipeline.items.minOfOrNull { it.date }, evidence = EvidenceLevel.ESTIMATED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO), params = mapOf("count" to pipeline.items.size.toString()))

        // ── Flushing + examen aptitude béliers (BSE) avant campagne ──
        val nextCampaign = input.campaigns.filter { it.deletedAt == null && !it.startDate.isBefore(today) && !it.startDate.isAfter(today.plusDays(45)) }.minByOrNull { it.startDate }
        if (nextCampaign != null) {
            out += Recommendation(ActionKind.FLUSHING_PREP, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.NUTRITION,
                dueDate = nextCampaign.startDate, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC),
                params = mapOf("days" to ChronoUnit.DAYS.between(today, nextCampaign.startDate).toString()))
            val rams = alive.filter { it.category == AnimalCategory.RAM && it.sex == Sex.MALE }
            if (rams.isNotEmpty()) out += Recommendation(ActionKind.RAM_BSE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
                animalIds = rams.map { it.id }, dueDate = nextCampaign.startDate, evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.PUGH, DecisionSourceIds.MERCK), params = mapOf("count" to rams.size.toString(), "days" to ChronoUnit.DAYS.between(today, nextCampaign.startDate).toString()))
        }

        // ── Stress thermique ──
        if (input.country in setOf(FarmCountry.TUNISIA, FarmCountry.ALGERIA, FarmCountry.MOROCCO) && today.monthValue in 6..9 && alive.isNotEmpty())
            out += Recommendation(ActionKind.HEAT_STRESS_PREP, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.MANAGEMENT,
                evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAWC, DecisionSourceIds.MERCK, DecisionSourceIds.FAO))

        // ── Lait (si activé) ──
        if (input.milkEnabled) {
            val milkDrop = evals.filter { AnimalFlag.LOW_MILK in it.flags }
            if (milkDrop.isNotEmpty()) out += Recommendation(ActionKind.MILK_DROP, DecisionHorizon.IMMEDIATE, DecisionPriority.HIGH, DecisionDomain.HEALTH,
                animalIds = milkDrop.map { it.animalId }, evidence = EvidenceLevel.ESTIMATED, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.PUGH, DecisionSourceIds.FAO), params = mapOf("count" to milkDrop.size.toString()))
            val lactating = alive.filter { it.physiologicalStatus == PhysiologicalStatus.LACTATING }
            val milkStale = lactating.filter { a ->
                ctx.milkByAnimal[a.id].orEmpty().none { !it.recordDate.isBefore(today.minusDays(14)) }
            }
            if (milkStale.isNotEmpty()) out += Recommendation(ActionKind.MILK_RECORD_STALE, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.DATA,
                animalIds = milkStale.map { it.id }, evidence = EvidenceLevel.INSUFFICIENT, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO), params = mapOf("count" to milkStale.size.toString()))
            val dryOff = lactating.filter { a ->
                ctx.kindlingsByMother[a.id].orEmpty().maxOfOrNull { it.kindlingDate }?.let { ChronoUnit.DAYS.between(it, today) >= 180 } == true
            }
            if (dryOff.isNotEmpty()) out += Recommendation(ActionKind.DRY_OFF_PLAN, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.REPRODUCTION,
                animalIds = dryOff.map { it.id }, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.PUGH), params = mapOf("count" to dryOff.size.toString()))
        }

        // ── Surcharge de lot (capacité saisie) ──
        val headByLot = alive.filter { it.lotId != null }.groupingBy { it.lotId!! }.eachCount()
        input.lots.filter { it.deletedAt == null }.forEach { lot ->
            val cap = lot.capacity
            val heads = headByLot[lot.id] ?: 0
            if (cap != null && cap > 0 && heads > cap) out += Recommendation(ActionKind.LOT_OVERCROWD, DecisionHorizon.SHORT_TERM, DecisionPriority.MEDIUM, DecisionDomain.MANAGEMENT,
                lotId = lot.id, evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAWC, DecisionSourceIds.FAO),
                params = mapOf("count" to heads.toString(), "value" to cap.toString(), "label" to lot.name))
        }

        // ── MOYEN TERME : audits ──
        val herdFertility = herdFertility(ctx)
        if (herdFertility != null && herdFertility.first >= DashboardIntelligence.MIN_EWES_SAMPLE && herdFertility.second < DashboardIntelligence.FERTILITY_WARN_PCT)
            out += Recommendation(ActionKind.FERTILITY_REVIEW, DecisionHorizon.MEDIUM_TERM, DecisionPriority.HIGH, DecisionDomain.REPRODUCTION,
                evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.INRA, DecisionSourceIds.PUGH),
                params = mapOf("value" to fmt1(herdFertility.second), "count" to herdFertility.first.toString()))
        val kindlings = input.kindlings.filter { it.deletedAt == null }
        val bornAlive = kindlings.sumOf { it.bornAliveCount }
        val neonatalDeaths = input.lambs.count { l ->
            l.deletedAt == null && l.deathDate != null && ctx.kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, l.deathDate) in 0..7 } == true
        }
        val neonatal = if (bornAlive >= DashboardIntelligence.MIN_BORN_SAMPLE) MortalityMetrics.neonatalMortalityPercent(neonatalDeaths, bornAlive).valueOrNull() else null
        if (neonatal != null && neonatal > DashboardIntelligence.NEONATAL_WARN_PCT)
            out += Recommendation(ActionKind.NEONATAL_REVIEW, DecisionHorizon.MEDIUM_TERM, DecisionPriority.HIGH, DecisionDomain.HEALTH,
                evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.PUGH, DecisionSourceIds.INRA),
                params = mapOf("value" to fmt1(neonatal), "count" to neonatalDeaths.toString()))
        val from90 = today.minusDays(90)
        val tx90 = input.transactions.filter { it.deletedAt == null && !it.transactionDate.isBefore(from90) && !it.transactionDate.isAfter(today) }
        val revenue = tx90.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expenses = tx90.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val feedCost = tx90.filter { it.type == TransactionType.EXPENSE && it.category == TransactionCategory.FEED }.sumOf { it.amount }
        val margin = if (tx90.isNotEmpty()) EconomicsMetrics.margin(revenue, expenses).valueOrNull() else null
        if (margin != null && margin < 0.0) out += Recommendation(ActionKind.MARGIN_REVIEW, DecisionHorizon.MEDIUM_TERM, DecisionPriority.HIGH, DecisionDomain.ECONOMICS,
            evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO), params = mapOf("value" to fmt1(margin)))
        val feedShare = if (expenses > 0.0) EconomicsMetrics.feedCostSharePercent(feedCost, expenses).valueOrNull() else null
        if (feedShare != null && feedShare > DashboardIntelligence.FEED_SHARE_WARN_PCT)
            out += Recommendation(ActionKind.FEED_COST_REVIEW, DecisionHorizon.MEDIUM_TERM, DecisionPriority.MEDIUM, DecisionDomain.ECONOMICS,
                evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC), params = mapOf("value" to fmt1(feedShare)))

        // ── LONG TERME : génétique & renouvellement ──
        val recentKindlings = kindlings.filter { !it.kindlingDate.isBefore(today.minusDays(730)) && it.fatherId != null }
        if (recentKindlings.size >= 10) {
            val top = recentKindlings.groupingBy { it.fatherId!! }.eachCount().maxByOrNull { it.value }
            if (top != null && top.value.toDouble() / recentKindlings.size > 0.60)
                out += Recommendation(ActionKind.SIRE_ROTATION, DecisionHorizon.LONG_TERM, DecisionPriority.MEDIUM, DecisionDomain.GENETICS,
                    animalIds = listOf(top.key), evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.WAGENINGEN),
                    params = mapOf("value" to fmt1(top.value.toDouble() / recentKindlings.size * 100.0)))
        }
        val breedingF = evals.filter { it.inbreedingPercent != null && it.category in setOf(AnimalCategory.BREEDING_EWE, AnimalCategory.RAM) }
        val meanF = breedingF.mapNotNull { it.inbreedingPercent }.takeIf { it.size >= 5 }?.average()
        if (meanF != null && meanF >= 6.25 && out.none { it.kind == ActionKind.SIRE_ROTATION })
            out += Recommendation(ActionKind.SIRE_ROTATION, DecisionHorizon.LONG_TERM, DecisionPriority.MEDIUM, DecisionDomain.GENETICS,
                evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.MASSEY), params = mapOf("value" to fmt1(meanF)))

        // Plan d'accouplement anti-consanguinité (HerdGenetics réutilisé, aucun doublon).
        val openEwes = alive.filter { it.sex == Sex.FEMALE && it.category == AnimalCategory.BREEDING_EWE && it.physiologicalStatus != PhysiologicalStatus.PREGNANT }.map { it.id }
        val activeRams = alive.filter { it.category == AnimalCategory.RAM && it.sex == Sex.MALE }.map { it.id }
        if (openEwes.isNotEmpty() && activeRams.isNotEmpty()) {
            val plan = HerdGenetics.matingPlan(openEwes, activeRams, ctx.pedigreeMap)
            if (plan.highCount > 0) out += Recommendation(ActionKind.MATING_RISK, DecisionHorizon.LONG_TERM, DecisionPriority.MEDIUM, DecisionDomain.GENETICS,
                evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.WAGENINGEN, DecisionSourceIds.MASSEY),
                params = mapOf("count" to plan.highCount.toString()))
        }

        val ewes = alive.filter { it.sex == Sex.FEMALE && it.category == AnimalCategory.BREEDING_EWE }
        val agedKnown = ewes.mapNotNull { e -> evalById[e.id]?.ageDays }
        if (agedKnown.size >= 10) {
            val agedPct = agedKnown.count { it >= AnimalScoring.AGED_EWE_DAYS }.toDouble() / agedKnown.size * 100.0
            if (agedPct > 25.0) out += Recommendation(ActionKind.RENEWAL_PLAN, DecisionHorizon.LONG_TERM, DecisionPriority.MEDIUM, DecisionDomain.GENETICS,
                evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.MASSEY), params = mapOf("value" to fmt1(agedPct)))
        }

        // Sélection des agnelles de renouvellement (meilleures mères + score KEEP).
        val candidates = evals.filter { it.category == AnimalCategory.EWE_LAMB && it.classification == AnimalClass.KEEP }
            .sortedByDescending { it.globalScore ?: 0.0 }.take(10)
        if (candidates.isNotEmpty()) out += Recommendation(ActionKind.REPLACEMENT_SELECTION, DecisionHorizon.LONG_TERM, DecisionPriority.LOW, DecisionDomain.GENETICS,
            animalIds = candidates.map { it.animalId }, evidence = EvidenceLevel.ESTIMATED,
            sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.MASSEY), params = mapOf("count" to candidates.size.toString()))

        // Proposition de réforme à statuquer (décision finale à l'éleveur).
        val culls = evals.filter { it.classification == AnimalClass.SELL_OR_CULL }
        if (culls.isNotEmpty()) out += Recommendation(ActionKind.CULL_REVIEW, DecisionHorizon.MEDIUM_TERM, DecisionPriority.MEDIUM, DecisionDomain.MANAGEMENT,
            animalIds = culls.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.MASSEY), params = mapOf("count" to culls.size.toString()))

        // ── Requêtes de données ciblées (guider la saisie) ──
        val missingBirth = alive.count { it.birthDate == null }
        if (missingBirth > 0) out += dataReq(ActionKind.DATA_BIRTHDATES, missingBirth, DecisionSourceIds.FAO)
        if (stale.isNotEmpty() || input.weighings.none { it.deletedAt == null }) out += dataReq(ActionKind.DATA_WEIGHING, stale.size, DecisionSourceIds.INRA)
        val noBcs = reproIds.count { ctx.bcsByAnimal[it].isNullOrEmpty() }
        if (noBcs > 0) out += dataReq(ActionKind.DATA_BCS, noBcs, DecisionSourceIds.BCS_OSU)
        val noPedigree = alive.count { it.motherId == null && it.fatherId == null }
        if (alive.isNotEmpty() && noPedigree.toDouble() / alive.size > 0.5) out += dataReq(ActionKind.DATA_PEDIGREE, noPedigree, DecisionSourceIds.SAFARI)
        if (input.matings.none { it.deletedAt == null } && kindlings.isEmpty()) out += dataReq(ActionKind.DATA_REPRO, alive.size, DecisionSourceIds.FAO)
        if (input.transactions.none { it.deletedAt == null }) out += dataReq(ActionKind.DATA_ECON, alive.size, DecisionSourceIds.FAO)

        val priorityOrder = DecisionPriority.entries.toTypedArray()
        return out.sortedWith(compareBy<Recommendation> { it.horizon.ordinal }.thenBy { priorityOrder.indexOf(it.priority) }.thenBy { it.dueDate ?: LocalDate.MAX })
    }

    private fun dataReq(kind: ActionKind, count: Int, source: String): Recommendation =
        Recommendation(kind, DecisionHorizon.MEDIUM_TERM, DecisionPriority.MEDIUM, DecisionDomain.DATA,
            evidence = EvidenceLevel.INSUFFICIENT, sourceIds = listOf(source, DecisionSourceIds.ILRI),
            params = mapOf("count" to count.toString()))

    private fun herdFertility(ctx: ScoringContext): Pair<Int, Double>? {
        val cycles = ctx.eweCycles.values.filter { it.exposed > 0 }
        if (cycles.isEmpty()) return null
        val pct = ReproductionMetrics.fertilityPercent(cycles.count { it.lambed > 0 }, cycles.size).valueOrNull() ?: return null
        return cycles.size to pct
    }

    internal fun fmt1(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
}