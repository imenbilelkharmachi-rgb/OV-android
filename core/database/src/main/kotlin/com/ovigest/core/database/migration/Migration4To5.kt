package com.ovigest.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * LOT COMMUNICATION — migration 4 → 100 % ADDITIVE : 3 tables nouvelles, aucune table existante modifiée.
 * Les noms d'index correspondent EXACTEMENT aux @Index(name=...) des entités (validation Room KSP).
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS comm_contacts (
                id TEXT NOT NULL PRIMARY KEY,
                name TEXT NOT NULL,
                category TEXT NOT NULL,
                phone TEXT,
                email TEXT,
                organization TEXT,
                notes TEXT,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                deletedAt INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS comm_exchanges (
                id TEXT NOT NULL PRIMARY KEY,
                contactId TEXT,
                channel TEXT NOT NULL,
                subject TEXT NOT NULL,
                notes TEXT,
                animalIds TEXT NOT NULL,
                date INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                deletedAt INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_comm_exchanges_contactId ON comm_exchanges (contactId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_comm_exchanges_date ON comm_exchanges (date)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS comm_media (
                id TEXT NOT NULL PRIMARY KEY,
                fileName TEXT NOT NULL,
                mimeType TEXT NOT NULL,
                kind TEXT NOT NULL,
                sizeBytes INTEGER NOT NULL,
                caption TEXT,
                animalId TEXT,
                contactId TEXT,
                exchangeId TEXT,
                createdAt INTEGER NOT NULL,
                deletedAt INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_comm_media_animalId ON comm_media (animalId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_comm_media_contactId ON comm_media (contactId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_comm_media_exchangeId ON comm_media (exchangeId)")
    }
}