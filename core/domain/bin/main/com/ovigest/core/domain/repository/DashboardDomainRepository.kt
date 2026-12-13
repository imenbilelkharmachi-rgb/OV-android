package com.ovigest.core.domain.repository

import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import kotlinx.coroutines.flow.Flow

/**
 * LOT 2 — Lectures globales (tous animaux) nécessaires aux agrégats du tableau de bord.
 * Lecture seule, réactive, sans limite de lignes : les statistiques de période sont exactes.
 */
interface DashboardDomainRepository {
    fun observeAllLambs(): Flow<List<LambBirth>>
    fun observeAllWeighings(): Flow<List<Weighing>>
    fun observeAllTreatments(): Flow<List<Treatment>>
    fun observeAllRecords(): Flow<List<HealthRecord>>
    fun observeAllCoprology(): Flow<List<CoprologyTest>>
    fun observeAllVaccinations(): Flow<List<Vaccination>>
}