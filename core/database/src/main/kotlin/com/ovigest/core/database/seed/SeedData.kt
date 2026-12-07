package com.ovigest.core.database.seed

import android.content.ContentValues
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ovigest.core.common.id.referenceUuid
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.Species
import java.time.Instant

/**
 * Données de référence préchargées à la création de la base.
 * - UUID déterministes (referenceUuid) : identiques sur tous les appareils → sync sans doublons.
 * - syncVersion = 0, updatedByDeviceId = "seed" : données de référence, pas du changelog utilisateur.
 * - Durées de gestation moyennes (jours), configurables par race ensuite.
 * - Valeurs nutritionnelles INDICATIVES par kg MS (à affiner par analyse laboratoire).
 */
object SeedData {
    private val SEED_INSTANT = Instant.parse("2026-01-01T00:00:00Z")
    private const val SEED_DEVICE = "seed"

    /** name, origin, gestationDays */
    private val breeds = listOf(
        Triple("Barbarine", "Tunisie", 150),
        Triple("Queue Fine de l’Ouest", "Tunisie", 150),
        Triple("Noire de Thibar", "Tunisie", 150),
        Triple("Sicilo-Sarde", "Tunisie", 150),
        Triple("Ouled Djellal", "Algérie", 150),
        Triple("Rembi", "Algérie", 150),
        Triple("Hamra", "Algérie", 150),
        Triple("Sardi", "Maroc", 150),
        Triple("Timahdite", "Maroc", 150),
        Triple("Beni Guil", "Maroc", 150),
        Triple("D’man", "Maroc", 150),
        Triple("Mérinos", "International", 150),
        Triple("Île-de-France", "France", 151),
        Triple("Suffolk", "Royaume-Uni", 147),
    )

    private data class FeedSeed(
        val name: String, val category: FeedCategory, val dm: Double, val me: Double,
        val cp: Double, val ndf: Double?, val ca: Double?, val p: Double?,
    )

    private val feeds = listOf(
        FeedSeed("Orge grain", FeedCategory.ENERGY, 89.0, 13.0, 11.0, 20.0, 0.05, 0.35),
        FeedSeed("Son de blé", FeedCategory.BYPRODUCT, 88.0, 10.5, 15.0, 40.0, 0.10, 1.00),
        FeedSeed("Paille de céréales", FeedCategory.FORAGE, 90.0, 6.0, 3.0, 75.0, 0.20, 0.08),
        FeedSeed("Foin de graminées", FeedCategory.FORAGE, 88.0, 8.0, 8.0, 60.0, 0.50, 0.20),
        FeedSeed("Luzerne (foin)", FeedCategory.FORAGE, 90.0, 8.5, 17.0, 45.0, 1.40, 0.25),
        FeedSeed("Grignon d’olive", FeedCategory.BYPRODUCT, 90.0, 7.0, 8.0, 55.0, 0.20, 0.10),
        FeedSeed("Pulpe d’olive", FeedCategory.BYPRODUCT, 88.0, 6.5, 7.0, 58.0, 0.20, 0.10),
        FeedSeed("Dattes écartées", FeedCategory.ENERGY, 85.0, 11.5, 4.0, 12.0, 0.10, 0.10),
        FeedSeed("Noix de date broyées", FeedCategory.BYPRODUCT, 90.0, 9.0, 6.0, 50.0, 0.15, 0.12),
        FeedSeed("Légumineuses (féverole)", FeedCategory.PROTEIN, 88.0, 12.0, 26.0, 15.0, 0.15, 0.50),
        FeedSeed("Complément minéral et vitaminé", FeedCategory.MINERAL, 95.0, 0.0, 0.0, null, 18.0, 6.0),
    )

    fun seed(db: SupportSQLiteDatabase) {
        val now = SEED_INSTANT.toEpochMilli()
        breeds.forEach { (name, origin, gestation) ->
            val values = ContentValues().apply {
                put("id", referenceUuid("breed", name))
                put("name", name)
                put("origin", origin)
                put("species", Species.SHEEP.name)
                put("gestationLengthDays", gestation)
                put("notes", null as String?)
                put("isPreloaded", 1)
                put("createdAt", now)
                put("updatedAt", now)
                put("deletedAt", null as Long?)
                put("deletedByDeviceId", null as String?)
                put("syncVersion", 0L)
                put("updatedByDeviceId", SEED_DEVICE)
            }
            db.insert("breeds", android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE, values)
        }
        feeds.forEach { f ->
            val values = ContentValues().apply {
                put("id", referenceUuid("feedstuff", f.name))
                put("name", f.name)
                put("category", f.category.name)
                put("dryMatterPct", f.dm)
                put("energyMeMjPerKgDm", f.me)
                put("crudeProteinPctDm", f.cp)
                put("fiberNdfPctDm", f.ndf)
                put("calciumPctDm", f.ca)
                put("phosphorusPctDm", f.p)
                put("pricePerKgAsFed", null as Double?)
                put("isPreloaded", 1)
                put("notes", "Valeur indicative — à ajuster selon analyse.")
                put("createdAt", now)
                put("updatedAt", now)
                put("deletedAt", null as Long?)
                put("deletedByDeviceId", null as String?)
                put("syncVersion", 0L)
                put("updatedByDeviceId", SEED_DEVICE)
            }
            db.insert("feedstuffs", android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE, values)
        }
    }
}