package com.ovigest.core.decision

import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.TaskDomain
import java.time.LocalDate

/**
 * LOT DECISION+ — programme quotidien/hebdomadaire, routines et déduplication (pur, JVM).
 *
 * LOT COPILOT v2 :
 *  - A1 : toute recommandation COURT TERME sans échéance est programmée AUJOURD'HUI
 *    (« à faire dès que possible ») — plus aucune action prioritaire invisible du programme ;
 *  - A8 : les occurrences portent planId/occurrenceId → ouverture directe de l'exécution
 *    côté UI (navigation à câbler au lot suivant) ;
 *  - charge de travail : champs réservés (null tant que la source n'est pas vérifiée —
 *    aucune donnée inventée, aucun champ TaskPlan supposé) ;
 *  - matériel des nouveaux ActionKind (DATA_ANOMALY, RATION_COST_SWAP).
 *
 * Déduplication INCHANGÉE : une recommandation couverte par un plan ACTIF du catalogue
 * Assistant est marquée alreadyPlanned et retirée du programme (l'occurrence suffit).
 */
internal object TaskProgramPlanner {

    data class Organized(
        val recommendations: List<Recommendation>,
        val program: WorkProgram,
        val routines: List<RoutineSuggestion>,
    )

    fun organize(input: DecisionInput, recommendations: List<Recommendation>): Organized {
        val today = input.today
        val activeKeys = input.taskPlans.filter { it.deletedAt == null && it.active }.mapNotNull { it.catalogKey }.toSet()
        val marked = recommendations.map { rec ->
            rec.copy(
                materials = materialsFor(rec.kind),
                alreadyPlanned = catalogKeyFor(rec.kind)?.let { it in activeKeys } == true,
            )
        }
        val priorityOrder = DecisionPriority.entries.toTypedArray()
        val sorted = marked.sortedWith(
            compareBy<Recommendation> { it.horizon.ordinal }
                .thenBy { priorityOrder.indexOf(it.priority) }
                .thenBy { it.dueDate ?: LocalDate.MAX },
        )

        val planById = input.taskPlans.associateBy { it.id }
        val overdue = mutableListOf<ProgramItem>()
        val todayItems = mutableListOf<ProgramItem>()
        val week = mutableListOf<ProgramItem>()
        val weekEnd = today.plusDays(7)

        input.taskOccurrences.filter { it.deletedAt == null }.forEach { occ ->
            val plan = planById[occ.planId]
            val item = ProgramItem(
                id = "occ:" + occ.id, date = occ.dueDate, source = ProgramItemSource.TASK_OCCURRENCE,
                taskTitle = plan?.titleOverride, taskDomain = plan?.domain?.let { mapDomain(it) },
                taskStatusKey = if (occ.isOverdue(today)) "overdue" else occ.status.name.lowercase(),
                overdue = occ.isOverdue(today),
                planId = occ.planId, occurrenceId = occ.id,
            )
            when {
                occ.isOverdue(today) -> overdue += item
                occ.dueDate == today -> todayItems += item
                occ.isOpen && occ.dueDate.isAfter(today) && !occ.dueDate.isAfter(weekEnd) -> week += item
            }
        }
        sorted.filter { !it.alreadyPlanned }.forEach { rec ->
            val item = ProgramItem(
                id = "rec:" + rec.id, date = rec.dueDate ?: today,
                source = ProgramItemSource.RECOMMENDATION, recommendation = rec,
                overdue = rec.dueDate?.isBefore(today) == true,
            )
            when {
                rec.horizon == DecisionHorizon.IMMEDIATE ->
                    todayItems += item.copy(date = today)
                rec.dueDate != null && rec.dueDate!!.isBefore(today) -> overdue += item
                rec.dueDate == today -> todayItems += item
                rec.dueDate != null && !rec.dueDate!!.isAfter(weekEnd) -> week += item
                // COPILOT v2 (A1) : court terme sans échéance = à faire dès aujourd'hui.
                rec.dueDate == null && rec.horizon == DecisionHorizon.SHORT_TERM ->
                    todayItems += item.copy(date = today)
            }
        }
        val itemOrder = compareBy<ProgramItem>({ it.date }, { it.recommendation?.priority?.ordinal ?: 99 }, { it.id })
        val program = WorkProgram(
            overdue = overdue.sortedWith(itemOrder),
            today = todayItems.sortedWith(itemOrder),
            week = week.sortedWith(itemOrder),
            todayEstimatedMinutes = todayItems.mapNotNull { it.estimatedMinutes }.takeIf { it.isNotEmpty() }?.sum(),
            weekEstimatedMinutes = week.mapNotNull { it.estimatedMinutes }.takeIf { it.isNotEmpty() }?.sum(),
        )

        val gestationByBreed = input.breeds.associate { it.id to it.gestationLengthDays }
        val breedOf = input.animals.associate { it.id to it.breedId }
        val checkedIds = input.pregnancyChecks.filter { it.deletedAt == null }.map { it.animalId }.toSet()
        val lambingSoon = input.pregnancyChecks.any { c ->
            c.deletedAt == null && c.result != PregnancyResult.NEGATIVE &&
                c.expectedKindlingDate?.let { !it.isBefore(today) && !it.isAfter(today.plusDays(60)) } == true
        } || input.matings.any { m ->
            m.deletedAt == null && m.eweId !in checkedIds &&
                run {
                    val g = (breedOf[m.eweId]?.let { gestationByBreed[it] } ?: 150).toLong()
                    val ekd = m.expectedKindlingDate ?: m.matingDate.plusDays(g)
                    !ekd.isBefore(today) && !ekd.isAfter(today.plusDays(60))
                }
        }
        val routines = routineCatalog.map { (key, cadence, domain) ->
            RoutineSuggestion(
                key = key, cadence = cadence, domain = domain,
                alreadyPlanned = key in activeKeys,
                seasonActive = if (cadence == RoutineCadence.SEASONAL) lambingSoon else true,
            )
        }
        return Organized(sorted, program, routines)
    }

    private fun mapDomain(d: TaskDomain): DecisionDomain = when (d) {
        TaskDomain.FLOCK -> DecisionDomain.MANAGEMENT
        TaskDomain.HEALTH -> DecisionDomain.HEALTH
        TaskDomain.REPRODUCTION -> DecisionDomain.REPRODUCTION
        TaskDomain.NUTRITION -> DecisionDomain.NUTRITION
        TaskDomain.GROWTH -> DecisionDomain.GROWTH
        TaskDomain.PRODUCTION -> DecisionDomain.MANAGEMENT
        TaskDomain.ECONOMICS -> DecisionDomain.ECONOMICS
        TaskDomain.INFRASTRUCTURE -> DecisionDomain.MANAGEMENT
        TaskDomain.GENERAL -> DecisionDomain.MANAGEMENT
    }

    /** Clé du catalogue Assistant tâches couvrant l'action (null = pas de routine équivalente). */
    private fun catalogKeyFor(kind: ActionKind): String? = when (kind) {
        ActionKind.WEIGHING_STALE, ActionKind.DATA_WEIGHING -> "growth_weigh"
        ActionKind.BCS_SCORING_DUE, ActionKind.DATA_BCS -> "repro_bcs"
        ActionKind.VACCINE_OVERDUE, ActionKind.VACCINE_DUE, ActionKind.PRE_LAMBING_VACCINE -> "health_vaccine"
        ActionKind.PARASITE_WATCH, ActionKind.PARASITE_CLUSTER -> "health_deworm"
        ActionKind.LOW_STOCK, ActionKind.STOCK_RUNOUT, ActionKind.STOCK_ORDER, ActionKind.DATA_STOCK_USAGE -> "nutrition_stock"
        ActionKind.RATION_IMBALANCE, ActionKind.RATION_TRANSITION, ActionKind.RATION_COST_SWAP -> "nutrition_ration"
        ActionKind.KINDLING_SOON, ActionKind.KINDLING_ESTIMATED -> "lambing_prep"
        ActionKind.WITHDRAWAL_ACTIVE -> "health_withdrawal_end"
        ActionKind.QUARANTINE_OVERDUE -> "health_quarantine_release"
        ActionKind.MARGIN_REVIEW, ActionKind.FEED_COST_REVIEW, ActionKind.DATA_ECON -> "economics_review"
        ActionKind.STORAGE_CHECK -> "infra_clean"
        else -> null
    }

    /** Routines = vue en lecture du catalogue Assistant (mêmes clés, aucun contenu dupliqué). */
    private val routineCatalog: List<Triple<String, RoutineCadence, DecisionDomain>> = listOf(
        Triple("flock_water", RoutineCadence.DAILY, DecisionDomain.MANAGEMENT),
        Triple("flock_fence", RoutineCadence.WEEKLY, DecisionDomain.MANAGEMENT),
        Triple("nutrition_ration", RoutineCadence.WEEKLY, DecisionDomain.NUTRITION),
        Triple("sync_check", RoutineCadence.WEEKLY, DecisionDomain.MANAGEMENT),
        Triple("nutrition_stock", RoutineCadence.MONTHLY, DecisionDomain.NUTRITION),
        Triple("growth_weigh", RoutineCadence.MONTHLY, DecisionDomain.GROWTH),
        Triple("economics_review", RoutineCadence.MONTHLY, DecisionDomain.ECONOMICS),
        Triple("reports_register", RoutineCadence.MONTHLY, DecisionDomain.MANAGEMENT),
        Triple("repro_bcs", RoutineCadence.QUARTERLY, DecisionDomain.REPRODUCTION),
        Triple("health_deworm", RoutineCadence.QUARTERLY, DecisionDomain.HEALTH),
        Triple("infra_clean", RoutineCadence.QUARTERLY, DecisionDomain.MANAGEMENT),
        Triple("flock_hoof", RoutineCadence.SEMIANNUAL, DecisionDomain.MANAGEMENT),
        Triple("backup_restoretest", RoutineCadence.SEMIANNUAL, DecisionDomain.MANAGEMENT),
        Triple("health_vaccine", RoutineCadence.ANNUAL, DecisionDomain.HEALTH),
        Triple("growth_scale", RoutineCadence.ANNUAL, DecisionDomain.GROWTH),
        Triple("lambing_prep", RoutineCadence.SEASONAL, DecisionDomain.REPRODUCTION),
        Triple("lambing_kit", RoutineCadence.SEASONAL, DecisionDomain.REPRODUCTION),
    )

    /** Matériel nécessaire par action (table exhaustive). */
    fun materialsFor(kind: ActionKind): List<MaterialKind> = when (kind) {
        ActionKind.WITHDRAWAL_ACTIVE -> listOf(MaterialKind.GLOVES, MaterialKind.RECORDS)
        ActionKind.QUARANTINE_OVERDUE -> listOf(MaterialKind.GLOVES, MaterialKind.DISINFECTANT, MaterialKind.RECORDS)
        ActionKind.DISEASE_CLUSTER -> listOf(MaterialKind.GLOVES, MaterialKind.DISINFECTANT, MaterialKind.SYRINGE, MaterialKind.RECORDS)
        ActionKind.WEIGHT_LOSS -> listOf(MaterialKind.WEIGHING_SCALE, MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.STOCK_RUNOUT, ActionKind.LOW_STOCK -> listOf(MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.KINDLING_SOON, ActionKind.KINDLING_ESTIMATED ->
            listOf(MaterialKind.LAMBING_KIT, MaterialKind.DISINFECTANT, MaterialKind.GLOVES, MaterialKind.RECORDS)
        ActionKind.VACCINE_OVERDUE, ActionKind.VACCINE_DUE, ActionKind.PRE_LAMBING_VACCINE ->
            listOf(MaterialKind.SYRINGE, MaterialKind.VACCINE_COOLER, MaterialKind.GLOVES, MaterialKind.RECORDS)
        ActionKind.PREGNANCY_CHECK_DUE, ActionKind.PREGNANCY_CHECK_OVERDUE -> listOf(MaterialKind.SCANNER, MaterialKind.RECORDS)
        ActionKind.WEIGHING_STALE, ActionKind.DATA_WEIGHING -> listOf(MaterialKind.WEIGHING_SCALE, MaterialKind.RECORDS)
        ActionKind.WEAN_PLAN, ActionKind.WEAN_OVERDUE -> listOf(MaterialKind.WEIGHING_SCALE, MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.COMMERCIAL_READY -> listOf(MaterialKind.WEIGHING_SCALE, MaterialKind.TRANSPORT, MaterialKind.RECORDS)
        ActionKind.FLUSHING_PREP -> listOf(MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.HEAT_STRESS_PREP -> listOf(MaterialKind.WATER_TROUGH, MaterialKind.SHADE)
        ActionKind.FERTILITY_REVIEW -> listOf(MaterialKind.SCANNER, MaterialKind.RECORDS)
        ActionKind.NEONATAL_REVIEW -> listOf(MaterialKind.LAMBING_KIT, MaterialKind.RECORDS)
        ActionKind.FEED_COST_REVIEW, ActionKind.MARGIN_REVIEW -> listOf(MaterialKind.RECORDS)
        ActionKind.SIRE_ROTATION -> listOf(MaterialKind.TRANSPORT, MaterialKind.RECORDS)
        ActionKind.RENEWAL_PLAN -> listOf(MaterialKind.RECORDS, MaterialKind.EAR_TAG)
        ActionKind.DATA_COMPLETION -> listOf(MaterialKind.RECORDS, MaterialKind.EAR_TAG)
        ActionKind.BCS_LOW_LATE_GESTATION, ActionKind.BCS_LOW, ActionKind.BCS_LOSS ->
            listOf(MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.BCS_SCORING_DUE, ActionKind.DATA_BCS -> listOf(MaterialKind.RECORDS)
        ActionKind.RAM_BSE -> listOf(MaterialKind.GLOVES, MaterialKind.RECORDS)
        ActionKind.MILK_DROP -> listOf(MaterialKind.GLOVES, MaterialKind.RECORDS)
        ActionKind.MILK_RECORD_STALE -> listOf(MaterialKind.RECORDS)
        ActionKind.DRY_OFF_PLAN -> listOf(MaterialKind.RECORDS, MaterialKind.SYRINGE)
        ActionKind.PARASITE_WATCH, ActionKind.PARASITE_CLUSTER ->
            listOf(MaterialKind.DEWORMER, MaterialKind.FEC_KIT, MaterialKind.GLOVES, MaterialKind.RECORDS)
        ActionKind.CULL_REVIEW -> listOf(MaterialKind.RECORDS, MaterialKind.TRANSPORT)
        ActionKind.REPLACEMENT_SELECTION -> listOf(MaterialKind.RECORDS, MaterialKind.EAR_TAG)
        ActionKind.MATING_RISK -> listOf(MaterialKind.RECORDS)
        ActionKind.LOT_OVERCROWD -> listOf(MaterialKind.TRANSPORT, MaterialKind.RECORDS)
        ActionKind.DATA_BIRTHDATES -> listOf(MaterialKind.RECORDS, MaterialKind.EAR_TAG)
        ActionKind.DATA_PEDIGREE, ActionKind.DATA_REPRO, ActionKind.DATA_ECON -> listOf(MaterialKind.RECORDS)
        ActionKind.STOCK_ORDER -> listOf(MaterialKind.FEED_SCALE, MaterialKind.TRANSPORT, MaterialKind.RECORDS)
        ActionKind.STOCK_OVERSTOCK -> listOf(MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.STORAGE_CHECK -> listOf(MaterialKind.DISINFECTANT, MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.RATION_IMBALANCE -> listOf(MaterialKind.FEED_SCALE, MaterialKind.MINERAL_BLOCK, MaterialKind.RECORDS)
        ActionKind.RATION_TRANSITION -> listOf(MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        ActionKind.WATER_SUPPLY -> listOf(MaterialKind.WATER_TROUGH, MaterialKind.SHADE)
        ActionKind.DATA_FEED_PRICES, ActionKind.DATA_EXPIRY -> listOf(MaterialKind.RECORDS)
        ActionKind.DATA_FEED_ANALYSIS, ActionKind.DATA_STOCK_USAGE -> listOf(MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
        // ---- LOT COPILOT v2 ----
        ActionKind.DATA_ANOMALY -> listOf(MaterialKind.RECORDS, MaterialKind.EAR_TAG)
        ActionKind.RATION_COST_SWAP -> listOf(MaterialKind.FEED_SCALE, MaterialKind.RECORDS)
    }
}