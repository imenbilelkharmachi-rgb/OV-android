package com.ovigest.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Registre des migrations Room d'OVIGEST PRO.
 *
 * HISTORIQUE (strictement additif, validé par les schémas exportés core/database/schemas) :
 *   v1 → v2 : + heat_observations (LOT 1 — reproduction).
 *   v2 → v3 : + equipment, maintenance_tasks (LOT 1 — infrastructures).
 *   v3 → v4 : + milk_deliveries, milk_records.session, shearing_records.saleTransactionId (LOT Production).
 *   v4 → v5 : + comm_contacts, comm_exchanges, comm_media (LOT COMMUNICATION) — délégué à [MIGRATION_4_5].
 *   v5 → v6 : + ta_workers, ta_templates, ta_plans, ta_occurrences (LOT ASSISTANT) — [MIGRATION_5_6].
 *   v6 → v7 : + index animal_lot_history.fromLotId / toLotId (FK) — [MIGRATION_6_7].
 *   v7 → v8 : + resources (LOT RESSOURCES) — [MIGRATION_7_8].
 *
 * Le corps SQL de chaque migration reproduit EXACTEMENT le createSql des schémas exportés
 * (3.json / 4.json) : noms de tables, colonnes, index et clés étrangères identiques à la
 * validation Room (KSP à la compilation + MigrationTestHelper à l'exécution).
 * Aucune table existante n'est modifiée hors ajout de colonnes NULLables (v3 → v4).
 */
object Migrations {

    /** v1 → v2 : observations de chaleurs (table + 4 index, FK RESTRICT vers animals). */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `heat_observations` (`id` TEXT NOT NULL, `eweId` TEXT NOT NULL, `observedDate` TEXT NOT NULL, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`eweId`) REFERENCES `animals`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
                """.trimIndent(),
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_heat_observations_eweId` ON `heat_observations` (`eweId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_heat_observations_observedDate` ON `heat_observations` (`observedDate`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_heat_observations_syncVersion` ON `heat_observations` (`syncVersion`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_heat_observations_deletedAt` ON `heat_observations` (`deletedAt`)")
        }
    }

    /** v2 → v3 : infrastructures (equipment + maintenance_tasks + index, FK RESTRICT). */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `equipment` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `locationId` TEXT, `serialNumber` TEXT, `purchaseDate` TEXT, `purchaseCost` REAL, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`locationId`) REFERENCES `locations`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
                """.trimIndent(),
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_equipment_locationId` ON `equipment` (`locationId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_equipment_kind` ON `equipment` (`kind`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_equipment_syncVersion` ON `equipment` (`syncVersion`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_equipment_deletedAt` ON `equipment` (`deletedAt`)")
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `maintenance_tasks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `equipmentId` TEXT, `locationId` TEXT, `dueDate` TEXT NOT NULL, `status` TEXT NOT NULL, `completedDate` TEXT, `cost` REAL, `transactionId` TEXT, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`equipmentId`) REFERENCES `equipment`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`locationId`) REFERENCES `locations`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
                """.trimIndent(),
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_tasks_equipmentId` ON `maintenance_tasks` (`equipmentId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_tasks_locationId` ON `maintenance_tasks` (`locationId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_tasks_transactionId` ON `maintenance_tasks` (`transactionId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_tasks_status` ON `maintenance_tasks` (`status`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_tasks_dueDate` ON `maintenance_tasks` (`dueDate`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_tasks_syncVersion` ON `maintenance_tasks` (`syncVersion`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_tasks_deletedAt` ON `maintenance_tasks` (`deletedAt`)")
        }
    }

    /**
     * v3 → v4 : livraisons de lait + colonnes NULLables (historique préservé, aucune valeur inventée).
     * milk_deliveries : 5 index + 2 FK RESTRICT (partners, transactions).
     */
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("ALTER TABLE `milk_records` ADD COLUMN `session` TEXT")
            // CORRECTIF CRITIQUE M1 — shearing_records.saleTransactionId porte une FOREIGN KEY
            // (RESTRICT vers transactions) déclarée dans ShearingRecordEntity et attendue par le
            // schéma v4. `ALTER TABLE … ADD COLUMN` ne peut PAS créer de FK en SQLite : l'ancienne
            // migration ajoutait la colonne SANS la FK → validation Room (TableInfo.foreignKeys) en
            // échec → IllegalStateException à CHAQUE ouverture pour tout appareil migrant depuis
            // v1/v2/v3 (base inaccessible). Reconstruction de la table avec ses deux FK, lignes préservées.
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `shearing_records_new` (`id` TEXT NOT NULL, `animalId` TEXT NOT NULL, `shearingDate` TEXT NOT NULL, `fleeceWeightKg` REAL NOT NULL, `quality` TEXT NOT NULL, `stapleLengthCm` REAL, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, `saleTransactionId` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`animalId`) REFERENCES `animals`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`saleTransactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
                """.trimIndent(),
            )
            database.execSQL(
                "INSERT INTO `shearing_records_new` " +
                    "(`id`, `animalId`, `shearingDate`, `fleeceWeightKg`, `quality`, `stapleLengthCm`, `notes`, " +
                    "`createdAt`, `updatedAt`, `deletedAt`, `deletedByDeviceId`, `syncVersion`, `updatedByDeviceId`) " +
                    "SELECT `id`, `animalId`, `shearingDate`, `fleeceWeightKg`, `quality`, `stapleLengthCm`, `notes`, " +
                    "`createdAt`, `updatedAt`, `deletedAt`, `deletedByDeviceId`, `syncVersion`, `updatedByDeviceId` " +
                    "FROM `shearing_records`",
            )
            database.execSQL("DROP TABLE `shearing_records`")
            database.execSQL("ALTER TABLE `shearing_records_new` RENAME TO `shearing_records`")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_shearing_records_animalId` ON `shearing_records` (`animalId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_shearing_records_shearingDate` ON `shearing_records` (`shearingDate`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_shearing_records_saleTransactionId` ON `shearing_records` (`saleTransactionId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_shearing_records_syncVersion` ON `shearing_records` (`syncVersion`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_shearing_records_deletedAt` ON `shearing_records` (`deletedAt`)")
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `milk_deliveries` (`id` TEXT NOT NULL, `deliveryDate` TEXT NOT NULL, `partnerId` TEXT, `liters` REAL NOT NULL, `fatPct` REAL, `proteinPct` REAL, `basePricePerLiter` REAL NOT NULL, `fatBonusPerPoint` REAL, `proteinBonusPerPoint` REAL, `pricePerLiter` REAL NOT NULL, `amount` REAL NOT NULL, `currency` TEXT NOT NULL, `transactionId` TEXT, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`partnerId`) REFERENCES `partners`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
                """.trimIndent(),
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_deliveries_deliveryDate` ON `milk_deliveries` (`deliveryDate`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_deliveries_partnerId` ON `milk_deliveries` (`partnerId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_deliveries_transactionId` ON `milk_deliveries` (`transactionId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_deliveries_syncVersion` ON `milk_deliveries` (`syncVersion`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_deliveries_deletedAt` ON `milk_deliveries` (`deletedAt`)")
        }
    }

    /**
     * v5 → v6 : + ta_workers, ta_templates, ta_plans, ta_occurrences (LOT ASSISTANT).
     *
     * Migration STRICTEMENT ADDITIVE : aucune table existante n'est touchée, aucune colonne
     * existante n'est modifiée, aucun fallback destructif. Le corps SQL reproduit EXACTEMENT
     * le createSql exporté par KSP (6.json) : backticks, ordre des colonnes, PRIMARY KEY en fin.
     * Index unique (planId, dueDateEpochDay) = garante de l'idempotence de la matérialisation.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `ta_workers` (" +
                    "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `role` TEXT NOT NULL, `phone` TEXT, " +
                    "`active` INTEGER NOT NULL, `notes` TEXT, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, " +
                    "`syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `ta_templates` (" +
                    "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT, `domain` TEXT NOT NULL, " +
                    "`recurrenceJson` TEXT NOT NULL, `stepsJson` TEXT NOT NULL, `estimatedMinutes` INTEGER, " +
                    "`priority` TEXT NOT NULL, `graceDays` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, " +
                    "`syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `ta_plans` (" +
                    "`id` TEXT NOT NULL, `catalogKey` TEXT, `templateId` TEXT, `titleOverride` TEXT, " +
                    "`domain` TEXT NOT NULL, `recurrenceJson` TEXT NOT NULL, `startDateEpochDay` INTEGER NOT NULL, " +
                    "`graceDays` INTEGER NOT NULL, `reminderEnabled` INTEGER NOT NULL, `assigneeId` TEXT, " +
                    "`lotId` TEXT, `active` INTEGER NOT NULL, `notes` TEXT, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, " +
                    "`syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ta_plans_catalogKey` ON `ta_plans` (`catalogKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ta_plans_templateId` ON `ta_plans` (`templateId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ta_plans_assigneeId` ON `ta_plans` (`assigneeId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `ta_occurrences` (" +
                    "`id` TEXT NOT NULL, `planId` TEXT NOT NULL, `dueDateEpochDay` INTEGER NOT NULL, " +
                    "`status` TEXT NOT NULL, `startedAt` INTEGER, `completedAt` INTEGER, " +
                    "`doneStepIdsJson` TEXT NOT NULL, `assigneeId` TEXT, `notes` TEXT, `costAmount` REAL, " +
                    "`expenseId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "`deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, " +
                    "`updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_ta_occurrences_planId_dueDateEpochDay` " +
                    "ON `ta_occurrences` (`planId`, `dueDateEpochDay`)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ta_occurrences_dueDateEpochDay` ON `ta_occurrences` (`dueDateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ta_occurrences_status` ON `ta_occurrences` (`status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ta_occurrences_assigneeId` ON `ta_occurrences` (`assigneeId`)")
        }
    }

    /**
     * v6 → v7 : CORRECTIF R1 — index des colonnes FK fromLotId / toLotId de animal_lot_history.
     * Room signalait (KSP) l'absence d'index sur ces colonnes FK RESTRICT vers lots : chaque
     * UPDATE/DELETE sur lots (y compris la suppression logique) déclenchait un full table scan
     * de animal_lot_history pour la vérification FK. Migration STRICTEMENT ADDITIVE (2 index),
     * aucune table/colonne existante modifiée, aucune donnée touchée.
     */
    val MIGRATION_6_7: Migration = object : Migration(6, 7) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_animal_lot_history_fromLotId` ON `animal_lot_history` (`fromLotId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_animal_lot_history_toLotId` ON `animal_lot_history` (`toLotId`)")
        }
    }

    /**
     * v7 → v8 : LOT RESSOURCES — table `resources` (liens, vidéos, lieux GPS, notes partagés).
     * STRICTEMENT ADDITIVE : aucune table/colonne existante modifiée, aucune donnée touchée.
     * Le SQL reproduit le createSql exporté par KSP (8.json, régénéré au build puis committé —
     * convention du module, identique à 7.json). Les fichiers binaires restent dans `attachments`.
     */
    val MIGRATION_7_8: Migration = object : Migration(7, 8) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `resources` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `url` TEXT, `latitude` REAL, `longitude` REAL, `note` TEXT, `ownerType` TEXT, `ownerId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, `deletedByDeviceId` TEXT, `syncVersion` INTEGER NOT NULL, `updatedByDeviceId` TEXT NOT NULL, PRIMARY KEY(`id`))
                """.trimIndent(),
            )
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_resources_ownerType_ownerId` ON `resources` (`ownerType`, `ownerId`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_resources_kind` ON `resources` (`kind`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_resources_syncVersion` ON `resources` (`syncVersion`)")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_resources_deletedAt` ON `resources` (`deletedAt`)")
        }
    }

    /**
     * Ordre strictement croissant ; passé à Room via addMigrations(*Migrations.ALL).
     * MIGRATION_4_5 est défini dans Migration4To5.kt (même package) : source unique du SQL v4 → v5.
     */
    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
    )
}