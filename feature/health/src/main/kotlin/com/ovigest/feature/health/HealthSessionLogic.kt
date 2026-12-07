package com.ovigest.feature.health

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import java.time.Instant
import java.time.LocalDate

/**
 * LOT H3 — moteur PUR de session sanitaire par lot.
 *
 * Pattern GrowthSessionLogic / saveSession :
 *  - le gabarit est construit une fois (dose, unité, voie, jours d'attente, prescripteur) ;
 *  - fan-out : une écriture transactionnelle PAR animal (changelog + tombstone individuels) ;
 *  - relançable : les animaux déjà saisis (même médicament/vaccin, même date) sont ignorés ;
 *  - échec partiel honnête : [SessionOutcome] distingue réussites et échecs par animal.
 *
 * Aucune I/O : identifiants et horloge injectés. K2 : val locales pour les nullables.
 */
object HealthSessionLogic {

    enum class Block { EMPTY_NAME, EMPTY_VACCINE, INVALID_DURATION, INVALID_WITHDRAWAL, FUTURE_DATE, NO_ANIMALS }

    data class TreatmentPlan(
        val toWrite: List<Treatment>,
        val alreadyDone: List<String>,
        val excluded: List<String>,
    )

    data class VaccinationPlan(
        val toWrite: List<Vaccination>,
        val alreadyDone: List<String>,
        val excluded: List<String>,
    )

    data class FailedWrite(val animalId: String, val errorCode: String)

    data class SessionOutcome(val succeeded: List<String>, val failed: List<FailedWrite>) {
        val isPartial: Boolean get() = failed.isNotEmpty() && succeeded.isNotEmpty()
        val isTotalFailure: Boolean get() = failed.isNotEmpty() && succeeded.isEmpty()
    }

    fun validateTreatment(template: Treatment, today: LocalDate): Block? {
        val duration = template.durationDays
        val meat = template.withdrawalMeatDays
        val milk = template.withdrawalMilkDays
        return when {
            template.medicationName.orEmpty().isBlank() -> Block.EMPTY_NAME
            duration != null && duration < 1 -> Block.INVALID_DURATION
            (meat != null && meat < 0) || (milk != null && milk < 0) -> Block.INVALID_WITHDRAWAL
            template.startDate.isAfter(today) -> Block.FUTURE_DATE
            else -> null
        }
    }

    fun validateVaccination(template: Vaccination, today: LocalDate): Block? = when {
        template.vaccineId.orEmpty().isBlank() -> Block.EMPTY_VACCINE
        template.vaccinationDate.isAfter(today) -> Block.FUTURE_DATE
        else -> null
    }

    /** Déduplication : animal + médicament (nom) + date de début. Un soin supprimé ne bloque pas. */
    fun planTreatments(
        template: Treatment,
        lotAnimals: List<Animal>,
        existing: List<Treatment>,
        now: Instant,
        newId: () -> String,
    ): TreatmentPlan {
        val eligible = lotAnimals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val excluded = lotAnimals
            .filter { it.deletedAt != null || it.lifeStatus != LifeStatus.ALIVE }
            .map { it.id }
        val done = existing.asSequence()
            .filter { it.deletedAt == null }
            .map { Triple(it.animalId, it.medicationName, it.startDate) }
            .toHashSet()
        val name = template.medicationName
        val date = template.startDate
        val toWrite = eligible
            .filter { Triple(it.id, name, date) !in done }
            .map { animal ->
                template.copy(
                    id = newId(), animalId = animal.id,
                    createdAt = now, updatedAt = now, deletedAt = null,
                )
            }
        val alreadyDone = eligible.map { it.id }.filter { Triple(it, name, date) in done }
        return TreatmentPlan(toWrite, alreadyDone, excluded)
    }

    /** Déduplication : animal + vaccin + date d'administration. */
    fun planVaccinations(
        template: Vaccination,
        lotAnimals: List<Animal>,
        existing: List<Vaccination>,
        now: Instant,
        newId: () -> String,
    ): VaccinationPlan {
        val eligible = lotAnimals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val excluded = lotAnimals
            .filter { it.deletedAt != null || it.lifeStatus != LifeStatus.ALIVE }
            .map { it.id }
        val done = existing.asSequence()
            .filter { it.deletedAt == null }
            .map { Triple(it.animalId, it.vaccineId, it.vaccinationDate) }
            .toHashSet()
        val vaccine = template.vaccineId
        val date = template.vaccinationDate
        val toWrite = eligible
            .filter { Triple(it.id, vaccine, date) !in done }
            .map { animal ->
                template.copy(
                    id = newId(), animalId = animal.id,
                    createdAt = now, updatedAt = now, deletedAt = null,
                )
            }
        val alreadyDone = eligible.map { it.id }.filter { Triple(it, vaccine, date) in done }
        return VaccinationPlan(toWrite, alreadyDone, excluded)
    }

    /** Agrégat honnête : chaque échec conserve le code d'erreur du repository. */
    fun summarize(results: List<Pair<String, AppResult<*>>>): SessionOutcome {
        val ok = mutableListOf<String>()
        val ko = mutableListOf<FailedWrite>()
        results.forEach { (animalId, result) ->
            if (result is AppResult.Success) {
                ok += animalId
            } else if (result is AppResult.Failure) {
                ko += FailedWrite(animalId, result.error.code)
            }
        }
        return SessionOutcome(ok, ko)
    }
}