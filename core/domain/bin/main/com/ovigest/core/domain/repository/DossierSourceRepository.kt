package com.ovigest.core.domain.repository

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import kotlinx.coroutines.flow.Flow

/** Port lecture seule pour l'assemblage des dossiers de partage (découple la feature des repos existants). */
interface DossierSourceRepository {
    fun observeAnimals(): Flow<List<Animal>>
    suspend fun healthRecords(animalId: String): List<HealthRecord>
    suspend fun treatments(animalId: String): List<Treatment>
    suspend fun vaccinations(animalId: String): List<Vaccination>

    /** Libellés des vaccins (id → nom) : Vaccination ne porte que vaccineId, le nom vit dans Vaccine. */
    suspend fun vaccineNames(): Map<String, String>
}