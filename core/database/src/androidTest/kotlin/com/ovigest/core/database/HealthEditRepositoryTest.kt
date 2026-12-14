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
 * LOT H5 — éditions en place (délais/rappels recalculés, alertes remplacées, createdAt préservé),
 * suppressions gardées du catalogue, vues bornées exactes et dernière dose par (animal, vaccin).
 * Harness identique à Lot1HealthNutritionTest.
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class HealthEditRepositoryTest {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var health: HealthRepositoryImpl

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

    private fun treatment(animalId: String, start: LocalDate, duration: Int, meat: Int, milk: Int) = Treatment(
        id = newUuid(), animalId = animalId, healthRecordId = null, medicationId = null,
        medicationName = "Antibiotique", doseAmount = 5.0, doseUnit = "ml",
        route = AdministrationRoute.INTRAMUSCULAR, startDate = start,
        durationDays = duration, withdrawalMeatDays = meat, withdrawalMilkDays = milk,
        withdrawalMeatUntil = null, withdrawalMilkUntil = null, prescribedBy = null,
        protocolRef = null, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    @Test
    fun updateTreatment_recomputesWithdrawals_replacesAlert_preservesCreatedAt() = runTest {
        val a = animal("E001"); flock.saveAnimal(a)
        val created = health.recordTreatment(treatment(a.id, LocalDate.of(2026, 11, 20), 3, 7, 3))
        assertTrue(created is AppResult.Success)
        val original = (created as AppResult.Success).data
        assertEquals(LocalDate.of(2026, 11, 29), original.withdrawalMeatUntil)

        // Édition : durée 5 j, attente viande 10 j → dernière admin 24/11, viande 04/12, lait 27/11.
        val edited = original.copy(durationDays = 5, withdrawalMeatDays = 10)
        val result = health.updateTreatment(edited)
        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(LocalDate.of(2026, 12, 4), data.withdrawalMeatUntil)
        assertEquals(LocalDate.of(2026, 11, 27), data.withdrawalMilkUntil)
        assertEquals(original.createdAt, data.createdAt)

        val alert = db.eventDao().findActiveAlertBySource(EntityTypes.TREATMENT, original.id)
        assertEquals(LocalDate.of(2026, 12, 4), alert?.dueDate)
        assertEquals(1, db.eventDao().activeAlertsForSource(EntityTypes.TREATMENT, original.id).size)
        assertTrue(db.syncDao().changesSince("test-device", 0, 300).any {
            it.entityType == EntityTypes.TREATMENT && it.operation == SyncOperation.UPDATE
        })
    }

    @Test
    fun updateTreatment_notFound_fails() = runTest {
        val a = animal("E002"); flock.saveAnimal(a)
        val ghost = treatment(a.id, LocalDate.of(2026, 11, 20), 3, 7, 3)
        val result = health.updateTreatment(ghost)
        assertTrue(result is AppResult.Failure)
        assertEquals("not_found", (result as AppResult.Failure).error.code)
    }

    @Test
    fun saveVaccine_upsert_preservesCreatedAt() = runTest {
        val vaccine = Vaccine(newUuid(), "Entérotoxémie", "Entérotoxémie", 180, null, fixedNow, fixedNow, null)
        assertTrue(health.addVaccine(vaccine) is AppResult.Success)
        val renamed = vaccine.copy(name = "Entérotoxémie (rappel)")
        val result = health.saveVaccine(renamed)
        assertTrue(result is AppResult.Success)
        assertEquals(vaccine.createdAt, (result as AppResult.Success).data.createdAt)
        assertTrue(health.observeVaccines().first().any { it.id == vaccine.id && it.name == "Entérotoxémie (rappel)" })
        assertTrue(db.syncDao().changesSince("test-device", 0, 300).any {
            it.entityType == EntityTypes.VACCINE && it.operation == SyncOperation.UPDATE
        })
    }

    @Test
    fun updateVaccination_recomputesNextDue_replacesAlert() = runTest {
        val a = animal("E003"); flock.saveAnimal(a)
        val vaccine = Vaccine(newUuid(), "Clavelée", "Clavelée", 365, null, fixedNow, fixedNow, null)
        health.addVaccine(vaccine)
        val vaccination = Vaccination(newUuid(), a.id, vaccine.id, LocalDate.of(2026, 11, 1), null, null, null, null, fixedNow, fixedNow, null)
        val created = health.addVaccination(vaccination)
        assertTrue(created is AppResult.Success)
        val original = (created as AppResult.Success).data
        assertEquals(LocalDate.of(2027, 11, 1), original.nextDueDate)

        val edited = original.copy(vaccinationDate = LocalDate.of(2026, 11, 10))
        val result = health.updateVaccination(edited)
        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(LocalDate.of(2027, 11, 10), data.nextDueDate)
        assertEquals(original.createdAt, data.createdAt)
        val alert = db.eventDao().findActiveAlertBySource(EntityTypes.VACCINATION, original.id)
        assertEquals(LocalDate.of(2027, 11, 10), alert?.dueDate)
        assertEquals(1, db.eventDao().activeAlertsForSource(EntityTypes.VACCINATION, original.id).size)
    }

    @Test
    fun deleteVaccine_refusedWhenVaccinationsExist_thenAllowedOnceRemoved() = runTest {
        val a = animal("E004"); flock.saveAnimal(a)
        val vaccine = Vaccine(newUuid(), "Vaccin A", "Maladie A", 180, null, fixedNow, fixedNow, null)
        health.addVaccine(vaccine)
        val vaccination = Vaccination(newUuid(), a.id, vaccine.id, LocalDate.of(2026, 11, 1), null, null, null, null, fixedNow, fixedNow, null)
        health.addVaccination(vaccination)

        val refused = health.deleteVaccine(vaccine.id)
        assertTrue(refused is AppResult.Failure)
        assertEquals("vaccine_in_use", (refused as AppResult.Failure).error.code)

        health.deleteVaccination(vaccination.id)
        assertTrue(health.deleteVaccine(vaccine.id) is AppResult.Success)
        assertTrue(health.observeVaccines().first().none { it.id == vaccine.id })
    }

    @Test
    fun deleteMedication_refusedWhenTreatmentsExist_thenAllowedOnceRemoved() = runTest {
        val a = animal("E005"); flock.saveAnimal(a)
        val medication = Medication(newUuid(), "Oxytétracycline", "Oxytétracycline", 7, 3, "ml", null, fixedNow, fixedNow, null)
        assertTrue(health.saveMedication(medication) is AppResult.Success)
        val t = treatment(a.id, LocalDate.of(2026, 11, 20), 3, 7, 3).copy(medicationId = medication.id)
        health.recordTreatment(t)

        val refused = health.deleteMedication(medication.id)
        assertTrue(refused is AppResult.Failure)
        assertEquals("medication_in_use", (refused as AppResult.Failure).error.code)

        health.deleteTreatment(t.id)
        assertTrue(health.deleteMedication(medication.id) is AppResult.Success)
        assertTrue(health.observeMedications().first().none { it.id == medication.id })
    }

    @Test
    fun observeTreatmentsBetween_boundsCorrectly() = runTest {
        val a = animal("E006"); flock.saveAnimal(a)
        health.recordTreatment(treatment(a.id, LocalDate.of(2026, 11, 20), 3, 7, 3))
        val inWindow = treatment(a.id, LocalDate.of(2026, 11, 24), 3, 7, 3)
        health.recordTreatment(inWindow)

        val result = health.observeTreatmentsBetween(LocalDate.of(2026, 11, 21), LocalDate.of(2026, 11, 25)).first()
        assertEquals(1, result.size)
        assertEquals(inWindow.id, result.first().id)
    }

    @Test
    fun observeLatestVaccinations_returnsLastDosePerPair() = runTest {
        val a = animal("E007"); flock.saveAnimal(a)
        val vaccine = Vaccine(newUuid(), "Vaccin B", "Maladie B", 180, null, fixedNow, fixedNow, null)
        health.addVaccine(vaccine)
        health.addVaccination(Vaccination(newUuid(), a.id, vaccine.id, LocalDate.of(2026, 11, 1), null, null, null, null, fixedNow, fixedNow, null))
        val latest = Vaccination(newUuid(), a.id, vaccine.id, LocalDate.of(2026, 11, 20), null, null, null, null, fixedNow, fixedNow, null)
        health.addVaccination(latest)

        val result = health.observeLatestVaccinations().first()
        assertEquals(1, result.size)
        assertEquals(latest.id, result.first().id)
    }
}