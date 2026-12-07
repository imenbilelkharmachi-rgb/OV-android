package com.ovigest.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.ovigest.core.database.entity.CoprologyTestEntity
import com.ovigest.core.database.entity.HealthRecordEntity
import com.ovigest.core.database.entity.LambEntity
import com.ovigest.core.database.entity.TreatmentEntity
import com.ovigest.core.database.entity.VaccinationEntity
import com.ovigest.core.database.entity.WeighingEntity
import kotlinx.coroutines.flow.Flow

/**
 * LOT 2 — projections de lecture seule pour le tableau de bord.
 * Aucune entité ajoutée : le SCHÉMA Room reste en version 3 (aucune migration).
 */
@Dao
interface DashboardDomainDao {
    @Query("SELECT * FROM lambs WHERE deletedAt IS NULL")
    fun observeAllLambs(): Flow<List<LambEntity>>

    @Query("SELECT * FROM weighings WHERE deletedAt IS NULL ORDER BY weighingDate")
    fun observeAllWeighings(): Flow<List<WeighingEntity>>

    @Query("SELECT * FROM treatments WHERE deletedAt IS NULL")
    fun observeAllTreatments(): Flow<List<TreatmentEntity>>

    @Query("SELECT * FROM health_records WHERE deletedAt IS NULL")
    fun observeAllRecords(): Flow<List<HealthRecordEntity>>

    @Query("SELECT * FROM coprology_tests WHERE deletedAt IS NULL")
    fun observeAllCoprology(): Flow<List<CoprologyTestEntity>>

    @Query("SELECT * FROM vaccinations WHERE deletedAt IS NULL")
    fun observeAllVaccinations(): Flow<List<VaccinationEntity>>
}