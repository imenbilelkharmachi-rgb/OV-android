package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.FeedDistribution
import com.ovigest.core.domain.model.FeedStock
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.HealthRecordType
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Mating
import com.ovigest.core.domain.model.MilkRecord
import com.ovigest.core.domain.model.ShearingRecord
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import com.ovigest.core.domain.model.Weighing
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Période inclusive [from, to]. [previous] = période précédente de MÊME longueur. */
data class DateRange(val from: LocalDate, val to: LocalDate) {
    val lengthDays: Int
        get() = (ChronoUnit.DAYS.between(from, to) + 1L).coerceAtLeast(0L).toInt()

    fun contains(date: LocalDate): Boolean = !date.isBefore(from) && !date.isAfter(to)

    fun previous(): DateRange {
        val len = lengthDays.toLong().coerceAtLeast(1L)
        return DateRange(from.minusDays(len), from.minusDays(1))
    }
}

/** Point de série mensuelle. [value] = 0.0 si aucune activité (mois vide, pas une donnée inventée). */
data class MonthlyPoint(val month: YearMonth, val value: Double)

/** Synthèse reproduction sur la période. Pourcentages null si non calculables. */
data class ReproductionSummary(
    val exposedEwes: Int,
    val lambedEwes: Int,
    val kindlingCount: Int,
    val bornAlive: Int,
    val stillborn: Int,
    val mummified: Int,
    val fertilityPercent: Double?,
    val prolificacy: Double?,
    val weanedCount: Int,
    val numericalProductivityPercent: Double?,
    val neonatalDeaths: Int,
    val neonatalMortalityPercent: Double?,
    val deathsInPeriod: Int,
)

data class NameCount(val name: String, val count: Int)

data class HealthSummary(
    val treatmentCount: Int,
    val recordCount: Int,
    val coprologyCount: Int,
    val vaccinationCount: Int,
    val recordsByType: Map<HealthRecordType, Int>,
    val topMedications: List<NameCount>,
)

/** GMQ d'un animal sur la période (première → dernière pesée de dates distinctes). */
data class GmqRow(val animalId: String, val gmqKgPerDay: Double, val points: Int)

data class HerdGrowthSummary(
    val weighingCount: Int,
    val meanLatestWeightKg: Double?,
    val latestSample: Int,
    val meanGmqKgPerDay: Double?,
    val gmqSample: Int,
    val best: List<GmqRow>,
    val watch: List<GmqRow>,
)

data class NutritionSummary(
    val stockTotalKg: Double,
    val lowStockCount: Int,
    val distributedKg: Double,
    val distributionCount: Int,
)

/** Besoins journaliers ESTIMÉS du cheptel vivant. [sampleSize] = animaux à poids connu. */
data class HerdRequirements(
    val dailyDmKg: Double,
    val dailyMeMj: Double,
    val sampleSize: Int,
    val eligibleCount: Int,
)

data class CategoryAmount(val category: TransactionCategory, val total: Double)

data class EconomicsSummary(
    val income: Double,
    val expenses: Double,
    val margin: Double?,
    val marginPercent: Double?,
    val feedCostSharePercent: Double?,
    val revenuePerHead: Double?,
    val salesCount: Int,
    val purchasesCount: Int,
    val expenseByCategory: List<CategoryAmount>,
)

data class ProductionSummary(val wool: WoolSummary?, val milk: MilkSummary?)

/**
 * LOT 2 — Agrégats du tableau de bord par domaine. Fonctions PURES (testables JVM),
 * calculées exclusivement depuis les enregistrements réels non supprimés logiquement.
 * Les pourcentages délèguent aux moteurs éprouvés (ReproductionMetrics, MortalityMetrics,
 * EconomicsMetrics, GrowthMetrics, ProductionMetrics, NutritionRequirements) :
 * dénominateur nul → null côté UI (« — »), jamais de zéro inventé.
 */
object DashboardDomainMetrics {

    /** Les [count] derniers mois, du plus ancien au plus récent (mois courant inclus). */
    fun lastMonths(count: Int, today: LocalDate): List<YearMonth> {
        if (count <= 0) return emptyList()
        val end = YearMonth.from(today)
        return (count - 1 downTo 0).map { end.minusMonths(it.toLong()) }
    }

    /** Agrège [items] par mois. Mois sans activité → 0.0 (absence d'activité, pas une estimation). */
    fun <T> monthlySeries(
        items: List<T>,
        months: List<YearMonth>,
        dateOf: (T) -> LocalDate,
        valueOf: (T) -> Double,
    ): List<MonthlyPoint> {
        val sums = HashMap<YearMonth, Double>()
        items.forEach { item ->
            val month = YearMonth.from(dateOf(item))
            if (months.contains(month)) sums[month] = (sums[month] ?: 0.0) + valueOf(item)
        }
        return months.map { MonthlyPoint(it, sums[it] ?: 0.0) }
    }

    /** Variation (%) entre deux périodes. Base nulle ou négative → non calculable. */
    fun deltaPercent(current: Double, previous: Double): ZootechResult<Double> {
        if (current < 0.0 || previous < 0.0) return invalidInput()
        if (previous == 0.0) return zeroDenominator()
        return ZootechResult.Calculated((current - previous) / previous * 100.0, Units.PERCENT)
    }

    /**
     * Fertilité : convention du module Rapports (mises bas / mises en lutte SUR LA PÉRIODE).
     * Si les cohortes sont décalées (saillie hors période), le moteur renvoie INVALID_INPUT → null.
     * Mortalité néonatale : morts 0–7 j parmi les agneaux NÉS VIVANTS de la période.
     */
    fun summarizeReproduction(
        matings: List<Mating>,
        kindlings: List<Kindling>,
        lambs: List<LambBirth>,
        range: DateRange,
    ): ReproductionSummary {
        val matingsIn = matings.filter { it.deletedAt == null && range.contains(it.matingDate) }
        val kindlingsIn = kindlings.filter { it.deletedAt == null && range.contains(it.kindlingDate) }
        val exposed = matingsIn.map { it.eweId }.distinct().size
        val lambed = kindlingsIn.map { it.motherId }.distinct().size
        val bornAlive = kindlingsIn.sumOf { it.bornAliveCount }

        val birthDates = kindlings.associate { it.id to it.kindlingDate }
        val activeLambs = lambs.filter { it.deletedAt == null }
        val neonatalDeaths = activeLambs.count { lamb ->
            lamb.outcome == LambOutcome.LIVE &&
                lamb.deathDate != null &&
                birthDates[lamb.kindlingId]?.let { birth ->
                    range.contains(birth) && ChronoUnit.DAYS.between(birth, lamb.deathDate!!) in 0L..7L
                } == true
        }
        val weaned = activeLambs.count { it.weaningDate?.let(range::contains) == true }
        val deaths = activeLambs.count { it.deathDate?.let(range::contains) == true }

        return ReproductionSummary(
            exposedEwes = exposed,
            lambedEwes = lambed,
            kindlingCount = kindlingsIn.size,
            bornAlive = bornAlive,
            stillborn = kindlingsIn.sumOf { it.stillbornCount },
            mummified = kindlingsIn.sumOf { it.mummifiedCount },
            fertilityPercent = ReproductionMetrics.fertilityPercent(lambed, exposed).valueOrNull(),
            prolificacy = ReproductionMetrics.prolificacy(bornAlive, lambed).valueOrNull(),
            weanedCount = weaned,
            numericalProductivityPercent =
                ReproductionMetrics.numericalProductivityPercent(weaned, exposed).valueOrNull(),
            neonatalDeaths = neonatalDeaths,
            neonatalMortalityPercent =
                MortalityMetrics.neonatalMortalityPercent(neonatalDeaths, bornAlive).valueOrNull(),
            deathsInPeriod = deaths,
        )
    }

    fun summarizeHealth(
        records: List<HealthRecord>,
        treatments: List<Treatment>,
        coprology: List<CoprologyTest>,
        vaccinations: List<Vaccination>,
        range: DateRange,
    ): HealthSummary {
        val recordsIn = records.filter { it.deletedAt == null && range.contains(it.recordDate) }
        val treatmentsIn = treatments.filter { it.deletedAt == null && range.contains(it.startDate) }
        val coprologyIn = coprology.filter { it.deletedAt == null && range.contains(it.testDate) }
        val vaccinationsIn = vaccinations.filter { it.deletedAt == null && range.contains(it.vaccinationDate) }
        val top = treatmentsIn
            .map { it.medicationName.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(5)
            .map { NameCount(it.key, it.value) }
        return HealthSummary(
            treatmentCount = treatmentsIn.size,
            recordCount = recordsIn.size,
            coprologyCount = coprologyIn.size,
            vaccinationCount = vaccinationsIn.size,
            recordsByType = recordsIn.groupingBy { it.type }.eachCount(),
            topMedications = top,
        )
    }

    /**
     * GMQ moyen = moyenne des GMQ individuels (un animal = une voix), sur ≥ 2 pesées
     * de dates distinctes DANS la période. Poids moyen actuel = dernière pesée connue
     * par animal (hors période : c'est un état, pas un flux).
     */
    fun summarizeHerdGrowth(weighings: List<Weighing>, range: DateRange): HerdGrowthSummary {
        val active = weighings.filter { it.deletedAt == null && it.weightKg > 0.0 }
        val inRange = active.filter { range.contains(it.weighingDate) }
        val byAnimal = active.filter { it.animalId != null }.groupBy { it.animalId!! }
        val latest = byAnimal.mapValues { (_, list) -> list.maxByOrNull { it.weighingDate }!!.weightKg }

        val rows = byAnimal.mapNotNull { (id, list) ->
            val points = list.filter { range.contains(it.weighingDate) }
                .groupBy { it.weighingDate }
                .toSortedMap()
                .values
                .map { it.last() }
            if (points.size < 2) return@mapNotNull null
            val first = points.first()
            val last = points.last()
            val days = ChronoUnit.DAYS.between(first.weighingDate, last.weighingDate).toInt()
            val gmq = GrowthMetrics.averageDailyGainKg(first.weightKg, last.weightKg, days).valueOrNull()
                ?: return@mapNotNull null
            GmqRow(id, gmq, points.size)
        }

        return HerdGrowthSummary(
            weighingCount = inRange.size,
            meanLatestWeightKg = if (latest.isEmpty()) null else latest.values.average(),
            latestSample = latest.size,
            meanGmqKgPerDay = if (rows.isEmpty()) null else rows.map { it.gmqKgPerDay }.average(),
            gmqSample = rows.size,
            best = rows.sortedByDescending { it.gmqKgPerDay }.take(5),
            watch = rows.sortedBy { it.gmqKgPerDay }.take(5),
        )
    }

    fun summarizeNutrition(
        stocks: List<FeedStock>,
        lowStockIds: Set<String>,
        distributions: List<FeedDistribution>,
        range: DateRange,
    ): NutritionSummary {
        val activeStocks = stocks.filter { it.deletedAt == null }
        val distributionsIn = distributions.filter { it.deletedAt == null && range.contains(it.distributionDate) }
        return NutritionSummary(
            stockTotalKg = activeStocks.sumOf { it.quantityKg },
            lowStockCount = activeStocks.count { it.id in lowStockIds },
            distributedKg = distributionsIn.sumOf { it.quantityKg },
            distributionCount = distributionsIn.size,
        )
    }

    /**
     * Besoins du cheptel vivant (ESTIMÉS, modèle indicatif).
     * Poids = dernière pesée connue. Repli sur le poids de NAISSANCE uniquement pour
     * les jeunes (LAMB, EWE_LAMB, RAM_LAMB) : un adulte sans pesée n'est JAMAIS estimé
     * à son poids de naissance (3–5 kg), ce qui sous-estimerait massivement les besoins.
     * Les animaux sans poids exploitable sont exclus et signalés via sampleSize < eligibleCount.
     * Limite documentée : fin de gestation / portée non prises en compte ici (le module
     * Décision les affine par groupe à partir des diagnostics réels).
     */
    fun herdDailyRequirements(
        animals: List<Animal>,
        latestWeightByAnimal: Map<String, Double>,
    ): HerdRequirements {
        val alive = animals.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
        val youngCategories = setOf(
            AnimalCategory.LAMB, AnimalCategory.EWE_LAMB, AnimalCategory.RAM_LAMB,
        )
        var dm = 0.0
        var me = 0.0
        var sample = 0
        alive.forEach { animal ->
            val weight = latestWeightByAnimal[animal.id]
                ?: animal.birthWeightKg.takeIf { animal.category in youngCategories }
            if (weight == null || !weight.isFinite() || weight <= 0.0) return@forEach
            val requirements = NutritionRequirements.estimate(
                RequirementsInput(
                    weightKg = weight,
                    sex = animal.sex,
                    physiologicalStatus = animal.physiologicalStatus,
                ),
            ).valueOrNull() ?: return@forEach
            dm += requirements.dryMatterIntakeKg
            me += requirements.energyMeMjPerDay
            sample++
        }
        return HerdRequirements(dailyDmKg = dm, dailyMeMj = me, sampleSize = sample, eligibleCount = alive.size)
    }

    fun summarizeEconomics(
        transactions: List<FinancialTransaction>,
        range: DateRange,
        aliveHeads: Int,
    ): EconomicsSummary {
        val inRange = transactions.filter { it.deletedAt == null && range.contains(it.transactionDate) }
        val income = inRange.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expenses = inRange.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val feedCost = inRange
            .filter { it.type == TransactionType.EXPENSE && it.category == TransactionCategory.FEED }
            .sumOf { it.amount }
        val byCategory = inRange.filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.category }
            .map { (category, list) -> CategoryAmount(category, list.sumOf { it.amount }) }
            .sortedByDescending { it.total }
        return EconomicsSummary(
            income = income,
            expenses = expenses,
            margin = EconomicsMetrics.margin(income, expenses).valueOrNull(),
            marginPercent = EconomicsMetrics.marginPercent(income, expenses).valueOrNull(),
            feedCostSharePercent = EconomicsMetrics.feedCostSharePercent(feedCost, expenses).valueOrNull(),
            revenuePerHead = EconomicsMetrics.revenuePerHead(income, aliveHeads).valueOrNull(),
            salesCount = inRange.count { it.category == TransactionCategory.ANIMAL_SALE },
            purchasesCount = inRange.count { it.category == TransactionCategory.ANIMAL_PURCHASE },
            expenseByCategory = byCategory,
        )
    }

    fun summarizeProduction(
        shearings: List<ShearingRecord>,
        milk: List<MilkRecord>,
        range: DateRange,
    ): ProductionSummary = ProductionSummary(
        wool = ProductionMetrics.summarizeWool(
            shearings.filter { it.deletedAt == null && range.contains(it.shearingDate) },
        ),
        milk = ProductionMetrics.summarizeMilk(
            milk.filter { it.deletedAt == null && range.contains(it.recordDate) },
        ),
    )
}