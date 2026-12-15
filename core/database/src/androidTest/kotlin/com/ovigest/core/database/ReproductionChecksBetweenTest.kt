package com.ovigest.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.id.referenceUuid
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.repository.ReproductionRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.Species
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
 * LOT R4 — lecture bornée des diagnostics (observePregnancyChecksBetween) :
 * fenêtre inclusive, tous animaux, diagnostics sans date prévisionnelle inclus,
 * tri décroissant par date. Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class ReproductionChecksBetweenTest {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var reproduction: ReproductionRepositoryImpl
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
        reproduction = ReproductionRepositoryImpl(db.reproductionDao(), db.flockDao(), db.breedDao(), db.growthDao(), db.eventDao(), writer)
    }

    @After
    fun teardown() { db.close() }

    private fun ewe(code: String) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null,
        locationId = null, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private fun check(animalId: String, date: LocalDate, result: PregnancyResult) = PregnancyCheck(
        id = newUuid(), animalId = animalId, matingId = null, checkDate = date, result = result,
        method = null, expectedKindlingDate = null, notes = null,
        createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    @Test
    fun between_isInclusive_andOrderedDescending() = runTest {
        val a = ewe("R4-E1")
        flock.saveAnimal(a)
        val inside1 = check(a.id, LocalDate.of(2026, 11, 1), PregnancyResult.NEGATIVE)
        val inside2 = check(a.id, LocalDate.of(2026, 11, 25), PregnancyResult.SINGLE)
        val before = check(a.id, LocalDate.of(2026, 10, 31), PregnancyResult.NEGATIVE)
        reproduction.addPregnancyCheck(inside1)
        reproduction.addPregnancyCheck(inside2)
        reproduction.addPregnancyCheck(before)

        val window = reproduction.observePregnancyChecksBetween(
            LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 25),
        ).first()

        assertEquals(listOf(inside2.id, inside1.id), window.map { it.id })
    }

    @Test
    fun between_aggregatesAllAnimals_andIncludesChecksWithoutExpectedDate() = runTest {
        val a = ewe("R4-E2")
        val b = ewe("R4-E3")
        flock.saveAnimal(a)
        flock.saveAnimal(b)
        val ca = check(a.id, LocalDate.of(2026, 11, 10), PregnancyResult.UNKNOWN)
        val cb = check(b.id, LocalDate.of(2026, 11, 12), PregnancyResult.DOUBLE)
        reproduction.addPregnancyCheck(ca)
        reproduction.addPregnancyCheck(cb)

        val window = reproduction.observePregnancyChecksBetween(
            LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
        ).first()

        assertEquals(2, window.size)
        assertTrue(window.all { it.expectedKindlingDate == null })
        assertTrue(window.map { it.animalId }.toSet() == setOf(a.id, b.id))
    }

    @Test
    fun between_emptyWindow_returnsEmpty() = runTest {
        val a = ewe("R4-E4")
        flock.saveAnimal(a)
        reproduction.addPregnancyCheck(check(a.id, LocalDate.of(2026, 11, 20), PregnancyResult.SINGLE))

        val window = reproduction.observePregnancyChecksBetween(
            LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
        ).first()

        assertTrue(window.isEmpty())
    }
}