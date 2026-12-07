package com.ovigest.feature.health

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import java.time.Instant

/**
 * LOT H3 — orchestration d'une session sanitaire par lot.
 *
 * - Écritures SÉQUENTIELLES : chaque record* ouvre sa transaction Room et sa version de
 *   changelog (SyncWriter). Paralléliser créerait une contention et des versions non monotones.
 * - Pas d'arrêt au premier échec : bilan honnête par animal (pattern saveSession Growth).
 * - Les délais d'attente sont CALCULÉS par le repository : le gabarit transporte les jours.
 * - `AppResult<*>` : agnostique du type de retour réel de la méthode repository.
 */
data class BatchReport(
    val outcome: HealthSessionLogic.SessionOutcome,
    val alreadyDone: Int,
    val excluded: Int,
) {
    val written: Int get() = outcome.succeeded.size
    val failed: Int get() = outcome.failed.size
}

suspend fun runTreatmentSession(
    template: Treatment,
    lotAnimals: List<Animal>,
    existing: List<Treatment>,
    now: Instant,
    newId: () -> String,
    record: suspend (Treatment) -> AppResult<*>,
): BatchReport {
    val plan = HealthSessionLogic.planTreatments(template, lotAnimals, existing, now, newId)
    val results = plan.toWrite.map { treatment -> treatment.animalId to record(treatment) }
    return BatchReport(HealthSessionLogic.summarize(results), plan.alreadyDone.size, plan.excluded.size)
}

suspend fun runVaccinationSession(
    template: Vaccination,
    lotAnimals: List<Animal>,
    existing: List<Vaccination>,
    now: Instant,
    newId: () -> String,
    record: suspend (Vaccination) -> AppResult<*>,
): BatchReport {
    val plan = HealthSessionLogic.planVaccinations(template, lotAnimals, existing, now, newId)
    val results = plan.toWrite.map { vaccination -> vaccination.animalId to record(vaccination) }
    return BatchReport(HealthSessionLogic.summarize(results), plan.alreadyDone.size, plan.excluded.size)
}