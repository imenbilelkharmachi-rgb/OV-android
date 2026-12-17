package com.ovigest.core.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ovigest.core.database.migration.MIGRATION_8_9
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** LOT SORTIES — validation 8→9 (convention des autres Migration*Test). */
@RunWith(AndroidJUnit4::class)
class Migration8To9Test {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    @Throws(IOException::class)
    fun migrate8To9_validatesSchema() {
        helper.createDatabase(TEST_DB, 8).apply { close() }
        val db = helper.runMigrationsAndValidate(TEST_DB, 9, true, MIGRATION_8_9)
        db.query("SELECT COUNT(*) FROM animal_exits").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun migrate8To9_preservesExistingData() {
        helper.createDatabase(TEST_DB, 8).apply {
            insert("resources", SQLiteDatabase.CONFLICT_FAIL, ContentValues().apply {
                put("id", "res-1"); put("kind", "NOTE"); put("title", "Test")
                put("createdAt", 0L); put("updatedAt", 0L)
                put("syncVersion", 0L); put("updatedByDeviceId", "test")
            })
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 9, true, MIGRATION_8_9)
        db.query("SELECT title FROM resources WHERE id = 'res-1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Test", c.getString(0))
        }
        db.close()
    }

    companion object { private const val TEST_DB = "migration-test-8-9" }
}