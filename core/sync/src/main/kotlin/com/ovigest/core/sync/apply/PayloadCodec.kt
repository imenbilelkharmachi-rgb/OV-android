package com.ovigest.core.sync.apply

import android.content.ContentValues
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Registre entityType → table. Identifiants du contrat de sync (EntityTypes +
 * InfraEntityTypes) : alignés sur BackupTables.ORDERED hors sync_changelog.
 * LOT FINAL : milk_delivery.
 * LOT ASSISTANT+ : les 4 types ta_* sont branchés via TaskAssistantSyncContract
 * (auparavant déclaré mais JAMAIS référencé → SyncApplier skippait toutes les tâches).
 * LOT RESSOURCES : `resource` → `resources` (liens/vidéos/lieux/notes ; aucun binaire,
 * les fichiers voyagent déjà par `attachment`).
 * LOT SORTIES : `animal_exit` → `animal_exits` (SyncApplier applique génériquement par registre).
 * LOT G4 : `body_condition_score` → `body_condition_scores` (NEC ; SyncApplier applique
 * génériquement par registre, colonnes REAL/TEXT/INTEGER déjà couvertes par PayloadCodec).
 * Un type inconnu est ignoré (skip), jamais appliqué.
 */
object SyncEntityRegistry {
    val tables: Map<String, String> = mapOf(
        EntityTypes.ANIMAL to "animals",
        EntityTypes.ANIMAL_NAME to "animal_names",
        EntityTypes.BREED to "breeds",
        EntityTypes.LOT to "lots",
        EntityTypes.ANIMAL_LOT_HISTORY to "animal_lot_history",
        EntityTypes.ANIMAL_EXIT to "animal_exits",
        EntityTypes.LOCATION to "locations",
        EntityTypes.MATING_CAMPAIGN to "mating_campaigns",
        EntityTypes.MATING to "matings",
        EntityTypes.PREGNANCY_CHECK to "pregnancy_checks",
        EntityTypes.KINDLING to "kindlings",
        EntityTypes.LAMB to "lambs",
        EntityTypes.HEAT to "heat_observations",
        EntityTypes.WEIGHING to "weighings",
        EntityTypes.GROWTH_TARGET to "growth_targets",
        EntityTypes.BODY_CONDITION_SCORE to "body_condition_scores",
        EntityTypes.HEALTH_RECORD to "health_records",
        EntityTypes.TREATMENT to "treatments",
        EntityTypes.MEDICATION to "medications",
        EntityTypes.VACCINE to "vaccines",
        EntityTypes.VACCINATION to "vaccinations",
        EntityTypes.COPROLOGY_TEST to "coprology_tests",
        EntityTypes.QUARANTINE to "quarantines",
        EntityTypes.FEEDSTUFF to "feedstuffs",
        EntityTypes.FEED_STOCK to "feed_stocks",
        EntityTypes.FEED_STOCK_MOVEMENT to "feed_stock_movements",
        EntityTypes.RATION to "rations",
        EntityTypes.RATION_INGREDIENT to "ration_ingredients",
        EntityTypes.FEED_DISTRIBUTION to "feed_distributions",
        EntityTypes.SHEARING_RECORD to "shearing_records",
        EntityTypes.MILK_RECORD to "milk_records",
        EntityTypes.MILK_DELIVERY to "milk_deliveries",
        EntityTypes.TRANSACTION to "transactions",
        EntityTypes.PARTNER to "partners",
        EntityTypes.ATTACHMENT to "attachments",
        EntityTypes.EVENT to "events",
        EntityTypes.ALERT to "alerts",
        EntityTypes.RESOURCE to "resources",
        "equipment" to "equipment",
        "maintenance_task" to "maintenance_tasks",
    ) + TaskAssistantSyncContract.tables

    fun columnsOf(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) result += cursor.getString(nameIndex)
        }
        return result
    }
}

/**
 * Payload JSON d'entité ⇄ ligne SQLite, SANS réflexion : la représentation JSON
 * des entities @Serializable coïncide avec les colonnes Room (Instant=epoch Long,
 * LocalDate=ISO String, enums=name, List<String>=JSON, Boolean=INTEGER 0/1).
 */
object PayloadCodec {
    fun toValues(payload: JsonObject): ContentValues {
        val values = ContentValues()
        payload.forEach { (key, element) ->
            when (element) {
                is JsonNull -> values.putNull(key)
                is JsonPrimitive -> when {
                    element.isString -> values.put(key, element.content)
                    element.booleanOrNull != null -> values.put(key, if (element.booleanOrNull == true) 1L else 0L)
                    else -> {
                        val long = element.content.toLongOrNull()
                        if (long != null) values.put(key, long)
                        else values.put(key, element.content.toDouble())
                    }
                }
                is JsonArray -> values.put(key, element.toString())
                is JsonObject -> values.put(key, element.toString())
            }
        }
        return values
    }

    fun toValues(payload: JsonObject, allowedColumns: Set<String>): ContentValues {
        if (payload.keys.any { it !in allowedColumns }) {
            throw AppException(appError("sync_protocol", "error_sync_protocol"))
        }
        return toValues(payload)
    }

    /** Dump d'une ligne locale en JSON (payload local conservé dans sync_conflicts). */
    fun rowToJson(cursor: Cursor): JsonObject {
        val map = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        for (i in 0 until cursor.columnCount) {
            val name = cursor.getColumnName(i)
            map[name] = when (cursor.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> JsonNull
                Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(cursor.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(cursor.getDouble(i))
                Cursor.FIELD_TYPE_STRING -> JsonPrimitive(cursor.getString(i))
                // Aucune colonne BLOB dans le schéma métier (vérifié : entities @Serializable).
                else -> JsonNull
            }
        }
        return JsonObject(map)
    }

    fun stampOf(payload: JsonObject): LocalStamp = LocalStamp(
        updatedAtMillis = payload.getValue("updatedAt").jsonPrimitive.longOrNull ?: 0L,
        updatedByDeviceId = payload.getValue("updatedByDeviceId").jsonPrimitive.content,
        syncVersion = payload.getValue("syncVersion").jsonPrimitive.longOrNull ?: 0L,
        deleted = payload["deletedAt"] !is JsonNull && payload["deletedAt"] != null,
    )

    fun remoteUpdatedAt(payload: JsonObject): Long =
        payload.getValue("updatedAt").jsonPrimitive.longOrNull ?: 0L
}