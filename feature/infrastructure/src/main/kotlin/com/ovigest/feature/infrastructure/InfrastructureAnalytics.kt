package com.ovigest.feature.infrastructure

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Equipment
import com.ovigest.core.domain.model.EquipmentKind
import com.ovigest.core.domain.model.FarmLocation
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.MaintenanceStatus
import com.ovigest.core.domain.model.MaintenanceTask
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT INFRA+ — moteur analytique pur du module Infrastructure (même pattern que
 * FlockAnalytics / HealthAnalytics / GrowthAnalytics : fonctions pures, testables JVM).
 *
 * Périmètre STRICTEMENT complémentaire, aucun doublon :
 * - occupation par LOT → FlockAnalytics.lotOccupancies (module Cheptel) ;
 * - structure globale du cheptel → FlockMetrics / dashboard ;
 * - ici : occupation par EMPLACEMENT (animaux directs + via lots), urgence de
 *   maintenance, coûts par équipement et synthèse du module.
 *
 * Convention d'occupation (documentée, jamais de valeur inventée) :
 * l'emplacement DIRECT de l'animal prime ; sinon celui de son lot. Seuls les
 * animaux VIVANTS non supprimés comptent dans l'occupation. Le pourcentage peut
 * dépasser 100 % (surcharge = résultat valide, comme FlockAnalytics) ; il est null
 * si la capacité est absente ou ≤ 0. Seuil « presque plein » : 90 % (même convention
 * que FlockAnalytics.NEAR_CAPACITY_PERCENT).
 */
object InfrastructureAnalytics {

    /** Fenêtre « échéance proche » en jours (aujourd'hui inclus via DUE_TODAY). */
    const val DUE_SOON_DAYS = 7L

    /** Seuil « presque plein » (%) — aligné sur FlockAnalytics. */
    const val NEAR_CAPACITY_PERCENT = 90.0

    /** Urgence d'une tâche de maintenance, calculée depuis son statut et son échéance. */
    enum class MaintenanceUrgency { OVERDUE, DUE_TODAY, DUE_SOON, LATER, DONE, CANCELLED }

    /**
     * Occupation d'un emplacement. [directAlive] = animaux placés directement ;
     * [viaLotAlive] = animaux hébergés via un lot affecté à cet emplacement.
     * [capacity] normalisée (null si absente ou ≤ 0) ; [freePlaces] borné à 0.
     */
    data class LocationOccupancy(
        val location: FarmLocation,
        val directAlive: Int,
        val viaLotAlive: Int,
        val totalAlive: Int,
        val capacity: Int?,
        val occupancyPercent: Double?,
        val overCapacity: Boolean,
        val nearCapacity: Boolean,
        val freePlaces: Int?,
        val lots: List<Lot>,
        val equipmentCount: Int,
        val plannedTasks: Int,
        val overdueTasks: Int,
    )

    /** Coûts et jalons de maintenance d'un équipement (depuis les tâches réelles). */
    data class EquipmentCostSummary(
        val equipmentId: String,
        val purchaseCost: Double?,
        val maintenanceCost: Double,
        /** null si le coût d'achat est inconnu : jamais de total partiel présenté comme complet. */
        val totalCost: Double?,
        val doneCount: Int,
        val plannedCount: Int,
        val lastDoneDate: LocalDate?,
        val nextDueDate: LocalDate?,
    )

    /** Synthèse du module (en-têtes des onglets). Tous les compteurs par défaut à 0. */
    data class InfrastructureOverview(
        val locationCount: Int = 0,
        val equipmentCount: Int = 0,
        val aliveAnimals: Int = 0,
        val housedAnimals: Int = 0,
        val unassignedAnimals: Int = 0,
        val overCapacityLocations: Int = 0,
        val nearCapacityLocations: Int = 0,
        val plannedTasks: Int = 0,
        val overdueTasks: Int = 0,
        val dueSoonTasks: Int = 0,
        val doneTasks: Int = 0,
        val maintenanceCostTotal: Double = 0.0,
    )

    /** Emplacement effectif : direct prioritaire, sinon celui du lot de l'animal. */
    fun effectiveLocationId(animal: Animal, lotsById: Map<String, Lot>): String? =
        animal.locationId ?: animal.lotId?.let { lotsById[it]?.locationId }

    /**
     * Occupation par emplacement, triée par criticité : surcharge d'abord, puis taux
     * d'occupation décroissant (capacité inconnue en fin), puis nom. Les lignes
     * supprimées logiquement sont exclues par défense (comme les autres moteurs).
     */
    fun locationOccupancies(
        locations: List<FarmLocation>,
        lots: List<Lot>,
        animals: List<Animal>,
        equipment: List<Equipment>,
        tasks: List<MaintenanceTask>,
        today: LocalDate,
    ): List<LocationOccupancy> {
        val activeLots = lots.filter { it.deletedAt == null }
        val lotsById = activeLots.associateBy { it.id }
        val alive = animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val activeEquipment = equipment.filter { it.deletedAt == null }
        val activeTasks = tasks.filter { it.deletedAt == null }

        val directByLocation = alive.filter { it.locationId != null }
            .groupingBy { it.locationId!! }.eachCount()
        val viaByLocation = alive.filter { it.locationId == null }
            .mapNotNull { animal -> animal.lotId?.let { lotsById[it]?.locationId } }
            .groupingBy { it }.eachCount()

        return locations.filter { it.deletedAt == null }.map { location ->
            val direct = directByLocation[location.id] ?: 0
            val via = viaByLocation[location.id] ?: 0
            val total = direct + via
            val capacity = location.capacity?.takeIf { it > 0 }
            val percent = capacity?.let { total.toDouble() * 100.0 / it }
            val over = capacity != null && total > capacity
            val planned = activeTasks.filter { it.locationId == location.id && it.status == MaintenanceStatus.PLANNED }
            LocationOccupancy(
                location = location,
                directAlive = direct,
                viaLotAlive = via,
                totalAlive = total,
                capacity = capacity,
                occupancyPercent = percent,
                overCapacity = over,
                nearCapacity = percent != null && percent >= NEAR_CAPACITY_PERCENT && !over,
                freePlaces = capacity?.let { (it - total).coerceAtLeast(0) },
                lots = activeLots.filter { it.locationId == location.id },
                equipmentCount = activeEquipment.count { it.locationId == location.id },
                plannedTasks = planned.size,
                overdueTasks = planned.count { it.dueDate.isBefore(today) },
            )
        }.sortedWith(
            compareByDescending<LocationOccupancy> { it.overCapacity }
                .thenByDescending { it.occupancyPercent ?: -1.0 }
                .thenBy { it.location.name },
        )
    }

    /** Urgence d'une tâche : retard / aujourd'hui / proche (≤ 7 j) / plus tard / terminée / annulée. */
    fun urgencyOf(task: MaintenanceTask, today: LocalDate): MaintenanceUrgency = when (task.status) {
        MaintenanceStatus.DONE -> MaintenanceUrgency.DONE
        MaintenanceStatus.CANCELLED -> MaintenanceUrgency.CANCELLED
        MaintenanceStatus.PLANNED -> {
            val days = ChronoUnit.DAYS.between(today, task.dueDate)
            when {
                days < 0L -> MaintenanceUrgency.OVERDUE
                days == 0L -> MaintenanceUrgency.DUE_TODAY
                days <= DUE_SOON_DAYS -> MaintenanceUrgency.DUE_SOON
                else -> MaintenanceUrgency.LATER
            }
        }
    }

    /** Jours de retard (> 0 si l'échéance est dépassée). */
    fun daysLate(task: MaintenanceTask, today: LocalDate): Int =
        ChronoUnit.DAYS.between(task.dueDate, today).toInt()

    /** Jours restants avant échéance (≥ 0 si à venir). */
    fun daysLeft(task: MaintenanceTask, today: LocalDate): Int =
        ChronoUnit.DAYS.between(today, task.dueDate).toInt()

    /**
     * Filtre combiné statut / urgence. [urgency] ne s'applique qu'aux tâches PLANIFIÉES
     * (l'UI ne propose que OVERDUE et DUE_SOON) ; il prime sur [status].
     */
    fun filterTasks(
        tasks: List<MaintenanceTask>,
        status: MaintenanceStatus?,
        urgency: MaintenanceUrgency?,
        today: LocalDate,
    ): List<MaintenanceTask> {
        val active = tasks.filter { it.deletedAt == null }
        return when {
            urgency != null -> active.filter { it.status == MaintenanceStatus.PLANNED && urgencyOf(it, today) == urgency }
            status != null -> active.filter { it.status == status }
            else -> active
        }
    }

    /** Tri d'affichage : tâches planifiées d'abord (échéance croissante), puis le reste. */
    fun sortTasks(tasks: List<MaintenanceTask>): List<MaintenanceTask> =
        tasks.sortedWith(
            compareBy<MaintenanceTask> { it.status != MaintenanceStatus.PLANNED }
                .thenBy { it.dueDate }
                .thenBy { it.title },
        )

    /** Tâches liées à un équipement (historique), triées comme l'affichage principal. */
    fun tasksForEquipment(equipmentId: String, tasks: List<MaintenanceTask>): List<MaintenanceTask> =
        sortTasks(tasks.filter { it.deletedAt == null && it.equipmentId == equipmentId })

    /**
     * Coûts par équipement : maintenance = somme des coûts des tâches DONE liées ;
     * total = achat + maintenance (null si achat inconnu). Prochaine échéance = plus
     * petite échéance PLANIFIÉE ; dernière maintenance = plus grande date de complétion.
     */
    fun equipmentSummaries(
        equipment: List<Equipment>,
        tasks: List<MaintenanceTask>,
    ): Map<String, EquipmentCostSummary> {
        val activeTasks = tasks.filter { it.deletedAt == null }
        return equipment.filter { it.deletedAt == null }.associate { item ->
            val linked = activeTasks.filter { it.equipmentId == item.id }
            val done = linked.filter { it.status == MaintenanceStatus.DONE }
            val planned = linked.filter { it.status == MaintenanceStatus.PLANNED }
            val maintenanceCost = done.sumOf { it.cost ?: 0.0 }
            item.id to EquipmentCostSummary(
                equipmentId = item.id,
                purchaseCost = item.purchaseCost,
                maintenanceCost = maintenanceCost,
                totalCost = item.purchaseCost?.plus(maintenanceCost),
                doneCount = done.size,
                plannedCount = planned.size,
                lastDoneDate = done.mapNotNull { it.completedDate }.maxOrNull(),
                nextDueDate = planned.map { it.dueDate }.minOrNull(),
            )
        }
    }

    /** Recherche équipements : nom ou n° de série (insensible à la casse) + filtre par type. */
    fun searchEquipment(
        equipment: List<Equipment>,
        query: String,
        kind: EquipmentKind?,
    ): List<Equipment> {
        val q = query.trim().lowercase()
        return equipment.filter { item ->
            item.deletedAt == null &&
                (kind == null || item.kind == kind) &&
                (q.isEmpty() ||
                    item.name.lowercase().contains(q) ||
                    item.serialNumber?.lowercase()?.contains(q) == true)
        }
    }

    /**
     * Synthèse du module à partir des occupations déjà calculées (évite un double
     * parcours) et des données brutes. [housedAnimals] = animaux vivants dont
     * l'emplacement effectif existe parmi les emplacements actifs.
     */
    fun overview(
        occupancies: List<LocationOccupancy>,
        animals: List<Animal>,
        lots: List<Lot>,
        equipment: List<Equipment>,
        tasks: List<MaintenanceTask>,
        today: LocalDate,
    ): InfrastructureOverview {
        val locationIds = occupancies.map { it.location.id }.toSet()
        val lotsById = lots.filter { it.deletedAt == null }.associateBy { it.id }
        val alive = animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val housed = alive.count { animal ->
            effectiveLocationId(animal, lotsById)?.let { it in locationIds } == true
        }
        val activeTasks = tasks.filter { it.deletedAt == null }
        val planned = activeTasks.filter { it.status == MaintenanceStatus.PLANNED }
        val done = activeTasks.filter { it.status == MaintenanceStatus.DONE }
        return InfrastructureOverview(
            locationCount = occupancies.size,
            equipmentCount = equipment.count { it.deletedAt == null },
            aliveAnimals = alive.size,
            housedAnimals = housed,
            unassignedAnimals = alive.size - housed,
            overCapacityLocations = occupancies.count { it.overCapacity },
            nearCapacityLocations = occupancies.count { it.nearCapacity },
            plannedTasks = planned.size,
            overdueTasks = planned.count { urgencyOf(it, today) == MaintenanceUrgency.OVERDUE },
            dueSoonTasks = planned.count { urgencyOf(it, today) in setOf(MaintenanceUrgency.DUE_TODAY, MaintenanceUrgency.DUE_SOON) },
            doneTasks = done.size,
            maintenanceCostTotal = done.sumOf { it.cost ?: 0.0 },
        )
    }
}