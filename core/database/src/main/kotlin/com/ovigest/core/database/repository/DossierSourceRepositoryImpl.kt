package com.ovigest.core.database.repository

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.DossierSourceRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.HealthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ADAPTATEUR — SEUL fichier du module qui appelle l'API des repositories existants.
 * Signatures vérifiées dans core/domain/repository/Repositories.kt :
 *   1. FlockRepository.observeAnimals(AnimalFilter): Flow<List<Animal>>   (AnimalFilter() sans arg)
 *   2. HealthRepository.observeRecords(animalId): Flow<List<HealthRecord>>
 *   3. HealthRepository.observeTreatments(animalId): Flow<List<Treatment>>
 *   4. HealthRepository.observeVaccinations(animalId): Flow<List<Vaccination>>
 *   5. HealthRepository.observeVaccines(): Flow<List<Vaccine>>            (libellés des vaccins)
 */
@Singleton
class DossierSourceRepositoryImpl @Inject constructor(
    private val flockRepository: FlockRepository,
    private val healthRepository: HealthRepository,
) : DossierSourceRepository {

    override fun observeAnimals(): Flow<List<Animal>> = flockRepository.observeAnimals(AnimalFilter())

    override suspend fun healthRecords(animalId: String): List<HealthRecord> =
        healthRepository.observeRecords(animalId).first()

    override suspend fun treatments(animalId: String): List<Treatment> =
        healthRepository.observeTreatments(animalId).first()

    override suspend fun vaccinations(animalId: String): List<Vaccination> =
        healthRepository.observeVaccinations(animalId).first()

    override suspend fun vaccineNames(): Map<String, String> =
        healthRepository.observeVaccines().first().associate { it.id to it.name }
}