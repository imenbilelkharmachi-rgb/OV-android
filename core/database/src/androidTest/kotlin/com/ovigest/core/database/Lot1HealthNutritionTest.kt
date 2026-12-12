package com.ovigest.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.id.referenceUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.repository.HealthRepositoryImpl
import com.ovigest.core.database.repository.NutritionRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import dagger.Lazy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/**
 * LOT 1 — Santé & Alimentation : rappels de vaccination calculés + alertes,
 * libération de quarantaine transactionnelle, délais d'attente multi-jours,
 * remplacement atomique des ingrédients, distributions tracées, garde-fous.
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Lot1HealthNutritionTest {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var health: HealthRepositoryImpl
    private lateinit var nutrition: NutritionRepositoryImpl

    private val fixedNow: Instant = Instant.parse("2026-11-25T10:00:00Z")
    private val clock = object : AppClock { override fun now(): Instant = fixedNow }
    private val device = object : DeviceIdProvider { override suspend fun deviceId(): String = "test-device" }

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OvigestDatabase::class.java)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = SeedData.seed(db)
            })
            .build()
        val tracker = SyncVersionTracker(Lazy { db }, device)
        val writer = SyncWriter(db, clock, device, tracker)
        flock = FlockRepositoryImpl(db.flockDao(), db.eventDao(), writer)
        health = HealthRepositoryImpl(db.healthDao(), db.flockDao(), db.eventDao(), writer)
        nutrition = NutritionRepositoryImpl(db.nutritionDao(), db.eventDao(), db.economicsDao(), writer)
    }

    @After
    fun teardown() { db.close() }

    private fun animal(code: String) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    @Test
    fun vaccination_computesNextDue_andCreatesAlert() = runTest {
        val a = animal("V001"); flock.saveAnimal(a)
        val vaccine = Vaccine(newUuid(), "Entérotoxémie", "Entérotoxémie", 180, null, fixedNow, fixedNow, null)
        assertTrue(health.addVaccine(vaccine) is AppResult.Success)
        val vaccination = Vaccination(
            newUuid(), a.id, vaccine.id, LocalDate.of(2026, 11, 20),
            null, null, null, null, fixedNow, fixedNow, null,
        )
        val result = health.addVaccination(vaccination)
        assertTrue(result is AppResult.Success)
        // 2026-11-20 + 180 j = 2027-05-19.
        assertEquals(LocalDate.of(2027, 5, 19), (result as AppResult.Success).data.nextDueDate)
        assertTrue(db.eventDao().observeActiveAlerts().first().any {
            it.sourceType == EntityTypes.VACCINATION && it.sourceId == vaccination.id
        })
    }

    @Test
    fun vaccination_delete_resolvesAlert_andWritesTombstone() = runTest {
        val a = animal("V002"); flock.saveAnimal(a)
        val vaccine = Vaccine(newUuid(), "Clavelée", "Clavelée", 365, null, fixedNow, fixedNow, null)
        health.addVaccine(vaccine)
        val vaccination = Vaccination(newUuid(), a.id, vaccine.id, LocalDate.of(2026, 11, 1), null, null, null, null, fixedNow, fixedNow, null)
        health.addVaccination(vaccination)
        assertTrue(health.deleteVaccination(vaccination.id) is AppResult.Success)
        assertTrue(db.eventDao().activeAlertsForSource(EntityTypes.VACCINATION, vaccination.id).isEmpty())
        assertTrue(db.syncDao().changesSince("test-device", 0, 200).any {
            it.entityType == EntityTypes.VACCINATION && it.operation == SyncOperation.DELETE
        })
    }

    @Test
    fun quarantine_release_setsEndDate_resolvesAlert_logsEvent() = runTest {
        val a = animal("Q001"); flock.saveAnimal(a)
        val quarantine = Quarantine(
            newUuid(), a.id, null, LocalDate.of(2026, 11, 20), LocalDate.of(2026, 12, 4),
            null, QuarantineStatus.ACTIVE, "Achat", null, fixedNow, fixedNow, null,
        )
        assertTrue(health.addQuarantine(quarantine) is AppResult.Success)
        assertTrue(db.eventDao().activeAlertsForSource(EntityTypes.QUARANTINE, quarantine.id).isNotEmpty())
        val released = health.updateQuarantine(quarantine.copy(status = QuarantineStatus.RELEASED))
        assertTrue(released is AppResult.Success)
        // actualEndDate par défaut = aujourd'hui (horloge fixe).
        assertEquals(LocalDate.of(2026, 11, 25), (released as AppResult.Success).data.actualEndDate)
        assertTrue(db.eventDao().activeAlertsForSource(EntityTypes.QUARANTINE, quarantine.id).isEmpty())
        assertTrue(db.eventDao().observeEventsForAnimal(a.id).first().any { it.title == "event_quarantine_release" })
    }

    @Test
    fun treatment_multiDay_computesMeatAndMilkWithdrawals() = runTest {
        val a = animal("T001"); flock.saveAnimal(a)
        val treatment = Treatment(
            id = newUuid(), animalId = a.id, healthRecordId = null, medicationId = null,
            medicationName = "Antibiotique", doseAmount = 5.0, doseUnit = "ml",
            route = AdministrationRoute.INTRAMUSCULAR, startDate = LocalDate.of(2026, 11, 20),
            durationDays = 3, withdrawalMeatDays = 7, withdrawalMilkDays = 3,
            withdrawalMeatUntil = null, withdrawalMilkUntil = null, prescribedBy = null,
            protocolRef = null, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        val result = health.recordTreatment(treatment)
        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        // Dernière administration = 20 + (3-1) = 22/11 → viande 29/11, lait 25/11.
        assertEquals(LocalDate.of(2026, 11, 29), data.withdrawalMeatUntil)
        assertEquals(LocalDate.of(2026, 11, 25), data.withdrawalMilkUntil)
        val alert = db.eventDao().findActiveAlertBySource(EntityTypes.TREATMENT, treatment.id)
        assertEquals(LocalDate.of(2026, 11, 29), alert?.dueDate)
    }

    @Test
    fun coprology_famachaOutOfRange_fails() = runTest {
        val a = animal("C001"); flock.saveAnimal(a)
        val test = CoprologyTest(newUuid(), a.id, LocalDate.of(2026, 11, 24), 300, "McMaster", 6, null, fixedNow, fixedNow, null)
        val result = health.addCoprology(test)
        assertTrue(result is AppResult.Failure)
        assertEquals("famacha_range", (result as AppResult.Failure).error.code)
    }

    @Test
    fun ration_ingredients_replacedAtomically_withTombstones() = runTest {
        val orge = referenceUuid("feedstuff", "Orge grain")
        val foin = referenceUuid("feedstuff", "Foin de graminées")
        val ration = Ration(newUuid(), "Brebis gestantes", null, null, null, fixedNow, fixedNow, null)
        val first = listOf(
            RationIngredient(newUuid(), ration.id, orge, 0.5, fixedNow, fixedNow, null),
            RationIngredient(newUuid(), ration.id, foin, 1.0, fixedNow, fixedNow, null),
        )
        assertTrue(nutrition.saveRation(ration, first) is AppResult.Success)
        assertEquals(2, nutrition.rationIngredients(ration.id).size)
        val second = listOf(RationIngredient(newUuid(), ration.id, orge, 0.6, fixedNow, fixedNow, null))
        assertTrue(nutrition.saveRation(ration.copy(name = "Brebis fin gestation"), second) is AppResult.Success)
        assertEquals(1, nutrition.rationIngredients(ration.id).size)
        assertTrue(db.syncDao().changesSince("test-device", 0, 200).any {
            it.entityType == EntityTypes.RATION_INGREDIENT && it.operation == SyncOperation.DELETE
        })
    }

    @Test
    fun distribution_decrementsStock_andTracesOutMovement() = runTest {
        val lot = Lot(newUuid(), "Lot A", LotPurpose.MIXED, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(lot) is AppResult.Success)
        val stock = FeedStock(newUuid(), referenceUuid("feedstuff", "Orge grain"), null, 100.0, 10.0, null, fixedNow, fixedNow, null)
        nutrition.saveStock(stock)
        val distribution = FeedDistribution(
            newUuid(), null, stock.id, lot.id, null, LocalDate.of(2026, 11, 25), 30.0, null, fixedNow, fixedNow, null,
        )
        assertTrue(nutrition.recordDistribution(distribution) is AppResult.Success)
        assertEquals(70.0, db.nutritionDao().getStock(stock.id)!!.quantityKg, 0.0001)
        assertTrue(nutrition.observeMovements(stock.id).first().any {
            it.type == StockMovementType.OUT && it.quantityKg == 30.0
        })
        assertTrue(db.syncDao().changesSince("test-device", 0, 200).any {
            it.entityType == EntityTypes.FEED_DISTRIBUTION && it.operation == SyncOperation.CREATE
        })
    }

    @Test
    fun feedstuff_delete_refusedWhenStockExists() = runTest {
        val orge = referenceUuid("feedstuff", "Orge grain")
        nutrition.saveStock(FeedStock(newUuid(), orge, null, 50.0, null, null, fixedNow, fixedNow, null))
        val result = nutrition.deleteFeedstuff(orge)
        assertTrue(result is AppResult.Failure)
        assertEquals("feedstuff_in_use", (result as AppResult.Failure).error.code)
    }

    @Test
    fun stockAdjustment_aboveThreshold_resolvesLowStockAlert() = runTest {
        val stock = FeedStock(newUuid(), referenceUuid("feedstuff", "Orge grain"), null, 100.0, 10.0, null, fixedNow, fixedNow, null)
        nutrition.saveStock(stock)
        val out = FeedStockMovement(newUuid(), stock.id, StockMovementType.OUT, 95.0, LocalDate.of(2026, 11, 24), null, null, null, fixedNow, fixedNow, null)
        nutrition.recordStockMovement(out)
        assertTrue(db.eventDao().findActiveAlertBySource(EntityTypes.FEED_STOCK, stock.id) != null)
        val adjust = FeedStockMovement(newUuid(), stock.id, StockMovementType.ADJUSTMENT, 50.0, LocalDate.of(2026, 11, 25), null, null, null, fixedNow, fixedNow, null)
        assertTrue(nutrition.recordStockMovement(adjust) is AppResult.Success)
        assertEquals(50.0, db.nutritionDao().getStock(stock.id)!!.quantityKg, 0.0001)
        assertTrue(db.eventDao().activeAlertsForSource(EntityTypes.FEED_STOCK, stock.id).isEmpty())
    }
}