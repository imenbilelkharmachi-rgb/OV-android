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
import com.ovigest.core.database.repository.*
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/**
 * Tests instrumentés de la couche données :
 * seeds, soft delete + tombstone, transactions composites (agnelage, vente, traitement, stock).
 *
 * LOT FINAL — MISE À JOUR DU CONSTRUCTEUR EconomicsRepositoryImpl UNIQUEMENT
 * (ajout de productionDao pour la déliaison d'intégrité). Aucun test modifié.
 *
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class OvigestDatabaseTest {
    private lateinit var db: OvigestDatabase
    private lateinit var writer: SyncWriter
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var reproduction: ReproductionRepositoryImpl
    private lateinit var health: HealthRepositoryImpl
    private lateinit var nutrition: NutritionRepositoryImpl
    private lateinit var economics: EconomicsRepositoryImpl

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
        writer = SyncWriter(db, clock, device, tracker)
        flock = FlockRepositoryImpl(db.flockDao(), db.eventDao(), writer)
        reproduction = ReproductionRepositoryImpl(db.reproductionDao(), db.flockDao(), db.breedDao(), db.growthDao(), db.eventDao(), writer)
        health = HealthRepositoryImpl(db.healthDao(), db.flockDao(), db.eventDao(), writer)
        nutrition = NutritionRepositoryImpl(db.nutritionDao(), db.eventDao(), db.economicsDao(), writer)
        economics = EconomicsRepositoryImpl(db.economicsDao(), db.flockDao(), db.eventDao(), db.productionDao(), writer)
    }

    @After
    fun teardown() { db.close() }

    private fun animal(code: String, sex: Sex = Sex.FEMALE) = Animal(
        id = newUuid(), internalCode = code, earTag = "E-$code", rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = sex,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = if (sex == Sex.FEMALE) AnimalCategory.BREEDING_EWE else AnimalCategory.RAM,
        physiologicalStatus = PhysiologicalStatus.OPEN, lifeStatus = LifeStatus.ALIVE,
        motherId = null, fatherId = null, lotId = null, locationId = null, notes = null,
        createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    @Test
    fun seeds_arePreloadedWithDeterministicIds() = runTest {
        assertEquals(14, db.breedDao().observeActive().first().size)
        assertEquals(11, db.nutritionDao().observeFeedstuffs().first().size)
        assertNotNull(db.breedDao().getById(referenceUuid("breed", "Barbarine")))
    }

    @Test
    fun softDeleteAnimal_writesTombstoneAndChangelog() = runTest {
        val a = animal("A001")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        assertTrue(flock.deleteAnimal(a.id) is AppResult.Success)
        val stored = db.flockDao().getAnimal(a.id)
        assertNotNull(stored)
        assertNotNull(stored!!.deletedAt)
        assertEquals("test-device", stored.deletedByDeviceId)
        val changes = db.syncDao().changesSince("test-device", 0, 100)
        assertTrue(changes.any { it.entityType == EntityTypes.ANIMAL && it.operation == SyncOperation.DELETE })
    }

    @Test
    fun kindling_createsLambsAsAnimals_transactionally() = runTest {
        val mother = animal("M001")
        flock.saveAnimal(mother)
        val draft = KindlingDraft(
            motherId = mother.id, fatherId = null, matingId = null,
            kindlingDate = LocalDate.of(2026, 11, 25),
            lambs = listOf(
                LambDraft(sex = Sex.FEMALE, outcome = LambOutcome.LIVE, birthWeightKg = 3.2),
                LambDraft(sex = Sex.MALE, outcome = LambOutcome.LIVE, birthWeightKg = 3.6),
                LambDraft(sex = Sex.UNKNOWN, outcome = LambOutcome.STILLBORN),
            ),
        )
        val result = reproduction.recordKindling(draft)
        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(2, data.createdAnimals.size)
        assertEquals(3, db.reproductionDao().observeLambs(data.kindling.id).first().size)
        assertEquals(2, data.kindling.bornAliveCount)
        assertEquals(1, data.kindling.stillbornCount)
        assertEquals(PhysiologicalStatus.LACTATING, db.flockDao().getAnimal(mother.id)!!.physiologicalStatus)
        data.createdAnimals.forEach { assertNotNull(db.flockDao().getAnimal(it.id)) }
        assertTrue(db.syncDao().changesSince("test-device", 0, 500).any { it.entityType == EntityTypes.KINDLING })
    }

    @Test
    fun animalSale_updatesStatusAndCreatesTransaction() = runTest {
        val a = animal("A002", Sex.MALE)
        flock.saveAnimal(a)
        val tx = FinancialTransaction(
            id = newUuid(), type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
            transactionDate = LocalDate.of(2026, 11, 25), amount = 1200.0, currency = "TND",
            label = "Vente Aïd", partnerId = null, animalId = a.id, lotId = null,
            paymentMethod = null, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        assertTrue(economics.recordAnimalSale(a.id, tx) is AppResult.Success)
        assertEquals(LifeStatus.SOLD, db.flockDao().getAnimal(a.id)!!.lifeStatus)
        assertEquals(1, db.economicsDao().observeTransactionsForAnimal(a.id).first().size)
    }

    @Test
    fun treatment_createsWithdrawalAlert() = runTest {
        val a = animal("A003")
        flock.saveAnimal(a)
        val treatment = Treatment(
            id = newUuid(), animalId = a.id, healthRecordId = null, medicationId = null,
            medicationName = "Antibiotique (saisi)", doseAmount = 5.0, doseUnit = "ml",
            route = AdministrationRoute.INTRAMUSCULAR, startDate = LocalDate.of(2026, 11, 25),
            durationDays = 1, withdrawalMeatDays = 7, withdrawalMilkDays = 3,
            withdrawalMeatUntil = null, withdrawalMilkUntil = null, prescribedBy = "Vétérinaire",
            protocolRef = null, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        val result = health.recordTreatment(treatment)
        assertTrue(result is AppResult.Success)
        assertEquals(LocalDate.of(2026, 12, 2), (result as AppResult.Success).data.withdrawalMeatUntil)
        val alerts = db.eventDao().observeActiveAlerts().first()
        assertTrue(alerts.any { it.sourceType == EntityTypes.TREATMENT && it.sourceId == treatment.id })
    }

    @Test
    fun stockMovement_updatesQuantityAndAlertsWhenLow() = runTest {
        val feedId = referenceUuid("feedstuff", "Orge grain")
        val stock = FeedStock(newUuid(), feedId, null, 100.0, 10.0, null, fixedNow, fixedNow, null)
        nutrition.saveStock(stock)
        val movement = FeedStockMovement(newUuid(), stock.id, StockMovementType.OUT, 95.0, LocalDate.of(2026, 11, 25), null, null, null, fixedNow, fixedNow, null)
        assertTrue(nutrition.recordStockMovement(movement) is AppResult.Success)
        assertEquals(5.0, db.nutritionDao().getStock(stock.id)!!.quantityKg, 0.0001)
        assertTrue(db.eventDao().observeActiveAlerts().first().any { it.domain == AlertDomain.STOCK })
    }

    // ==================== Transfert de lot : intégrité référentielle ====================

    @Test
    fun transfer_toSoftDeletedLot_isRefused_andKeepsAnimalInPlace() = runTest {
        val source = Lot(newUuid(), "Lot source", LotPurpose.FATTENING, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(source) is AppResult.Success)
        val target = Lot(newUuid(), "Lot cible", LotPurpose.FATTENING, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(target) is AppResult.Success)

        val a = animal("L010").copy(lotId = source.id)
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        assertTrue(flock.deleteLot(target.id) is AppResult.Success)

        val result = flock.transferAnimal(a.id, target.id, "test")

        assertTrue(result is AppResult.Failure)
        assertEquals("lot_not_found", (result as AppResult.Failure).error.code)
        // Aucun déplacement, aucun historique, aucune version de changelog émise.
        assertEquals(source.id, db.flockDao().getAnimal(a.id)!!.lotId)
        assertTrue(flock.observeLotHistory(a.id).first().isEmpty())
    }

    @Test
    fun transfer_toActiveLot_stillSucceeds_withHistory() = runTest {
        val source = Lot(newUuid(), "Lot source", LotPurpose.FATTENING, null, null, null, fixedNow, fixedNow, null)
        val target = Lot(newUuid(), "Lot cible", LotPurpose.FATTENING, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(source) is AppResult.Success)
        assertTrue(flock.saveLot(target) is AppResult.Success)

        val a = animal("L011").copy(lotId = source.id)
        assertTrue(flock.saveAnimal(a) is AppResult.Success)

        assertTrue(flock.transferAnimal(a.id, target.id, "raison") is AppResult.Success)
        assertEquals(target.id, db.flockDao().getAnimal(a.id)!!.lotId)
        assertTrue(
            flock.observeLotHistory(a.id).first()
                .any { it.fromLotId == source.id && it.toLotId == target.id },
        )
    }
}