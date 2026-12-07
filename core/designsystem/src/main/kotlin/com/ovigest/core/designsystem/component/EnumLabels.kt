package com.ovigest.core.designsystem.component

import androidx.annotation.StringRes
import com.ovigest.core.designsystem.R
import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.EquipmentKind
import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.HealthRecordType
import com.ovigest.core.domain.model.KindlingEase
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.LocationKind
import com.ovigest.core.domain.model.LotPurpose
import com.ovigest.core.domain.model.MaintenanceStatus
import com.ovigest.core.domain.model.MatingMethod
import com.ovigest.core.domain.model.PartnerType
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Sex
import com.ovigest.core.domain.model.StockMovementType
import com.ovigest.core.domain.model.TransactionCategory
import com.ovigest.core.domain.model.TransactionType
import com.ovigest.core.domain.model.WeightKind
import com.ovigest.core.domain.model.WeightStage
import com.ovigest.core.domain.model.WoolQuality

/** Libellés traduits des enums métier — source unique pour tous les modules (fr/ar/en). */
@StringRes
fun sexLabel(sex: Sex): Int = when (sex) {
    Sex.FEMALE -> R.string.sex_female
    Sex.MALE -> R.string.sex_male
    Sex.UNKNOWN -> R.string.sex_unknown
}

@StringRes
fun categoryLabel(category: AnimalCategory): Int = when (category) {
    AnimalCategory.BREEDING_EWE -> R.string.category_breeding_ewe
    AnimalCategory.RAM -> R.string.category_ram
    AnimalCategory.EWE_LAMB -> R.string.category_ewe_lamb
    AnimalCategory.RAM_LAMB -> R.string.category_ram_lamb
    AnimalCategory.LAMB -> R.string.category_lamb
    AnimalCategory.GROWING -> R.string.category_growing
    AnimalCategory.FATTENING -> R.string.category_fattening
}

@StringRes
fun physioLabel(status: PhysiologicalStatus): Int = when (status) {
    PhysiologicalStatus.OPEN -> R.string.physio_open
    PhysiologicalStatus.PREGNANT -> R.string.physio_pregnant
    PhysiologicalStatus.LACTATING -> R.string.physio_lactating
    PhysiologicalStatus.DRY -> R.string.physio_dry
    PhysiologicalStatus.GROWING -> R.string.physio_growing
    PhysiologicalStatus.FATTENING -> R.string.physio_fattening
    PhysiologicalStatus.RESTING -> R.string.physio_resting
}

@StringRes
fun lifeStatusLabel(status: LifeStatus): Int = when (status) {
    LifeStatus.ALIVE -> R.string.status_alive
    LifeStatus.SOLD -> R.string.status_sold
    LifeStatus.DEAD -> R.string.status_dead
    LifeStatus.LOST -> R.string.status_lost
    LifeStatus.CULLED -> R.string.status_culled
}

@StringRes
fun lotPurposeLabel(purpose: LotPurpose): Int = when (purpose) {
    LotPurpose.BREEDING -> R.string.purpose_breeding
    LotPurpose.FATTENING -> R.string.purpose_fattening
    LotPurpose.QUARANTINE -> R.string.purpose_quarantine
    LotPurpose.LAMBING -> R.string.purpose_lambing
    LotPurpose.MIXED -> R.string.purpose_mixed
    LotPurpose.OTHER -> R.string.purpose_other
}

@StringRes
fun weightKindLabel(kind: WeightKind): Int = when (kind) {
    WeightKind.MEASURED -> R.string.kind_measured
    WeightKind.ESTIMATED -> R.string.kind_estimated
    WeightKind.CALCULATED -> R.string.kind_calculated
}

@StringRes
fun weightStageLabel(stage: WeightStage): Int = when (stage) {
    WeightStage.BIRTH -> R.string.stage_birth
    WeightStage.WEANING -> R.string.stage_weaning
    WeightStage.GROWTH -> R.string.stage_growth
    WeightStage.FATTENING -> R.string.stage_fattening
    WeightStage.SALE -> R.string.stage_sale
    WeightStage.OTHER -> R.string.stage_other
}

@StringRes
fun matingMethodLabel(method: MatingMethod): Int = when (method) {
    MatingMethod.FREE -> R.string.method_free
    MatingMethod.CONTROLLED -> R.string.method_controlled
    MatingMethod.AI -> R.string.method_ai
}

@StringRes
fun pregnancyResultLabel(result: PregnancyResult): Int = when (result) {
    PregnancyResult.UNKNOWN -> R.string.result_unknown
    PregnancyResult.NEGATIVE -> R.string.result_negative
    PregnancyResult.SINGLE -> R.string.result_single
    PregnancyResult.DOUBLE -> R.string.result_double
    PregnancyResult.MULTIPLE -> R.string.result_multiple
}

@StringRes
fun kindlingEaseLabel(ease: KindlingEase): Int = when (ease) {
    KindlingEase.NORMAL -> R.string.ease_normal
    KindlingEase.ASSISTED -> R.string.ease_assisted
    KindlingEase.DYSTOCIA -> R.string.ease_dystocia
    KindlingEase.CESAREAN -> R.string.ease_cesarean
}

@StringRes
fun lambOutcomeLabel(outcome: LambOutcome): Int = when (outcome) {
    LambOutcome.LIVE -> R.string.outcome_live
    LambOutcome.STILLBORN -> R.string.outcome_stillborn
    LambOutcome.MUMMIFIED -> R.string.outcome_mummified
}

@StringRes
fun administrationRouteLabel(route: AdministrationRoute): Int = when (route) {
    AdministrationRoute.ORAL -> R.string.route_oral
    AdministrationRoute.INTRAMUSCULAR -> R.string.route_intramuscular
    AdministrationRoute.SUBCUTANEOUS -> R.string.route_subcutaneous
    AdministrationRoute.INTRAVENOUS -> R.string.route_intravenous
    AdministrationRoute.TOPICAL -> R.string.route_topical
    AdministrationRoute.INTRAMAMMARY -> R.string.route_intramammary
}

@StringRes
fun healthRecordTypeLabel(type: HealthRecordType): Int = when (type) {
    HealthRecordType.OBSERVATION -> R.string.record_type_observation
    HealthRecordType.CONSULTATION -> R.string.record_type_consultation
    HealthRecordType.DIAGNOSIS -> R.string.record_type_diagnosis
    HealthRecordType.LAB_RESULT -> R.string.record_type_lab
}

@StringRes
fun feedCategoryLabel(category: FeedCategory): Int = when (category) {
    FeedCategory.ENERGY -> R.string.category_energy
    FeedCategory.PROTEIN -> R.string.category_protein
    FeedCategory.FORAGE -> R.string.category_forage
    FeedCategory.BYPRODUCT -> R.string.category_byproduct
    FeedCategory.MINERAL -> R.string.category_mineral
    FeedCategory.OTHER -> R.string.category_other
}

@StringRes
fun stockMovementTypeLabel(type: StockMovementType): Int = when (type) {
    StockMovementType.IN -> R.string.movement_in
    StockMovementType.OUT -> R.string.movement_out
    StockMovementType.ADJUSTMENT -> R.string.movement_adjustment
}

@StringRes
fun quarantineStatusLabel(status: QuarantineStatus): Int = when (status) {
    QuarantineStatus.ACTIVE -> R.string.quarantine_active
    QuarantineStatus.RELEASED -> R.string.quarantine_released
}

// ==================== LOT 1 : Production / Infrastructure / Économie ====================

@StringRes
fun woolQualityLabel(quality: WoolQuality): Int = when (quality) {
    WoolQuality.FINE -> R.string.quality_fine
    WoolQuality.MEDIUM -> R.string.quality_medium
    WoolQuality.COARSE -> R.string.quality_coarse
}

@StringRes
fun transactionTypeLabel(type: TransactionType): Int = when (type) {
    TransactionType.INCOME -> R.string.type_income
    TransactionType.EXPENSE -> R.string.type_expense
}

@StringRes
fun transactionCategoryLabel(category: TransactionCategory): Int = when (category) {
    TransactionCategory.ANIMAL_PURCHASE -> R.string.cat_animal_purchase
    TransactionCategory.ANIMAL_SALE -> R.string.cat_animal_sale
    TransactionCategory.WOOL_SALE -> R.string.cat_wool_sale
    TransactionCategory.MILK_SALE -> R.string.cat_milk_sale
    TransactionCategory.FEED -> R.string.cat_feed
    TransactionCategory.VETERINARY -> R.string.cat_veterinary
    TransactionCategory.REPRODUCTION -> R.string.cat_reproduction
    TransactionCategory.FATTENING -> R.string.cat_fattening
    TransactionCategory.INVESTMENT -> R.string.cat_investment
    TransactionCategory.MAINTENANCE -> R.string.cat_maintenance
    TransactionCategory.OTHER -> R.string.cat_other
}

@StringRes
fun partnerTypeLabel(type: PartnerType): Int = when (type) {
    PartnerType.CLIENT -> R.string.partner_type_client
    PartnerType.SUPPLIER -> R.string.partner_type_supplier
    PartnerType.VETERINARIAN -> R.string.partner_type_veterinarian
    PartnerType.OTHER -> R.string.partner_type_other
}

@StringRes
fun locationKindLabel(kind: LocationKind): Int = when (kind) {
    LocationKind.BARN -> R.string.kind_barn
    LocationKind.PEN -> R.string.kind_pen
    LocationKind.QUARANTINE -> R.string.purpose_quarantine
    LocationKind.LAMBING -> R.string.purpose_lambing
    LocationKind.STORAGE -> R.string.kind_storage
    LocationKind.OTHER -> R.string.purpose_other
}

@StringRes
fun equipmentKindLabel(kind: EquipmentKind): Int = when (kind) {
    EquipmentKind.FEEDER -> R.string.equip_kind_feeder
    EquipmentKind.WATERER -> R.string.equip_kind_waterer
    EquipmentKind.FENCE -> R.string.equip_kind_fence
    EquipmentKind.WEIGHING -> R.string.equip_kind_weighing
    EquipmentKind.SHEARING -> R.string.equip_kind_shearing
    EquipmentKind.HOUSING -> R.string.equip_kind_housing
    EquipmentKind.OTHER -> R.string.equip_kind_other
}

@StringRes
fun maintenanceStatusLabel(status: MaintenanceStatus): Int = when (status) {
    MaintenanceStatus.PLANNED -> R.string.status_planned
    MaintenanceStatus.DONE -> R.string.status_done
    MaintenanceStatus.CANCELLED -> R.string.status_cancelled
}