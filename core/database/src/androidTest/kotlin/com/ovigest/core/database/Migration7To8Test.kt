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
 * LOT RESSOURCES — valide v7 → v8 contre les schémas exportés.
 * 7.json est déjà committé ; 8.json est régénéré par KSP au build (à committer, convention du module).
 *
 * Vérifie le caractère STRICTEMENT ADDITIF : données existantes préservées (animals, attachments),
 * table resources créée avec ses index, idempotence (IF NOT EXISTS).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Migration7To8Test {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
    )

    @Test
    fun migrate7To8_addsResources_andPreservesExistingData() {
        helper.createDatabase(TEST_DB, 7).apply {
            insert("animals", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("id", "A1"); put("internalCode", "A1"); put("species", "SHEEP"); put("sex", "FEMALE")
                put("category", "BREEDING_EWE"); put("physiologicalStatus", "OPEN"); put("lifeStatus", "ALIVE")
                put("createdAt", 0L); put("updatedAt", 0L); put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            insert("attachments", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("id", "ATT1"); put("ownerType", "animal"); put("ownerId", "A1"); put("kind", "DOCUMENT")
                put("fileName", "doc.pdf"); put("relativePath", "attachments/x.pdf"); put("sizeBytes", 10L)
                put("sha256", "abc"); put("createdAt", 0L); put("updatedAt", 0L)
                put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 8, true, Migrations.MIGRATION_7_8)

        // Non-régression : la pièce jointe existante est intacte.
        db.query("SELECT fileName, ownerId FROM attachments WHERE id = 'ATT1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("doc.pdf", cursor.getString(0))
            assertEquals("A1", cursor.getString(1))
        }

        // La nouvelle table accepte une ressource associée à l'animal.
        db.insert("resources", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
            put("id", "R1"); put("kind", "VIDEO"); put("title", "Tonte"); put("url", "https://youtu.be/dQw4w9WgXcQ")
            putNull("latitude"); putNull("longitude"); putNull("note")
            put("ownerType", "animal"); put("ownerId", "A1")
            put("createdAt", 0L); put("updatedAt", 0L); putNull("deletedAt"); putNull("deletedByDeviceId")
            put("syncVersion", 0L); put("updatedByDeviceId", "test")
        })
        db.query("SELECT kind, ownerType FROM resources WHERE id = 'R1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("VIDEO", cursor.getString(0))
            assertEquals("animal", cursor.getString(1))
        }

        // Les index attendus sont présents.
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'resources'").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) names += cursor.getString(0)
            assertTrue("index_resources_ownerType_ownerId" in names)
            assertTrue("index_resources_kind" in names)
        }

        // Idempotence de la migration (IF NOT EXISTS).
        Migrations.MIGRATION_7_8.migrate(db)
        db.close()
    }

    private companion object { const val TEST_DB = "migration-resources-7-8" }
}