package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.interop.ExternalLinks
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.ResourceDao
import com.ovigest.core.database.entity.ResourceEntity
import com.ovigest.core.database.mapper.toDomain
import com.ovigest.core.database.mapper.toEntity
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.repository.ResourceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ResourceRepositoryImpl @Inject constructor(
    private val dao: ResourceDao,
    private val writer: SyncWriter,
) : ResourceRepository {

    override fun observeAll(): Flow<List<Resource>> =
        dao.observeAll().map { it.map(ResourceEntity::toDomain) }

    override fun observeForOwner(ownerType: String, ownerId: String): Flow<List<Resource>> =
        dao.observeForOwner(ownerType, ownerId).map { it.map(ResourceEntity::toDomain) }

    override suspend fun getById(id: String): Resource? = dao.getById(id)?.toDomain()

    override suspend fun saveResource(resource: Resource): AppResult<Resource> = appResultOf {
        val title = resource.title.trim()
        if (title.isEmpty()) {
            throw AppException(appError("resources_title_required", "resources_error_title_required"))
        }
        val url = resource.url?.trim()?.ifBlank { null }
        when (resource.kind) {
            ResourceKind.LINK, ResourceKind.VIDEO -> {
                if (url == null ||
                    !(url.startsWith("http://") || url.startsWith("https://")) ||
                    url.length > ExternalLinks.MAX_URL_LENGTH
                ) {
                    throw AppException(appError("resources_url_invalid", "resources_error_url_invalid"))
                }
            }
            ResourceKind.PLACE -> {
                val lat = resource.latitude
                val lng = resource.longitude
                if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                    throw AppException(appError("resources_coordinates_invalid", "resources_error_coordinates_invalid"))
                }
            }
            ResourceKind.NOTE -> Unit
        }
        if ((resource.ownerType == null) != (resource.ownerId == null)) {
            throw AppException(appError("resources_owner_invalid", "resources_error_owner_invalid"))
        }
        writer.transaction {
            val existing = dao.getById(resource.id)
            val model = resource.copy(title = title, url = url, createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insert(entity) else dao.update(entity)
            logEntity(
                EntityTypes.RESOURCE, entity.id,
                if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE,
                entity, stamp.version,
            )
            model
        }
    }

    override suspend fun deleteResource(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getById(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDelete(id, now, deviceId, stamp.version)
            log(EntityTypes.RESOURCE, id, SyncOperation.DELETE, null, stamp.version)
        }
    }
}