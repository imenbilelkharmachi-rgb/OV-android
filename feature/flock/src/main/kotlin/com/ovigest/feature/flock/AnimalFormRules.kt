package com.ovigest.feature.flock

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate

/**
 * LOT CHEPTEL+ — règles de cohérence du formulaire animal (pures, testées).
 *
 * Ces règles COMPLÈTENT la passerelle d'écriture du repository (unicité code/boucle,
 * sexe des parents, anti-cycle, poids fini — déjà garantis là-bas, jamais dupliqués ici) :
 * elles empêchent la SAISIE incohérente en amont (catégorie vs sexe, physiologie vs sexe,
 * parent né après l'enfant) et assistent l'éleveur (suggestion de code, candidats parents).
 */
object AnimalFormRules {

    /** Catégories compatibles avec le sexe (UNKNOWN : aucune restriction). */
    fun categoriesFor(sex: Sex): List<AnimalCategory> = when (sex) {
        Sex.FEMALE -> listOf(
            AnimalCategory.BREEDING_EWE, AnimalCategory.EWE_LAMB, AnimalCategory.LAMB,
            AnimalCategory.GROWING, AnimalCategory.FATTENING,
        )
        Sex.MALE -> listOf(
            AnimalCategory.RAM, AnimalCategory.RAM_LAMB, AnimalCategory.LAMB,
            AnimalCategory.GROWING, AnimalCategory.FATTENING,
        )
        Sex.UNKNOWN -> AnimalCategory.entries.toList()
    }

    /** Ajustement automatique quand le sexe change : correspondances brebis↔bélier, agnelle↔agneau mâle. */
    fun adjustCategory(sex: Sex, category: AnimalCategory): AnimalCategory {
        if (category in categoriesFor(sex)) return category
        return when (category) {
            AnimalCategory.BREEDING_EWE -> AnimalCategory.RAM
            AnimalCategory.RAM -> AnimalCategory.BREEDING_EWE
            AnimalCategory.EWE_LAMB -> AnimalCategory.RAM_LAMB
            AnimalCategory.RAM_LAMB -> AnimalCategory.EWE_LAMB
            else -> AnimalCategory.LAMB
        }
    }

    /** Statuts physiologiques compatibles : gestante/lactation/tarie réservés aux femelles. */
    fun physioStatusesFor(sex: Sex): List<PhysiologicalStatus> = when (sex) {
        Sex.MALE -> listOf(
            PhysiologicalStatus.OPEN, PhysiologicalStatus.GROWING,
            PhysiologicalStatus.FATTENING, PhysiologicalStatus.RESTING,
        )
        Sex.FEMALE, Sex.UNKNOWN -> PhysiologicalStatus.entries.toList()
    }

    /** Repli déterministe quand le sexe change : croissance / engraissement selon la catégorie, sinon repos. */
    fun adjustPhysio(sex: Sex, category: AnimalCategory, physio: PhysiologicalStatus): PhysiologicalStatus {
        if (physio in physioStatusesFor(sex)) return physio
        return when (category) {
            AnimalCategory.FATTENING -> PhysiologicalStatus.FATTENING
            AnimalCategory.LAMB, AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB,
            AnimalCategory.GROWING,
            -> PhysiologicalStatus.GROWING
            else -> PhysiologicalStatus.RESTING
        }
    }

    /**
     * Candidats parents : sexe attendu OU inconnu (contrat du repository), soi-même exclu,
     * parent né après (ou le jour de) l'enfant exclu si les deux dates sont connues.
     * Les parents DÉCÉDÉS/VENDUS restent éligibles : un agneau né d'une brebis morte
     * à l'agnelage doit pouvoir la référencer (la généalogie ne dépend pas du statut de vie).
     *
     * CORRECTIF K2 : Animal.birthDate est une propriété publique d'un autre module
     * (core/domain) → pas de smart cast après un test null. Copie locale immutable
     * avant comparaison (sémantique strictement identique).
     */
    fun eligibleParents(
        animals: List<Animal>,
        sex: Sex,
        selfId: String?,
        childBirthDate: LocalDate?,
    ): List<Animal> = animals.filter { animal ->
        if (animal.deletedAt != null) return@filter false
        if (animal.id == selfId) return@filter false
        if (animal.sex != sex && animal.sex != Sex.UNKNOWN) return@filter false
        val parentBirth: LocalDate? = animal.birthDate
        childBirthDate == null || parentBirth == null || parentBirth.isBefore(childBirthDate)
    }

    /**
     * Suggestion de code interne à la création : préfixe OV- + compteur 4 chiffres,
     * premier numéro libre au-delà du maximum OV-xxxx existant (comparaison insensible
     * à la casse, collision avec tout code existant interdite). L'éleveur reste libre de modifier.
     */
    fun nextInternalCode(existingCodes: Collection<String>): String {
        val pattern = Regex("^OV-(\\d+)$", RegexOption.IGNORE_CASE)
        val taken = existingCodes.map { it.trim().uppercase() }.toSet()
        var next = (existingCodes.mapNotNull { code ->
            pattern.matchEntire(code.trim())?.groupValues?.get(1)?.toIntOrNull()
        }.maxOrNull() ?: 0) + 1
        var candidate = "OV-" + next.toString().padStart(4, '0')
        while (candidate.uppercase() in taken) {
            next++
            candidate = "OV-" + next.toString().padStart(4, '0')
        }
        return candidate
    }

    /** Poids strictement positif et FINI (virgule acceptée) ; null si vide/invalide (garde NF-1 alignée). */
    fun parsePositiveWeight(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /** Capacité de lot : vide autorisée (non renseignée), sinon entier ≥ 0. */
    fun isCapacityValid(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        val value = trimmed.toIntOrNull() ?: return false
        return value >= 0
    }

    /** Clé d'erreur si un parent connu est né le même jour ou après l'enfant ; null sinon. */
    fun parentBirthError(childBirthDate: LocalDate?, mother: Animal?, father: Animal?): String? {
        if (childBirthDate == null) return null
        listOfNotNull(mother, father).forEach { parent ->
            val birth = parent.birthDate ?: return@forEach
            if (!birth.isBefore(childBirthDate)) return "flock_error_parent_younger"
        }
        return null
    }

    /** Garde finale de cohérence (l'UI filtre déjà les options ; ceinture + bretelles avant écriture). */
    fun consistencyErrorKey(sex: Sex, category: AnimalCategory, physio: PhysiologicalStatus): String? {
        if (category !in categoriesFor(sex)) return "flock_error_sex_category"
        if (physio !in physioStatusesFor(sex)) return "flock_error_physio_sex"
        return null
    }
}