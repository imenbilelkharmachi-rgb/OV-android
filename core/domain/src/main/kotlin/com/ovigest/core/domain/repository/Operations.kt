package com.ovigest.core.domain.repository

import com.ovigest.core.domain.model.*
import java.time.LocalDate

/** Filtres combinables de la liste du cheptel (null = ignoré). */
data class AnimalFilter(
    val search: String? = null,
    val breedId: String? = null,
    val sex: Sex? = null,
    val lifeStatus: LifeStatus? = null,
    val lotId: String? = null,
    val category: AnimalCategory? = null,
)

/** Saisie d'un agneau à la mise bas. */
data class LambDraft(
    val sex: Sex = Sex.UNKNOWN,
    val outcome: LambOutcome = LambOutcome.LIVE,
    val birthWeightKg: Double? = null,
    val weightKind: WeightKind = WeightKind.MEASURED,
    val vitality: Vitality? = null,
    val colostrumReceived: Boolean? = null,
    val adoption: Boolean = false,
    val fosterMotherId: String? = null,
    val artificialRearing: Boolean = false,
    val notes: String? = null,
)

/**
 * Saisie d'un agnelage complet. Les agneaux LIVE deviennent automatiquement des animaux
 * (mère/père/lot repris de la mère), dans une transaction unique.
 */
data class KindlingDraft(
    val motherId: String,
    val fatherId: String? = null,
    val matingId: String? = null,
    val kindlingDate: LocalDate,
    val ease: KindlingEase = KindlingEase.NORMAL,
    val notes: String? = null,
    val lambs: List<LambDraft>,
)

/** Résultat d'un agnelage : mise bas + agneaux + animaux créés. */
data class KindlingResult(
    val kindling: Kindling,
    val lambs: List<LambBirth>,
    val createdAnimals: List<Animal>,
)

/** LOT 1 — Agrégat économie : total par catégorie sur une période (lecture seule). */
data class CategoryTotal(val category: TransactionCategory, val total: Double)