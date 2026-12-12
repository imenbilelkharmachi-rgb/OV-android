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
import com.ovigest.core.database.repository.EconomicsRepositoryImpl
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.repository.InfrastructureRepositoryImpl
import com.ovigest.core.database.repository.NutritionRepositoryImpl
import com.ovigest.core.database.repository.ProductionRepositoryImpl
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/**
 * LOT 1 — Production / Infrastructure / Économie : validations, soft deletes,
 * transactions composites (vente, maintenance + dépense), intégrité du changelog
 * (versions uniques par entité : agneaux, ingrédients).
 *
 * LOT FINAL — MISE À JOUR DES CONSTRUCTEURS UNIQUEMENT (aucun test modifié) :
 * ProductionRepositoryImpl reçoit economicsDao, EconomicsRepositoryImpl reçoit productionDao
 * (déliaison d'intégrité à l'annulation d'une recette). Comportement métier inchangé.
 *
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Lot1ProductionInfraEconomicsTest {
    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var production: ProductionRepositoryImpl
    private lateinit var economics: EconomicsRepositoryImpl
    private lateinit var infra: InfrastructureRepositoryImpl
    private lateinit var nutrition: NutritionRepositoryImpl
    private lateinit var reproduction: ReproductionRepositoryImpl

    private val fixedNow: Instant = Instant.parse("2026-11-26T10:00:00Z")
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
        production = ProductionRepositoryImpl(db.productionDao(), db.flockDao(), db.eventDao(), db.economicsDao(), writer)
        economics = EconomicsRepositoryImpl(db.economicsDao(), db.flockDao(), db.eventDao(), db.productionDao(), writer)
        infra = InfrastructureRepositoryImpl(db.infrastructureDao(), db.flockDao(), db.nutritionDao(), db.economicsDao(), db.eventDao(), writer)
        nutrition = NutritionRepositoryImpl(db.nutritionDao(), db.eventDao(), db.economicsDao(), writer)
        reproduction = ReproductionRepositoryImpl(db.reproductionDao(), db.flockDao(), db.breedDao(), db.growthDao(), db.eventDao(), writer)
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

    private fun transaction(amount: Double, type: TransactionType = TransactionType.EXPENSE) = FinancialTransaction(
        id = newUuid(), type = type, category = TransactionCategory.FEED,
        transactionDate = LocalDate.of(2026, 11, 20), amount = amount, currency = "TND",
        label = "Achat orge", createdAt = fixedNow, updatedAt = fixedNow,
    )

    // ---- Production ----
    @Test
    fun shearing_negativeWeight_fails() = runTest {
        val a = animal("P001"); flock.saveAnimal(a)
        val result = production.addShearing(ShearingRecord(newUuid(), a.id, LocalDate.of(2026, 11, 20), -1.0, WoolQuality.MEDIUM, null, null, fixedNow, fixedNow, null))
        assertTrue(result is AppResult.Failure)
        assertEquals("weight_positive", (result as AppResult.Failure).error.code)
    }

    @Test
    fun shearing_softDelete_writesTombstoneAndChangelog() = runTest {
        val a = animal("P002"); flock.saveAnimal(a)
        val record = ShearingRecord(newUuid(), a.id, LocalDate.of(2026, 11, 20), 2.4, WoolQuality.FINE, 8.0, null, fixedNow, fixedNow, null)
        assertTrue(production.addShearing(record) is AppResult.Success)
        assertTrue(production.deleteShearing(record.id) is AppResult.Success)
        assertNotNull(db.productionDao().getShearing(record.id)!!.deletedAt)
        assertTrue(db.syncDao().changesSince("test-device", 0, 200).any {
            it.entityType == EntityTypes.SHEARING_RECORD && it.operation == SyncOperation.DELETE
        })
    }

    @Test
    fun milk_fatOutOfRange_fails() = runTest {
        val a = animal("P003"); flock.saveAnimal(a)
        val result = production.addMilk(MilkRecord(newUuid(), a.id, LocalDate.of(2026, 11, 20), 1.5, 120.0, null, null, null, fixedNow, fixedNow, null))
        assertTrue(result is AppResult.Failure)
    }

    @Test
    fun milk_deadAnimal_fails() = runTest {
        val a = animal("P004"); flock.saveAnimal(a)
        flock.saveAnimal(a.copy(lifeStatus = LifeStatus.DEAD))
        val result = production.addMilk(MilkRecord(newUuid(), a.id, LocalDate.of(2026, 11, 20), 1.5, null, null, null, null, fixedNow, fixedNow, null))
        assertTrue(result is AppResult.Failure)
        assertEquals("animal_not_alive", (result as AppResult.Failure).error.code)
    }

    // ---- Économie ----
    @Test
    fun transaction_upsert_preservesCreatedAt_andSoftDelete() = runTest {
        val tx = transaction(150.0)
        assertTrue(economics.addTransaction(tx) is AppResult.Success)
        val edited = tx.copy(amount = 180.0, label = "Achat orge (maj)")
        assertTrue(economics.saveTransaction(edited) is AppResult.Success)
        val stored = economics.observeTransactions().first().first { it.id == tx.id }
        assertEquals(180.0, stored.amount, 1e-9)
        assertEquals(tx.createdAt, stored.createdAt)
        assertTrue(economics.deleteTransaction(tx.id) is AppResult.Success)
        assertNotNull(db.economicsDao().getTransaction(tx.id)!!.deletedAt)
        assertEquals(0, economics.observeTransactions().first().size)
    }

    @Test
    fun transaction_blankLabel_fails() = runTest {
        val result = economics.addTransaction(transaction(10.0).copy(label = " "))
        assertTrue(result is AppResult.Failure)
        assertEquals("label_required", (result as AppResult.Failure).error.code)
    }

    @Test
    fun partner_delete_refusedWhenUsed() = runTest {
        val partner = Partner(newUuid(), "Souk El Fellah", PartnerType.SUPPLIER, null, null, null, fixedNow, fixedNow, null)
        assertTrue(economics.savePartner(partner) is AppResult.Success)
        assertTrue(economics.addTransaction(transaction(100.0).copy(partnerId = partner.id)) is AppResult.Success)
        val result = economics.deletePartner(partner.id)
        assertTrue(result is AppResult.Failure)
        assertEquals("partner_in_use", (result as AppResult.Failure).error.code)
    }

    @Test
    fun sale_softDeletedAnimal_fails() = runTest {
        val a = animal("S001", Sex.MALE); flock.saveAnimal(a)
        flock.deleteAnimal(a.id)
        val result = economics.recordAnimalSale(a.id, transaction(1200.0, TransactionType.INCOME))
        assertTrue(result is AppResult.Failure)
        assertEquals("animal_not_found", (result as AppResult.Failure).error.code)
    }

    @Test
    fun categoryTotals_groupedCorrectly() = runTest {
        assertTrue(economics.addTransaction(transaction(100.0)) is AppResult.Success)
        assertTrue(economics.addTransaction(transaction(50.0)) is AppResult.Success)
        assertTrue(economics.addTransaction(transaction(80.0).copy(category = TransactionCategory.VETERINARY)) is AppResult.Success)
        val totals = economics.observeCategoryTotals(TransactionType.EXPENSE, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)).first()
        assertEquals(150.0, totals.first { it.category == TransactionCategory.FEED }.total, 1e-9)
        assertEquals(80.0, totals.first { it.category == TransactionCategory.VETERINARY }.total, 1e-9)
    }

    // ---- Infrastructure ----
    @Test
    fun maintenance_complete_createsExpense_transactionally() = runTest {
        val equipment = Equipment(newUuid(), "Abreuvoir 1", EquipmentKind.WATERER, null, null, null, null, null, fixedNow, fixedNow, null)
        assertTrue(infra.saveEquipment(equipment) is AppResult.Success)
        val task = MaintenanceTask(newUuid(), "Réparer fuite", equipment.id, null, LocalDate.of(2026, 11, 28), createdAt = fixedNow, updatedAt = fixedNow)
        assertTrue(infra.saveTask(task) is AppResult.Success)
        val result = infra.completeTask(task.id, LocalDate.of(2026, 11, 26), 45.0, recordExpense = true, currency = "TND")
        assertTrue(result is AppResult.Success)
        val done = (result as AppResult.Success).data
        assertEquals(MaintenanceStatus.DONE, done.status)
        assertNotNull(done.transactionId)
        val tx = db.economicsDao().getTransaction(done.transactionId!!)!!
        assertEquals(TransactionCategory.MAINTENANCE, tx.category)
        assertEquals(45.0, tx.amount, 1e-9)
        assertTrue(db.syncDao().changesSince("test-device", 0, 300).any { it.entityType == EntityTypes.TRANSACTION })
    }

    @Test
    fun maintenance_completeTwice_fails() = runTest {
        val task = MaintenanceTask(newUuid(), "Contrôle clôture", null, null, LocalDate.of(2026, 11, 28), createdAt = fixedNow, updatedAt = fixedNow)
        infra.saveTask(task)
        infra.completeTask(task.id, LocalDate.of(2026, 11, 26), null, false, "TND")
        val result = infra.completeTask(task.id, LocalDate.of(2026, 11, 26), null, false, "TND")
        assertTrue(result is AppResult.Failure)
        assertEquals("task_not_planned", (result as AppResult.Failure).error.code)
    }

    @Test
    fun equipment_delete_refusedWithActiveTask() = runTest {
        val equipment = Equipment(newUuid(), "Bascule", EquipmentKind.WEIGHING, null, null, null, null, null, fixedNow, fixedNow, null)
        infra.saveEquipment(equipment)
        infra.saveTask(MaintenanceTask(newUuid(), "Étalonnage", equipment.id, null, LocalDate.of(2026, 12, 1), createdAt = fixedNow, updatedAt = fixedNow))
        val result = infra.deleteEquipment(equipment.id)
        assertTrue(result is AppResult.Failure)
        assertEquals("equipment_in_use", (result as AppResult.Failure).error.code)
    }

    @Test
    fun location_delete_refusedWhenUsedByAnimal() = runTest {
        val location = FarmLocation(newUuid(), "Bergerie A", LocationKind.BARN, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLocation(location) is AppResult.Success)
        flock.saveAnimal(animal("L001").copy(locationId = location.id))
        val result = infra.deleteLocation(location.id)
        assertTrue(result is AppResult.Failure)
        assertEquals("location_in_use", (result as AppResult.Failure).error.code)
    }

    @Test
    fun lot_delete_detachesAnimals_withHistory() = runTest {
        val lot = Lot(newUuid(), "Lot engraissement", LotPurpose.FATTENING, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(lot) is AppResult.Success)
        val a = animal("L002").copy(lotId = lot.id)
        flock.saveAnimal(a)
        assertTrue(flock.deleteLot(lot.id) is AppResult.Success)
        assertEquals(null, db.flockDao().getAnimal(a.id)!!.lotId)
        assertTrue(flock.observeLotHistory(a.id).first().any { it.fromLotId == lot.id && it.toLotId == null })
    }

    // ---- Intégrité changelog (correctifs A2/A3) ----
    @Test
    fun kindling_lambChangelogVersions_areUnique() = runTest {
        val mother = animal("K001"); flock.saveAnimal(mother)
        val draft = KindlingDraft(
            motherId = mother.id, fatherId = null, matingId = null, kindlingDate = LocalDate.of(2026, 11, 25),
            lambs = listOf(LambDraft(sex = Sex.FEMALE), LambDraft(sex = Sex.MALE), LambDraft(outcome = LambOutcome.STILLBORN)),
        )
        assertTrue(reproduction.recordKindling(draft) is AppResult.Success)
        val versions = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == EntityTypes.LAMB }.map { it.version }
        assertEquals(3, versions.size)
        assertEquals(3, versions.distinct().size)
    }

    @Test
    fun kindling_deadMother_fails() = runTest {
        val mother = animal("K002"); flock.saveAnimal(mother)
        flock.saveAnimal(mother.copy(lifeStatus = LifeStatus.DEAD))
        val result = reproduction.recordKindling(
            KindlingDraft(mother.id, null, null, LocalDate.of(2026, 11, 25), lambs = listOf(LambDraft()))
        )
        assertTrue(result is AppResult.Failure)
        assertEquals("animal_not_alive", (result as AppResult.Failure).error.code)
    }

    @Test
    fun ration_ingredientChangelogVersions_areUnique() = runTest {
        val orge = referenceUuid("feedstuff", "Orge grain")
        val foin = referenceUuid("feedstuff", "Foin de graminées")
        val ration = Ration(newUuid(), "Brebis entretien", null, null, null, fixedNow, fixedNow, null)
        val ingredients = listOf(
            RationIngredient(newUuid(), ration.id, orge, 0.4, fixedNow, fixedNow, null),
            RationIngredient(newUuid(), ration.id, foin, 1.0, fixedNow, fixedNow, null),
        )
        assertTrue(nutrition.saveRation(ration, ingredients) is AppResult.Success)
        val versions = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == EntityTypes.RATION_INGREDIENT && it.operation == SyncOperation.CREATE }
            .map { it.version }
        assertEquals(2, versions.distinct().size)
    }
}