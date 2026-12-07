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
import com.ovigest.core.database.repository.ReproductionRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.KindlingDraft
import com.ovigest.core.domain.repository.LambDraft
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
 * LOT 1 : validations métier, upsert campagne, chaleurs (tombstone + changelog),
 * idempotence du sevrage, anti-cycle généalogique, unicité du code interne.
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Lot1ReproductionTest {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var reproduction: ReproductionRepositoryImpl
    private lateinit var growth: GrowthRepositoryImpl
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
        growth = GrowthRepositoryImpl(db.growthDao(), db.eventDao(), writer)
    }

    @After
    fun teardown() { db.close() }

    private fun animal(code: String, sex: Sex = Sex.FEMALE) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = sex,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = if (sex == Sex.FEMALE) AnimalCategory.BREEDING_EWE else AnimalCategory.RAM,
        physiologicalStatus = PhysiologicalStatus.OPEN, lifeStatus = LifeStatus.ALIVE,
        motherId = null, fatherId = null, lotId = null, locationId = null, notes = null,
        createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private fun mating(eweId: String, ramId: String?) = Mating(
        id = newUuid(), campaignId = null, eweId = eweId, ramId = ramId,
        method = MatingMethod.CONTROLLED, matingDate = LocalDate.of(2026, 11, 20),
        expectedKindlingDate = null, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    @Test
    fun campaign_updateIsUpsert_andLogged() = runTest {
        val campaign = MatingCampaign(newUuid(), "Lutte 2026", LocalDate.of(2026, 10, 1), null, MatingMethod.FREE, null, null, fixedNow, fixedNow, null)
        assertTrue(reproduction.saveCampaign(campaign) is AppResult.Success)
        val updated = campaign.copy(name = "Lutte 2026-27", endDate = LocalDate.of(2027, 1, 15))
        assertTrue(reproduction.saveCampaign(updated) is AppResult.Success)
        val stored = reproduction.observeCampaigns().first()
        assertEquals(1, stored.size)
        assertEquals("Lutte 2026-27", stored.first().name)
        assertTrue(db.syncDao().changesSince("test-device", 0, 100).any {
            it.entityType == EntityTypes.MATING_CAMPAIGN && it.operation == SyncOperation.UPDATE
        })
    }

    @Test
    fun campaign_endBeforeStart_fails() = runTest {
        val campaign = MatingCampaign(newUuid(), "Lutte", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 9, 1), MatingMethod.FREE, null, null, fixedNow, fixedNow, null)
        val result = reproduction.saveCampaign(campaign)
        assertTrue(result is AppResult.Failure)
        assertEquals("date_range", (result as AppResult.Failure).error.code)
    }

    @Test
    fun mating_computesExpectedKindlingDate_fromBreedGestation() = runTest {
        val ewe = animal("E100"); val ram = animal("R100", Sex.MALE)
        flock.saveAnimal(ewe); flock.saveAnimal(ram)
        val result = reproduction.saveMating(mating(ewe.id, ram.id))
        assertTrue(result is AppResult.Success)
        // Barbarine : 150 jours → 2026-11-20 + 150 = 2027-04-19.
        assertEquals(LocalDate.of(2027, 4, 19), (result as AppResult.Success).data.expectedKindlingDate)
    }

    @Test
    fun mating_sexMismatch_fails() = runTest {
        val ram = animal("R101", Sex.MALE)
        flock.saveAnimal(ram)
        val result = reproduction.saveMating(mating(ram.id, null))
        assertTrue(result is AppResult.Failure)
        assertEquals("sex_mismatch", (result as AppResult.Failure).error.code)
    }

    @Test
    fun mating_selfMating_fails() = runTest {
        val ewe = animal("E102")
        flock.saveAnimal(ewe)
        val result = reproduction.saveMating(mating(ewe.id, ewe.id))
        assertTrue(result is AppResult.Failure)
        assertEquals("self_mating", (result as AppResult.Failure).error.code)
    }

    @Test
    fun pregnancyCheck_setsMotherPregnant() = runTest {
        val ewe = animal("G100")
        flock.saveAnimal(ewe)
        val check = PregnancyCheck(newUuid(), ewe.id, null, LocalDate.of(2026, 11, 20), PregnancyResult.SINGLE, null, null, null, fixedNow, fixedNow, null)
        assertTrue(reproduction.addPregnancyCheck(check) is AppResult.Success)
        assertEquals(PhysiologicalStatus.PREGNANT, db.flockDao().getAnimal(ewe.id)!!.physiologicalStatus)
    }

    @Test
    fun heat_addAndSoftDelete_writesTombstoneAndChangelog() = runTest {
        val ewe = animal("H100")
        flock.saveAnimal(ewe)
        val heat = HeatObservation(newUuid(), ewe.id, LocalDate.of(2026, 11, 18), null, fixedNow, fixedNow, null)
        assertTrue(reproduction.addHeat(heat) is AppResult.Success)
        assertEquals(1, reproduction.observeHeats().first().size)
        assertTrue(reproduction.deleteHeat(heat.id) is AppResult.Success)
        assertEquals(0, reproduction.observeHeats().first().size)
        assertTrue(db.syncDao().changesSince("test-device", 0, 100).any {
            it.entityType == EntityTypes.HEAT && it.operation == SyncOperation.DELETE
        })
    }

    @Test
    fun kindling_weaningWeighing_createdOnlyOnce() = runTest {
        val mother = animal("W100")
        flock.saveAnimal(mother)
        val draft = KindlingDraft(
            motherId = mother.id, fatherId = null, matingId = null,
            kindlingDate = LocalDate.of(2026, 11, 24),
            lambs = listOf(LambDraft(sex = Sex.FEMALE, outcome = LambOutcome.LIVE, birthWeightKg = 3.4)),
        )
        val result = reproduction.recordKindling(draft)
        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        val lamb = data.lambs.first()
        val animalId = lamb.animalId!!
        assertTrue(reproduction.updateLamb(lamb.copy(weaningDate = LocalDate.of(2027, 2, 20), weaningWeightKg = 14.0)) is AppResult.Success)
        val stored = reproduction.observeLambs(data.kindling.id).first().first { it.id == lamb.id }
        assertTrue(reproduction.updateLamb(stored.copy(notes = "RAS")) is AppResult.Success)
        // Naissance + sevrage = 2 pesées, jamais 3 malgré la seconde mise à jour.
        assertEquals(2, db.growthDao().observeWeighings(animalId).first().size)
    }

    @Test
    fun kindling_ramAsMother_fails() = runTest {
        val ram = animal("W101", Sex.MALE)
        flock.saveAnimal(ram)
        val draft = KindlingDraft(ram.id, null, null, LocalDate.of(2026, 11, 24), lambs = listOf(LambDraft()))
        val result = reproduction.recordKindling(draft)
        assertTrue(result is AppResult.Failure)
        assertEquals("sex_mismatch", (result as AppResult.Failure).error.code)
    }

    @Test
    fun growthTarget_invalid_fails() = runTest {
        val target = GrowthTarget(newUuid(), null, null, -1, 20.0, null, fixedNow, fixedNow, null)
        val result = growth.addTarget(target)
        assertTrue(result is AppResult.Failure)
        assertEquals("target_invalid", (result as AppResult.Failure).error.code)
    }

    @Test
    fun animal_duplicateInternalCode_fails() = runTest {
        assertTrue(flock.saveAnimal(animal("D001")) is AppResult.Success)
        val result = flock.saveAnimal(animal("D001"))
        assertTrue(result is AppResult.Failure)
        assertEquals("code_duplicate", (result as AppResult.Failure).error.code)
    }

    @Test
    fun animal_pedigreeCycle_fails() = runTest {
        val a = animal("P001"); val b = animal("P002")
        flock.saveAnimal(a)
        assertTrue(flock.saveAnimal(b.copy(motherId = a.id)) is AppResult.Success)
        // A devient fille de B alors que B est fille de A → cycle refusé.
        val result = flock.saveAnimal(a.copy(motherId = b.id))
        assertTrue(result is AppResult.Failure)
        assertEquals("pedigree_cycle", (result as AppResult.Failure).error.code)
    }
}