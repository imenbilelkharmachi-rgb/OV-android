package com.ovigest.feature.production

import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.MilkDelivery
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.WoolQuality
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Début de lactation DÉRIVÉ d'un agnelage réel (né vivant > 0). Aucune date inventée. */
data class LactationStart(val rank: Int, val kindlingId: String, val startDate: LocalDate)

/** Total journalier (2 traites le même jour = cumul honnête). */
data class DailyMilk(val date: LocalDate, val liters: Double)

/** TB/TP pondéré par les litres des enregistrements MESURÉS (jamais une moyenne de % bruts). */
data class WeightedPct(val percent: Double, val sampleCount: Int, val sampleLiters: Double)

data class MilkPeriodKpis(
    val totalLiters: Double,
    val recordedDays: Int,
    val averagePerRecordedDayLiters: Double,
    val recordedEwes: Int,
    val fat: WeightedPct?,
    val protein: WeightedPct?,
)

/** Lactation courante d'une brebis : la dernière mise bas connue avec agneau né vivant. */
data class LactationDetail(
    val rank: Int,
    val startDate: LocalDate,
    val dayToday: Int?,
    val totalLiters: Double,
    val recordedDays: Int,
    val averagePerRecordedDayLiters: Double?,
    val peak: DailyMilk?,
    val lastRecordDate: LocalDate?,
    val fat: WeightedPct?,
    val protein: WeightedPct?,
    val curve: List<DailyMilk>,
)

data class LactationSummary(
    val rank: Int,
    val startDate: LocalDate,
    val totalLiters: Double,
    val recordedDays: Int,
)

data class WoolQualityStats(
    val quality: WoolQuality,
    val count: Int,
    val totalKg: Double,
    val averageKg: Double,
    val sharePercent: Double?,
)

/** Tonte à prévoir : dernière tonte réelle + 12 mois (conseil sourcé production.shearing_timing). */
data class ShearingDue(
    val animalId: String,
    val lastShearingId: String,
    val lastDate: LocalDate,
    val dueDate: LocalDate,
    val overdue: Boolean,
)

/** LOT FINAL — indicateurs du registre de livraisons sur la période. */
data class DeliveryKpis(
    val count: Int,
    val totalLiters: Double,
    val totalAmount: Double,
    val averagePricePerLiter: Double?,
    val fat: WeightedPct?,
    val protein: WeightedPct?,
)

/**
 * Analyse PURE du module Production (testée JVM, pattern LambingAnalytics).
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - dénominateur nul → null → « — » à l'affichage, jamais de zéro inventé ;
 * - moyenne lait = total / jours DISTINCTS enregistrés (pas d'extrapolation) ;
 * - lactation dérivée des agnelages réels ; sans agnelage connu → null ;
 * - échéance de tonte calculée UNIQUEMENT depuis une tonte enregistrée.
 *
 * Limite documentée : un enregistrement lait est rattaché à la dernière mise bas
 * antérieure connue ; au-delà de la lactation suivante, il bascule sur la nouvelle.
 */
internal object ProductionAnalytics {

    const val SHEARING_INTERVAL_MONTHS = 12L
    const val DUE_HORIZON_DAYS = 60L

    /** Départs de lactation : agnelages non supprimés avec au moins un né vivant, triés, rangés. */
    fun lactationStarts(kindlings: List<Kindling>): List<LactationStart> =
        kindlings.filter { it.deletedAt == null && it.bornAliveCount > 0 }
            .sortedBy { it.kindlingDate }
            .mapIndexed { index, k -> LactationStart(index + 1, k.id, k.kindlingDate) }

    /**
     * Jour de lactation = jours depuis la dernière mise bas ≤ date.
     * Corrige le champ mort `lactationDay`. Aucun agnelage antérieur connu → null.
     */
    fun lactationDay(kindlings: List<Kindling>, date: LocalDate): Int? {
        val start = lactationStarts(kindlings).lastOrNull { !it.startDate.isAfter(date) } ?: return null
        return ChronoUnit.DAYS.between(start.startDate, date).toInt()
    }

    /** Totaux par jour DISTINCT (cumul des traites multiples), tri chronologique. */
    fun dailyTotals(records: List<MilkRecord>): List<DailyMilk> =
        records.filter { it.deletedAt == null && it.quantityLiters > 0.0 }
            .groupBy { it.recordDate }
            .toSortedMap()
            .map { (date, list) -> DailyMilk(date, list.sumOf { it.quantityLiters }) }

    /** Pondération générique : Σ(volume × taux) / Σ(volume), sur les seuls taux mesurés 0–100. */
    private fun weighted(samples: List<Pair<Double, Double?>>): WeightedPct? {
        val valid = samples.mapNotNull { (volume, pct) ->
            if (volume > 0.0 && pct != null && pct in 0.0..100.0) volume to pct else null
        }
        if (valid.isEmpty()) return null
        val total = valid.sumOf { it.first }
        if (total <= 0.0) return null
        return WeightedPct(valid.sumOf { it.first * it.second } / total, valid.size, total)
    }

    fun weightedPct(records: List<MilkRecord>, selector: (MilkRecord) -> Double?): WeightedPct? =
        weighted(records.filter { it.deletedAt == null }.map { it.quantityLiters to selector(it) })

    /** KPI lait de la période. Aucune traite valide → null (écran vide honnête). */
    fun milkPeriodKpis(records: List<MilkRecord>): MilkPeriodKpis? {
        val valid = records.filter { it.deletedAt == null && it.quantityLiters > 0.0 }
        if (valid.isEmpty()) return null
        val total = valid.sumOf { it.quantityLiters }
        val days = valid.map { it.recordDate }.distinct().size
        return MilkPeriodKpis(
            totalLiters = total,
            recordedDays = days,
            averagePerRecordedDayLiters = total / days,
            recordedEwes = valid.map { it.animalId }.distinct().size,
            fat = weightedPct(valid) { it.fatPct },
            protein = weightedPct(valid) { it.proteinPct },
        )
    }

    /**
     * Lactation courante = dernier départ connu. Les enregistrements antérieurs au départ
     * sont exclus. Une lactation démarrée sans aucune traite reste affichée, moyennes null.
     */
    fun currentLactation(
        kindlings: List<Kindling>,
        records: List<MilkRecord>,
        today: LocalDate,
    ): LactationDetail? {
        val current = lactationStarts(kindlings).lastOrNull() ?: return null
        val inLactation = records.filter {
            it.deletedAt == null && it.quantityLiters > 0.0 && !it.recordDate.isBefore(current.startDate)
        }
        val curve = dailyTotals(inLactation)
        val total = inLactation.sumOf { it.quantityLiters }
        return LactationDetail(
            rank = current.rank,
            startDate = current.startDate,
            dayToday = if (today.isBefore(current.startDate)) null
            else ChronoUnit.DAYS.between(current.startDate, today).toInt(),
            totalLiters = total,
            recordedDays = curve.size,
            averagePerRecordedDayLiters = if (curve.isNotEmpty()) total / curve.size else null,
            peak = curve.maxByOrNull { it.liters },
            lastRecordDate = curve.lastOrNull()?.date,
            fat = weightedPct(inLactation) { it.fatPct },
            protein = weightedPct(inLactation) { it.proteinPct },
            curve = curve,
        )
    }

    /** Historique des lactations (récent d'abord) : cumul par fenêtre [départ, départ suivant). */
    fun lactationHistory(kindlings: List<Kindling>, records: List<MilkRecord>): List<LactationSummary> {
        val starts = lactationStarts(kindlings)
        val active = records.filter { it.deletedAt == null && it.quantityLiters > 0.0 }
        return starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1)?.startDate
            val inRange = active.filter {
                !it.recordDate.isBefore(start.startDate) && (end == null || it.recordDate.isBefore(end))
            }
            LactationSummary(
                rank = start.rank,
                startDate = start.startDate,
                totalLiters = inRange.sumOf { it.quantityLiters },
                recordedDays = inRange.map { it.recordDate }.distinct().size,
            )
        }.asReversed()
    }

    /** Campagne laine : répartition par qualité réelle (part null si total nul). */
    fun woolByQuality(records: List<ShearingRecord>): List<WoolQualityStats> {
        val valid = records.filter { it.deletedAt == null && it.fleeceWeightKg > 0.0 }
        val total = valid.sumOf { it.fleeceWeightKg }
        return WoolQuality.entries.mapNotNull { quality ->
            val group = valid.filter { it.quality == quality }
            if (group.isEmpty()) null else {
                val kg = group.sumOf { it.fleeceWeightKg }
                WoolQualityStats(
                    quality = quality,
                    count = group.size,
                    totalKg = kg,
                    averageKg = kg / group.size,
                    sharePercent = if (total > 0.0) kg / total * 100.0 else null,
                )
            }
        }
    }

    /**
     * LOT FINAL — laine disponible à la vente : non supprimée, poids valide,
     * et JAMAIS rattachée à une recette (saleTransactionId null).
     * Une tonte vendue ne peut plus être revendue : le repository le refuse aussi.
     */
    fun unsoldShearings(records: List<ShearingRecord>): List<ShearingRecord> =
        records.filter { it.deletedAt == null && it.saleTransactionId == null && it.fleeceWeightKg > 0.0 }
            .sortedByDescending { it.shearingDate }

    /**
     * Tontes à prévoir : animaux VIVANTS ayant au moins une tonte réelle,
     * échéance = dernière tonte + 12 mois, fenêtre today + 60 j.
     * Jamais tondus → exclus (aucune échéance inventée depuis l'âge).
     */
    fun shearingDue(
        allShearings: List<ShearingRecord>,
        aliveAnimalIds: Set<String>,
        today: LocalDate,
    ): List<ShearingDue> {
        val lastByAnimal = allShearings
            .filter { it.deletedAt == null && it.animalId in aliveAnimalIds }
            .groupBy { it.animalId }
            .mapValues { (_, list) -> list.maxByOrNull { it.shearingDate }!! }
        val limit = today.plusDays(DUE_HORIZON_DAYS)
        return lastByAnimal.mapNotNull { (animalId, last) ->
            val due = last.shearingDate.plusMonths(SHEARING_INTERVAL_MONTHS)
            if (due.isAfter(limit)) null
            else ShearingDue(animalId, last.id, last.shearingDate, due, due.isBefore(today))
        }.sortedBy { it.dueDate }
    }

    /** LOT FINAL — registre de livraisons : litres, montant, prix moyen réalisé, TB/TP pondérés. */
    fun deliveryKpis(deliveries: List<MilkDelivery>): DeliveryKpis? {
        val valid = deliveries.filter { it.deletedAt == null && it.liters > 0.0 }
        if (valid.isEmpty()) return null
        val liters = valid.sumOf { it.liters }
        val amount = valid.sumOf { it.amount }
        return DeliveryKpis(
            count = valid.size,
            totalLiters = liters,
            totalAmount = amount,
            averagePricePerLiter = if (liters > 0.0) amount / liters else null,
            fat = weighted(valid.map { it.liters to it.fatPct }),
            protein = weighted(valid.map { it.liters to it.proteinPct }),
        )
    }
}