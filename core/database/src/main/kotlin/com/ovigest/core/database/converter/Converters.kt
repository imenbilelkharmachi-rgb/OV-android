package com.ovigest.core.database.converter

import androidx.room.TypeConverter
import com.ovigest.core.domain.model.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

/**
 * TypeConverters : Instant ⇄ epoch millis, LocalDate ⇄ ISO-8601, List<String> ⇄ JSON,
 * enums ⇄ noms stables (les noms d'enum font partie du contrat de synchronisation :
 * ne jamais les renommer sans migration).
 *
 * LOT FINAL : MilkSession. Les convertisseurs d'enum sont NON NULL ; Room génère
 * l'enveloppe null-safe pour les champs nullables (pattern AdministrationRoute?).
 * LOT SORTIES : ExitKind / ExitCause (cause nullable → enveloppe null-safe de Room).
 */
class Converters {
    private val json = Json { ignoreUnknownKeys = true }
    private val stringListSerializer = ListSerializer(String.serializer())

    @TypeConverter fun instantToLong(value: Instant?): Long? = value?.toEpochMilli()
    @TypeConverter fun longToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)
    @TypeConverter fun localDateToString(value: LocalDate?): String? = value?.toString()
    @TypeConverter fun stringToLocalDate(value: String?): LocalDate? = value?.let(LocalDate::parse)

    @TypeConverter fun stringListToJson(value: List<String>?): String? =
        value?.let { json.encodeToString(stringListSerializer, it) }
    @TypeConverter fun jsonToStringList(value: String?): List<String>? =
        value?.let { json.decodeFromString(stringListSerializer, it) }

    @TypeConverter fun speciesToString(v: Species): String = v.name
    @TypeConverter fun stringToSpecies(v: String): Species = Species.valueOf(v)
    @TypeConverter fun sexToString(v: Sex): String = v.name
    @TypeConverter fun stringToSex(v: String): Sex = Sex.valueOf(v)
    @TypeConverter fun lifeStatusToString(v: LifeStatus): String = v.name
    @TypeConverter fun stringToLifeStatus(v: String): LifeStatus = LifeStatus.valueOf(v)
    @TypeConverter fun categoryToString(v: AnimalCategory): String = v.name
    @TypeConverter fun stringToCategory(v: String): AnimalCategory = AnimalCategory.valueOf(v)
    @TypeConverter fun physioToString(v: PhysiologicalStatus): String = v.name
    @TypeConverter fun stringToPhysio(v: String): PhysiologicalStatus = PhysiologicalStatus.valueOf(v)
    @TypeConverter fun lotPurposeToString(v: LotPurpose): String = v.name
    @TypeConverter fun stringToLotPurpose(v: String): LotPurpose = LotPurpose.valueOf(v)
    @TypeConverter fun locationKindToString(v: LocationKind): String = v.name
    @TypeConverter fun stringToLocationKind(v: String): LocationKind = LocationKind.valueOf(v)
    @TypeConverter fun equipmentKindToString(v: EquipmentKind): String = v.name
    @TypeConverter fun stringToEquipmentKind(v: String): EquipmentKind = EquipmentKind.valueOf(v)
    @TypeConverter fun maintenanceStatusToString(v: MaintenanceStatus): String = v.name
    @TypeConverter fun stringToMaintenanceStatus(v: String): MaintenanceStatus = MaintenanceStatus.valueOf(v)
    @TypeConverter fun matingMethodToString(v: MatingMethod): String = v.name
    @TypeConverter fun stringToMatingMethod(v: String): MatingMethod = MatingMethod.valueOf(v)
    @TypeConverter fun pregnancyResultToString(v: PregnancyResult): String = v.name
    @TypeConverter fun stringToPregnancyResult(v: String): PregnancyResult = PregnancyResult.valueOf(v)
    @TypeConverter fun kindlingEaseToString(v: KindlingEase): String = v.name
    @TypeConverter fun stringToKindlingEase(v: String): KindlingEase = KindlingEase.valueOf(v)
    @TypeConverter fun birthTypeToString(v: BirthType): String = v.name
    @TypeConverter fun stringToBirthType(v: String): BirthType = BirthType.valueOf(v)
    @TypeConverter fun lambOutcomeToString(v: LambOutcome): String = v.name
    @TypeConverter fun stringToLambOutcome(v: String): LambOutcome = LambOutcome.valueOf(v)
    @TypeConverter fun vitalityToString(v: Vitality): String = v.name
    @TypeConverter fun stringToVitality(v: String): Vitality = Vitality.valueOf(v)
    @TypeConverter fun weightKindToString(v: WeightKind): String = v.name
    @TypeConverter fun stringToWeightKind(v: String): WeightKind = WeightKind.valueOf(v)
    @TypeConverter fun weightStageToString(v: WeightStage): String = v.name
    @TypeConverter fun stringToWeightStage(v: String): WeightStage = WeightStage.valueOf(v)
    @TypeConverter fun healthRecordTypeToString(v: HealthRecordType): String = v.name
    @TypeConverter fun stringToHealthRecordType(v: String): HealthRecordType = HealthRecordType.valueOf(v)
    @TypeConverter fun routeToString(v: AdministrationRoute): String = v.name
    @TypeConverter fun stringToRoute(v: String): AdministrationRoute = AdministrationRoute.valueOf(v)
    @TypeConverter fun quarantineStatusToString(v: QuarantineStatus): String = v.name
    @TypeConverter fun stringToQuarantineStatus(v: String): QuarantineStatus = QuarantineStatus.valueOf(v)
    @TypeConverter fun feedCategoryToString(v: FeedCategory): String = v.name
    @TypeConverter fun stringToFeedCategory(v: String): FeedCategory = FeedCategory.valueOf(v)
    @TypeConverter fun stockMovementTypeToString(v: StockMovementType): String = v.name
    @TypeConverter fun stringToStockMovementType(v: String): StockMovementType = StockMovementType.valueOf(v)
    @TypeConverter fun woolQualityToString(v: WoolQuality): String = v.name
    @TypeConverter fun stringToWoolQuality(v: String): WoolQuality = WoolQuality.valueOf(v)

    /** LOT FINAL — session de traite (null géré par Room pour le champ nullable). */
    @TypeConverter fun milkSessionToString(v: MilkSession): String = v.name
    @TypeConverter fun stringToMilkSession(v: String): MilkSession = MilkSession.valueOf(v)

    /** LOT SORTIES — nature et cause de sortie (noms stables, contrat sync). */
    @TypeConverter fun exitKindToString(v: ExitKind): String = v.name
    @TypeConverter fun stringToExitKind(v: String): ExitKind = ExitKind.valueOf(v)
    @TypeConverter fun exitCauseToString(v: ExitCause): String = v.name
    @TypeConverter fun stringToExitCause(v: String): ExitCause = ExitCause.valueOf(v)

    @TypeConverter fun transactionTypeToString(v: TransactionType): String = v.name
    @TypeConverter fun stringToTransactionType(v: String): TransactionType = TransactionType.valueOf(v)
    @TypeConverter fun transactionCategoryToString(v: TransactionCategory): String = v.name
    @TypeConverter fun stringToTransactionCategory(v: String): TransactionCategory = TransactionCategory.valueOf(v)
    @TypeConverter fun partnerTypeToString(v: PartnerType): String = v.name
    @TypeConverter fun stringToPartnerType(v: String): PartnerType = PartnerType.valueOf(v)
    @TypeConverter fun alertSeverityToString(v: AlertSeverity): String = v.name
    @TypeConverter fun stringToAlertSeverity(v: String): AlertSeverity = AlertSeverity.valueOf(v)
    @TypeConverter fun alertDomainToString(v: AlertDomain): String = v.name
    @TypeConverter fun stringToAlertDomain(v: String): AlertDomain = AlertDomain.valueOf(v)
    @TypeConverter fun alertStatusToString(v: AlertStatus): String = v.name
    @TypeConverter fun stringToAlertStatus(v: String): AlertStatus = AlertStatus.valueOf(v)
    @TypeConverter fun eventKindToString(v: EventKind): String = v.name
    @TypeConverter fun stringToEventKind(v: String): EventKind = EventKind.valueOf(v)
    @TypeConverter fun attachmentKindToString(v: AttachmentKind): String = v.name
    @TypeConverter fun stringToAttachmentKind(v: String): AttachmentKind = AttachmentKind.valueOf(v)
    @TypeConverter fun syncOperationToString(v: SyncOperation): String = v.name
    @TypeConverter fun stringToSyncOperation(v: String): SyncOperation = SyncOperation.valueOf(v)
    @TypeConverter fun syncSessionStatusToString(v: SyncSessionStatus): String = v.name
    @TypeConverter fun stringToSyncSessionStatus(v: String): SyncSessionStatus = SyncSessionStatus.valueOf(v)
    @TypeConverter fun conflictStatusToString(v: ConflictStatus): String = v.name
    @TypeConverter fun stringToConflictStatus(v: String): ConflictStatus = ConflictStatus.valueOf(v)
}