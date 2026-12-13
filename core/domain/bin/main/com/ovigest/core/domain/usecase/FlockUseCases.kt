package com.ovigest.core.domain.usecase

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Profil agrégé d'un animal (onglets identité / pesées / documents / historique). */
data class AnimalProfile(
    val animal: Animal,
    val names: List<AnimalName>,
    val weighings: List<Weighing>,
    val attachments: List<Attachment>,
    val events: List<FarmEvent>,
)

class ObserveAnimalsUseCase @Inject constructor(private val repository: FlockRepository) {
    operator fun invoke(filter: AnimalFilter = AnimalFilter()): Flow<List<Animal>> = repository.observeAnimals(filter)
}

class ObserveAnimalProfileUseCase @Inject constructor(
    private val flock: FlockRepository,
    private val growth: GrowthRepository,
    private val attachments: AttachmentRepository,
    private val events: EventRepository,
) {
    operator fun invoke(animalId: String): Flow<AnimalProfile?> = combine(
        flock.observeAnimal(animalId),
        flock.observeNames(animalId),
        growth.observeWeighings(animalId),
        attachments.observeForOwner(EntityTypes.ANIMAL, animalId),
        events.observeEventsForAnimal(animalId),
    ) { animal, names, weighings, files, timeline ->
        if (animal == null || animal.deletedAt != null) null
        else AnimalProfile(animal, names, weighings, files, timeline)
    }
}

class SaveAnimalUseCase @Inject constructor(
    private val repository: FlockRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(animal: Animal): AppResult<Animal> {
        if (animal.internalCode.isBlank()) return AppResult.failure(appError("code_required", "error_code_required"))
        if (animal.birthWeightKg != null && animal.birthWeightKg <= 0.0) return AppResult.failure(appError("weight_positive", "error_weight_positive"))
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (animal.birthDate != null && animal.birthDate.isAfter(today)) return AppResult.failure(appError("birth_date_future", "error_birth_date_future"))
        return repository.saveAnimal(animal)
    }
}

class DeleteAnimalUseCase @Inject constructor(private val repository: FlockRepository) {
    /** Suppression LOGIQUE (tombstone) : la donnée reste synchronisable. */
    suspend operator fun invoke(animalId: String): AppResult<Unit> = repository.deleteAnimal(animalId)
}

class TransferAnimalUseCase @Inject constructor(private val repository: FlockRepository) {
    suspend operator fun invoke(animalId: String, toLotId: String?, reason: String?): AppResult<Unit> =
        repository.transferAnimal(animalId, toLotId, reason)
}

class AddWeighingUseCase @Inject constructor(
    private val repository: GrowthRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(weighing: Weighing): AppResult<Weighing> {
        if (weighing.weightKg <= 0.0) return AppResult.failure(appError("weight_positive", "error_weight_positive"))
        if (weighing.animalId == null && weighing.lotId == null) return AppResult.failure(appError("weighing_target", "error_weighing_target"))
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        if (weighing.weighingDate.isAfter(today)) return AppResult.failure(appError("date_future", "error_date_future"))
        return repository.addWeighing(weighing)
    }
}

class ObserveLotHistoryUseCase @Inject constructor(private val repository: FlockRepository) {
    operator fun invoke(animalId: String): Flow<List<AnimalLotHistory>> = repository.observeLotHistory(animalId)
}

/** Noms lisibles des référentiels (race, lot, emplacement) pour l'UI. */
class ObserveReferenceNamesUseCase @Inject constructor(
    private val breeds: BreedRepository,
    private val flock: FlockRepository,
) {
    operator fun invoke(): Flow<Map<String, String>> = combine(
        breeds.observeBreeds(), flock.observeLots(), flock.observeLocations(),
    ) { breedList, lots, locations ->
        buildMap {
            breedList.forEach { put(it.id, it.name) }
            lots.forEach { put(it.id, it.name) }
            locations.forEach { put(it.id, it.name) }
        }
    }
}