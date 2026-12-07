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
import com.ovigest.core.database.repository.ProductionRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.MilkSession
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.PartnerType
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.Species
import com.ovigest.core.domain.model.SyncOperation
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.WoolQuality
import dagger.Lazy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/**
 * LOT FINAL Production — tests instrumentés des opérations ajoutées :
 * vente de laine LIÉE par tonte (double vente refusée), registre des livraisons de lait
 * (montant recalculé, recette optionnelle), DÉLIAISON à l'annulation d'une recette,
 * session de traite et jour de lactation persistés, unicité des versions de changelog.
 *
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Lot2ProductionPhase2Test {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var production: ProductionRepositoryImpl
    private lateinit var economics: EconomicsRepositoryImpl

    private val fixedNow: Instant = Instant.parse("2026-11-30T10:00:00Z")
    private val clock = object : AppClock { override fun now(): Instant = fixedNow }
    private val device = object : DeviceIdProvider { override suspend fun deviceId(): String = "test-device" }
    private val saleDate: LocalDate = LocalDate.of(2026, 11, 20)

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
        // Ordre des DAO du LOT FINAL : production reçoit economicsDao, economics reçoit productionDao.
        production = ProductionRepositoryImpl(
            db.productionDao(), db.flockDao(), db.eventDao(), db.economicsDao(), writer,
        )
        economics = EconomicsRepositoryImpl(
            db.economicsDao(), db.flockDao(), db.eventDao(), db.productionDao(), writer,
        )
    }

    @After
    fun teardown() { db.close() }

    private fun animal(code: String) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Sicilo-Sarde"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2023, 3, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.LACTATING,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private suspend fun shearing(animalId: String, kg: Double): ShearingRecord {
        val record = ShearingRecord(
            newUuid(), animalId, saleDate, kg, WoolQuality.FINE, 8.0, null, fixedNow, fixedNow, null,
        )
        assertTrue(production.addShearing(record) is AppResult.Success)
        return record
    }

    private fun woolTransaction(amount: Double, label: String = "Vente laine lot") = FinancialTransaction(
        id = newUuid(), type = TransactionType.INCOME, category = TransactionCategory.WOOL_SALE,
        transactionDate = saleDate, amount = amount, currency = "TND", label = label,
        createdAt = fixedNow, updatedAt = fixedNow,
    )

    private fun delivery(
        liters: Double,
        price: Double,
        amount: Double,
        partnerId: String? = null,
        fat: Double? = null,
        notes: String? = "Livraison lait 2026-11-20",
    ) = MilkDelivery(
        id = newUuid(), deliveryDate = saleDate, partnerId = partnerId, liters = liters,
        fatPct = fat, proteinPct = null, basePricePerLiter = price,
        fatBonusPerPoint = null, proteinBonusPerPoint = null,
        pricePerLiter = price, amount = amount, currency = "TND",
        transactionId = null, notes = notes, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    // ==================== Vente de laine liée ====================

    @Test
    fun woolSale_linksEveryShearing_andCreatesIncome() = runTest {
        val a = animal("W001"); flock.saveAnimal(a)
        val s1 = shearing(a.id, 2.0)
        val s2 = shearing(a.id, 3.0)

        val result = production.recordWoolSale(listOf(s1.id, s2.id), woolTransaction(12.5))
        assertTrue(result is AppResult.Success)
        val tx = (result as AppResult.Success).data
        assertEquals(TransactionCategory.WOOL_SALE, tx.category)
        assertEquals(TransactionType.INCOME, tx.type)

        assertEquals(tx.id, db.productionDao().getShearing(s1.id)!!.saleTransactionId)
        assertEquals(tx.id, db.productionDao().getShearing(s2.id)!!.saleTransactionId)
        assertEquals(2, db.productionDao().shearingsForSale(tx.id).size)

        // Une version de changelog PAR tonte (paging incrémental sûr).
        val versions = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == EntityTypes.SHEARING_RECORD && it.operation == SyncOperation.UPDATE }
            .map { it.version }
        assertEquals(2, versions.size)
        assertEquals(2, versions.distinct().size)
    }

    @Test
    fun woolSale_secondSaleOnSameShearing_isRefused_andRollsBack() = runTest {
        val a = animal("W002"); flock.saveAnimal(a)
        val s = shearing(a.id, 2.0)
        assertTrue(production.recordWoolSale(listOf(s.id), woolTransaction(5.0)) is AppResult.Success)

        val second = production.recordWoolSale(listOf(s.id), woolTransaction(9.0, "Revente"))
        assertTrue(second is AppResult.Failure)
        assertEquals("shearing_already_sold", (second as AppResult.Failure).error.code)
        // Aucune recette fantôme : la transaction refusée est intégralement annulée.
        assertEquals(1, economics.observeTransactions().first().size)
    }

    @Test
    fun woolSale_emptyList_isRefused() = runTest {
        val result = production.recordWoolSale(emptyList(), woolTransaction(10.0))
        assertTrue(result is AppResult.Failure)
        assertEquals("sale_empty", (result as AppResult.Failure).error.code)
    }

    @Test
    fun woolSale_deletedShearing_isRefused() = runTest {
        val a = animal("W003"); flock.saveAnimal(a)
        val s = shearing(a.id, 2.0)
        assertTrue(production.deleteShearing(s.id) is AppResult.Success)
        val result = production.recordWoolSale(listOf(s.id), woolTransaction(5.0))
        assertTrue(result is AppResult.Failure)
        assertEquals("not_found", (result as AppResult.Failure).error.code)
    }

    @Test
    fun deleteIncome_unlinksShearings_andKeepsTombstone() = runTest {
        val a = animal("W004"); flock.saveAnimal(a)
        val s = shearing(a.id, 2.0)
        val tx = (production.recordWoolSale(listOf(s.id), woolTransaction(5.0)) as AppResult.Success).data

        assertTrue(economics.deleteTransaction(tx.id) is AppResult.Success)

        assertNull("La tonte redevient vendable.", db.productionDao().getShearing(s.id)!!.saleTransactionId)
        assertNotNull("La recette reste un tombstone synchronisable.", db.economicsDao().getTransaction(tx.id)!!.deletedAt)
        assertTrue(db.productionDao().shearingsForSale(tx.id).isEmpty())
        // La tonte peut être revendue après annulation.
        assertTrue(production.recordWoolSale(listOf(s.id), woolTransaction(6.0, "Nouvelle vente")) is AppResult.Success)
    }

    @Test
    fun addShearing_isNeverPreSold() = runTest {
        val a = animal("W005"); flock.saveAnimal(a)
        val s = shearing(a.id, 2.0)
        assertNull(db.productionDao().getShearing(s.id)!!.saleTransactionId)
    }

    // ==================== Livraisons de lait ====================

    @Test
    fun milkDelivery_recomputesAmount_andCreatesIncomeWithLabel() = runTest {
        val partner = Partner(newUuid(), "Laiterie du Nord", PartnerType.CLIENT, null, null, null, fixedNow, fixedNow, null)
        assertTrue(economics.savePartner(partner) is AppResult.Success)

        // amount volontairement FAUX : le repository doit le recalculer (100 × 1,2 = 120).
        val result = production.recordMilkDelivery(
            delivery(liters = 100.0, price = 1.2, amount = 999.0, partnerId = partner.id, fat = 7.4),
            recordIncome = true,
        )
        assertTrue(result is AppResult.Success)
        val stored = (result as AppResult.Success).data
        assertEquals(120.0, stored.amount, 1e-9)
        assertNotNull(stored.transactionId)

        val tx = db.economicsDao().getTransaction(stored.transactionId!!)!!
        assertEquals(TransactionCategory.MILK_SALE, tx.category)
        assertEquals(120.0, tx.amount, 1e-9)
        assertEquals(partner.id, tx.partnerId)
        assertEquals("Livraison lait 2026-11-20", tx.label)
        assertEquals(stored.transactionId, db.productionDao().getDelivery(stored.id)!!.transactionId)
    }

    @Test
    fun milkDelivery_withoutIncome_createsNoTransaction() = runTest {
        val result = production.recordMilkDelivery(
            delivery(liters = 20.0, price = 1.0, amount = 20.0), recordIncome = false,
        )
        assertTrue(result is AppResult.Success)
        assertNull((result as AppResult.Success).data.transactionId)
        assertEquals(0, economics.observeTransactions().first().size)
    }

    @Test
    fun milkDelivery_unknownPartner_isRefused() = runTest {
        val result = production.recordMilkDelivery(
            delivery(liters = 10.0, price = 1.0, amount = 10.0, partnerId = "ghost"), recordIncome = true,
        )
        assertTrue(result is AppResult.Failure)
        assertEquals("not_found", (result as AppResult.Failure).error.code)
        assertEquals(0, economics.observeTransactions().first().size)
    }

    @Test
    fun milkDelivery_invalidValues_areRefused() = runTest {
        assertTrue(
            production.recordMilkDelivery(delivery(0.0, 1.0, 0.0), false) is AppResult.Failure,
        )
        assertTrue(
            production.recordMilkDelivery(delivery(10.0, 0.0, 0.0), false) is AppResult.Failure,
        )
        assertTrue(
            production.recordMilkDelivery(delivery(10.0, 1.0, 10.0, fat = 120.0), false) is AppResult.Failure,
        )
    }

    @Test
    fun deleteMilkDelivery_softDeletes_andKeepsIncome() = runTest {
        val stored = (
            production.recordMilkDelivery(delivery(50.0, 1.0, 50.0), true) as AppResult.Success
            ).data
        assertTrue(production.deleteMilkDelivery(stored.id) is AppResult.Success)
        assertNotNull(db.productionDao().getDelivery(stored.id)!!.deletedAt)
        assertEquals(0, production.observeDeliveriesBetween(saleDate, saleDate).first().size)
        // Historique financier conservé (pattern maintenance).
        assertNotNull(db.economicsDao().getTransaction(stored.transactionId!!)!!.deletedAt == null)
        assertTrue(db.syncDao().changesSince("test-device", 0, 500).any {
            it.entityType == EntityTypes.MILK_DELIVERY && it.operation == SyncOperation.DELETE
        })
    }

    @Test
    fun deleteIncome_unlinksActiveDelivery() = runTest {
        val stored = (
            production.recordMilkDelivery(delivery(50.0, 1.0, 50.0), true) as AppResult.Success
            ).data
        assertTrue(economics.deleteTransaction(stored.transactionId!!) is AppResult.Success)
        assertNull(db.productionDao().getDelivery(stored.id)!!.transactionId)
        assertTrue(db.productionDao().deliveriesForTransaction(stored.transactionId!!).isEmpty())
    }

    @Test
    fun milkDelivery_changelogVersions_areUnique() = runTest {
        repeat(3) {
            assertTrue(
                production.recordMilkDelivery(delivery(10.0 + it, 1.0, 10.0 + it), true) is AppResult.Success,
            )
        }
        val versions = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == EntityTypes.MILK_DELIVERY }
            .map { it.version }
        assertEquals(3, versions.size)
        assertEquals(3, versions.distinct().size)
    }

    // ==================== Session & jour de lactation ====================

    @Test
    fun addMilk_persistsSessionAndLactationDay() = runTest {
        val a = animal("M001"); flock.saveAnimal(a)
        val morning = MilkRecord(
            newUuid(), a.id, saleDate, 1.2, 7.0, 5.5, 42, null, fixedNow, fixedNow, null, MilkSession.MORNING,
        )
        val evening = MilkRecord(
            newUuid(), a.id, saleDate, 0.8, null, null, 42, null, fixedNow, fixedNow, null, MilkSession.EVENING,
        )
        assertTrue(production.addMilk(morning) is AppResult.Success)
        assertTrue(production.addMilk(evening) is AppResult.Success)

        val stored = db.productionDao().getMilk(morning.id)!!
        assertEquals(MilkSession.MORNING, stored.session)
        assertEquals(42, stored.lactationDay)
        assertEquals(MilkSession.EVENING, db.productionDao().getMilk(evening.id)!!.session)
        // Deux traites le même jour : cumul journalier honnête (2 L).
        val day = production.observeMilkBetween(saleDate, saleDate).first()
        assertEquals(2.0, day.sumOf { it.quantityLiters }, 1e-9)
    }

    @Test
    fun addMilk_negativeLactationDay_isRefused() = runTest {
        val a = animal("M002"); flock.saveAnimal(a)
        val result = production.addMilk(
            MilkRecord(newUuid(), a.id, saleDate, 1.0, null, null, -1, null, fixedNow, fixedNow, null, null),
        )
        assertTrue(result is AppResult.Failure)
        assertEquals("duration_invalid", (result as AppResult.Failure).error.code)
    }
}