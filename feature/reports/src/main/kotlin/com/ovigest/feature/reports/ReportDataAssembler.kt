package com.ovigest.feature.reports

import android.content.Context
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.StockMovementType
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.Weighing
import com.ovigest.core.domain.repository.AttachmentRepository
import com.ovigest.core.domain.repository.BreedRepository
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.GrowthRepository
import com.ovigest.core.domain.repository.HealthRepository
import com.ovigest.core.domain.repository.NutritionRepository
import com.ovigest.core.domain.repository.ProductionRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.domain.repository.TaskAssistantRepository
import com.ovigest.core.zootech.DashboardDomainMetrics
import com.ovigest.core.zootech.DateRange
import com.ovigest.core.zootech.FlockMetrics
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrateur de données des rapports : lit les repositories EXISTANTS (aucune requête
 * nouvelle, aucune duplication de données), calcule les synthèses via les moteurs purs,
 * applique les règles de confidentialité PAR AUDIENCE (chaque builder ne reçoit que ce
 * que son destinataire peut voir) puis compose le document via ReportDocumentBuilder.
 * 100 % hors ligne ; les photos proviennent du stockage privé (AttachmentRepository).
 */
@Singleton
class ReportDataAssembler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val flockRepository: FlockRepository,
    private val breedRepository: BreedRepository,
    private val economicsRepository: EconomicsRepository,
    private val healthRepository: HealthRepository,
    private val reproductionRepository: ReproductionRepository,
    private val growthRepository: GrowthRepository,
    private val productionRepository: ProductionRepository,
    private val nutritionRepository: NutritionRepository,
    private val dashboardDomainRepository: DashboardDomainRepository,
    private val taskAssistantRepository: TaskAssistantRepository,
    private val attachmentRepository: AttachmentRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: AppClock,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun assemble(request: ReportRequest, locale: Locale): ReportDocument = withContext(io) {
        if (!request.audience.allows(request.type)) {
            throw AppException(appError("not_found", "error_not_found"))
        }
        val now = clock.now()
        val today = LocalDate.ofInstant(now, ZoneId.systemDefault())
        val generatedAt = now.toEpochMilli()
        val range = if (request.usesPeriod()) {
            request.range(today) ?: throw AppException(appError("date_range", "error_date_range"))
        } else {
            DateRange(today, today)
        }
        val prefs = settingsRepository.observePreferences().first()
        val currency = prefs.currencyCode
        val builder = ReportDocumentBuilder(context, locale)
        val audienceLabel = context.getString(audienceLabelRes(request.audience))
        val reference = "RPT-" + DateTimeFormatter.BASIC_ISO_DATE.format(today) + "-" +
            DateTimeFormatter.ofPattern("HHmmss", Locale.ROOT).format(now.atZone(ZoneId.systemDefault()))
        val options = request.options
        val signer = options.signerName?.takeIf { it.isNotBlank() } ?: prefs.farm?.ownerName
        val recipient = options.recipientName?.takeIf { it.isNotBlank() }
        val signature = if (
            signer != null || recipient != null ||
            request.type in setOf(
                ReportType.BUYER_SHEET, ReportType.SUPPLIER_REVIEW, ReportType.SANITARY_REGISTER,
                ReportType.ANIMAL_DOSSIER, ReportType.STAFF_ACTIVITY,
            )
        ) ReportSignature(signer, recipient) else null

        suspend fun animalCodes(): Map<String, String> =
            flockRepository.observePedigreeLinks().first().associate { it.id to it.code }

        suspend fun vaccineNames(): Map<String, String> =
            healthRepository.observeVaccines().first().associate { it.id to it.name }

        suspend fun photosOf(ownerType: String, ownerId: String, limit: Int): List<ReportPhoto> =
            if (!options.includePhotos) emptyList()
            else attachmentRepository.observeForOwner(ownerType, ownerId).first()
                .filter { it.deletedAt == null && it.kind == AttachmentKind.PHOTO }
                .take(limit)
                .map { ReportPhoto(it.relativePath) }

        fun latestWeights(weighings: List<Weighing>): Map<String, Double> =
            weighings.filter { it.deletedAt == null && it.animalId != null && it.weightKg > 0.0 }
                .groupBy { it.animalId!! }
                .mapValues { (_, list) -> list.maxByOrNull { it.weighingDate }!!.weightKg }

        fun emptyGuard(condition: Boolean) {
            if (condition) throw AppException(appError("report_empty", "error_report_empty"))
        }

        when (request.type) {
            ReportType.ZOOTECH -> {
                val animals = flockRepository.observeAnimals().first()
                emptyGuard(animals.none { it.deletedAt == null })
                val matings = reproductionRepository.observeMatings().first()
                val kindlings = reproductionRepository.observeKindlings().first()
                val lambs = dashboardDomainRepository.observeAllLambs().first()
                val weighings = dashboardDomainRepository.observeAllWeighings().first()
                val prev = range.previous()
                val repro = DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, range)
                val growth = DashboardDomainMetrics.summarizeHerdGrowth(weighings, range)
                val insights = if (options.includeInsights) {
                    ReportInsights.reproduction(repro, locale) + ReportInsights.growth(growth, locale)
                } else emptyList()
                builder.zootech(
                    generatedAt, today, range, animals, matings, kindlings, lambs, weighings,
                    DashboardDomainMetrics.summarizeReproduction(matings, kindlings, lambs, prev),
                    DashboardDomainMetrics.summarizeHerdGrowth(weighings, prev),
                    insights, options, reference, audienceLabel, signature,
                )
            }
            ReportType.HEALTH -> {
                val treatments = dashboardDomainRepository.observeAllTreatments().first()
                val records = dashboardDomainRepository.observeAllRecords().first()
                val coprology = dashboardDomainRepository.observeAllCoprology().first()
                val vaccinations = dashboardDomainRepository.observeAllVaccinations().first()
                val withdrawals = healthRepository.observeActiveWithdrawals(today).first()
                val quarantines = healthRepository.observeActiveQuarantines().first()
                val due = healthRepository.observeVaccinationsDue(today.plusDays(60)).first()
                emptyGuard(
                    treatments.none { range.contains(it.startDate) } && records.none { range.contains(it.recordDate) } &&
                        coprology.none { range.contains(it.testDate) } && vaccinations.none { range.contains(it.vaccinationDate) } &&
                        withdrawals.isEmpty() && quarantines.isEmpty() && due.isEmpty(),
                )
                val insights = if (options.includeInsights) ReportInsights.health(withdrawals.size, quarantines.size, due.size) else emptyList()
                builder.health(
                    generatedAt, range, records, treatments, coprology, vaccinations,
                    withdrawals, quarantines, due, vaccineNames(), animalCodes(),
                    DashboardDomainMetrics.summarizeHealth(records, treatments, coprology, vaccinations, range.previous()),
                    insights, options, reference, audienceLabel, signature,
                )
            }
            ReportType.ECONOMICS -> {
                val transactions = economicsRepository.observeTransactions().first()
                emptyGuard(transactions.none { it.deletedAt == null && range.contains(it.transactionDate) })
                val alive = flockRepository.observeAnimals().first()
                    .count { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
                val summary = DashboardDomainMetrics.summarizeEconomics(transactions, range, alive)
                val previous = DashboardDomainMetrics.summarizeEconomics(transactions, range.previous(), alive)
                val insights = if (options.includeInsights) ReportInsights.economics(summary, locale) else emptyList()
                builder.economics(
                    generatedAt, range, currency, transactions, economicsRepository.observePartners().first(),
                    alive, previous, insights, options, reference, audienceLabel, signature,
                )
            }
            ReportType.PRODUCTION -> {
                val shearings = productionRepository.observeShearingsBetween(range.from, range.to).first()
                val milk = productionRepository.observeMilkBetween(range.from, range.to).first()
                val deliveries = productionRepository.observeDeliveriesBetween(range.from, range.to).first()
                emptyGuard(shearings.isEmpty() && milk.isEmpty() && deliveries.isEmpty())
                builder.production(
                    generatedAt, range, currency, shearings, milk, deliveries,
                    economicsRepository.observePartners().first(), animalCodes(),
                    options, reference, audienceLabel, signature,
                )
            }
            ReportType.ANIMAL_DOSSIER -> {
                val animal = requireAnimal(request.animalId)
                val id = animal.id
                val breeds = breedRepository.observeBreeds().first().associate { it.id to it.name }
                val lots = flockRepository.observeLots().first().associate { it.id to it.name }
                val codes = animalCodes()
                builder.animalDossier(
                    generatedAt, today, animal,
                    animal.breedId?.let { breeds[it] }, animal.lotId?.let { lots[it] },
                    animal.motherId?.let { codes[it] }, animal.fatherId?.let { codes[it] },
                    growthRepository.observeWeighings(id).first(),
                    healthRepository.observeTreatments(id).first(),
                    healthRepository.observeRecords(id).first(),
                    healthRepository.observeVaccinations(id).first(),
                    healthRepository.observeCoprology(id).first(),
                    healthRepository.observeQuarantines().first().filter { it.animalId == id },
                    reproductionRepository.observeMatingsForEwe(id).first(),
                    reproductionRepository.observeKindlingsForMother(id).first(),
                    reproductionRepository.observePregnancyChecks(id).first(),
                    vaccineNames(), photosOf(EntityTypes.ANIMAL, id, 4), options, reference, audienceLabel, signature,
                )
            }
            ReportType.SANITARY_REGISTER -> {
                val rows = SanitaryRegister.build(
                    dashboardDomainRepository.observeAllTreatments().first(),
                    dashboardDomainRepository.observeAllRecords().first(),
                    dashboardDomainRepository.observeAllVaccinations().first(),
                    dashboardDomainRepository.observeAllCoprology().first(),
                    healthRepository.observeQuarantines().first(),
                    range.from, range.to,
                )
                emptyGuard(rows.isEmpty())
                builder.sanitaryRegister(generatedAt, range, rows, animalCodes(), vaccineNames(), reference, audienceLabel, signature)
            }
            ReportType.FLOCK_INVENTORY -> {
                val all = flockRepository.observeAnimals().first()
                val animals = request.lotId?.let { lot -> all.filter { it.lotId == lot } } ?: all
                emptyGuard(animals.none { it.deletedAt == null })
                val lotName = request.lotId?.let { lot -> flockRepository.observeLots().first().firstOrNull { it.id == lot }?.name }
                builder.flockInventory(
                    generatedAt, today, animals, breedRepository.observeBreeds().first(),
                    flockRepository.observeLots().first(), lotName, options, reference, audienceLabel, signature,
                )
            }
            ReportType.STAFF_ACTIVITY -> {
                val workers = taskAssistantRepository.observeWorkers().first()
                val plans = taskAssistantRepository.observePlans().first()
                val templates = taskAssistantRepository.observeTemplates().first()
                val occurrences = taskAssistantRepository.observeOccurrences(range.from, range.to).first()
                val treatmentsIn = dashboardDomainRepository.observeAllTreatments().first()
                    .filter { it.deletedAt == null && range.contains(it.startDate) }
                emptyGuard(occurrences.none { it.deletedAt == null } && treatmentsIn.isEmpty() && workers.none { it.deletedAt == null })
                val overdue = occurrences.count { it.deletedAt == null && it.isOverdue(today) }
                val insights = if (options.includeInsights) ReportInsights.tasks(overdue) else emptyList()
                builder.staffActivity(
                    generatedAt, today, range, workers, plans, templates, occurrences, treatmentsIn,
                    animalCodes(), insights, options, reference, audienceLabel, signature,
                )
            }
            ReportType.BUYER_SHEET -> {
                val animal = requireAnimal(request.animalId)
                val id = animal.id
                val breedName = animal.breedId?.let { b -> breedRepository.observeBreeds().first().firstOrNull { it.id == b }?.name }
                val codes = animalCodes()
                val treatments = healthRepository.observeTreatments(id).first()
                val quarantines = healthRepository.observeQuarantines().first().filter { it.animalId == id }
                val readiness = DossierReadiness.evaluate(animal.lifeStatus, treatments, quarantines, today)
                val vaccinations = healthRepository.observeVaccinations(id).first().filter { it.deletedAt == null }
                val prefsFarm = settingsRepository.observePreferences().first().farm
                builder.buyerSheet(
                    generatedAt, today, animal, breedName,
                    animal.motherId?.let { codes[it] }, animal.fatherId?.let { codes[it] },
                    growthRepository.observeWeighings(id).first(), readiness,
                    vaccinations.size, vaccinations.maxOfOrNull { it.vaccinationDate },
                    photosOf(EntityTypes.ANIMAL, id, 4), prefsFarm?.name, prefsFarm?.ownerName,
                    options, reference, audienceLabel, signature,
                )
            }
            ReportType.SUPPLIER_REVIEW -> {
                val stocks = nutritionRepository.observeStocks().first()
                val feedstuffs = nutritionRepository.observeFeedstuffs().first()
                val distributions = nutritionRepository.observeDistributions().first()
                emptyGuard(stocks.none { it.deletedAt == null } && distributions.none { it.deletedAt == null })
                val feedNames = feedstuffs.associate { it.id to it.name }
                val stockFeed = stocks.associate { it.id to it.feedstuffId }
                val movementsIn = stocks.filter { it.deletedAt == null }.flatMap { stock ->
                    nutritionRepository.observeMovements(stock.id).first()
                        .filter { it.deletedAt == null && it.type == StockMovementType.IN && range.contains(it.movementDate) }
                        .map { it to (feedNames[stockFeed[stock.id]] ?: "") }
                }
                val purchases = economicsRepository.observeTransactions().first()
                    .filter { it.deletedAt == null && it.type == TransactionType.EXPENSE && it.category == TransactionCategory.FEED && range.contains(it.transactionDate) }
                val animals = flockRepository.observeAnimals().first()
                val requirements = DashboardDomainMetrics.herdDailyRequirements(
                    animals, latestWeights(dashboardDomainRepository.observeAllWeighings().first()),
                )
                val lowIds = nutritionRepository.observeLowStocks().first().map { it.id }.toSet()
                val insights = if (options.includeInsights) {
                    ReportInsights.nutrition(stocks.filter { it.deletedAt == null }.sumOf { it.quantityKg }, lowIds.size, requirements.dailyDmKg, locale)
                } else emptyList()
                builder.supplierReview(
                    generatedAt, range, currency, stocks, feedstuffs, distributions, movementsIn,
                    purchases, economicsRepository.observePartners().first(), requirements,
                    insights, options, reference, audienceLabel, signature,
                )
            }
            ReportType.FARM_CATALOG -> {
                val all = flockRepository.observeAnimals().first()
                val alive = all.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE }
                val filtered = request.lotId?.let { lot -> alive.filter { it.lotId == lot } } ?: alive
                emptyGuard(filtered.isEmpty())
                val animals = filtered.sortedBy { it.internalCode }.take(CATALOG_LIMIT)
                val treatments = dashboardDomainRepository.observeAllTreatments().first().filter { it.deletedAt == null }
                val quarantines = healthRepository.observeQuarantines().first().filter { it.deletedAt == null }
                val treatmentsByAnimal = treatments.groupBy { it.animalId }
                val quarantinesByAnimal = quarantines.groupBy { it.animalId }
                val readiness = animals.associate { a ->
                    a.id to DossierReadiness.evaluate(a.lifeStatus, treatmentsByAnimal[a.id].orEmpty(), quarantinesByAnimal[a.id].orEmpty(), today)
                }
                val photos = if (options.includePhotos) {
                    animals.associate { a -> a.id to photosOf(EntityTypes.ANIMAL, a.id, 1) }
                } else emptyMap()
                val farm = settingsRepository.observePreferences().first().farm
                builder.farmCatalog(
                    generatedAt, today, farm?.name, farm?.ownerName, animals,
                    breedRepository.observeBreeds().first(),
                    latestWeights(dashboardDomainRepository.observeAllWeighings().first()),
                    readiness, photos, options, reference, audienceLabel,
                )
            }
            ReportType.FARM_OVERVIEW -> {
                val animals = flockRepository.observeAnimals().first()
                emptyGuard(animals.none { it.deletedAt == null })
                val structure = FlockMetrics.summarize(animals, today)
                val yearRange = DateRange(today.withDayOfYear(1), today)
                val repro = DashboardDomainMetrics.summarizeReproduction(
                    reproductionRepository.observeMatings().first(),
                    reproductionRepository.observeKindlings().first(),
                    dashboardDomainRepository.observeAllLambs().first(), yearRange,
                )
                val production = DashboardDomainMetrics.summarizeProduction(
                    productionRepository.observeAllShearings().first(),
                    productionRepository.observeAllMilk().first(), yearRange,
                )
                val prefs = settingsRepository.observePreferences().first()
                builder.farmOverview(
                    generatedAt, today, prefs.farm, structure,
                    breedRepository.observeBreeds().first().associate { it.id to it.name },
                    repro, production.wool, production.milk,
                    photosOf(EntityTypes.FARM, EntityTypes.FARM, 4), options, reference, audienceLabel,
                )
            }
            ReportType.NUTRITION -> {
                val stocks = nutritionRepository.observeStocks().first()
                val feedstuffs = nutritionRepository.observeFeedstuffs().first()
                val distributions = nutritionRepository.observeDistributions().first()
                emptyGuard(stocks.none { it.deletedAt == null } && distributions.none { it.deletedAt == null })
                val animals = flockRepository.observeAnimals().first()
                val requirements = DashboardDomainMetrics.herdDailyRequirements(
                    animals, latestWeights(dashboardDomainRepository.observeAllWeighings().first()),
                )
                val lowIds = nutritionRepository.observeLowStocks().first().map { it.id }.toSet()
                val includeRations = request.audience != ReportAudience.SUPPLIER
                val rations = if (includeRations) {
                    nutritionRepository.observeRations().first().filter { it.deletedAt == null }
                        .map { it to nutritionRepository.rationIngredients(it.id).filter { i -> i.deletedAt == null } }
                } else emptyList()
                val insights = if (options.includeInsights) {
                    ReportInsights.nutrition(stocks.filter { it.deletedAt == null }.sumOf { it.quantityKg }, lowIds.size, requirements.dailyDmKg, locale)
                } else emptyList()
                builder.nutrition(
                    generatedAt, range, stocks, feedstuffs, distributions, requirements, rations,
                    lowIds, insights, includeRations, options, reference, audienceLabel, signature,
                )
            }
        }
    }

    private suspend fun requireAnimal(animalId: String?): Animal {
        val id = animalId ?: throw AppException(appError("not_found", "error_not_found"))
        val animal = flockRepository.getAnimal(id)
        if (animal == null || animal.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
        return animal
    }

    private fun audienceLabelRes(audience: ReportAudience): Int = when (audience) {
        ReportAudience.MANAGER -> R.string.reports_aud_manager
        ReportAudience.VETERINARIAN -> R.string.reports_aud_vet
        ReportAudience.STAFF -> R.string.reports_aud_staff
        ReportAudience.BUYER -> R.string.reports_aud_buyer
        ReportAudience.SUPPLIER -> R.string.reports_aud_supplier
        ReportAudience.PUBLIC -> R.string.reports_aud_public
    }

    private companion object {
        const val CATALOG_LIMIT = 24
    }
}