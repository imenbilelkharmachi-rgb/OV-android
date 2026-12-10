package com.ovigest.feature.resources

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.domain.model.TaskEntityTypes
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.TaskAssistantRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Annuaire des propriétaires possibles d'une ressource (animal, lot, emplacement, tâche).
 * Projection LECTURE SEULE des modules existants : aucune duplication de données,
 * aucune dépendance inter-features (les ports vivent dans core/domain).
 */
@Singleton
class ResourceOwnerDirectory @Inject constructor(
    flock: FlockRepository,
    tasks: TaskAssistantRepository,
) {
    data class OwnerOption(val type: String, val id: String, val label: String) {
        val key: String get() = "$type:$id"
    }

    val options: Flow<List<OwnerOption>> = combine(
        flock.observeAnimals(),
        flock.observeLots(),
        flock.observeLocations(),
        tasks.observePlans(),
        tasks.observeTemplates(),
    ) { animals, lots, locations, plans, templates ->
        val templateTitles = templates.associate { it.id to it.title }
        buildList {
            animals.forEach { add(OwnerOption(EntityTypes.ANIMAL, it.id, it.internalCode)) }
            lots.forEach { add(OwnerOption(EntityTypes.LOT, it.id, it.name)) }
            locations.forEach { add(OwnerOption(EntityTypes.LOCATION, it.id, it.name)) }
            plans.filter { it.active }.forEach { plan ->
                val title = plan.titleOverride?.ifBlank { null }
                    ?: plan.templateId?.let { templateTitles[it] }
                    ?: plan.catalogKey
                    ?: plan.id
                add(OwnerOption(TaskEntityTypes.PLAN, plan.id, title))
            }
        }
    }

    val names: Flow<Map<String, String>> = options.map { list -> list.associate { it.key to it.label } }
}