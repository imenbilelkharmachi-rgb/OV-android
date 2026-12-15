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
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.repository.BodyConditionRepositoryImpl
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.BodyConditionScore
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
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
 * LOT G4 — gardes et journalisation du repository NEC (même harness que DatabaseIntegrityGuardsTest :
 * horloge/identité fixes, SeedData, SyncWriter réel sur base en mémoire).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class BodyConditionRepositoryTest {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var bcs: BodyConditionRepositoryImpl

    private val fixedNow: Instant = Instant.parse("2026-12-16T08:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 16)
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
        bcs = BodyConditionRepositoryImpl(db.bodyConditionScoreDao(), db.flockDao(), db.eventDao(), writer)
    }

    @After
    fun teardown() { db.close() }

    private fun animal(code: String) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2023, 1, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private fun score(animalId: String, value: Double, date: LocalDate = today) = BodyConditionScore(
        id = newUuid(), animalId = animalId, lotId = null, scoreDate = date, score = value,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private fun changelogOperations(entityId: String): List<String> {
        val result = mutableListOf<String>()
        db.openHelper.writableDatabase.query(
            "SELECT operation FROM sync_changelog WHERE entityType = 'body_condition_score' AND entityId = ?",
            arrayOf(entityId),
        ).use { cursor -> while (cursor.moveToNext()) result += cursor.getString(0) }
        return result
    }

    @Test
    fun addScore_valid_isPersistedAndLogged() = runTest {
        val a = animal("E1")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val s = score(a.id, 3.25)
        val result = bcs.addScore(s)
        assertTrue(result is AppResult.Success)
        val stored = bcs.observeScores(a.id).first()
        assertEquals(1, stored.size)
        assertEquals(3.25, stored.single().score, 1e-9)
        assertEquals(listOf("CREATE"), changelogOperations(s.id))
    }

    @Test
    fun addScore_outOfRange_isRefused() = runTest {
        val a = animal("E1")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        listOf(5.5, -0.25, Double.NaN, Double.POSITIVE_INFINITY).forEach { value ->
            val result = bcs.addScore(score(a.id, value))
            assertTrue(result is AppResult.Failure)
            assertEquals("bcs_range", (result as AppResult.Failure).error.code)
        }
        assertTrue(bcs.observeAllScores().first().isEmpty())
    }

    @Test
    fun addScore_futureDate_isRefused() = runTest {
        val a = animal("E1")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val result = bcs.addScore(score(a.id, 3.0, today.plusDays(1)))
        assertTrue(result is AppResult.Failure)
        assertEquals("date_future", (result as AppResult.Failure).error.code)
    }

    @Test
    fun addScore_unknownAnimal_isRefused() = runTest {
        val result = bcs.addScore(score("missing", 3.0))
        assertTrue(result is AppResult.Failure)
        assertEquals("animal_not_found", (result as AppResult.Failure).error.code)
    }

    @Test
    fun addScore_deletedAnimal_isRefused() = runTest {
        val a = animal("E1")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        assertTrue(flock.deleteAnimal(a.id) is AppResult.Success)
        val result = bcs.addScore(score(a.id, 3.0))
        assertTrue(result is AppResult.Failure)
        assertEquals("animal_not_alive", (result as AppResult.Failure).error.code)
    }

    @Test
    fun saveScore_preservesCreatedAt_andLogsUpdate() = runTest {
        val a = animal("E1")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val s = score(a.id, 3.0)
        assertTrue(bcs.addScore(s) is AppResult.Success)
        val edited = s.copy(score = 3.5, notes = "après flushing")
        val result = bcs.saveScore(edited)
        assertTrue(result is AppResult.Success)
        val stored = bcs.observeScores(a.id).first().single()
        assertEquals(3.5, stored.score, 1e-9)
        assertEquals("après flushing", stored.notes)
        assertEquals(listOf("CREATE", "UPDATE"), changelogOperations(s.id))
    }

    @Test
    fun deleteScore_softDeletes_andLogsDelete() = runTest {
        val a = animal("E1")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val s = score(a.id, 3.0)
        assertTrue(bcs.addScore(s) is AppResult.Success)
        assertTrue(bcs.deleteScore(s.id) is AppResult.Success)
        assertTrue(bcs.observeScores(a.id).first().isEmpty())
        assertTrue(bcs.observeAllScores().first().isEmpty())
        assertEquals(listOf("CREATE", "DELETE"), changelogOperations(s.id))
        // Une ligne supprimée logiquement n'est pas ressuscitable.
        val result = bcs.saveScore(s.copy(score = 4.0))
        assertTrue(result is AppResult.Failure)
        assertEquals("not_found", (result as AppResult.Failure).error.code)
    }

    @Test
    fun deleteScore_unknown_isRefused() = runTest {
        val result = bcs.deleteScore("missing")
        assertTrue(result is AppResult.Failure)
        assertEquals("not_found", (result as AppResult.Failure).error.code)
    }
}