package com.ovigest.feature.infrastructure

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.Equipment
import com.ovigest.core.domain.model.EquipmentKind
import com.ovigest.core.domain.model.FarmLocation
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.LocationKind
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.MaintenanceStatus
import com.ovigest.core.domain.model.MaintenanceTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Tests JVM du moteur pur InfrastructureAnalytics (occupation, urgence, coûts, filtres).
 * Exécution : ./gradlew :feature:infrastructure:testDebugUnitTest
 */
class InfrastructureAnalyticsTest {

    private val now: Instant = Instant.parse("2026-06-15T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 6, 15)

    private fun animal(id: String, locationId: String? = null, lotId: String? = null, life: LifeStatus = LifeStatus.ALIVE) =
        Animal(id = id, internalCode = id, locationId = locationId, lotId = lotId, lifeStatus = life, createdAt = now, updatedAt = now)

    private fun lot(id: String, locationId: String? = null, capacity: Int? = null) =
        Lot(id = id, name = id, locationId = locationId, capacity = capacity, createdAt = now, updatedAt = now)

    private fun location(id: String, capacity: Int? = null) =
        FarmLocation(id = id, name = id, kind = LocationKind.PEN, capacity = capacity, createdAt = now, updatedAt = now)

    private fun equipment(id: String, purchaseCost: Double? = null, kind: EquipmentKind = EquipmentKind.OTHER, serial: String? = null) =
        Equipment(id = id, name = id, kind = kind, serialNumber = serial, purchaseCost = purchaseCost, createdAt = now, updatedAt = now)

    private fun task(
        id: String, due: LocalDate, status: MaintenanceStatus = MaintenanceStatus.PLANNED,
        equipmentId: String? = null, locationId: String? = null, cost: Double? = null, completed: LocalDate? = null,
    ) = MaintenanceTask(
        id = id, title = id, equipmentId = equipmentId, locationId = locationId, dueDate = due,
        status = status, completedDate = completed, cost = cost, createdAt = now, updatedAt = now,
    )

    @Test fun effectiveLocation_directWinsOverLot() {
        val lots = mapOf("lot1" to lot("lot1", locationId = "L2"))
        assertEquals("L1", InfrastructureAnalytics.effectiveLocationId(animal("a", locationId = "L1", lotId = "lot1"), lots))
        assertEquals("L2", InfrastructureAnalytics.effectiveLocationId(animal("a", lotId = "lot1"), lots))
        assertNull(InfrastructureAnalytics.effectiveLocationId(animal("a"), lots))
    }

    @Test fun occupancy_countsDirectAndViaLot_andOverCapacity() {
        val locations = listOf(location("L1", capacity = 1))
        val lots = listOf(lot("lot1", locationId = "L1"))
        val animals = listOf(animal("a1", locationId = "L1"), animal("a2", lotId = "lot1"), animal("a3"))
        val occ = InfrastructureAnalytics.locationOccupancies(locations, lots, animals, emptyList(), emptyList(), today).single()
        assertEquals(1, occ.directAlive)
        assertEquals(1, occ.viaLotAlive)
        assertEquals(2, occ.totalAlive)
        assertTrue(occ.overCapacity)
        assertFalse(occ.nearCapacity)
        assertEquals(200.0, occ.occupancyPercent!!, 1e-9)
        assertEquals(0, occ.freePlaces)
    }

    @Test fun occupancy_nearCapacity_at90Percent() {
        val locations = listOf(location("L1", capacity = 10))
        val animals = (1..9).map { animal("a$it", locationId = "L1") }
        val occ = InfrastructureAnalytics.locationOccupancies(locations, emptyList(), animals, emptyList(), emptyList(), today).single()
        assertTrue(occ.nearCapacity)
        assertFalse(occ.overCapacity)
        assertEquals(1, occ.freePlaces)
    }

    @Test fun occupancy_nullCapacity_noPercent() {
        val occ = InfrastructureAnalytics.locationOccupancies(listOf(location("L1", capacity = null)), emptyList(),
            listOf(animal("a1", locationId = "L1")), emptyList(), emptyList(), today).single()
        assertNull(occ.occupancyPercent)
        assertNull(occ.freePlaces)
        assertFalse(occ.overCapacity)
    }

    @Test fun occupancy_excludesDeadAndDeleted() {
        val locations = listOf(location("L1", capacity = 5))
        val animals = listOf(animal("a1", locationId = "L1"), animal("a2", locationId = "L1", life = LifeStatus.DEAD))
        val occ = InfrastructureAnalytics.locationOccupancies(locations, emptyList(), animals, emptyList(), emptyList(), today).single()
        assertEquals(1, occ.totalAlive)
    }

    @Test fun urgency_boundaries() {
        assertEquals(InfrastructureAnalytics.MaintenanceUrgency.OVERDUE,
            InfrastructureAnalytics.urgencyOf(task("t", today.minusDays(1)), today))
        assertEquals(InfrastructureAnalytics.MaintenanceUrgency.DUE_TODAY,
            InfrastructureAnalytics.urgencyOf(task("t", today), today))
        assertEquals(InfrastructureAnalytics.MaintenanceUrgency.DUE_SOON,
            InfrastructureAnalytics.urgencyOf(task("t", today.plusDays(7)), today))
        assertEquals(InfrastructureAnalytics.MaintenanceUrgency.LATER,
            InfrastructureAnalytics.urgencyOf(task("t", today.plusDays(8)), today))
        assertEquals(InfrastructureAnalytics.MaintenanceUrgency.DONE,
            InfrastructureAnalytics.urgencyOf(task("t", today, status = MaintenanceStatus.DONE), today))
        assertEquals(InfrastructureAnalytics.MaintenanceUrgency.CANCELLED,
            InfrastructureAnalytics.urgencyOf(task("t", today, status = MaintenanceStatus.CANCELLED), today))
    }

    @Test fun filterTasks_urgencyOnlyPlanned() {
        val tasks = listOf(
            task("overdue", today.minusDays(3)),
            task("later", today.plusDays(20)),
            task("done", today.minusDays(3), status = MaintenanceStatus.DONE),
        )
        val result = InfrastructureAnalytics.filterTasks(tasks, null, InfrastructureAnalytics.MaintenanceUrgency.OVERDUE, today)
        assertEquals(listOf("overdue"), result.map { it.id })
    }

    @Test fun filterTasks_byStatus() {
        val tasks = listOf(task("p", today), task("d", today, status = MaintenanceStatus.DONE))
        assertEquals(listOf("d"), InfrastructureAnalytics.filterTasks(tasks, MaintenanceStatus.DONE, null, today).map { it.id })
        assertEquals(2, InfrastructureAnalytics.filterTasks(tasks, null, null, today).size)
    }

    @Test fun sortTasks_plannedFirstByDue() {
        val tasks = listOf(
            task("done", today.minusDays(10), status = MaintenanceStatus.DONE),
            task("late", today.minusDays(2)),
            task("soon", today.plusDays(2)),
        )
        assertEquals(listOf("late", "soon", "done"), InfrastructureAnalytics.sortTasks(tasks).map { it.id })
    }

    @Test fun equipmentSummaries_costsAndDates() {
        val eq = equipment("E1", purchaseCost = 100.0)
        val tasks = listOf(
            task("d1", today.minusDays(20), status = MaintenanceStatus.DONE, equipmentId = "E1", cost = 30.0, completed = today.minusDays(20)),
            task("d2", today.minusDays(5), status = MaintenanceStatus.DONE, equipmentId = "E1", cost = 20.0, completed = today.minusDays(5)),
            task("p1", today.plusDays(10), equipmentId = "E1"),
            task("p2", today.plusDays(3), equipmentId = "E1"),
        )
        val s = InfrastructureAnalytics.equipmentSummaries(listOf(eq), tasks).getValue("E1")
        assertEquals(50.0, s.maintenanceCost, 1e-9)
        assertEquals(150.0, s.totalCost!!, 1e-9)
        assertEquals(2, s.doneCount)
        assertEquals(2, s.plannedCount)
        assertEquals(today.minusDays(5), s.lastDoneDate)
        assertEquals(today.plusDays(3), s.nextDueDate)
    }

    @Test fun equipmentSummaries_unknownPurchase_totalNull() {
        val s = InfrastructureAnalytics.equipmentSummaries(listOf(equipment("E1", purchaseCost = null)),
            listOf(task("d", today, status = MaintenanceStatus.DONE, equipmentId = "E1", cost = 10.0, completed = today))).getValue("E1")
        assertNull(s.totalCost)
        assertEquals(10.0, s.maintenanceCost, 1e-9)
    }

    @Test fun searchEquipment_byNameSerialAndKind() {
        val list = listOf(
            equipment("E1", kind = EquipmentKind.WATERER, serial = "SN-42"),
            equipment("E2", kind = EquipmentKind.FEEDER, serial = null),
        )
        assertEquals(listOf("E1"), InfrastructureAnalytics.searchEquipment(list, "sn-42", null).map { it.id })
        assertEquals(listOf("E2"), InfrastructureAnalytics.searchEquipment(list, "", EquipmentKind.FEEDER).map { it.id })
        assertEquals(2, InfrastructureAnalytics.searchEquipment(list, "  ", null).size)
    }

    @Test fun overview_counts() {
        val locations = listOf(location("L1", capacity = 1))
        val lots = listOf(lot("lot1", locationId = "L1"))
        val animals = listOf(animal("a1", locationId = "L1"), animal("a2", lotId = "lot1"), animal("a3"))
        val tasks = listOf(
            task("overdue", today.minusDays(2), locationId = "L1"),
            task("soon", today.plusDays(3), locationId = "L1"),
            task("done", today.minusDays(1), status = MaintenanceStatus.DONE, cost = 15.0, completed = today.minusDays(1)),
        )
        val occ = InfrastructureAnalytics.locationOccupancies(locations, lots, animals, emptyList(), tasks, today)
        val ov = InfrastructureAnalytics.overview(occ, animals, lots, emptyList(), tasks, today)
        assertEquals(3, ov.aliveAnimals)
        assertEquals(2, ov.housedAnimals)
        assertEquals(1, ov.unassignedAnimals)
        assertEquals(1, ov.overCapacityLocations)
        assertEquals(2, ov.plannedTasks)
        assertEquals(1, ov.overdueTasks)
        assertEquals(1, ov.dueSoonTasks)
        assertEquals(1, ov.doneTasks)
        assertEquals(15.0, ov.maintenanceCostTotal, 1e-9)
    }
}