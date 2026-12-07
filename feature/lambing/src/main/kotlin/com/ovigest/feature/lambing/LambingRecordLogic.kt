package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.zootech.ReproductionMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Avertissements NON bloquants de la saisie d'agnelage (vérifications d'éleveur). */
enum class RecordWarning { SHORT_INTERVAL, YOUNG_MOTHER, GESTATION_GAP }

/**
 * LOT 1 — règles pures de la chaîne reproduction → agnelage.
 * - Une saillie déjà liée à un agnelage non supprimé est « consommée » : elle n'est plus candidate.
 * - Une saillie postérieure à la mise bas est biologiquement impossible : exclue.
 * - Suggestion : la saillie dont la date prévisionnelle est la plus proche de la mise bas.
 * - Intervalle court : moins de 240 j (~8 mois ; cible professionnelle 8–12 mois) → avertissement.
 * - Écart à la date prévisionnelle supérieur à 7 j → avertissement (vérifier, jamais corriger).
 */
internal object LambingRecordLogic {

    const val SHORT_INTERVAL_DAYS = 240
    const val GESTATION_TOLERANCE_DAYS = 7L

    fun candidateMatings(
        matings: List<Mating>,
        kindlings: List<Kindling>,
        kindlingDate: LocalDate,
    ): List<Mating> {
        val consumed = kindlings.asSequence()
            .filter { it.deletedAt == null }
            .mapNotNull { it.matingId }
            .toSet()
        return matings
            .filter { it.deletedAt == null && it.id !in consumed && !it.matingDate.isAfter(kindlingDate) }
            .sortedByDescending { it.matingDate }
    }

    fun suggestMating(candidates: List<Mating>, kindlingDate: LocalDate): String? =
        candidates.minWithOrNull(
            compareBy<Mating> { mating ->
                mating.expectedKindlingDate
                    ?.let { abs(ChronoUnit.DAYS.between(it, kindlingDate)) }
                    ?: Long.MAX_VALUE
            }.thenByDescending { it.matingDate },
        )?.id

    fun warnings(
        mother: Animal?,
        kindlings: List<Kindling>,
        date: LocalDate,
        mating: Mating?,
    ): List<RecordWarning> {
        val result = mutableListOf<RecordWarning>()
        if (mother != null &&
            (mother.category == AnimalCategory.EWE_LAMB || mother.category == AnimalCategory.LAMB)
        ) {
            result += RecordWarning.YOUNG_MOTHER
        }
        val previous = kindlings
            .filter { it.deletedAt == null && it.kindlingDate.isBefore(date) }
            .maxByOrNull { it.kindlingDate }
        if (previous != null) {
            val interval = ReproductionMetrics
                .lambingIntervalDays(previous.kindlingDate, date)
                .valueOrNull()
            if (interval != null && interval < SHORT_INTERVAL_DAYS) {
                result += RecordWarning.SHORT_INTERVAL
            }
        }
        val expected = mating?.expectedKindlingDate
        if (expected != null && abs(ChronoUnit.DAYS.between(expected, date)) > GESTATION_TOLERANCE_DAYS) {
            result += RecordWarning.GESTATION_GAP
        }
        return result
    }
}