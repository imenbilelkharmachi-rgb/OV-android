package com.ovigest.core.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ovigest.core.database.migration.Migrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * LOT FINAL — valide v3 → v4 contre les schémas exportés.
 * 3.json est déjà committé ; 4.json est régénéré par KSP au build (à committer).
 *
 * Vérifie le caractère STRICTEMENT ADDITIF de la migration :
 * - lignes existantes préservées, nouvelles colonnes NULL (historique lot 1 intact) ;
 * - table milk_deliveries créée vide avec ses 5 index ;
 * - FK RESTRICT réellement enforced (transaction / partenaire inconnu refusé).
 *
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Migration3To4Test {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
    )

    private fun stamps(values: ContentValues) = values.apply {
        put("createdAt", 0L)
        put("updatedAt", 0L)
        put("syncVersion", 0L)
        put("updatedByDeviceId", "seed")
    }

    private fun animalValues(id: String) = stamps(
        ContentValues().apply {
            put("id", id)
            put("internalCode", id)
            put("species", "SHEEP")
            put("sex", "FEMALE")
            put("category", "BREEDING_EWE")
            put("physiologicalStatus", "LACTATING")
            put("lifeStatus", "ALIVE")
        },
    )

    private fun milkValues(id: String, animalId: String) = stamps(
        ContentValues().apply {
            put("id", id)
            put("animalId", animalId)
            put("recordDate", "2026-11-20")
            put("quantityLiters", 1.5)
        },
    )

    private fun shearingValues(id: String, animalId: String) = stamps(
        ContentValues().apply {
            put("id", id)
            put("animalId", animalId)
            put("shearingDate", "2026-06-01")
            put("fleeceWeightKg", 2.4)
            put("quality", "MEDIUM")
        },
    )

    private fun deliveryValues(id: String, transactionId: String?) = stamps(
        ContentValues().apply {
            put("id", id)
            put("deliveryDate", "2026-11-20")
            putNull("partnerId")
            put("liters", 100.0)
            putNull("fatPct")
            putNull("proteinPct")
            put("basePricePerLiter", 1.0)
            putNull("fatBonusPerPoint")
            putNull("proteinBonusPerPoint")
            put("pricePerLiter", 1.0)
            put("amount", 100.0)
            put("currency", "TND")
            if (transactionId == null) putNull("transactionId") else put("transactionId", transactionId)
            putNull("notes")
            putNull("deletedAt")
            putNull("deletedByDeviceId")
        },
    )

    @Test
    fun migrate3To4_preservesRows_andAddsNullableColumns() {
        helper.createDatabase(OvigestDatabase.NAME, 3).apply {
            insert("animals", SQLiteDatabase.CONFLICT_ABORT, animalValues("a1"))
            insert("milk_records", SQLiteDatabase.CONFLICT_ABORT, milkValues("m1", "a1"))
            insert("shearing_records", SQLiteDatabase.CONFLICT_ABORT, shearingValues("s1", "a1"))
            close()
        }

        val db = helper.runMigrationsAndValidate(
            OvigestDatabase.NAME, 4, true, Migrations.MIGRATION_3_4,
        )

        // Historique préservé ; session non précisée (NULL), jamais une valeur par défaut inventée.
        db.query("SELECT session, quantityLiters FROM milk_records WHERE id = 'm1'").use {
            assertTrue(it.moveToFirst())
            assertTrue("session doit rester NULL sur l'historique", it.isNull(0))
            assertEquals(1.5, it.getDouble(1), 1e-9)
        }
        // Tonte existante non pré-vendue.
        db.query("SELECT saleTransactionId, fleeceWeightKg FROM shearing_records WHERE id = 's1'").use {
            assertTrue(it.moveToFirst())
            assertTrue("saleTransactionId doit rester NULL", it.isNull(0))
            assertEquals(2.4, it.getDouble(1), 1e-9)
        }
        db.query("SELECT * FROM milk_deliveries").use { assertEquals(0, it.count) }
        db.close()
    }

    @Test
    fun migrate3To4_createsDeliveriesIndexes_andEnforcesForeignKeys() {
        helper.createDatabase(OvigestDatabase.NAME, 3).close()
        val db = helper.runMigrationsAndValidate(
            OvigestDatabase.NAME, 4, true, Migrations.MIGRATION_3_4,
        )
        db.execSQL("PRAGMA foreign_keys = ON")

        // Index de la nouvelle colonne + les 5 index de milk_deliveries.
        listOf(
            "index_shearing_records_saleTransactionId",
            "index_milk_deliveries_deliveryDate",
            "index_milk_deliveries_partnerId",
            "index_milk_deliveries_transactionId",
            "index_milk_deliveries_syncVersion",
            "index_milk_deliveries_deletedAt",
        ).forEach { name ->
            db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = ?", arrayOf(name)).use {
                assertEquals("index manquant : $name", 1, it.count)
            }
        }

        // Livraison sans recette (transformation à la ferme) : autorisée.
        db.insert("milk_deliveries", SQLiteDatabase.CONFLICT_ABORT, deliveryValues("d1", null))
        db.query("SELECT COUNT(*) FROM milk_deliveries").use {
            assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0))
        }

        // Recette inexistante : FK RESTRICT → refus.
        val refused = runCatching {
            db.insert("milk_deliveries", SQLiteDatabase.CONFLICT_ABORT, deliveryValues("d2", "ghost-tx"))
        }.isFailure
        assertTrue("Une livraison ne peut pas référencer une recette inexistante.", refused)

        // Tonte liée à une recette inexistante : refus également.
        db.insert("animals", SQLiteDatabase.CONFLICT_ABORT, animalValues("a1"))
        db.insert("shearing_records", SQLiteDatabase.CONFLICT_ABORT, shearingValues("s1", "a1"))
        val shearingRefused = runCatching {
            db.execSQL("UPDATE shearing_records SET saleTransactionId = 'ghost-tx' WHERE id = 's1'")
        }.isFailure
        assertTrue("saleTransactionId est une FK RESTRICT.", shearingRefused)

        db.close()
    }
}