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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate

/**
 * LOT N2 — Nutrition professionnelle : achats comptabilisés (mouvement IN valorisé +
 * dépense FEED liée), distribution de ration par effectif (atomique, stocks décrémentés,
 * mouvements OUT valorisés), refus sans écriture partielle, changelog par entité.
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class NutritionFeedOperationsTest {

    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var nutrition: NutritionRepositoryImpl
    private lateinit var economics: EconomicsRepositoryImpl

    private val fixedNow: Instant = Instant.parse("2026-11-25T10:00:00Z")
    private val clock = object : AppClock { override fun now(): Instant = fixedNow }
    private val device = object : DeviceIdProvider { override suspend fun deviceId(): String = "test-device" }
    private val today: LocalDate = LocalDate.of(2026, 11, 25)

    private val orgeId = referenceUuid("feedstuff", "Orge grain")
    private val foinId = referenceUuid("feedstuff", "Foin de graminées")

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
        nutrition = NutritionRepositoryImpl(db.nutritionDao(), db.eventDao(), db.economicsDao(), writer)
        economics = EconomicsRepositoryImpl(db.economicsDao(), db.flockDao(), db.eventDao(), db.productionDao(), writer)
    }

    @After
    fun teardown() { db.close() }

    /** Prix de l'orge (semence préchargée, valeurs indicatives conservées). */
    private suspend fun priceOrge(price: Double) {
        assertTrue(
            nutrition.saveFeedstuff(
                Feedstuff(
                    id = orgeId, name = "Orge grain", category = FeedCategory.ENERGY,
                    dryMatterPct = 89.0, energyMeMjPerKgDm = 13.0, crudeProteinPctDm = 11.0,
                    fiberNdfPctDm = 20.0, calciumPctDm = 0.05, phosphorusPctDm = 0.35,
                    pricePerKgAsFed = price, isPreloaded = true, notes = null,
                    createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
                ),
            ) is AppResult.Success,
        )
    }

    private suspend fun priceFoin(price: Double) {
        assertTrue(
            nutrition.saveFeedstuff(
                Feedstuff(
                    id = foinId, name = "Foin de graminées", category = FeedCategory.FORAGE,
                    dryMatterPct = 88.0, energyMeMjPerKgDm = 8.0, crudeProteinPctDm = 8.0,
                    fiberNdfPctDm = 60.0, calciumPctDm = 0.50, phosphorusPctDm = 0.20,
                    pricePerKgAsFed = price, isPreloaded = true, notes = null,
                    createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
                ),
            ) is AppResult.Success,
        )
    }

    private suspend fun stock(feedId: String, qty: Double, threshold: Double? = null): FeedStock {
        val s = FeedStock(newUuid(), feedId, null, qty, threshold, null, fixedNow, fixedNow, null)
        assertTrue(nutrition.saveStock(s) is AppResult.Success)
        return s
    }

    private suspend fun ration(name: String, vararg ingredients: Pair<String, Double>): Ration {
        val r = Ration(newUuid(), name, null, null, null, fixedNow, fixedNow, null)
        val list = ingredients.map { (feedId, qty) -> RationIngredient(newUuid(), r.id, feedId, qty, fixedNow, fixedNow, null) }
        assertTrue(nutrition.saveRation(r, list) is AppResult.Success)
        return r
    }

    private suspend fun lot(name: String): Lot {
        val l = Lot(newUuid(), name, LotPurpose.MIXED, null, null, null, fixedNow, fixedNow, null)
        assertTrue(flock.saveLot(l) is AppResult.Success)
        return l
    }

    // ---- Achats comptabilisés ----

    @Test
    fun purchase_createsExpense_linksMovement_andLogsEvent() = runTest {
        val stock = stock(orgeId, 100.0, 10.0)
        val partner = Partner(newUuid(), "Souk El Fellah", PartnerType.SUPPLIER, null, null, null, fixedNow, fixedNow, null)
        assertTrue(economics.savePartner(partner) is AppResult.Success)
        val result = nutrition.recordFeedPurchase(
            stockId = stock.id, quantityKg = 50.0, unitCost = 0.6, date = today,
            partnerId = partner.id, recordExpense = true, currency = "TND", label = null,
        )
        assertTrue(result is AppResult.Success)
        val movement = (result as AppResult.Success).data
        assertEquals(StockMovementType.IN, movement.type)
        assertEquals(0.6, movement.unitCost!!, 1e-9)
        assertNotNull(movement.transactionId)
        assertEquals(150.0, db.nutritionDao().getStock(stock.id)!!.quantityKg, 1e-9)
        val tx = db.economicsDao().getTransaction(movement.transactionId!!)!!
        assertEquals(TransactionType.EXPENSE, tx.type)
        assertEquals(TransactionCategory.FEED, tx.category)
        assertEquals(30.0, tx.amount, 1e-9)
        assertEquals("TND", tx.currency)
        assertEquals(partner.id, tx.partnerId)
        assertEquals("Orge grain", tx.label)
        assertTrue(db.eventDao().observeRecentEvents(50).first().any {
            it.kind == EventKind.PURCHASE && it.title == "event_feed_purchase" && it.sourceId == movement.id
        })
        assertTrue(db.syncDao().changesSince("test-device", 0, 300).any { it.entityType == EntityTypes.TRANSACTION })
    }

    @Test
    fun purchase_withoutExpense_keepsMovementOnly() = runTest {
        val stock = stock(orgeId, 100.0)
        val result = nutrition.recordFeedPurchase(
            stockId = stock.id, quantityKg = 20.0, unitCost = 0.5, date = today,
            partnerId = null, recordExpense = false, currency = "TND", label = null,
        )
        assertTrue(result is AppResult.Success)
        assertNull((result as AppResult.Success).data.transactionId)
        assertEquals(120.0, db.nutritionDao().getStock(stock.id)!!.quantityKg, 1e-9)
        assertTrue(economics.observeTransactions().first().isEmpty())
    }

    @Test
    fun purchase_futureDate_fails() = runTest {
        val stock = stock(orgeId, 100.0)
        val result = nutrition.recordFeedPurchase(
            stockId = stock.id, quantityKg = 10.0, unitCost = 0.6, date = today.plusDays(1),
            partnerId = null, recordExpense = true, currency = "TND", label = null,
        )
        assertTrue(result is AppResult.Failure)
        assertEquals("date_future", (result as AppResult.Failure).error.code)
        assertEquals(100.0, db.nutritionDao().getStock(stock.id)!!.quantityKg, 1e-9)
    }

    @Test
    fun purchase_invalidCost_fails() = runTest {
        val stock = stock(orgeId, 100.0)
        val result = nutrition.recordFeedPurchase(
            stockId = stock.id, quantityKg = 10.0, unitCost = Double.POSITIVE_INFINITY, date = today,
            partnerId = null, recordExpense = true, currency = "TND", label = null,
        )
        assertTrue(result is AppResult.Failure)
        assertEquals("cost_invalid", (result as AppResult.Failure).error.code)
    }

    @Test
    fun purchase_unknownPartner_fails() = runTest {
        val stock = stock(orgeId, 100.0)
        val result = nutrition.recordFeedPurchase(
            stockId = stock.id, quantityKg = 10.0, unitCost = 0.6, date = today,
            partnerId = newUuid(), recordExpense = true, currency = "TND", label = null,
        )
        assertTrue(result is AppResult.Failure)
        assertEquals("not_found", (result as AppResult.Failure).error.code)
        assertTrue(economics.observeTransactions().first().isEmpty())
    }

    // ---- Distribution de ration par effectif ----

    @Test
    fun batch_distributesRation_atomically() = runTest {
        priceOrge(0.6); priceFoin(0.4)
        val orgeStock = stock(orgeId, 100.0, 10.0)
        val foinStock = stock(foinId, 50.0)
        val ration = ration("Brebis entretien", orgeId to 0.5, foinId to 1.0)
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(ration.id, lot.id, null, 10, today)
        assertTrue(result is AppResult.Success)
        val distributions = (result as AppResult.Success).data
        assertEquals(2, distributions.size)
        assertEquals(95.0, db.nutritionDao().getStock(orgeStock.id)!!.quantityKg, 1e-9)
        assertEquals(40.0, db.nutritionDao().getStock(foinStock.id)!!.quantityKg, 1e-9)
        assertTrue(distributions.all { it.rationId == ration.id && it.lotId == lot.id })
        val orgeDistribution = distributions.first { it.feedStockId == orgeStock.id }
        assertEquals(5.0, orgeDistribution.quantityKg, 1e-9)
        val orgeOut = nutrition.observeMovements(orgeStock.id).first().first { it.type == StockMovementType.OUT }
        assertEquals(0.6, orgeOut.unitCost!!, 1e-9)
        assertNull(orgeOut.transactionId)
        assertTrue(db.eventDao().observeRecentEvents(50).first().any {
            it.kind == EventKind.FEED && it.title == "event_ration_distributed" && it.lotId == lot.id
        })
        val versions = db.syncDao().changesSince("test-device", 0, 500)
            .filter { it.entityType == EntityTypes.FEED_DISTRIBUTION && it.operation == SyncOperation.CREATE }
            .map { it.version }
        assertEquals(2, versions.size)
        assertEquals(2, versions.distinct().size)
    }

    @Test
    fun batch_insufficientStock_rollsBackEverything() = runTest {
        val orgeStock = stock(orgeId, 100.0)
        stock(foinId, 5.0) // besoin = 1,0 x 10 = 10 kg > 5 kg
        val ration = ration("Brebis entretien", orgeId to 0.5, foinId to 1.0)
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(ration.id, lot.id, null, 10, today)
        assertTrue(result is AppResult.Failure)
        assertEquals("stock_insufficient", (result as AppResult.Failure).error.code)
        // Aucune écriture partielle : stocks intacts, aucune distribution, aucun mouvement.
        assertEquals(100.0, db.nutritionDao().getStock(orgeStock.id)!!.quantityKg, 1e-9)
        assertTrue(nutrition.observeDistributions().first().isEmpty())
        assertTrue(nutrition.observeMovements(orgeStock.id).first().isEmpty())
        assertTrue(db.syncDao().changesSince("test-device", 0, 500).none { it.entityType == EntityTypes.FEED_DISTRIBUTION })
    }

    @Test
    fun batch_autoSelectsLargestStock() = runTest {
        val small = stock(orgeId, 30.0)
        val large = stock(orgeId, 100.0)
        val ration = ration("Orge seul", orgeId to 0.5)
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(ration.id, lot.id, null, 10, today)
        assertTrue(result is AppResult.Success)
        val distribution = (result as AppResult.Success).data.single()
        assertEquals(large.id, distribution.feedStockId)
        assertEquals(95.0, db.nutritionDao().getStock(large.id)!!.quantityKg, 1e-9)
        assertEquals(30.0, db.nutritionDao().getStock(small.id)!!.quantityKg, 1e-9)
    }

    @Test
    fun batch_explicitOverride_wrongFeed_fails() = runTest {
        stock(orgeId, 100.0)
        val foinStock = stock(foinId, 50.0)
        val ration = ration("Orge seul", orgeId to 0.5)
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(
            ration.id, lot.id, null, 10, today,
            stockByFeedstuff = mapOf(orgeId to foinStock.id),
        )
        assertTrue(result is AppResult.Failure)
        assertEquals("stock_feed_mismatch", (result as AppResult.Failure).error.code)
    }

    @Test
    fun batch_cumulativeSameFeed_checksTotal() = runTest {
        // Deux ingrédients du même aliment : 0,5 + 0,5 = 1 kg/j/tête x 10 = 10 kg > 8 kg.
        val orgeStock = stock(orgeId, 8.0)
        val ration = ration("Orge double", orgeId to 0.5, orgeId to 0.5)
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(ration.id, lot.id, null, 10, today)
        assertTrue(result is AppResult.Failure)
        assertEquals("stock_insufficient", (result as AppResult.Failure).error.code)
        assertEquals(8.0, db.nutritionDao().getStock(orgeStock.id)!!.quantityKg, 1e-9)
    }

    @Test
    fun batch_missingStockForFeed_fails() = runTest {
        stock(orgeId, 100.0) // aucun stock de foin
        val ration = ration("Brebis entretien", orgeId to 0.5, foinId to 1.0)
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(ration.id, lot.id, null, 10, today)
        assertTrue(result is AppResult.Failure)
        assertEquals("feed_stock_missing", (result as AppResult.Failure).error.code)
    }

    @Test
    fun batch_emptyRation_fails() = runTest {
        val ration = ration("Vide")
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(ration.id, lot.id, null, 10, today)
        assertTrue(result is AppResult.Failure)
        assertEquals("ration_empty_ingredients", (result as AppResult.Failure).error.code)
    }

    @Test
    fun batch_headCountZero_fails() = runTest {
        val ration = ration("Orge seul", orgeId to 0.5)
        val lot = lot("Lot A")
        val result = nutrition.distributeRation(ration.id, lot.id, null, 0, today)
        assertTrue(result is AppResult.Failure)
        assertEquals("head_count_invalid", (result as AppResult.Failure).error.code)
    }

    @Test
    fun batch_noTarget_fails() = runTest {
        val ration = ration("Orge seul", orgeId to 0.5)
        val result = nutrition.distributeRation(ration.id, null, null, 10, today)
        assertTrue(result is AppResult.Failure)
        assertEquals("distribution_target", (result as AppResult.Failure).error.code)
    }

    @Test
    fun batch_lowStockAlert_deduplicated() = runTest {
        val orgeStock = stock(orgeId, 12.0, 10.0)
        val ration = ration("Orge seul", orgeId to 0.5)
        val lot = lot("Lot A")
        assertTrue(nutrition.distributeRation(ration.id, lot.id, null, 10, today) is AppResult.Success)
        // 12 - 5 = 7 kg <= seuil 10 kg : alerte active unique.
        assertEquals(7.0, db.nutritionDao().getStock(orgeStock.id)!!.quantityKg, 1e-9)
        val alerts = db.eventDao().activeAlertsForSource(EntityTypes.FEED_STOCK, orgeStock.id)
        assertEquals(1, alerts.size)
    }
}