package com.ovigest.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * LOT G4 — migration 9 → 10, 100 % ADDITIVE : une table `body_condition_scores`,
 * aucune table/colonne existante modifiée, aucune donnée touchée.
 * Définie dans son propre fichier (même convention que Migration8To9.kt) puis enregistrée
 * aux côtés de Migrations.ALL dans DatabaseModule. Le SQL reproduit EXACTEMENT le createSql
 * exporté par KSP (10.json, régénéré au build puis committé — convention du module) : noms de
 * colonnes, index et FK RESTRICT identiques à la validation Room (TableInfo.foreignKeys).
 */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `body_condition_scores` (`id` TEXT NOT NULL, `animalId` TEXT NOT NULL, `lotId` TEXT, `scoreDate` TEXT NOT NULL, `score` REAL NOT NULL, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`animalId`) REFERENCES `animals`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`lotId`) REFERENCES `lots`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_body_condition_scores_animalId` ON `body_condition_scores` (`animalId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_body_condition_scores_lotId` ON `body_condition_scores` (`lotId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_body_condition_scores_scoreDate` ON `body_condition_scores` (`scoreDate`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_body_condition_scores_syncVersion` ON `body_condition_scores` (`syncVersion`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_body_condition_scores_deletedAt` ON `body_condition_scores` (`deletedAt`)")
    }
}