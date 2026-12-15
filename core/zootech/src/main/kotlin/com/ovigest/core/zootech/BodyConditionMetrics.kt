package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate

/**
 * LOT G4 — moteur PUR de la note d'état corporel (NEC), testé JVM, sans exception traversante.
 *
 * Cibles SOURCÉES du wiki de l'application (nutrition/body-condition, reproduction/mating)
 * et des références qu'il cite (INRAE 2018, Pugh, Sargison) :
 *  - avant lutte / flushing : 3,0–3,5 ; mi-gestation : 3,0 ; fin de gestation : 3,25 ;
 *    sevrage : ≥ 2,75 ; béliers : « bon état mais pas gras » (3,0–3,5).
 * Les bandes ci-dessous élargissent ces points cibles en plages d'action honnêtes ; le stade
 * de fin de gestation est dérivé des diagnostics positifs réels (≤ 42 j avant mise bas,
 * même convention que le calculateur de besoins Nutrition).
 *
 * Garanties d'honnêteté (alignées sur GrowthAnalytics / HerdGenetics) :
 *  - supprimés logiques exclus partout ; note invalide ignorée (jamais de valeur inventée) ;
 *  - dénominateur nul → null → « — » à l'affichage ;
 *  - une note = un animal (la dernière du jour / la plus récente créée départage les égalités).
 */

/** Plage cible d'un stade : [min, max] inclus, [stageKey] = clé de libellé traduite par l'UI. */
data class BcsBand(val min: Double, val max: Double, val stageKey: String)

/** Position d'une note par rapport à sa cible. UNKNOWN = pas de cible ou note invalide. */
enum class BcsStatus { BELOW, IN_BAND, ABOVE, UNKNOWN }

/** Évaluation : écart signé à la borne la plus proche (0 dans la bande, null si non évaluable). */
data class BcsAssessment(val band: BcsBand?, val status: BcsStatus, val deviation: Double?)

/** Photo d'un animal : dernière note, précédente, tendance, évaluation, fraîcheur. */
data class BcsAnimalSnapshot(
    val animalId: String,
    val internalCode: String,
    val latest: BodyConditionScore?,
    val previous: BodyConditionScore?,
    val delta: Double?,
    val assessment: BcsAssessment?,
    val stale: Boolean,
)

/** Synthèse d'un périmètre (troupeau ou lot). Tous les comptes portent sur les animaux VIVANTS. */
data class BcsGroupSummary(
    val animalCount: Int,
    val scoredCount: Int,
    val meanScore: Double?,
    val medianScore: Double?,
    val belowCount: Int,
    val inBandCount: Int,
    val aboveCount: Int,
    val unknownCount: Int,
    val staleCount: Int,
    val thin: List<BcsAnimalSnapshot>,
    val fat: List<BcsAnimalSnapshot>,
    val stale: List<BcsAnimalSnapshot>,
    val rows: List<BcsAnimalSnapshot>,
)

object BodyConditionMetrics {

    const val MIN_SCORE: Double = 0.0
    const val MAX_SCORE: Double = 5.0

    /** Fraîcheur : noter à chaque manipulation ; au-delà de 60 j la note est à renouveler. */
    const val STALE_DAYS: Long = 60L

    /** Note valide : finie et bornée [0, 5] (jamais de NaN/∞ stocké ni évalué). */
    fun isValidScore(score: Double): Boolean =
        score.isFinite() && score >= MIN_SCORE && score <= MAX_SCORE

    /**
     * Bande cible selon le sexe et le stade physiologique ACTUEL de l'animal.
     * [lateGestation] = mise bas prévue ≤ 42 j (dérivée des diagnostics positifs par le ViewModel).
     * Sexe UNKNOWN → bandes brebis par défaut (documenté). null = aucun stade documenté.
     */
    fun targetBand(
        sex: Sex,
        status: PhysiologicalStatus,
        lateGestation: Boolean = false,
    ): BcsBand? = when {
        sex == Sex.MALE && (status == PhysiologicalStatus.GROWING || status == PhysiologicalStatus.FATTENING) ->
            BcsBand(2.5, 3.5, "ram_growing")
        sex == Sex.MALE -> BcsBand(3.0, 3.5, "ram")
        status == PhysiologicalStatus.PREGNANT && lateGestation -> BcsBand(3.0, 3.5, "late_gestation")
        status == PhysiologicalStatus.PREGNANT -> BcsBand(2.75, 3.25, "mid_gestation")
        status == PhysiologicalStatus.LACTATING -> BcsBand(2.75, 3.5, "lactation")
        status == PhysiologicalStatus.OPEN -> BcsBand(2.75, 3.5, "open")
        status == PhysiologicalStatus.DRY -> BcsBand(2.75, 3.25, "dry")
        status == PhysiologicalStatus.RESTING -> BcsBand(2.5, 3.0, "resting")
        status == PhysiologicalStatus.GROWING || status == PhysiologicalStatus.FATTENING ->
            BcsBand(2.5, 3.5, "growing")
        else -> null
    }

    /** Évaluation d'une note contre sa bande. Note invalide ou bande absente → UNKNOWN. */
    fun assess(score: Double, band: BcsBand?): BcsAssessment {
        if (!isValidScore(score)) return BcsAssessment(band, BcsStatus.UNKNOWN, null)
        if (band == null) return BcsAssessment(null, BcsStatus.UNKNOWN, null)
        return when {
            score < band.min -> BcsAssessment(band, BcsStatus.BELOW, score - band.min)
            score > band.max -> BcsAssessment(band, BcsStatus.ABOVE, score - band.max)
            else -> BcsAssessment(band, BcsStatus.IN_BAND, 0.0)
        }
    }

    /** Notes actives valides, ordre chronologique (date, puis création, puis id : déterministe). */
    fun orderedScores(scores: List<BodyConditionScore>): List<BodyConditionScore> =
        scores.filter { it.deletedAt == null && isValidScore(it.score) }
            .sortedWith(compareBy({ it.scoreDate }, { it.createdAt }, { it.id }))

    /** Photo individuelle : dernière note, précédente, Δ, évaluation, fraîcheur (> 60 j). */
    fun animalSnapshot(
        animal: Animal,
        scores: List<BodyConditionScore>,
        today: LocalDate,
        lateGestation: Boolean = false,
    ): BcsAnimalSnapshot {
        val ordered = orderedScores(scores.filter { it.animalId == animal.id })
        val latest = ordered.lastOrNull()
        val previous = if (ordered.size >= 2) ordered[ordered.size - 2] else null
        val band = targetBand(animal.sex, animal.physiologicalStatus, lateGestation)
        val assessment = latest?.let { assess(it.score, band) }
        val delta = if (latest != null && previous != null) latest.score - previous.score else null
        val stale = latest == null || latest.scoreDate.isBefore(today.minusDays(STALE_DAYS))
        return BcsAnimalSnapshot(animal.id, animal.internalCode, latest, previous, delta, assessment, stale)
    }

    /**
     * Synthèse d'un périmètre. [animals] = fiches (filtrées vivantes en interne) ; [scores] =
     * notes du périmètre (filtrage défensif interne). [lateGestationIds] = animaux en fin de
     * gestation. Listes d'action triées : maigres d'abord (NEC croissante), grasses (décroissante).
     */
    fun summarize(
        animals: List<Animal>,
        scores: List<BodyConditionScore>,
        today: LocalDate,
        lateGestationIds: Set<String> = emptySet(),
    ): BcsGroupSummary {
        val alive = animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val active = scores.filter { it.deletedAt == null && isValidScore(it.score) }
        val byAnimal = active.groupBy { it.animalId }
        val rows = alive.map { animal ->
            animalSnapshot(animal, byAnimal[animal.id].orEmpty(), today, animal.id in lateGestationIds)
        }
        val latestScores = rows.mapNotNull { it.latest?.score }
        val mean = latestScores.takeIf { it.isNotEmpty() }?.average()
        val median = median(latestScores)
        val thin = rows.filter { it.assessment?.status == BcsStatus.BELOW }
            .sortedWith(compareBy({ it.latest?.score ?: Double.MAX_VALUE }, { it.internalCode }))
        val fat = rows.filter { it.assessment?.status == BcsStatus.ABOVE }
            .sortedWith(compareByDescending<BcsAnimalSnapshot> { it.latest?.score ?: 0.0 }.thenBy { it.internalCode })
        val stale = rows.filter { it.stale }.sortedBy { it.internalCode }
        val sorted = rows.sortedWith(
            compareBy<BcsAnimalSnapshot> { statusPriority(it) }
                .thenBy { it.latest?.score ?: Double.MAX_VALUE }
                .thenBy { it.internalCode },
        )
        return BcsGroupSummary(
            animalCount = alive.size,
            scoredCount = latestScores.size,
            meanScore = mean,
            medianScore = median,
            belowCount = thin.size,
            inBandCount = rows.count { it.assessment?.status == BcsStatus.IN_BAND },
            aboveCount = fat.size,
            unknownCount = rows.count { it.assessment == null || it.assessment.status == BcsStatus.UNKNOWN },
            staleCount = stale.size,
            thin = thin,
            fat = fat,
            stale = stale,
            rows = sorted,
        )
    }

    /** Ordre d'affichage : maigres (action) → grasses → inconnus → dans la cible. */
    private fun statusPriority(row: BcsAnimalSnapshot): Int = when (row.assessment?.status) {
        BcsStatus.BELOW -> 0
        BcsStatus.ABOVE -> 1
        BcsStatus.IN_BAND -> 3
        else -> 2
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}