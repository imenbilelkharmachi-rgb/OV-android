package com.ovigest.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ovigest.core.database.migration.Migrations
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Valide v2 → v3 contre les schémas exportés (KSP régénère 3.json au build — à committer).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Migration2To3Test {
    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
    )

    @Test
    fun migrate2To3_createsInfrastructureTables_andValidatesSchema() {
        helper.createDatabase(OvigestDatabase.NAME, 2).close()
        val db = helper.runMigrationsAndValidate(OvigestDatabase.NAME, 3, true, Migrations.MIGRATION_2_3)
        db.query("SELECT * FROM equipment").use { assertEquals(0, it.count) }
        db.query("SELECT * FROM maintenance_tasks").use { assertEquals(0, it.count) }
        db.close()
    }
}