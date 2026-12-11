package com.ovigest.feature.flock

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.PedigreeLink
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate
import java.time.Period

/** Synthèse de la liste affichée (périmètre filtré visible, pas le cheptel complet). */
data class FlockListSummary(
    val total: Int = 0,
    val alive: Int = 0,
    val females: Int = 0,
    val males: Int = 0,
)

/**
 * Occupation d'un lot : effectif réel vs capacité déclarée.
 * [assigned] = animaux actifs rattachés (tous statuts de vie, historique compris) ;
 * [alive] = vivants seuls (base du calcul d'occupation et de surcharge).
 * [occupancyPercent] peut dépasser 100 % (surcharge) ; null si capacité absente ou ≤ 0.
 */
data class LotOccupancy(
    val lot: Lot,
    val assigned: Int,
    val alive: Int,
    val females: Int,
    val males: Int,
    val occupancyPercent: Double?,
    val overCapacity: Boolean,
    val nearCapacity: Boolean,
)

/** Descendant d'un animal (mère et/ou père = animal courant). Champs nullable si tombstone. */
data class ProgenyEntry(
    val id: String,
    val code: String,
    val sex: Sex?,
    val lifeStatus: LifeStatus?,
    val birthDate: LocalDate?,
    val viaMother: Boolean,
    val viaFather: Boolean,
)

/** Âge calendaire exact (années / mois / jours), base de l'affichage localisé. */
data class AgeParts(val years: Int, val months: Int, val days: Int)

/**
 * LOT CHEPTEL+ — moteur analytique pur du module Cheptel (même pattern que
 * HealthAnalytics / GrowthAnalytics / ReproductionAnalytics).
 *
 * Réutilise core/zootech (FlockMetrics) pour les classes d'âge ; n'implémente
 * AUCUNE logique déjà couverte ailleurs (structure globale → dashboard,
 * consanguinité → genetics, PDF → reports). Seuil « presque plein » : 90 %.
 */
object FlockAnalytics {

    const val NEAR_CAPACITY_PERCENT = 90.0

    fun listSummary(animals: List<Animal>): FlockListSummary {
        val rows = animals.filter { it.deletedAt == null }
        val alive = rows.filter { it.lifeStatus == LifeStatus.ALIVE }
        return FlockListSummary(
            total = rows.size,
            alive = alive.size,
            females = alive.count { it.sex == Sex.FEMALE },
            males = alive.count { it.sex == Sex.MALE },
        )
    }

    /**
     * Occupation par lot, dans l'ordre de la liste de lots fournie (déjà triée par nom).
     * Le pourcentage est calculé directement (alive × 100 / capacité) et NON via
     * FlockMetrics.sharePercent : une surcharge (> 100 %) est un résultat valide ici,
     * alors que sharePercent refuse part > total. Animaux supprimés exclus par défense.
     */
    fun lotOccupancies(lots: List<Lot>, animals: List<Animal>): List<LotOccupancy> {
        val rows = animals.filter { it.deletedAt == null }
        val byLot = rows.groupBy { it.lotId }
        return lots.map { lot ->
            val members = byLot[lot.id].orEmpty()
            val alive = members.filter { it.lifeStatus == LifeStatus.ALIVE }
            val capacity = lot.capacity?.takeIf { it > 0 }
            val percent = capacity?.let { alive.size.toDouble() * 100.0 / it }
            LotOccupancy(
                lot = lot,
                assigned = members.size,
                alive = alive.size,
                females = alive.count { it.sex == Sex.FEMALE },
                males = alive.count { it.sex == Sex.MALE },
                occupancyPercent = percent,
                overCapacity = capacity != null && alive.size > capacity,
                nearCapacity = percent != null && percent >= NEAR_CAPACITY_PERCENT &&
                    !(capacity != null && alive.size > capacity),
            )
        }
    }

    /** Animaux actifs vivants sans lot (à affecter) — supprimés exclus par défense. */
    fun unassignedAlive(animals: List<Animal>): Int =
        animals.count { it.deletedAt == null && it.lotId == null && it.lifeStatus == LifeStatus.ALIVE }

    /**
     * Descendants directs via les maillons de généalogie (inclut les tombstones :
     * lignée jamais cassée). Jointure avec les animaux actifs pour sexe/statut/naissance ;
     * un descendant supprimé logiquement reste listé avec son code seul.
     * Tri : naissance décroissante (inconnues en fin), puis code.
     */
    fun progeny(animalId: String, links: List<PedigreeLink>, animals: List<Animal>): List<ProgenyEntry> {
        val byId = animals.filter { it.deletedAt == null }.associateBy { it.id }
        return links.asSequence()
            .filter { it.id != animalId && (it.motherId == animalId || it.fatherId == animalId) }
            .map { link ->
                val animal = byId[link.id]
                ProgenyEntry(
                    id = link.id,
                    code = link.code,
                    sex = animal?.sex,
                    lifeStatus = animal?.lifeStatus,
                    birthDate = animal?.birthDate,
                    viaMother = link.motherId == animalId,
                    viaFather = link.fatherId == animalId,
                )
            }
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<ProgenyEntry> { it.birthDate ?: LocalDate.MIN }
                    .thenBy { it.code },
            )
            .toList()
    }

    /** Âge calendaire ; null si naissance inconnue ou future (jamais de valeur inventée). */
    fun ageParts(birthDate: LocalDate?, today: LocalDate): AgeParts? {
        if (birthDate == null || birthDate.isAfter(today)) return null
        val period = Period.between(birthDate, today)
        return AgeParts(period.years, period.months, period.days)
    }
}