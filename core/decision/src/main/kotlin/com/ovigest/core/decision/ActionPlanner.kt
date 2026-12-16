package com.ovigest.core.decision

import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.zootech.DashboardIntelligence
import com.ovigest.core.zootech.EconomicsMetrics
import com.ovigest.core.zootech.MortalityMetrics
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Planificateur d'actions — règles gardées par un échantillon minimal (pas de bruit),
 * seuils alignés sur les références du module Conseils et du centre de pilotage existant
 * (fertilité 80 %, mortalité néonatale 5 %, part aliment 75 %, pesée 30 j, agnelage 14 j,
 * rupture de stock 7/3 j — constantes de DashboardIntelligence réutilisées telles quelles).
 * Chaque recommandation porte son niveau de preuve et ses sources ; rien n'est inventé.
 *
 * CORRECTIF K2 — les propriétés nullables des types d'AUTRES modules (StockForecast de
 * core:zootech, Vaccination de core:domain) ne peuvent pas être smart-castées :
 * capture dans des vals LOCAUX (cover, due) avant toute comparaison ou appel de méthode.
 */
internal object ActionPlanner {

    fun plan(input: DecisionInput, evals: List<AnimalEvaluation>, ctx: ScoringContext): List<Recommendation> {
        val today = input.today
        val out = mutableListOf<Recommendation>()
        val alive = input.animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val aliveIds = alive.map { it.id }.toSet()

        // ── IMMÉDIAT : délais d'attente sanitaire (sécurité alimentaire — établi) ──
        val withdrawalAnimals = input.withdrawals.filter { it.deletedAt == null && it.animalId in aliveIds }
        if (withdrawalAnimals.isNotEmpty()) {
            val until = withdrawalAnimals.mapNotNull { t ->
                listOfNotNull(t.withdrawalMeatUntil, t.withdrawalMilkUntil).maxOrNull()
            }.maxOrNull()
            out += Recommendation(
                kind = ActionKind.WITHDRAWAL_ACTIVE, horizon = DecisionHorizon.IMMEDIATE,
                priority = DecisionPriority.CRITICAL, domain = DecisionDomain.HEALTH,
                animalIds = withdrawalAnimals.map { it.animalId }.distinct(),
                dueDate = until, evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.MERCK, DecisionSourceIds.PUGH, DecisionSourceIds.WOAH),
                params = mapOf("count" to withdrawalAnimals.map { it.animalId }.distinct().size.toString()),
            )
        }

        // ── IMMÉDIAT : quarantaines dépassées ──
        val overdueQ = input.quarantines.filter {
            it.deletedAt == null && it.status == com.ovigest.core.domain.model.QuarantineStatus.ACTIVE &&
                it.plannedEndDate?.isBefore(today) == true && it.animalId in aliveIds
        }
        if (overdueQ.isNotEmpty()) out += Recommendation(
            kind = ActionKind.QUARANTINE_OVERDUE, horizon = DecisionHorizon.IMMEDIATE,
            priority = DecisionPriority.HIGH, domain = DecisionDomain.HEALTH,
            animalIds = overdueQ.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.WOAH, DecisionSourceIds.SARGISON),
            params = mapOf("count" to overdueQ.size.toString()),
        )

        // ── IMMÉDIAT : foyer sanitaire (≥3 observations même diagnostic sur 30 j) ──
        val cluster = input.healthRecords
            .filter { it.deletedAt == null && !it.recordDate.isBefore(today.minusDays(30)) && !it.diagnosis.isNullOrBlank() && it.animalId in aliveIds }
            .groupBy { it.diagnosis!!.trim().lowercase() }
            .filterValues { recs -> recs.map { it.animalId }.distinct().size >= 3 }
        cluster.forEach { (diag, recs) ->
            out += Recommendation(
                kind = ActionKind.DISEASE_CLUSTER, horizon = DecisionHorizon.IMMEDIATE,
                priority = DecisionPriority.HIGH, domain = DecisionDomain.HEALTH,
                animalIds = recs.map { it.animalId }.distinct(), evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.SARGISON, DecisionSourceIds.MERCK),
                params = mapOf("count" to recs.map { it.animalId }.distinct().size.toString(), "label" to diag),
            )
        }

        // ── IMMÉDIAT : pertes de poids (GMQ récent négatif, ≥2 pesées) ──
        val losing = evals.filter { AnimalFlag.WEIGHT_LOSS in it.flags }
        if (losing.isNotEmpty()) out += Recommendation(
            kind = ActionKind.WEIGHT_LOSS, horizon = DecisionHorizon.IMMEDIATE,
            priority = DecisionPriority.HIGH, domain = DecisionDomain.GROWTH,
            animalIds = losing.map { it.animalId }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.SARGISON),
            params = mapOf("count" to losing.size.toString()),
        )

        // ── Stocks : prévisions RÉUTILISÉES du centre de pilotage (consommation observée 30 j) ──
        // CORRECTIF K2 : 'daysOfCover' (core:zootech) capturé dans le val local 'cover'.
        val forecasts = DashboardIntelligence.stockForecasts(input.stocks, input.distributions, today)
        forecasts.forEach { f ->
            val cover = f.daysOfCover ?: return@forEach
            if (cover > DashboardIntelligence.RUNOUT_WARN_DAYS) return@forEach
            out += Recommendation(
                kind = ActionKind.STOCK_RUNOUT,
                horizon = if (cover <= DashboardIntelligence.RUNOUT_CRITICAL_DAYS) DecisionHorizon.IMMEDIATE else DecisionHorizon.SHORT_TERM,
                priority = if (cover <= DashboardIntelligence.RUNOUT_CRITICAL_DAYS) DecisionPriority.CRITICAL else DecisionPriority.HIGH,
                domain = DecisionDomain.NUTRITION, lotId = f.stockId, dueDate = f.runOutDate,
                evidence = EvidenceLevel.ESTIMATED,
                sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO),
                params = mapOf("days" to cover.toInt().toString()),
            )
        }
        val lowStocks = input.stocks.filter { it.deletedAt == null && it.id in input.lowStockIds }
        if (lowStocks.isNotEmpty()) out += Recommendation(
            kind = ActionKind.LOW_STOCK, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.NUTRITION,
            evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.INRA),
            params = mapOf("count" to lowStocks.size.toString()),
        )

        // ── Rappels vaccinaux : en retard = immédiat ; à venir ≤30 j = court terme ──
        val latest = input.latestVaccinations.filter { it.deletedAt == null && it.animalId in aliveIds }
        val overdueV = latest.filter { it.nextDueDate?.isBefore(today) == true }
        if (overdueV.isNotEmpty()) out += Recommendation(
            kind = ActionKind.VACCINE_OVERDUE, horizon = DecisionHorizon.IMMEDIATE,
            priority = DecisionPriority.HIGH, domain = DecisionDomain.HEALTH,
            animalIds = overdueV.map { it.animalId }.distinct(),
            dueDate = overdueV.mapNotNull { it.nextDueDate }.minOrNull(),
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.WOAH, DecisionSourceIds.PUGH),
            params = mapOf("count" to overdueV.size.toString()),
        )
        // CORRECTIF K2 : 'nextDueDate' (core:domain) capturé dans le val local 'due'.
        val dueV = latest.filter { v ->
            val due = v.nextDueDate ?: return@filter false
            !due.isBefore(today) && !due.isAfter(today.plusDays(30))
        }
        if (dueV.isNotEmpty()) out += Recommendation(
            kind = ActionKind.VACCINE_DUE, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.HEALTH,
            animalIds = dueV.map { it.animalId }.distinct(),
            dueDate = dueV.mapNotNull { it.nextDueDate }.minOrNull(),
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.WOAH, DecisionSourceIds.PUGH),
            params = mapOf("count" to dueV.size.toString()),
        )

        // ── Agnelages imminents (≤14 j) : ≤3 j = immédiat, sinon court terme ──
        val upcoming = input.pregnancyChecks.filter { c ->
            c.deletedAt == null && c.animalId in aliveIds && c.result != PregnancyResult.NEGATIVE &&
                c.expectedKindlingDate?.let { !it.isBefore(today) && !it.isAfter(today.plusDays(DashboardIntelligence.KINDLING_PREP_DAYS)) } == true
        }
        if (upcoming.isNotEmpty()) {
            val minDate = upcoming.mapNotNull { it.expectedKindlingDate }.minOrNull()!!
            val days = ChronoUnit.DAYS.between(today, minDate)
            out += Recommendation(
                kind = ActionKind.KINDLING_SOON,
                horizon = if (days <= 3) DecisionHorizon.IMMEDIATE else DecisionHorizon.SHORT_TERM,
                priority = if (days <= 3) DecisionPriority.HIGH else DecisionPriority.MEDIUM,
                domain = DecisionDomain.REPRODUCTION,
                animalIds = upcoming.map { it.animalId }.distinct(), dueDate = minDate,
                evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.PUGH, DecisionSourceIds.FAO),
                params = mapOf("count" to upcoming.size.toString(), "days" to days.toString()),
            )
        }

        // ── Diagnostic de gestation à prévoir (saillie 45–120 j, sans diagnostic) ──
        val checkedIds = input.pregnancyChecks.filter { it.deletedAt == null }.map { it.animalId }.toSet()
        val checkDue = input.matings.filter { m ->
            m.deletedAt == null && m.eweId in aliveIds && m.eweId !in checkedIds &&
                !m.matingDate.isAfter(today.minusDays(45)) && !m.matingDate.isBefore(today.minusDays(120))
        }.map { it.eweId }.distinct()
        if (checkDue.isNotEmpty()) out += Recommendation(
            kind = ActionKind.PREGNANCY_CHECK_DUE, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.REPRODUCTION,
            animalIds = checkDue, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.MERCK, DecisionSourceIds.PUGH),
            params = mapOf("count" to checkDue.size.toString()),
        )

        // ── Pesées périmées (jeunes en croissance, >30 j — constante du pilotage) ──
        val growingCategories = setOf(AnimalCategory.LAMB, AnimalCategory.GROWING, AnimalCategory.FATTENING, AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB)
        val stale = alive.filter { a ->
            a.category in growingCategories &&
                (ctx.weighingsByAnimal[a.id].orEmpty().maxOfOrNull { it.weighingDate }
                    ?.isBefore(today.minusDays(DashboardIntelligence.STALE_WEIGHING_DAYS)) ?: true)
        }
        if (stale.isNotEmpty()) out += Recommendation(
            kind = ActionKind.WEIGHING_STALE, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.GROWTH,
            animalIds = stale.map { it.id }, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO),
            params = mapOf("count" to stale.size.toString()),
        )

        // ── Sevrage à planifier (agneaux 60–90 j non sevrés, mère présente) ──
        val weanCandidates = input.lambs.filter { l ->
            l.deletedAt == null && l.outcome == com.ovigest.core.domain.model.LambOutcome.LIVE &&
                l.weaningDate == null && l.deathDate == null && l.animalId in aliveIds &&
                ctx.kindlingDates[l.kindlingId]?.let { kd ->
                    val age = ChronoUnit.DAYS.between(kd, today)
                    age in 60..90
                } == true
        }
        if (weanCandidates.isNotEmpty()) out += Recommendation(
            kind = ActionKind.WEAN_PLAN, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.REPRODUCTION,
            animalIds = weanCandidates.mapNotNull { it.animalId },
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC),
            params = mapOf("count" to weanCandidates.size.toString()),
        )

        // ── Pipeline commercial (réutilise DashboardIntelligence.commercialPipeline) ──
        val pipeline = DashboardIntelligence.commercialPipeline(alive, input.weighings.filter { it.deletedAt == null }, today)
        if (pipeline.items.isNotEmpty()) out += Recommendation(
            kind = ActionKind.COMMERCIAL_READY, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.ECONOMICS,
            animalIds = pipeline.items.map { it.animalId },
            dueDate = pipeline.items.minOfOrNull { it.date },
            evidence = EvidenceLevel.ESTIMATED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.FAO),
            params = mapOf("count" to pipeline.items.size.toString()),
        )

        // ── Flushing : campagne de lutte démarrant sous 45 j ──
        val nextCampaign = input.campaigns.filter {
            it.deletedAt == null && !it.startDate.isBefore(today) && !it.startDate.isAfter(today.plusDays(45))
        }.minByOrNull { it.startDate }
        if (nextCampaign != null) out += Recommendation(
            kind = ActionKind.FLUSHING_PREP, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.NUTRITION,
            dueDate = nextCampaign.startDate, evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC),
            params = mapOf("days" to ChronoUnit.DAYS.between(today, nextCampaign.startDate).toString()),
        )

        // ── Stress thermique estival (Afrique du Nord, juin–septembre) ──
        if (input.country in setOf(FarmCountry.TUNISIA, FarmCountry.ALGERIA, FarmCountry.MOROCCO) &&
            today.monthValue in 6..9 && alive.isNotEmpty()
        ) out += Recommendation(
            kind = ActionKind.HEAT_STRESS_PREP, horizon = DecisionHorizon.SHORT_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.MANAGEMENT,
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.FAWC, DecisionSourceIds.MERCK, DecisionSourceIds.FAO),
        )

        // ── MOYEN TERME : audits de performance (gardes d'échantillon identiques au pilotage) ──
        val herdFertility = herdFertility(input, ctx)
        if (herdFertility != null && herdFertility.first >= DashboardIntelligence.MIN_EWES_SAMPLE &&
            herdFertility.second < DashboardIntelligence.FERTILITY_WARN_PCT
        ) out += Recommendation(
            kind = ActionKind.FERTILITY_REVIEW, horizon = DecisionHorizon.MEDIUM_TERM,
            priority = DecisionPriority.HIGH, domain = DecisionDomain.REPRODUCTION,
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.INRA, DecisionSourceIds.PUGH),
            params = mapOf("value" to fmt1(herdFertility.second), "count" to herdFertility.first.toString()),
        )

        val kindlings = input.kindlings.filter { it.deletedAt == null }
        val bornAlive = kindlings.sumOf { it.bornAliveCount }
        val neonatalDeaths = input.lambs.count { l ->
            l.deletedAt == null && l.deathDate != null &&
                ctx.kindlingDates[l.kindlingId]?.let { ChronoUnit.DAYS.between(it, l.deathDate) in 0..7 } == true
        }
        val neonatal = if (bornAlive >= DashboardIntelligence.MIN_BORN_SAMPLE)
            MortalityMetrics.neonatalMortalityPercent(neonatalDeaths, bornAlive).valueOrNull() else null
        if (neonatal != null && neonatal > DashboardIntelligence.NEONATAL_WARN_PCT) out += Recommendation(
            kind = ActionKind.NEONATAL_REVIEW, horizon = DecisionHorizon.MEDIUM_TERM,
            priority = DecisionPriority.HIGH, domain = DecisionDomain.HEALTH,
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.PUGH, DecisionSourceIds.INRA),
            params = mapOf("value" to fmt1(neonatal), "count" to neonatalDeaths.toString()),
        )

        val from90 = today.minusDays(90)
        val tx90 = input.transactions.filter { it.deletedAt == null && !it.transactionDate.isBefore(from90) && !it.transactionDate.isAfter(today) }
        val revenue = tx90.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expenses = tx90.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val feedCost = tx90.filter { it.type == TransactionType.EXPENSE && it.category == TransactionCategory.FEED }.sumOf { it.amount }
        val margin = if (tx90.isNotEmpty()) EconomicsMetrics.margin(revenue, expenses).valueOrNull() else null
        if (margin != null && margin < 0.0) out += Recommendation(
            kind = ActionKind.MARGIN_REVIEW, horizon = DecisionHorizon.MEDIUM_TERM,
            priority = DecisionPriority.HIGH, domain = DecisionDomain.ECONOMICS,
            evidence = EvidenceLevel.ESTABLISHED, sourceIds = listOf(DecisionSourceIds.FAO),
            params = mapOf("value" to fmt1(margin)),
        )
        val feedShare = if (expenses > 0.0) EconomicsMetrics.feedCostSharePercent(feedCost, expenses).valueOrNull() else null
        if (feedShare != null && feedShare > DashboardIntelligence.FEED_SHARE_WARN_PCT) out += Recommendation(
            kind = ActionKind.FEED_COST_REVIEW, horizon = DecisionHorizon.MEDIUM_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.ECONOMICS,
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.INRA, DecisionSourceIds.NRC),
            params = mapOf("value" to fmt1(feedShare)),
        )

        // ── LONG TERME : génétique & renouvellement ──
        val recentKindlings = kindlings.filter { !it.kindlingDate.isBefore(today.minusDays(730)) && it.fatherId != null }
        if (recentKindlings.size >= 10) {
            val bySire = recentKindlings.groupingBy { it.fatherId!! }.eachCount()
            val top = bySire.maxByOrNull { it.value }
            if (top != null && top.value.toDouble() / recentKindlings.size > 0.60) out += Recommendation(
                kind = ActionKind.SIRE_ROTATION, horizon = DecisionHorizon.LONG_TERM,
                priority = DecisionPriority.MEDIUM, domain = DecisionDomain.GENETICS,
                animalIds = listOf(top.key), evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.WAGENINGEN),
                params = mapOf("value" to fmt1(top.value.toDouble() / recentKindlings.size * 100.0)),
            )
        }
        val breedingF = evals.filter { it.inbreedingPercent != null && it.category in setOf(AnimalCategory.BREEDING_EWE, AnimalCategory.RAM) }
        val meanF = breedingF.mapNotNull { it.inbreedingPercent }.takeIf { it.size >= 5 }?.average()
        if (meanF != null && meanF >= 6.25 && out.none { it.kind == ActionKind.SIRE_ROTATION }) out += Recommendation(
            kind = ActionKind.SIRE_ROTATION, horizon = DecisionHorizon.LONG_TERM,
            priority = DecisionPriority.MEDIUM, domain = DecisionDomain.GENETICS,
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.MASSEY),
            params = mapOf("value" to fmt1(meanF)),
        )

        val ewes = alive.filter { it.sex == com.ovigest.core.domain.model.Sex.FEMALE && it.category == AnimalCategory.BREEDING_EWE }
        val agedKnown = ewes.mapNotNull { e -> evals.firstOrNull { it.animalId == e.id }?.ageDays }
        if (agedKnown.size >= 10) {
            val agedPct = agedKnown.count { it >= AnimalScoring.AGED_EWE_DAYS }.toDouble() / agedKnown.size * 100.0
            if (agedPct > 25.0) out += Recommendation(
                kind = ActionKind.RENEWAL_PLAN, horizon = DecisionHorizon.LONG_TERM,
                priority = DecisionPriority.MEDIUM, domain = DecisionDomain.GENETICS,
                evidence = EvidenceLevel.ESTABLISHED,
                sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.SAFARI, DecisionSourceIds.MASSEY),
                params = mapOf("value" to fmt1(agedPct)),
            )
        }

        // ── Complétude des données (lacunes explicites, jamais de valeur inventée) ──
        val missingBirth = alive.count { it.birthDate == null }
        val noReproRecords = input.matings.isEmpty() && kindlings.isEmpty()
        if (alive.isNotEmpty() && (missingBirth.toDouble() / alive.size > 0.20 || stale.size > alive.size / 2 || noReproRecords)) {
            out += Recommendation(
                kind = ActionKind.DATA_COMPLETION, horizon = DecisionHorizon.MEDIUM_TERM,
                priority = DecisionPriority.MEDIUM, domain = DecisionDomain.DATA,
                evidence = EvidenceLevel.INSUFFICIENT,
                sourceIds = listOf(DecisionSourceIds.FAO, DecisionSourceIds.ILRI),
                params = mapOf("count" to missingBirth.toString()),
            )
        }

        val priorityOrder = DecisionPriority.entries.toTypedArray()
        return out.sortedWith(
            compareBy<Recommendation> { it.horizon.ordinal }
                .thenBy { priorityOrder.indexOf(it.priority) }
                .thenBy { it.dueDate ?: LocalDate.MAX },
        )
    }

    /** Fertilité de troupeau : (brebis ayant agnelé / brebis exposées) × 100, campagnes enregistrées prioritaires. */
    private fun herdFertility(input: DecisionInput, ctx: ScoringContext): Pair<Int, Double>? {
        val cycles = ctx.eweCycles.values.filter { it.exposed > 0 }
        if (cycles.isEmpty()) return null
        val exposed = cycles.size
        val lambed = cycles.count { it.lambed > 0 }
        val pct = ReproductionMetrics.fertilityPercent(lambed, exposed).valueOrNull() ?: return null
        return exposed to pct
    }

    internal fun fmt1(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
}