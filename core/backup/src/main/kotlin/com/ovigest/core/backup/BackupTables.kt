package com.ovigest.core.backup

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import kotlinx.serialization.Serializable
import java.util.Base64

/** Domaines de restauration sélective (libellés traduits côté UI). */
enum class BackupDomain {
    FLOCK, REPRODUCTION, GROWTH, HEALTH, NUTRITION, PRODUCTION,
    ECONOMICS, INFRASTRUCTURE, SUPPORT, SETTINGS, SYNC_HISTORY,
}

/**
 * Registre des tables sauvegardables.
 * - ORDERED : ordre parents-d'abord (lisibilité ; l'intégrité FK est de toute façon
 *   vérifiée par PRAGMA foreign_key_check avant commit, et defer_foreign_keys est actif).
 * - EXCLUDED : état local d'appariement sync + métadonnées de sauvegarde (jamais exportés).
 *   L'identité d'appareil vit hors base et n'est JAMAIS sauvegardée.
 *
 * LOT FINAL — `milk_deliveries` rejoint le domaine PRODUCTION, placée APRÈS `transactions`
 * et `partners` (FK RESTRICT).
 * LOT ASSISTANT+ — les tables ta_* (aucune FK) sont rattachées au domaine SUPPORT :
 * la restauration sélective peut désormais les inclure (elles étaient déjà dans ORDERED
 * pour la sauvegarde complète, mais absentes de DOMAINS).
 * LOT RESSOURCES — `resources` (aucune FK) rejoint ORDERED et le domaine SUPPORT.
 * Les fichiers binaires associés restent portés par `attachments` (déjà dans SUPPORT).
 * LOT SORTIES — `animal_exits` (FK RESTRICT vers animals) rejoint ORDERED après
 * `animal_lot_history` et le domaine FLOCK (restauration sélective du cheptel).
 * LOT G4 — `body_condition_scores` (FK RESTRICT vers animals et lots) rejoint ORDERED après
 * `growth_targets` et le domaine GROWTH (restauration sélective croissance + état corporel).
 */
object BackupTables {
    val ORDERED: List<String> = listOf(
        "breeds", "locations", "lots", "partners", "medications", "vaccines",
        "feedstuffs", "rations", "animals", "animal_names", "animal_lot_history", "animal_exits",
        "mating_campaigns", "matings", "pregnancy_checks", "kindlings", "lambs",
        "heat_observations", "weighings", "growth_targets", "body_condition_scores", "health_records",
        "treatments", "vaccinations", "coprology_tests", "quarantines",
        "feed_stocks", "feed_stock_movements", "ration_ingredients", "feed_distributions",
        "shearing_records", "milk_records", "transactions", "milk_deliveries",
        "equipment", "maintenance_tasks",
        "attachments", "events", "alerts", "resources", "sync_changelog",
        "comm_contacts", "comm_exchanges", "comm_media",
        "ta_workers", "ta_templates", "ta_plans", "ta_occurrences",
    )

    val DOMAINS: Map<BackupDomain, List<String>> = mapOf(
        BackupDomain.FLOCK to listOf("breeds", "locations", "lots", "animals", "animal_names", "animal_lot_history", "animal_exits"),
        BackupDomain.REPRODUCTION to listOf("mating_campaigns", "matings", "pregnancy_checks", "kindlings", "lambs", "heat_observations"),
        BackupDomain.GROWTH to listOf("weighings", "growth_targets", "body_condition_scores"),
        BackupDomain.HEALTH to listOf("health_records", "medications", "treatments", "vaccines", "vaccinations", "coprology_tests", "quarantines"),
        BackupDomain.NUTRITION to listOf("feedstuffs", "feed_stocks", "feed_stock_movements", "rations", "ration_ingredients", "feed_distributions"),
        BackupDomain.PRODUCTION to listOf("shearing_records", "milk_records", "milk_deliveries"),
        BackupDomain.ECONOMICS to listOf("partners", "transactions"),
        BackupDomain.INFRASTRUCTURE to listOf("equipment", "maintenance_tasks"),
        BackupDomain.SUPPORT to listOf("attachments", "events", "alerts", "resources", "ta_workers", "ta_templates", "ta_plans", "ta_occurrences"),
        BackupDomain.SYNC_HISTORY to listOf("sync_changelog"),
        // SETTINGS : traité via settings.json (DataStore), pas une table.
    )

    fun tablesFor(domains: Set<BackupDomain>): List<String> {
        val selected = domains.flatMap { DOMAINS[it] ?: emptyList() }.toSet()
        return ORDERED.filter { it in selected }
    }
}

/** Cellule typée : n=null, i=entier, r=réel, s=texte, b=blob(base64). Round-trip exact. */
@Serializable
data class BackupCell(val t: String, val v: String? = null)

@Serializable
data class TableDump(val columns: List<String>, val rows: List<List<BackupCell>>)

/** Dump/restitution génériques : aucune table oubliée, fidèle au schéma exporté. */
object TableCodec {
    fun dump(db: SupportSQLiteDatabase, sql: String, args: List<Any> = emptyList()): TableDump {
        db.query(sql, args.toTypedArray()).use { cursor ->
            val columns = (0 until cursor.columnCount).map { cursor.getColumnName(it) }
            val rows = ArrayList<List<BackupCell>>()
            while (cursor.moveToNext()) {
                rows += (0 until cursor.columnCount).map { cellOf(cursor, it) }
            }
            return TableDump(columns, rows)
        }
    }

    fun dumpTable(db: SupportSQLiteDatabase, table: String): TableDump =
        dump(db, "SELECT * FROM `$table`")

    fun dumpRowsByIds(db: SupportSQLiteDatabase, table: String, ids: Set<String>): TableDump? {
        if (ids.isEmpty()) return null
        val rows = ArrayList<List<BackupCell>>()
        var columns: List<String>? = null
        ids.chunked(400).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val partial = dump(db, "SELECT * FROM `$table` WHERE id IN ($placeholders)", chunk)
            columns = partial.columns
            rows += partial.rows
        }
        return if (rows.isEmpty()) null else TableDump(columns ?: emptyList(), rows)
    }

    /**
     * Insère par NOM de colonne (tolère les colonnes ajoutées par une migration
     * postérieure à l'archive). Une colonne de l'archive absente du schéma actuel
     * = perte de données potentielle → refus explicite.
     */
    fun insert(
        db: SupportSQLiteDatabase,
        table: String,
        dump: TableDump,
        conflictStrategy: Int,
    ): Int {
        val currentColumns = tableColumns(db, table)
        if (currentColumns.isEmpty()) {
            throw AppException(appError("backup_schema_mismatch", "error_backup_schema_mismatch"))
        }
        if (dump.columns.any { it !in currentColumns }) {
            throw AppException(appError("backup_schema_mismatch", "error_backup_schema_mismatch"))
        }
        dump.rows.forEach { row ->
            val values = ContentValues()
            dump.columns.forEachIndexed { index, column -> put(values, column, row[index]) }
            db.insert(table, conflictStrategy, values)
        }
        return dump.rows.size
    }

    /**
     * CORRECTIF CRITIQUE B1 — fusion par identifiant SANS CONFLICT_REPLACE.
     * REPLACE supprime physiquement la ligne existante : les FK CASCADE détruisent
     * alors les enfants locaux absents de l'archive. INSERT ou UPDATE par id préserve
     * les enfants et la sémantique de fusion (même approche que SyncApplier).
     */
    fun upsert(db: SupportSQLiteDatabase, table: String, dump: TableDump): Int {
        val currentColumns = tableColumns(db, table)
        if (currentColumns.isEmpty()) {
            throw AppException(appError("backup_schema_mismatch", "error_backup_schema_mismatch"))
        }
        if (dump.columns.any { it !in currentColumns }) {
            throw AppException(appError("backup_schema_mismatch", "error_backup_schema_mismatch"))
        }
        val idIndex = dump.columns.indexOf("id")
        if (idIndex < 0) {
            throw AppException(appError("backup_invalid", "error_backup_invalid"))
        }
        dump.rows.forEach { row ->
            val id = row[idIndex].v
                ?: throw AppException(appError("backup_invalid", "error_backup_invalid"))
            val values = ContentValues()
            dump.columns.forEachIndexed { index, column -> put(values, column, row[index]) }
            val exists = db.query("SELECT 1 FROM `$table` WHERE id = ?", arrayOf(id)).use { it.moveToFirst() }
            if (exists) {
                db.update(table, SQLiteDatabase.CONFLICT_ABORT, values, "id = ?", arrayOf(id))
            } else {
                db.insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
            }
        }
        return dump.rows.size
    }

    private fun tableColumns(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) result += cursor.getString(nameIndex)
        }
        return result
    }

    private fun cellOf(cursor: Cursor, index: Int): BackupCell = when (cursor.getType(index)) {
        Cursor.FIELD_TYPE_NULL -> BackupCell("n")
        Cursor.FIELD_TYPE_INTEGER -> BackupCell("i", cursor.getLong(index).toString())
        Cursor.FIELD_TYPE_FLOAT -> BackupCell("r", cursor.getDouble(index).toString())
        Cursor.FIELD_TYPE_STRING -> BackupCell("s", cursor.getString(index))
        Cursor.FIELD_TYPE_BLOB -> BackupCell("b", Base64.getEncoder().encodeToString(cursor.getBlob(index)))
        else -> BackupCell("n")
    }

    private fun put(values: ContentValues, column: String, cell: BackupCell) {
        when (cell.t) {
            "n" -> values.putNull(column)
            "i" -> values.put(column, cell.v!!.toLong())
            "r" -> values.put(column, cell.v!!.toDouble())
            "s" -> values.put(column, cell.v!!)
            "b" -> values.put(column, Base64.getDecoder().decode(cell.v!!))
            else -> throw AppException(appError("backup_invalid", "error_backup_invalid"))
        }
    }
}