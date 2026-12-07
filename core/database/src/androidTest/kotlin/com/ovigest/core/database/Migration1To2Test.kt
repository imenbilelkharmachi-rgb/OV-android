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
 * Valide la migration v1 → v2 contre les schémas exportés (core/database/schemas,
 * générés par KSP au build ; accessibles aux androidTest via sourceSets.assets).
 * Exécution : ./gradlew :core:database:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class Migration1To2Test {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OvigestDatabase::class.java,
    )

    @Test
    fun migrate1To2_createsHeatObservations_andValidatesSchema() {
        helper.createDatabase(OvigestDatabase.NAME, 1).close()
        val db = helper.runMigrationsAndValidate(OvigestDatabase.NAME, 2, true, Migrations.MIGRATION_1_2)
        db.query("SELECT * FROM heat_observations").use { cursor -> assertEquals(0, cursor.count) }
        db.close()
    }
}