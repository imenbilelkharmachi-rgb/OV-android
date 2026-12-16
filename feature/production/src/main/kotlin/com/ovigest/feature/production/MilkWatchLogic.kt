package com.ovigest.feature.production

import com.ovigest.core.domain.model.AlertSeverity
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.MilkRecord
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT PILOTAGE LAITIER — signal de chute de lait par brebis.
 *
 * [baselineLiters] = moyenne des totaux journaliers des séances de MÊME signature
 * (matin/soir/unique) sur les ≤ 3 jours antérieurs retenus ; [baselineDays] = nombre
 * de jours réellement retenus. [dropPercent] = (référence − dernier jour) / référence × 100.
 * Aucune valeur n'est interpolée : tout provient de traites réellement enregistrées.
 */
data class MilkDropSignal(
    val animalId: String,
    val lastDate: LocalDate,
    val lastLiters: Double,
    val baselineLiters: Double,
    val baselineDays: Int,
    val dropPercent: Double,
    val severity: AlertSeverity,
)

/**
 * Vigilance traite — règles PURES (testées JVM, pattern DryOffLogic).
 *
 * Aligne l'application sur son propre savoir intégré (production.milk_recording :
 * « baisse de 20 % sur une brebis en 3 jours → alerte mammite détectée par le registre »).
 *
 * Garanties anti-bruit (toutes documentées et testées) :
 * - seules les brebis VIVANTES, femelles, au statut LACTATING sont analysées
 *   (réutilisation de MilkingSessionLogic.eligibleEwes : aucune duplication de règle) ;
 * - le dernier jour n'est comparé qu'à des jours de MÊME signature de session
 *   (une journée « matin seul » n'est jamais comparée à une journée complète) ;
 * - au moins 2 jours de référence dans les 14 jours précédant le dernier jour ;
 * - référence ≥ 0,2 L (les micro-volumes ne déclenchent pas d'alerte) ;
 * - le dernier jour doit dater de ≤ 3 jours (jamais d'alerte sur une donnée ancienne) ;
 * - supprimés logiques et volumes ≤ 0 exclus partout ;
 * - seuils sourcés : ≥ 20 % = WARNING, ≥ 40 % = CRITICAL.
 *
 * Le signal est un INDICATEUR : l'éleveur vérifie (mamelle, alimentation, stress) et
 * l'app trace le rappel santé. Rien n'est diagnostiqué automatiquement.
 */
internal object MilkWatchLogic {

    const val DROP_WARN_PCT = 20.0
    const val DROP_CRITICAL_PCT = 40.0
    const val MIN_BASELINE_DAYS = 2
    const val BASELINE_MAX_DAYS = 3
    const val BASELINE_WINDOW_DAYS = 14L
    const val FRESHNESS_DAYS = 3L
    const val MIN_BASELINE_LITERS = 0.2

    /** Signature d'une journée = ensemble des sessions enregistrées (null = historique non précisé). */
    private fun signature(dayRecords: List<MilkRecord>): Set<String> =
        dayRecords.map { it.session?.name ?: "UNSPECIFIED" }.toSet()

    /** Détection sur le troupeau : brebis éligibles uniquement, pire chute d'abord (tri stable). */
    fun detect(
        animals: List<Animal>,
        records: List<MilkRecord>,
        today: LocalDate,
    ): List<MilkDropSignal> {
        val eligible = MilkingSessionLogic.eligibleEwes(animals)
        if (eligible.isEmpty()) return emptyList()
        val byEwe = records
            .filter { it.deletedAt == null && it.quantityLiters > 0.0 }
            .groupBy { it.animalId }
        return eligible
            .mapNotNull { ewe -> detectForEwe(ewe.id, byEwe[ewe.id].orEmpty(), today) }
            .sortedWith(compareByDescending<MilkDropSignal> { it.dropPercent }.thenBy { it.animalId })
    }

    /**
     * Détection pour UNE brebis (historique complet ou borné : la fenêtre de référence
     * est de toute façon limitée à 14 jours). Null = pas de signal (données insuffisantes,
     * chute sous le seuil, donnée ancienne ou volume de référence trop faible).
     */
    fun detectForEwe(animalId: String, records: List<MilkRecord>, today: LocalDate): MilkDropSignal? {
        val valid = records.filter { it.deletedAt == null && it.quantityLiters > 0.0 }
        if (valid.isEmpty()) return null
        val byDay = valid.groupBy { it.recordDate }.toSortedMap()
        val lastDate = byDay.keys.last()
        if (ChronoUnit.DAYS.between(lastDate, today) > FRESHNESS_DAYS) return null
        val lastRecords = byDay.getValue(lastDate)
        val lastLiters = lastRecords.sumOf { it.quantityLiters }
        val lastSignature = signature(lastRecords)
        val earliest = lastDate.minusDays(BASELINE_WINDOW_DAYS)
        val baselineDays = byDay.entries
            .filter { (date, dayRecords) ->
                date.isBefore(lastDate) && !date.isBefore(earliest) && signature(dayRecords) == lastSignature
            }
            .takeLast(BASELINE_MAX_DAYS)
        if (baselineDays.size < MIN_BASELINE_DAYS) return null
        val baseline = baselineDays.sumOf { (_, dayRecords) -> dayRecords.sumOf { it.quantityLiters } } /
            baselineDays.size
        if (baseline < MIN_BASELINE_LITERS) return null
        val drop = (baseline - lastLiters) / baseline * 100.0
        if (drop < DROP_WARN_PCT) return null
        return MilkDropSignal(
            animalId = animalId,
            lastDate = lastDate,
            lastLiters = lastLiters,
            baselineLiters = baseline,
            baselineDays = baselineDays.size,
            dropPercent = drop,
            severity = if (drop >= DROP_CRITICAL_PCT) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
        )
    }
}