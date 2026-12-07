package com.ovigest.core.database.repository

import com.ovigest.core.database.dao.DashboardDomainDao
import com.ovigest.core.database.mapper.toDomain
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.repository.DashboardDomainRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DashboardDomainRepositoryImpl @Inject constructor(
    private val dao: DashboardDomainDao,
) : DashboardDomainRepository {
    override fun observeAllLambs(): Flow<List<LambBirth>> =
        dao.observeAllLambs().map { list -> list.map { it.toDomain() } }

    override fun observeAllWeighings(): Flow<List<Weighing>> =
        dao.observeAllWeighings().map { list -> list.map { it.toDomain() } }

    override fun observeAllTreatments(): Flow<List<Treatment>> =
        dao.observeAllTreatments().map { list -> list.map { it.toDomain() } }

    override fun observeAllRecords(): Flow<List<HealthRecord>> =
        dao.observeAllRecords().map { list -> list.map { it.toDomain() } }

    override fun observeAllCoprology(): Flow<List<CoprologyTest>> =
        dao.observeAllCoprology().map { list -> list.map { it.toDomain() } }

    override fun observeAllVaccinations(): Flow<List<Vaccination>> =
        dao.observeAllVaccinations().map { list -> list.map { it.toDomain() } }
}