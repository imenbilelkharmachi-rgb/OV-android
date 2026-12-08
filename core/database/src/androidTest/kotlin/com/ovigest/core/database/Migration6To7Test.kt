package com.ovigest.core.database

import android.content.ContentValues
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
 * CORRECTIF R1 — valide v6 → v7 contre les schémas exportés.
 * 6.json est déjà committé ; 7.json est régénéré par KSP au build (à committer).
 *
 * Vérifie le caractère STRICTEMENT ADDITIF : données existantes préservées, les deux index
 * FK (fromLotId / toLotId) créés, idempotence (IF NOT EXISTS).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Migration6To7Test {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
    )

    @Test
    fun migrate6To7_addsForeignKeyIndexes_andPreservesHistory() {
        helper.createDatabase(TEST_DB, 6).apply {
            insert("animals", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("id", "A1"); put("internalCode", "A1"); put("species", "SHEEP"); put("sex", "FEMALE")
                put("category", "BREEDING_EWE"); put("physiologicalStatus", "OPEN"); put("lifeStatus", "ALIVE")
                put("createdAt", 0L); put("updatedAt", 0L); put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            insert("lots", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("id", "L1"); put("name", "Lot 1"); put("purpose", "BREEDING")
                put("createdAt", 0L); put("updatedAt", 0L); put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            insert("animal_lot_history", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("id", "H1"); put("animalId", "A1"); put("fromLotId", null as String?); put("toLotId", "L1")
                put("movedAt", 0L); put("createdAt", 0L); put("updatedAt", 0L)
                put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 7, true, Migrations.MIGRATION_6_7)

        // Non-régression : l'historique de transfert est intact.
        db.query("SELECT animalId, toLotId FROM animal_lot_history WHERE id = 'H1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("A1", cursor.getString(0))
            assertEquals("L1", cursor.getString(1))
        }

        // Les deux index FK sont présents.
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'animal_lot_history'").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) names += cursor.getString(0)
            assertTrue("index_animal_lot_history_fromLotId" in names)
            assertTrue("index_animal_lot_history_toLotId" in names)
        }

        // Idempotence de la migration (IF NOT EXISTS).
        Migrations.MIGRATION_6_7.migrate(db)
        db.close()
    }

    private companion object { const val TEST_DB = "migration-lot-history-6-7" }
}