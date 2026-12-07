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
 * LOT ASSISTANT — valide v5 → v6 contre les schémas exportés.
 * 5.json est déjà committé ; 6.json est régénéré par KSP au build (à committer).
 *
 * Vérifie le caractère STRICTEMENT ADDITIF : données existantes préservées,
 * 4 tables créées vides avec leurs 7 index, idempotence (IF NOT EXISTS).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Migration5To6Test {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
    )

    private fun animalValues(id: String) = ContentValues().apply {
        put("id", id)
        put("internalCode", id)
        put("sex", "FEMALE")
        put("lifeStatus", "ALIVE")
        put("createdAt", 0L)
        put("updatedAt", 0L)
        put("deletedAt", null as Long?)
        put("deletedByDeviceId", null as String?)
        put("syncVersion", 0L)
        put("updatedByDeviceId", "seed")
    }

    @Test
    fun migrate5To6_createsTaskTables_andPreservesExistingRows() {
        helper.createDatabase(TEST_DB, 5).apply {
            insert("animals", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, animalValues("M001"))
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 6, true, Migrations.MIGRATION_5_6)

        // Non-régression : la donnée historique est intacte.
        db.query("SELECT internalCode FROM animals WHERE id = 'M001'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("M001", cursor.getString(0))
        }

        // Les 4 tables existent et sont vides.
        listOf("ta_workers", "ta_templates", "ta_plans", "ta_occurrences").forEach { table ->
            db.query("SELECT COUNT(*) FROM $table").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }

        // Les 7 index sont présents, dont l'UNIQUE garantissant l'idempotence.
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'index_ta_%'").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) names += cursor.getString(0)
            assertEquals(
                setOf(
                    "index_ta_plans_catalogKey", "index_ta_plans_templateId", "index_ta_plans_assigneeId",
                    "index_ta_occurrences_planId_dueDateEpochDay", "index_ta_occurrences_dueDateEpochDay",
                    "index_ta_occurrences_status", "index_ta_occurrences_assigneeId",
                ),
                names,
            )
        }

        // L'index unique refuse le doublon (planId, dueDate) : matérialisation idempotente.
        val occurrence = ContentValues().apply {
            put("id", "o1"); put("planId", "p1"); put("dueDateEpochDay", 20_000L); put("status", "PLANNED")
            put("doneStepIdsJson", "[]"); put("createdAt", 0L); put("updatedAt", 0L)
            put("syncVersion", 1L); put("updatedByDeviceId", "test-device")
        }
        db.insert("ta_occurrences", android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, occurrence)
        val duplicate = ContentValues(occurrence).apply { put("id", "o2") }
        val rowId = db.insert("ta_occurrences", android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE, duplicate)
        assertEquals(-1L, rowId)

        // Idempotence de la migration elle-même.
        Migrations.MIGRATION_5_6.migrate(db)
        db.close()
    }

    private companion object { const val TEST_DB = "migration-task-5-6" }
}