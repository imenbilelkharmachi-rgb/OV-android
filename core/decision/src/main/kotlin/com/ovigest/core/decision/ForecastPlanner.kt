package com.ovigest.core.decision

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.zootech.DashboardIntelligence
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT DECISION COPILOT — anticipation des événements à 90 jours (pur, JVM, déterministe).
 *
 * Sources RÉUTILISÉES, jamais dupliquées :
 *  - agnelages confirmés = dernier diagnostic positif par brebis (date prévisionnelle réelle) ;
 *  - agnelages estimés = saillie sans diagnostic + gestation de la race (150 j par défaut,
 *    même convention qu'ActionPlanner) — marqués ESTIMATED, dédupliqués par brebis ;
 *  - sevrages = agneaux vivants non sevrés, cible 75 j (fenêtre 60–90 j du module),
 *    jamais dans le passé (ramené à aujourd'hui si déjà échue) ;
 *  - tarissements = lactation ≥ 180 j (même convention que DRY_OFF_PLAN, lait activé) ;
 *  - rappels vaccinaux, fins de quarantaine/délai d'attente, campagnes = données enregistrées ;
 *  - ruptures de stock = FeedPlan (observé établi / prévu estimé) ;
 *  - prêts à vendre = DashboardIntelligence.commercialPipeline (réutilisé tel quel).
 *
 * Charge de travail hebdomadaire = somme des effectifs concernés ; pic = semaine maximale.
 * Aucune date inventée : sans diagnostic ni saillie, la lacune « herd_gap_repro » est signalée.
 */
internal object ForecastPlanner {

    const val HORIZON_DAYS = 90L
    const val WEEK_DAYS = 7L
    const val WEAN_TARGET_DAYS = 75L
    const val DRY_OFF_LACTATION_DAYS = 180L
    const val CHECK_AFTER_MATING_DAYS = 45L

    fun plan(input: DecisionInput, alive: List<Animal>, feedPlan: FeedPlan?): ForecastTimeline? {
        if (alive.isEmpty()) return null
        val today = input.today
        val limit = today.plusDays(HORIZON_DAYS)
        val aliveIds = alive.map { it.id }.toSet()
        val events = mutableListOf<ForecastEvent>()

        fun inWindow(d: LocalDate?): Boolean = d != null && !d.isBefore(today) && !d.isAfter(limit)
        fun add(kind: ForecastKind, date: LocalDate, ids: List<String>, evidence: EvidenceLevel, label: String? = null, lotId: String? = null) {
            events += ForecastEvent(kind, date, ids.size.coerceAtLeast(1), ids, lotId, label, evidence)
        }
        fun addGrouped(kind: ForecastKind, byDate: Map<LocalDate, List<String>>, evidence: EvidenceLevel) {
            byDate.forEach { (date, ids) -> if (ids.isNotEmpty()) add(kind, date, ids.distinct(), evidence) }
        }

        // 1) Agnelages confirmés (dernier diagnostic positif, non suivi d'un agnelage)
        val kindlings = input.kindlings.filter { it.deletedAt == null }
        val kindlingsByMother = kindlings.groupBy { it.motherId }
        val latestCheck = input.pregnancyChecks.filter { it.deletedAt == null && it.animalId in aliveIds }
            .groupBy { it.animalId }.mapValues { (_, l) -> l.maxByOrNull { it.checkDate }!! }
        val confirmed = latestCheck.filter { (id, c) ->
            c.result in setOf(PregnancyResult.SINGLE, PregnancyResult.DOUBLE, PregnancyResult.MULTIPLE) &&
                inWindow(c.expectedKindlingDate) &&
                kindlingsByMother[id].orEmpty().none { !it.kindlingDate.isBefore(c.checkDate) }
        }
        addGrouped(
            ForecastKind.KINDLING,
            confirmed.values.filter { it.expectedKindlingDate != null }
                .groupBy({ it.expectedKindlingDate!! }, { it.animalId }),
            EvidenceLevel.ESTABLISHED,
        )
        // Retour EXPLICITE Int via litterSize() : lève l'ambiguïté sumOf(Int)/sumOf(Long).
        val expectedLambs = confirmed.values.sumOf { c -> litterSize(c.result) }
            .takeIf { confirmed.isNotEmpty() }

        // 2) Agnelages estimés (saillie sans diagnostic, gestation race)
        val checkedIds = input.pregnancyChecks.filter { it.deletedAt == null }.map { it.animalId }.toSet()
        val gestationByBreed = input.breeds.associate { it.id to it.gestationLengthDays }
        val breedOf = alive.associate { it.id to it.breedId }
        val estimated = mutableMapOf<String, LocalDate>()
        input.matings.filter { it.deletedAt == null && it.eweId in aliveIds && it.eweId !in checkedIds }.forEach { m ->
            val kindledAfter = kindlingsByMother[m.eweId].orEmpty().any { !it.kindlingDate.isBefore(m.matingDate) }
            if (kindledAfter) return@forEach
            val g = (breedOf[m.eweId]?.let { gestationByBreed[it] } ?: 150).toLong()
            val ekd = m.expectedKindlingDate ?: m.matingDate.plusDays(g)
            if (inWindow(ekd)) {
                val cur = estimated[m.eweId]
                if (cur == null || ekd.isBefore(cur)) estimated[m.eweId] = ekd
            }
        }
        addGrouped(ForecastKind.KINDLING_ESTIMATED, estimated.entries.groupBy({ it.value }, { it.key }), EvidenceLevel.ESTIMATED)

        // 3) Sevrages à planifier (cible 75 j)
        val kindlingDates = kindlings.associate { it.id to it.kindlingDate }
        val weanByDate = mutableMapOf<LocalDate, MutableList<String>>()
        input.lambs.filter { l ->
            l.deletedAt == null && l.outcome == LambOutcome.LIVE && l.weaningDate == null &&
                l.deathDate == null && l.animalId in aliveIds
        }.forEach { l ->
            val kd = kindlingDates[l.kindlingId] ?: return@forEach
            if (ChronoUnit.DAYS.between(kd, today) < 0) return@forEach
            val date = maxOf(kd.plusDays(WEAN_TARGET_DAYS), today)
            if (!date.isAfter(limit)) weanByDate.getOrPut(date) { mutableListOf() }.add(l.animalId!!)
        }
        addGrouped(ForecastKind.WEANING, weanByDate, EvidenceLevel.ESTABLISHED)

        // 4) Tarissements (lait activé uniquement)
        if (input.milkEnabled) {
            val dryByDate = mutableMapOf<LocalDate, MutableList<String>>()
            alive.filter { it.physiologicalStatus == PhysiologicalStatus.LACTATING }.forEach { a ->
                val last = kindlingsByMother[a.id].orEmpty().maxOfOrNull { it.kindlingDate } ?: return@forEach
                val date = last.plusDays(DRY_OFF_LACTATION_DAYS)
                if (inWindow(date)) dryByDate.getOrPut(date) { mutableListOf() }.add(a.id)
            }
            addGrouped(ForecastKind.DRY_OFF, dryByDate, EvidenceLevel.ESTABLISHED)
        }

        // 5) Rappels vaccinaux enregistrés
        val boosters = input.latestVaccinations
            .filter { it.deletedAt == null && it.animalId in aliveIds && inWindow(it.nextDueDate) }
            .groupBy { it.nextDueDate!! }.mapValues { (_, l) -> l.map { it.animalId } }
        addGrouped(ForecastKind.VACCINE_BOOSTER, boosters, EvidenceLevel.ESTABLISHED)

        // 6) Diagnostics de gestation à programmer (saillie + 45 j, sans diagnostic)
        val checkByDate = mutableMapOf<LocalDate, MutableList<String>>()
        input.matings.filter { it.deletedAt == null && it.eweId in aliveIds && it.eweId !in checkedIds }.forEach { m ->
            val date = m.matingDate.plusDays(CHECK_AFTER_MATING_DAYS)
            if (inWindow(date)) checkByDate.getOrPut(date) { mutableListOf() }.add(m.eweId)
        }
        addGrouped(ForecastKind.PREGNANCY_CHECK, checkByDate, EvidenceLevel.ESTABLISHED)

        // 7) Ruptures de stock (FeedPlan réutilisé)
        feedPlan?.stocks?.forEach { s ->
            val date = s.observedRunOutDate ?: s.projectedRunOutDate
            if (date != null && inWindow(date)) {
                add(ForecastKind.STOCK_RUNOUT, date, emptyList(), s.evidence, label = s.feedName, lotId = s.feedstuffId)
            }
        }

        // 8) Pipeline commercial (moteur zootech réutilisé)
        val pipeline = DashboardIntelligence.commercialPipeline(alive, input.weighings.filter { it.deletedAt == null }, today)
        addGrouped(
            ForecastKind.COMMERCIAL_READY,
            pipeline.items.filter { !it.date.isAfter(limit) }.groupBy({ it.date }, { it.animalId }),
            EvidenceLevel.ESTIMATED,
        )

        // 9) Campagnes de lutte à venir
        input.campaigns.filter { it.deletedAt == null && inWindow(it.startDate) }.forEach { c ->
            add(ForecastKind.MATING_CAMPAIGN, c.startDate, emptyList(), EvidenceLevel.ESTABLISHED, label = c.name)
        }

        // 10) Fins de quarantaine et de délai d'attente
        val quarantineEnds = input.quarantines
            .filter { it.deletedAt == null && it.status == QuarantineStatus.ACTIVE && it.animalId in aliveIds && inWindow(it.plannedEndDate) }
            .groupBy { it.plannedEndDate!! }.mapValues { (_, l) -> l.map { it.animalId } }
        addGrouped(ForecastKind.QUARANTINE_END, quarantineEnds, EvidenceLevel.ESTABLISHED)
        val withdrawalByDate = mutableMapOf<LocalDate, MutableList<String>>()
        input.withdrawals.filter { it.deletedAt == null && it.animalId in aliveIds }.forEach { t ->
            listOfNotNull(t.withdrawalMeatUntil, t.withdrawalMilkUntil).filter { inWindow(it) }.forEach { d ->
                withdrawalByDate.getOrPut(d) { mutableListOf() }.add(t.animalId)
            }
        }
        addGrouped(ForecastKind.WITHDRAWAL_END, withdrawalByDate, EvidenceLevel.ESTABLISHED)

        // ---- Agrégation hebdomadaire (13 × 7 j couvrent l'horizon 90 j) ----
        val weeks = (0 until 13).map { w ->
            val start = today.plusDays(w * WEEK_DAYS)
            val end = minOf(start.plusDays(WEEK_DAYS - 1), limit)
            val evs = events.filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
                .sortedWith(compareBy({ it.date }, { it.kind.ordinal }))
            ForecastWeek(start, end, evs, evs.sumOf { it.count })
        }
        val peak = weeks.filter { it.workloadCount > 0 }.maxByOrNull { it.workloadCount }?.weekStart
        val gaps = buildList {
            if (confirmed.isEmpty() && estimated.isEmpty() && input.matings.none { it.deletedAt == null }) add("herd_gap_repro")
        }
        return ForecastTimeline(
            today = today, horizonDays = HORIZON_DAYS.toInt(), weeks = weeks,
            totalEvents = events.size, peakWeekStart = peak,
            expectedKindlings = confirmed.size + estimated.size,
            expectedLambs = expectedLambs,
            expectedWeanings = weanByDate.values.sumOf { it.size },
            dataGapKeys = gaps,
        )
    }

    /**
     * Portée attendue d'un diagnostic (convention prudente : MULTIPLE = 3).
     * Retour EXPLICITE `Int` : indispensable pour résoudre la surcharge `sumOf` sans ambiguïté
     * (les littéraux d'un `when` seul sont polymorphes Int/Long → échec d'inférence).
     */
    private fun litterSize(result: PregnancyResult): Int = when (result) {
        PregnancyResult.SINGLE -> 1
        PregnancyResult.DOUBLE -> 2
        PregnancyResult.MULTIPLE -> 3
        else -> 0
    }
}