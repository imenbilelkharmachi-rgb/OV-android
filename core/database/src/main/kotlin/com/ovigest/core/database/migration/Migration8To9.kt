package com.ovigest.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * LOT SORTIES Cheptel — migration 8 → 9, 100 % ADDITIVE : une table `animal_exits`,
 * aucune table/colonne existante modifiée, aucune donnée touchée.
 * Définie dans son propre fichier (même convention que Migration4To5.kt) puis enregistrée
 * aux côtés de Migrations.ALL dans DatabaseModule. Le SQL reproduit EXACTEMENT le createSql
 * exporté par KSP (9.json, régénéré au build puis committé — convention du module) : noms de
 * colonnes, index et FK RESTRICT identiques à la validation Room (TableInfo.foreignKeys).
 */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `animal_exits` (`id` TEXT NOT NULL, `animalId` TEXT NOT NULL, `kind` TEXT NOT NULL, `exitDate` TEXT NOT NULL, `cause` TEXT, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`animalId`) REFERENCES `animals`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_animal_exits_animalId` ON `animal_exits` (`animalId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_animal_exits_exitDate` ON `animal_exits` (`exitDate`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_animal_exits_kind` ON `animal_exits` (`kind`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_animal_exits_syncVersion` ON `animal_exits` (`syncVersion`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_animal_exits_deletedAt` ON `animal_exits` (`deletedAt`)")
    }
}