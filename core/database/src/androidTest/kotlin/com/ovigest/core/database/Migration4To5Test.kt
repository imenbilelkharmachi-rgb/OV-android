package com.ovigest.core.database

import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.database.migration.MIGRATION_4_5
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration 4→5 : exécute le SQL sur une base SQLite brute en mémoire puis vérifie tables + index.
 * Auto-suffisant (aucune dépendance room-testing) ; la validation complète du schéma est faite
 * par Room KSP à la compilation + OvigestDatabaseTest existant.
 */
@RunWith(AndroidJUnit4::class)
class Migration4To5Test {

    @Test fun migration_createsCommunicationTables() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(ApplicationProvider.getApplicationContext())
            .name(null) // en mémoire
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {}
                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, old: Int, new: Int) {}
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        try {
            MIGRATION_4_5.migrate(db)
            val names = mutableSetOf<String>()
            val cursor = db.query("SELECT name FROM sqlite_master WHERE type IN ('table','index')")
            cursor.use { while (it.moveToNext()) names.add(it.getString(0)) }
            assertTrue(names.containsAll(setOf("comm_contacts", "comm_exchanges", "comm_media")))
            assertTrue(names.containsAll(setOf(
                "index_comm_exchanges_contactId", "index_comm_exchanges_date",
                "index_comm_media_animalId", "index_comm_media_contactId", "index_comm_media_exchangeId",
            )))
            // Idempotence (IF NOT EXISTS) :
            MIGRATION_4_5.migrate(db)
        } finally {
            helper.close()
        }
    }
}