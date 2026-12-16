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
 *
 * LOT RESSOURCES+ (additif) : [knownOwnerKeys] complète [options] pour l'audit
 * d'associations orphelines. Différences volontaires et documentées :
 * - animaux via observePedigreeLinks (TOUS les animaux, y compris supprimés logiquement :
 *   une lignée n'est jamais cassée, une ressource liée à un animal vendu/mort/supprimé
 *   logiquement n'est PAS orpheline) ;
 * - plans NON filtrés sur active (un plan en pause existe toujours) ;
 * - clé FARM incluse (les fichiers généraux ne sont jamais orphelins).
 */
@Singleton
class ResourceOwnerDirectory @Inject constructor(
    private val flock: FlockRepository,
    private val tasks: TaskAssistantRepository,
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

    /**
     * LOT RESSOURCES+ — ensemble COMPLET des clés d'association existantes (« type:id »),
     * pour l'audit d'orphelins (ResourceAnalytics.insights). Lecture seule, réactif.
     */
    val knownOwnerKeys: Flow<Set<String>> = combine(
        flock.observePedigreeLinks(),
        flock.observeLots(),
        flock.observeLocations(),
        tasks.observePlans(),
    ) { animals, lots, locations, plans ->
        buildSet {
            add(ResourceFilters.FARM_KEY)
            animals.forEach { add("${EntityTypes.ANIMAL}:${it.id}") }
            lots.forEach { add("${EntityTypes.LOT}:${it.id}") }
            locations.forEach { add("${EntityTypes.LOCATION}:${it.id}") }
            plans.forEach { add("${TaskEntityTypes.PLAN}:${it.id}") }
        }
    }
}