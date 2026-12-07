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
import com.ovigest.core.database.repository.GrowthRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.GrowthTarget
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.domain.model.LotPurpose
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Species
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import dagger.Lazy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/**
 * LOT G3 Croissance — tests instrumentés des opérations ajoutées :
 * session de lot (une version de changelog PAR pesée), édition de pesée (UPDATE,
 * createdAt préservé), CRUD objectif (upsert, garde doublon, tombstone).
 *
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Lot3GrowthPhase3Test {
    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var growth: GrowthRepositoryImpl
    private val fixedNow: Instant = Instant.parse("2026-12-01T10:00:00Z")
    private val clock = object : AppClock { override fun now(): Instant = fixedNow }
    private val device = object : DeviceIdProvider { override suspend fun deviceId(): String = "test-device" }
    private val date: LocalDate = LocalDate.of(2026, 11, 30)

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OvigestDatabase::class.java)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = SeedData.seed(db)
            })
            .build()
        val writer = SyncWriter(db, clock, device, SyncVersionTracker(Lazy { db }, device))
        flock = FlockRepositoryImpl(db.flockDao(), db.eventDao(), writer)
        growth = GrowthRepositoryImpl(db.growthDao(), db.eventDao(), writer)
    }

    @After
    fun teardown() { db.close() }

    private fun animal(code: String, lotId: String?) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2026, 3, 1), birthWeightKg = 3.5,
        category = AnimalCategory.EWE_LAMB, physiologicalStatus = PhysiologicalStatus.GROWING,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = lotId, locationId = null,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private suspend fun lot(): Lot {
        val lot = Lot(newUuid(), "Lot engraissement", LotPurpose.FATTENING, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(lot) is AppResult.Success)
        return lot
    }

    private fun weighing(animalId: String, lotId: String?, kg: Double) =
        Weighing(newUuid(), animalId, lotId, date, kg, WeightKind.MEASURED, WeightStage.GROWTH, null, fixedNow, fixedNow, null)

    // ==================== Session de lot ====================

    @Test
    fun lotSession_weighings_taggedAndChangelogVersionsUnique() = runTest {
        val lot = lot()
        val animals = (1..3).map { animal("G00$it", lot.id).also { a -> assertTrue(flock.saveAnimal(a) is AppResult.Success) } }
        animals.forEach { a ->
            assertTrue(growth.addWeighing(weighing(a.id, lot.id, 25.0)) is AppResult.Success)
        }
        assertEquals(3, growth.observeLotWeighings(lot.id).first().size)
        // Une version de changelog PAR pesée (paging incrémental sûr).
        val versions = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == EntityTypes.WEIGHING && it.operation == SyncOperation.CREATE }
            .map { it.version }
        assertEquals(3, versions.size)
        assertEquals(3, versions.distinct().size)
        // Un événement WEIGHT par pesée individuelle (animalId renseigné).
        val events = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == EntityTypes.EVENT }
        assertEquals(3, events.size)
    }

    // ==================== Édition de pesée (G3) ====================

    @Test
    fun saveWeighing_update_preservesCreatedAt_andLogsUpdate() = runTest {
        val a = animal("G010", null); flock.saveAnimal(a)
        val created = (growth.addWeighing(weighing(a.id, null, 25.0)) as AppResult.Success).data
        val edited = growth.saveWeighing(created.copy(weightKg = 26.5, notes = "corrigé"))
        assertTrue(edited is AppResult.Success)
        val stored = db.growthDao().getWeighing(created.id)!!
        assertEquals(26.5, stored.weightKg, 1e-9)
        assertEquals(created.createdAt, stored.createdAt)
        assertTrue(db.syncDao().changesSince("test-device", 0, 500).any {
            it.entityType == EntityTypes.WEIGHING && it.operation == SyncOperation.UPDATE && it.entityId == created.id
        })
    }

    @Test
    fun saveWeighing_deletedOrInvalid_isRefused() = runTest {
        val a = animal("G011", null); flock.saveAnimal(a)
        val created = (growth.addWeighing(weighing(a.id, null, 25.0)) as AppResult.Success).data
        assertTrue(growth.deleteWeighing(created.id) is AppResult.Success)
        val resurrect = growth.saveWeighing(created.copy(weightKg = 30.0))
        assertTrue(resurrect is AppResult.Failure)
        assertEquals("not_found", (resurrect as AppResult.Failure).error.code)
        val invalid = growth.saveWeighing(weighing(a.id, null, 0.0))
        assertTrue(invalid is AppResult.Failure)
        assertEquals("weight_positive", (invalid as AppResult.Failure).error.code)
    }

    // ==================== Objectifs (G3) ====================

    @Test
    fun addTarget_duplicateSameBreedSexAge_isRefused() = runTest {
        assertTrue(growth.addTarget(GrowthTarget(newUuid(), null, null, 90, 25.0, null, fixedNow, fixedNow, null)) is AppResult.Success)
        val duplicate = growth.addTarget(GrowthTarget(newUuid(), null, null, 90, 28.0, null, fixedNow, fixedNow, null))
        assertTrue(duplicate is AppResult.Failure)
        assertEquals("target_duplicate", (duplicate as AppResult.Failure).error.code)
        // Âge différent : autorisé. Race renseignée vs joker : pas de collision.
        assertTrue(growth.addTarget(GrowthTarget(newUuid(), null, null, 120, 40.0, null, fixedNow, fixedNow, null)) is AppResult.Success)
        assertTrue(growth.addTarget(GrowthTarget(newUuid(), referenceUuid("breed", "Barbarine"), null, 90, 27.0, null, fixedNow, fixedNow, null)) is AppResult.Success)
    }

    @Test
    fun saveTarget_update_preservesCreatedAt_andDuplicateGuard() = runTest {
        val t1 = (growth.addTarget(GrowthTarget(newUuid(), null, null, 90, 25.0, null, fixedNow, fixedNow, null)) as AppResult.Success).data
        growth.addTarget(GrowthTarget(newUuid(), null, null, 120, 40.0, null, fixedNow, fixedNow, null))
        val edited = growth.saveTarget(t1.copy(targetWeightKg = 26.0))
        assertTrue(edited is AppResult.Success)
        assertEquals(t1.createdAt, (edited as AppResult.Success).data.createdAt)
        assertTrue(db.syncDao().changesSince("test-device", 0, 500).any {
            it.entityType == EntityTypes.GROWTH_TARGET && it.operation == SyncOperation.UPDATE
        })
        // Collision avec l'autre objectif actif : refusée.
        val collide = growth.saveTarget(t1.copy(ageDays = 120))
        assertTrue(collide is AppResult.Failure)
        assertEquals("target_duplicate", (collide as AppResult.Failure).error.code)
    }

    @Test
    fun deleteTarget_softDelete_writesTombstoneAndChangelog() = runTest {
        val t = (growth.addTarget(GrowthTarget(newUuid(), null, null, 90, 25.0, null, fixedNow, fixedNow, null)) as AppResult.Success).data
        assertEquals(1, growth.observeAllTargets().first().size)
        assertTrue(growth.deleteTarget(t.id) is AppResult.Success)
        assertNotNull(db.growthDao().getTarget(t.id)!!.deletedAt)
        assertEquals(0, growth.observeAllTargets().first().size)
        assertTrue(db.syncDao().changesSince("test-device", 0, 500).any {
            it.entityType == EntityTypes.GROWTH_TARGET && it.operation == SyncOperation.DELETE
        })
        val again = growth.deleteTarget(t.id)
        assertTrue(again is AppResult.Failure)
        assertEquals("not_found", (again as AppResult.Failure).error.code)
        // La place est libérée : un nouvel objectif au même âge est de nouveau accepté.
        assertTrue(growth.addTarget(GrowthTarget(newUuid(), null, null, 90, 27.0, null, fixedNow, fixedNow, null)) is AppResult.Success)
    }
}