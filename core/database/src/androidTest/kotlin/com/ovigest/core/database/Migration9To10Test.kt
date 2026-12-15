package com.ovigest.core.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ovigest.core.database.migration.MIGRATION_9_10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * LOT G4 — valide v9 → v10 contre les schémas exportés.
 * 9.json est déjà committé ; 10.json est régénéré par KSP au build (à committer, convention du module).
 *
 * Vérifie le caractère STRICTEMENT ADDITIF : données existantes préservées (animals, weighings),
 * table body_condition_scores créée avec ses index, idempotence (IF NOT EXISTS).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Migration9To10Test {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
    )

    @Test
    fun migrate9To10_addsBodyConditionScores_andPreservesExistingData() {
        helper.createDatabase(TEST_DB, 9).apply {
            insert("animals", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("id", "A1"); put("internalCode", "A1"); put("species", "SHEEP"); put("sex", "FEMALE")
                put("category", "BREEDING_EWE"); put("physiologicalStatus", "OPEN"); put("lifeStatus", "ALIVE")
                put("createdAt", 0L); put("updatedAt", 0L); put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            insert("weighings", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("id", "W1"); put("animalId", "A1"); putNull("lotId"); put("weighingDate", "2026-01-10")
                put("weightKg", 42.5); put("kind", "MEASURED"); put("stage", "GROWTH"); putNull("notes")
                put("createdAt", 0L); put("updatedAt", 0L); putNull("deletedAt"); putNull("deletedByDeviceId")
                put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 10, true, MIGRATION_9_10)

        // Non-régression : la pesée existante est intacte (domaine GROWTH préservé).
        db.query("SELECT weightKg, animalId FROM weighings WHERE id = 'W1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(42.5, cursor.getDouble(0), 1e-9)
            assertEquals("A1", cursor.getString(1))
        }

        // La nouvelle table accepte une note associée à l'animal (lot optionnel null).
        db.insert("body_condition_scores", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
            put("id", "B1"); put("animalId", "A1"); putNull("lotId"); put("scoreDate", "2026-02-01")
            put("score", 3.25); putNull("notes")
            put("createdAt", 0L); put("updatedAt", 0L); putNull("deletedAt"); putNull("deletedByDeviceId")
            put("syncVersion", 0L); put("updatedByDeviceId", "test")
        })
        db.query("SELECT score, animalId FROM body_condition_scores WHERE id = 'B1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(3.25, cursor.getDouble(0), 1e-9)
            assertEquals("A1", cursor.getString(1))
        }

        // Les index attendus sont présents.
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'body_condition_scores'").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) names += cursor.getString(0)
            assertTrue("index_body_condition_scores_animalId" in names)
            assertTrue("index_body_condition_scores_lotId" in names)
            assertTrue("index_body_condition_scores_scoreDate" in names)
        }

        // Idempotence de la migration (IF NOT EXISTS).
        MIGRATION_9_10.migrate(db)
        db.close()
    }

    private companion object { const val TEST_DB = "migration-bcs-9-10" }
}