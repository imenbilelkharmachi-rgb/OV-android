package com.ovigest.feature.taskassistant

import androidx.annotation.StringRes
import com.ovigest.core.domain.model.TaskAnimalRef
import com.ovigest.core.domain.model.TaskCampaignRef
import com.ovigest.core.domain.model.TaskDomain
import com.ovigest.core.domain.model.TaskKindlingRef
import com.ovigest.core.domain.model.TaskMaintenanceRef
import com.ovigest.core.domain.model.TaskPriority
import com.ovigest.core.domain.model.TaskQuarantineRef
import com.ovigest.core.domain.model.TaskStockRef
import com.ovigest.core.domain.model.TaskVaccinationRef
import com.ovigest.core.domain.model.TaskWeighingRef
import com.ovigest.core.domain.model.TaskWithdrawalRef
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Suggestion dérivée de données RÉELLES (aucune invention) : id déterministe pour
 * clés LazyColumn stables, catalogKey = planification en un tap via le catalogue.
 *
 * Aligné sur le domaine réel :
 *  - TaskStockRef expose `thresholdKg` (seuil d'alerte) → stock sous seuil ;
 *  - TaskCampaignRef.end est nullable → agnelage dérivé (fin + 150 j) UNIQUEMENT si fin connue ;
 *  - les suggestions d'agnelage relèvent de TaskDomain.REPRODUCTION.
 *
 * LOT TA-INTELLIGENCE (additif) :
 *  - [priority] : urgence DÉRIVÉE (retard → CRITICAL/HIGH), jamais stockée ; trie l'affichage ;
 *  - [planNotes] : contexte PUREMENT factuel (codes animaux, noms, dates ISO) reporté dans les
 *    notes du plan créé — aucune phrase localisée (le moteur reste pur, sans Context Android) ;
 *  - cinq familles de signaux supplémentaires : rappels vaccinaux, fins d'attente sanitaire,
 *    libérations de quarantaine, agnelages CONFIRMÉS (diagnostics), maintenance planifiée ;
 *  - déduplication : une suggestion déjà planifiée (marqueur [markerFor] dans les notes d'un
 *    plan actif à occurrence ouverte) disparaît ; les routines couvertes (pesée, préparation
 *    d'agnelage de campagne) sont masquées si un plan équivalent a une occurrence ouverte proche.
 */
data class TaskSuggestion(
    val id: String,
    val domain: TaskDomain,
    val date: LocalDate,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    val args: List<Any> = emptyList(),
    val catalogKey: String? = null,
    /** Urgence dérivée ; NORMAL par défaut (comportement historique des suggestions simples). */
    val priority: TaskPriority = TaskPriority.NORMAL,
    /** Contexte factuel (codes, noms, dates) reporté dans les notes du plan créé. null = aucun. */
    val planNotes: String? = null,
)

object TaskSuggestionEngine {

    const val WEIGH_GAP_DAYS = 30L
    const val LAMBING_WINDOW_DAYS = 42L
    private const val LAMBING_PREP_OFFSET = 35L
    private const val GESTATION_DAYS = 150L

    // ---- LOT TA-INTELLIGENCE : fenêtres d'actionnabilité (documentées, bornées) ----
    /** Rappel vaccinal proposé s'il échoit dans les 14 jours (ou s'il est déjà en retard). */
    const val BOOSTER_LOOKAHEAD_DAYS = 14L
    /** Fin d'attente sanitaire proposée dans les 7 jours (la vente/collecte se prépare à J-7). */
    const val WITHDRAWAL_LOOKAHEAD_DAYS = 7L
    /** Libération de quarantaine proposée dans les 7 jours (ou en retard). */
    const val QUARANTINE_LOOKAHEAD_DAYS = 7L
    /** Agnelage confirmé : préparation proposée 7 jours avant la date prévisionnelle. */
    const val KINDLING_PREP_OFFSET = 7L
    /** Fenêtre des agnelages confirmés pris en compte (21 jours). */
    const val KINDLING_WINDOW_DAYS = 21L
    /** Maintenance planifiée proposée dans les 7 jours (ou en retard). */
    const val MAINTENANCE_LOOKAHEAD_DAYS = 7L
    /** Nombre maximal de tâches de maintenance proposées (les plus proches d'abord). */
    const val MAX_MAINTENANCE_SUGGESTIONS = 10
    /** Borne dure du nombre total de suggestions (liste bornée, déterministe). */
    const val MAX_SUGGESTIONS = 30

    private val MARKER_REGEX = Regex("\\[ta-sug:([^\\]\\n]+)]")

    /**
     * Marqueur interne apposé dans les notes d'un plan créé depuis une suggestion :
     * permet la déduplication EXACTE (cette suggestion disparaît, les autres restent).
     * Placé en DERNIÈRE ligne ; [contextFrom] le retire pour l'affichage.
     */
    fun markerFor(suggestionId: String): String = "[ta-sug:$suggestionId]"

    /** Identifiant de suggestion à l'origine d'un plan (notes), ou null si absent/illisible. */
    fun suggestionIdFrom(notes: String?): String? {
        if (notes.isNullOrBlank()) return null
        return MARKER_REGEX.find(notes)?.groupValues?.get(1)?.trim()?.ifBlank { null }
    }

    /** Notes d'un plan nettoyées du marqueur interne (affichage du contexte factuel). */
    fun contextFrom(notes: String?): String? {
        if (notes.isNullOrBlank()) return null
        return notes.replace(MARKER_REGEX, "").trim().ifBlank { null }
    }

    /**
     * Calcule les suggestions du jour. Les cinq paramètres historiques conservent leur
     * comportement EXACT (mêmes ids, mêmes dates, mêmes arguments) ; les signaux et la
     * couverture sont ADDITIFS et optionnels (défaut = indisponible → aucune suggestion inventée).
     *
     * @param coveredSuggestionIds ids de suggestions déjà planifiées (occurrence ouverte) → masquées.
     * @param coveredRoutineKeys clés de catalogue à occurrence ouverte proche → masquent les
     *   suggestions génériques de pesée et de préparation d'agnelage de campagne (pas les alertes
     *   de stock, ni les signaux nominatifs santé/infra qui restent propres à leur sujet).
     */
    fun suggest(
        today: LocalDate,
        animals: List<TaskAnimalRef>,
        campaigns: List<TaskCampaignRef>,
        stocks: List<TaskStockRef>,
        weighings: List<TaskWeighingRef>,
        vaccinations: List<TaskVaccinationRef> = emptyList(),
        withdrawals: List<TaskWithdrawalRef> = emptyList(),
        quarantines: List<TaskQuarantineRef> = emptyList(),
        kindlings: List<TaskKindlingRef> = emptyList(),
        maintenance: List<TaskMaintenanceRef> = emptyList(),
        coveredSuggestionIds: Set<String> = emptySet(),
        coveredRoutineKeys: Set<String> = emptySet(),
    ): List<TaskSuggestion> {
        val out = mutableListOf<TaskSuggestion>()

        // 1) Stock sous le seuil d'alerte (seuil renseigné et strictement positif).
        //    Alerte : jamais masquée par une routine d'inventaire (le réappro est urgent).
        stocks.forEach { stock ->
            val threshold = stock.thresholdKg
            if (threshold != null && threshold > 0.0 &&
                stock.quantityKg.isFinite() && stock.quantityKg <= threshold
            ) {
                out += TaskSuggestion(
                    id = "stock.${stock.id}",
                    domain = TaskDomain.NUTRITION,
                    date = today,
                    titleRes = R.string.ta_sug_stock_title,
                    bodyRes = R.string.ta_sug_stock_body,
                    args = listOf(stock.name, stock.quantityKg, threshold),
                    catalogKey = "nutrition_stock",
                    priority = TaskPriority.HIGH,
                )
            }
        }

        // 2) Pesée : première pesée manquante, ou écart > seuil. Masquée si une routine
        //    de pesée (growth_weigh) a déjà une occurrence ouverte proche.
        if (animals.isNotEmpty() && "growth_weigh" !in coveredRoutineKeys) {
            val last = weighings.maxOfOrNull { it.date }
            if (last == null) {
                out += TaskSuggestion(
                    id = "weigh.first",
                    domain = TaskDomain.GROWTH,
                    date = today,
                    titleRes = R.string.ta_sug_first_weigh_title,
                    bodyRes = R.string.ta_sug_first_weigh_body,
                    catalogKey = "growth_weigh",
                )
            } else {
                val gap = ChronoUnit.DAYS.between(last, today)
                if (gap > WEIGH_GAP_DAYS) {
                    out += TaskSuggestion(
                        id = "weigh.gap",
                        domain = TaskDomain.GROWTH,
                        date = today,
                        titleRes = R.string.ta_sug_weigh_title,
                        bodyRes = R.string.ta_sug_weigh_body,
                        args = listOf(gap),
                        catalogKey = "growth_weigh",
                    )
                }
            }
        }

        // 3) Préparation d'agnelage ESTIMÉE : dérivée de la fin de campagne (+ gestation),
        //    si connue. Complémentaire des agnelages confirmés (règle 7) : l'estimation couvre
        //    les brebis non diagnostiquées. Masquée si une routine lambing_prep est déjà ouverte.
        if ("lambing_prep" !in coveredRoutineKeys) {
            campaigns.forEach { campaign ->
                val end = campaign.end ?: return@forEach
                val lambing = end.plusDays(GESTATION_DAYS)
                val days = ChronoUnit.DAYS.between(today, lambing)
                if (days in 0..LAMBING_WINDOW_DAYS) {
                    val prep = lambing.minusDays(LAMBING_PREP_OFFSET)
                    out += TaskSuggestion(
                        id = "lambing.${campaign.id}",
                        domain = TaskDomain.REPRODUCTION,
                        date = if (prep.isBefore(today)) today else prep,
                        titleRes = R.string.ta_sug_lambing_title,
                        bodyRes = R.string.ta_sug_lambing_body,
                        args = listOf(campaign.name, days),
                        catalogKey = "lambing_prep",
                        priority = TaskPriority.HIGH,
                    )
                }
            }
        }

        // 4) Rappels vaccinaux : groupés par vaccin (un plan par vaccin, tous les animaux en notes).
        //    En retard → CRITICAL ; à échoir sous 14 j → HIGH. Animaux vivants uniquement (adaptateur).
        val boosterHorizon = today.plusDays(BOOSTER_LOOKAHEAD_DAYS)
        vaccinations.filter { !it.nextDueDate.isAfter(boosterHorizon) }
            .groupBy { it.vaccineId }
            .forEach { (vaccineId, doses) ->
                val name = doses.first().vaccineName
                val earliest = doses.minOf { it.nextDueDate }
                val latest = doses.maxOf { it.nextDueDate }
                val overdue = earliest.isBefore(today)
                val days = if (overdue) ChronoUnit.DAYS.between(earliest, today)
                else ChronoUnit.DAYS.between(today, earliest)
                val codes = doses.map { it.animalCode }.distinct().sorted()
                val notes = buildString {
                    append(name).append('\n')
                    append(codes.joinToString(", "))
                    append('\n').append(earliest)
                    if (latest != earliest) append(" → ").append(latest)
                }
                out += TaskSuggestion(
                    id = "booster.$vaccineId",
                    domain = TaskDomain.HEALTH,
                    date = if (overdue) today else earliest,
                    titleRes = R.string.ta_sug_booster_title,
                    bodyRes = if (overdue) R.string.ta_sug_booster_body_overdue else R.string.ta_sug_booster_body_soon,
                    args = listOf(name, doses.size, days),
                    catalogKey = "health_vaccine",
                    priority = if (overdue) TaskPriority.CRITICAL else TaskPriority.HIGH,
                    planNotes = notes,
                )
            }

        // 5) Fins d'attente sanitaire (viande/lait) : groupées par médicament, dans les 7 jours.
        //    La tâche est due le jour de la levée (vente/collecte à autoriser). HIGH (conformité).
        val withdrawalHorizon = today.plusDays(WITHDRAWAL_LOOKAHEAD_DAYS)
        data class Ending(val ref: TaskWithdrawalRef, val end: LocalDate)
        val endings = withdrawals.mapNotNull { ref ->
            val relevant = listOfNotNull(ref.meatUntil, ref.milkUntil)
                .filter { !it.isBefore(today) && !it.isAfter(withdrawalHorizon) }
            if (relevant.isEmpty()) null else Ending(ref, relevant.min())
        }
        endings.groupBy { it.ref.medicationId ?: it.ref.medicationName }.forEach { (key, group) ->
            val name = group.first().ref.medicationName
            val earliest = group.minOf { it.end }
            val days = ChronoUnit.DAYS.between(today, earliest)
            val animalCount = group.map { it.ref.animalId }.distinct().size
            val notes = group.map { it.ref }.distinctBy { it.animalId }.sortedBy { it.animalCode }
                .joinToString("\n") { ref ->
                    val parts = mutableListOf<String>()
                    ref.meatUntil?.let { parts += "viande $it" }
                    ref.milkUntil?.let { parts += "lait $it" }
                    "${ref.animalCode} : ${parts.joinToString(", ")}"
                }
            out += TaskSuggestion(
                id = "withdrawal.$key",
                domain = TaskDomain.HEALTH,
                date = earliest,
                titleRes = R.string.ta_sug_withdrawal_title,
                bodyRes = if (days == 0L) R.string.ta_sug_withdrawal_body_today else R.string.ta_sug_withdrawal_body_soon,
                args = if (days == 0L) listOf(name, animalCount) else listOf(name, animalCount, days),
                catalogKey = "health_withdrawal_end",
                priority = TaskPriority.HIGH,
                planNotes = notes,
            )
        }

        // 6) Libérations de quarantaine : une suggestion groupée (les animaux sont en notes).
        //    En retard → CRITICAL ; à échoir sous 7 j → HIGH. Sans date planifiée → aucune invention.
        val quarantineHorizon = today.plusDays(QUARANTINE_LOOKAHEAD_DAYS)
        val releasable = quarantines.mapNotNull { q ->
            val end = q.plannedEndDate ?: return@mapNotNull null
            if (end.isAfter(quarantineHorizon)) null else q to end
        }
        if (releasable.isNotEmpty()) {
            val earliest = releasable.minOf { it.second }
            val overdue = earliest.isBefore(today)
            val days = if (overdue) ChronoUnit.DAYS.between(earliest, today)
            else ChronoUnit.DAYS.between(today, earliest)
            val notes = releasable.sortedBy { it.first.animalCode }.joinToString("\n") { (q, end) ->
                "${q.animalCode} : ${q.startDate} → $end"
            }
            out += TaskSuggestion(
                id = "quarantine.release",
                domain = TaskDomain.HEALTH,
                date = if (overdue) today else earliest,
                titleRes = R.string.ta_sug_quarantine_title,
                bodyRes = if (overdue) R.string.ta_sug_quarantine_body_overdue else R.string.ta_sug_quarantine_body_soon,
                args = listOf(releasable.size, days),
                catalogKey = "health_quarantine_release",
                priority = if (overdue) TaskPriority.CRITICAL else TaskPriority.HIGH,
                planNotes = notes,
            )
        }

        // 7) Agnelages CONFIRMÉS (diagnostics positifs) : préparation 7 j avant le premier.
        //    Données réelles, distinctes de l'estimation de campagne (règle 3). HIGH.
        val kindlingHorizon = today.plusDays(KINDLING_WINDOW_DAYS)
        val confirmed = kindlings.filter { !it.expectedDate.isBefore(today) && !it.expectedDate.isAfter(kindlingHorizon) }
        if (confirmed.isNotEmpty()) {
            val first = confirmed.minOf { it.expectedDate }
            val days = ChronoUnit.DAYS.between(today, first)
            val prep = first.minusDays(KINDLING_PREP_OFFSET)
            val codes = confirmed.map { it.animalCode }.distinct().sorted()
            val notes = buildString {
                append(codes.joinToString(", ")).append('\n').append(first)
            }
            out += TaskSuggestion(
                id = "kindling.confirmed",
                domain = TaskDomain.REPRODUCTION,
                date = if (prep.isBefore(today)) today else prep,
                titleRes = R.string.ta_sug_kindling_title,
                bodyRes = R.string.ta_sug_kindling_body,
                args = listOf(confirmed.size, days),
                catalogKey = "lambing_prep",
                priority = TaskPriority.HIGH,
                planNotes = notes,
            )
        }

        // 8) Maintenance planifiée (Infrastructures) : les plus proches, bornées.
        //    En retard → HIGH ; à échoir sous 7 j → NORMAL. La clôture reste dans Infrastructures.
        val maintenanceHorizon = today.plusDays(MAINTENANCE_LOOKAHEAD_DAYS)
        maintenance.filter { !it.dueDate.isAfter(maintenanceHorizon) }
            .sortedWith(compareBy({ it.dueDate }, { it.id }))
            .take(MAX_MAINTENANCE_SUGGESTIONS)
            .forEach { task ->
                val overdue = task.dueDate.isBefore(today)
                val days = if (overdue) ChronoUnit.DAYS.between(task.dueDate, today)
                else ChronoUnit.DAYS.between(today, task.dueDate)
                out += TaskSuggestion(
                    id = "maintenance.${task.id}",
                    domain = TaskDomain.INFRASTRUCTURE,
                    date = if (overdue) today else task.dueDate,
                    titleRes = R.string.ta_sug_maintenance_title,
                    bodyRes = if (overdue) R.string.ta_sug_maintenance_body_overdue else R.string.ta_sug_maintenance_body_soon,
                    args = listOf(task.title, days),
                    catalogKey = "infra_maintenance",
                    priority = if (overdue) TaskPriority.HIGH else TaskPriority.NORMAL,
                    planNotes = "${task.title} — ${task.dueDate}",
                )
            }

        // Déduplication exacte : une suggestion déjà planifiée (occurrence ouverte) disparaît.
        // Tri : urgence décroissante, puis échéance, puis id (déterministe). Liste bornée.
        return out.asSequence()
            .filter { it.id !in coveredSuggestionIds }
            .sortedWith(
                compareByDescending<TaskSuggestion> { it.priority.ordinal }
                    .thenBy { it.date }
                    .thenBy { it.id },
            )
            .take(MAX_SUGGESTIONS)
            .toList()
    }
}