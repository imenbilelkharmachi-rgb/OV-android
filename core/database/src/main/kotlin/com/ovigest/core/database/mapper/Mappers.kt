package com.ovigest.core.database.mapper

import com.ovigest.core.database.dao.AnimalPedigreeLink
import com.ovigest.core.database.entity.*
import com.ovigest.core.domain.model.*
import java.time.Instant

/** Tampon de synchronisation apposé par le repository à chaque écriture. */
data class SyncStamp(val version: Long, val deviceId: String) {
    fun deletedBy(deletedAt: Instant?): String? = if (deletedAt != null) deviceId else null
}

// ---- Cheptel ----
fun BreedEntity.toDomain() = Breed(id, name, origin, species, gestationLengthDays, notes, isPreloaded, createdAt, updatedAt, deletedAt)
fun Breed.toEntity(s: SyncStamp) = BreedEntity(id, name, origin, species, gestationLengthDays, notes, isPreloaded, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun AnimalEntity.toDomain() = Animal(id, internalCode, earTag, rfidCode, qrCode, species, breedId, sex, birthDate, birthWeightKg, category, physiologicalStatus, lifeStatus, motherId, fatherId, lotId, locationId, notes, createdAt, updatedAt, deletedAt)
fun Animal.toEntity(s: SyncStamp) = AnimalEntity(id, internalCode, earTag, rfidCode, qrCode, species, breedId, sex, birthDate, birthWeightKg, category, physiologicalStatus, lifeStatus, motherId, fatherId, lotId, locationId, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun AnimalNameEntity.toDomain() = AnimalName(id, animalId, language, name, isPrimary, createdAt, updatedAt, deletedAt)
fun AnimalName.toEntity(s: SyncStamp) = AnimalNameEntity(id, animalId, language, name, isPrimary, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun LotEntity.toDomain() = Lot(id, name, purpose, locationId, capacity, notes, createdAt, updatedAt, deletedAt)
fun Lot.toEntity(s: SyncStamp) = LotEntity(id, name, purpose, locationId, capacity, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun LocationEntity.toDomain() = FarmLocation(id, name, kind, parentId, capacity, notes, createdAt, updatedAt, deletedAt)
fun FarmLocation.toEntity(s: SyncStamp) = LocationEntity(id, name, kind, parentId, capacity, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun AnimalLotHistoryEntity.toDomain() = AnimalLotHistory(id, animalId, fromLotId, toLotId, movedAt, reason, createdAt, updatedAt, deletedAt)
fun AnimalLotHistory.toEntity(s: SyncStamp) = AnimalLotHistoryEntity(id, animalId, fromLotId, toLotId, movedAt, reason, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun AnimalPedigreeLink.toDomain() = PedigreeLink(id, internalCode, motherId, fatherId)

// ---- Infrastructure (LOT 1) ----
fun EquipmentEntity.toDomain() = Equipment(id, name, kind, locationId, serialNumber, purchaseDate, purchaseCost, notes, createdAt, updatedAt, deletedAt)
fun Equipment.toEntity(s: SyncStamp) = EquipmentEntity(id, name, kind, locationId, serialNumber, purchaseDate, purchaseCost, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun MaintenanceTaskEntity.toDomain() = MaintenanceTask(id, title, equipmentId, locationId, dueDate, status, completedDate, cost, transactionId, notes, createdAt, updatedAt, deletedAt)
fun MaintenanceTask.toEntity(s: SyncStamp) = MaintenanceTaskEntity(id, title, equipmentId, locationId, dueDate, status, completedDate, cost, transactionId, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)

// ---- Reproduction ----
fun MatingCampaignEntity.toDomain() = MatingCampaign(id, name, startDate, endDate, method, lotId, notes, createdAt, updatedAt, deletedAt)
fun MatingCampaign.toEntity(s: SyncStamp) = MatingCampaignEntity(id, name, startDate, endDate, method, lotId, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun MatingEntity.toDomain() = Mating(id, campaignId, eweId, ramId, method, matingDate, expectedKindlingDate, notes, createdAt, updatedAt, deletedAt)
fun Mating.toEntity(s: SyncStamp) = MatingEntity(id, campaignId, eweId, ramId, method, matingDate, expectedKindlingDate, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun PregnancyCheckEntity.toDomain() = PregnancyCheck(id, animalId, matingId, checkDate, result, method, expectedKindlingDate, notes, createdAt, updatedAt, deletedAt)
fun PregnancyCheck.toEntity(s: SyncStamp) = PregnancyCheckEntity(id, animalId, matingId, checkDate, result, method, expectedKindlingDate, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun KindlingEntity.toDomain() = Kindling(id, motherId, fatherId, matingId, kindlingDate, ease, birthType, bornAliveCount, stillbornCount, mummifiedCount, notes, createdAt, updatedAt, deletedAt)
fun Kindling.toEntity(s: SyncStamp) = KindlingEntity(id, motherId, fatherId, matingId, kindlingDate, ease, birthType, bornAliveCount, stillbornCount, mummifiedCount, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun LambEntity.toDomain() = LambBirth(id, kindlingId, animalId, sex, outcome, birthWeightKg, weightKind, vitality, colostrumReceived, adoption, fosterMotherId, artificialRearing, weaningDate, weaningWeightKg, deathDate, deathCause, notes, createdAt, updatedAt, deletedAt)
fun LambBirth.toEntity(s: SyncStamp) = LambEntity(id, kindlingId, animalId, sex, outcome, birthWeightKg, weightKind, vitality, colostrumReceived, adoption, fosterMotherId, artificialRearing, weaningDate, weaningWeightKg, deathDate, deathCause, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun HeatObservationEntity.toDomain() = HeatObservation(id, eweId, observedDate, notes, createdAt, updatedAt, deletedAt)
fun HeatObservation.toEntity(s: SyncStamp) = HeatObservationEntity(id, eweId, observedDate, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)

// ---- Croissance ----
fun WeighingEntity.toDomain() = Weighing(id, animalId, lotId, weighingDate, weightKg, kind, stage, notes, createdAt, updatedAt, deletedAt)
fun Weighing.toEntity(s: SyncStamp) = WeighingEntity(id, animalId, lotId, weighingDate, weightKg, kind, stage, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun GrowthTargetEntity.toDomain() = GrowthTarget(id, breedId, sex, ageDays, targetWeightKg, notes, createdAt, updatedAt, deletedAt)
fun GrowthTarget.toEntity(s: SyncStamp) = GrowthTargetEntity(id, breedId, sex, ageDays, targetWeightKg, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)

// ---- Santé ----
fun HealthRecordEntity.toDomain() = HealthRecord(id, animalId, recordDate, type, symptoms, diagnosis, veterinarian, notes, createdAt, updatedAt, deletedAt)
fun HealthRecord.toEntity(s: SyncStamp) = HealthRecordEntity(id, animalId, recordDate, type, symptoms, diagnosis, veterinarian, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun MedicationEntity.toDomain() = Medication(id, name, activeIngredient, defaultWithdrawalMeatDays, defaultWithdrawalMilkDays, unit, notes, createdAt, updatedAt, deletedAt)
fun Medication.toEntity(s: SyncStamp) = MedicationEntity(id, name, activeIngredient, defaultWithdrawalMeatDays, defaultWithdrawalMilkDays, unit, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun TreatmentEntity.toDomain() = Treatment(id, animalId, healthRecordId, medicationId, medicationName, doseAmount, doseUnit, route, startDate, durationDays, withdrawalMeatDays, withdrawalMilkDays, withdrawalMeatUntil, withdrawalMilkUntil, prescribedBy, protocolRef, notes, createdAt, updatedAt, deletedAt)
fun Treatment.toEntity(s: SyncStamp) = TreatmentEntity(id, animalId, healthRecordId, medicationId, medicationName, doseAmount, doseUnit, route, startDate, durationDays, withdrawalMeatDays, withdrawalMilkDays, withdrawalMeatUntil, withdrawalMilkUntil, prescribedBy, protocolRef, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun VaccineEntity.toDomain() = Vaccine(id, name, disease, revaccinationDays, notes, createdAt, updatedAt, deletedAt)
fun Vaccine.toEntity(s: SyncStamp) = VaccineEntity(id, name, disease, revaccinationDays, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun VaccinationEntity.toDomain() = Vaccination(id, animalId, vaccineId, vaccinationDate, batchNumber, nextDueDate, administeredBy, notes, createdAt, updatedAt, deletedAt)
fun Vaccination.toEntity(s: SyncStamp) = VaccinationEntity(id, animalId, vaccineId, vaccinationDate, batchNumber, nextDueDate, administeredBy, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun CoprologyTestEntity.toDomain() = CoprologyTest(id, animalId, testDate, epg, method, famachaScore, notes, createdAt, updatedAt, deletedAt)
fun CoprologyTest.toEntity(s: SyncStamp) = CoprologyTestEntity(id, animalId, testDate, epg, method, famachaScore, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun QuarantineEntity.toDomain() = Quarantine(id, animalId, locationId, startDate, plannedEndDate, actualEndDate, status, reason, notes, createdAt, updatedAt, deletedAt)
fun Quarantine.toEntity(s: SyncStamp) = QuarantineEntity(id, animalId, locationId, startDate, plannedEndDate, actualEndDate, status, reason, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)

// ---- Nutrition ----
fun FeedstuffEntity.toDomain() = Feedstuff(id, name, category, dryMatterPct, energyMeMjPerKgDm, crudeProteinPctDm, fiberNdfPctDm, calciumPctDm, phosphorusPctDm, pricePerKgAsFed, isPreloaded, notes, createdAt, updatedAt, deletedAt)
fun Feedstuff.toEntity(s: SyncStamp) = FeedstuffEntity(id, name, category, dryMatterPct, energyMeMjPerKgDm, crudeProteinPctDm, fiberNdfPctDm, calciumPctDm, phosphorusPctDm, pricePerKgAsFed, isPreloaded, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun FeedStockEntity.toDomain() = FeedStock(id, feedstuffId, locationId, quantityKg, minThresholdKg, notes, createdAt, updatedAt, deletedAt)
fun FeedStock.toEntity(s: SyncStamp) = FeedStockEntity(id, feedstuffId, locationId, quantityKg, minThresholdKg, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun FeedStockMovementEntity.toDomain() = FeedStockMovement(id, feedStockId, type, quantityKg, movementDate, unitCost, transactionId, notes, createdAt, updatedAt, deletedAt)
fun FeedStockMovement.toEntity(s: SyncStamp) = FeedStockMovementEntity(id, feedStockId, type, quantityKg, movementDate, unitCost, transactionId, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun RationEntity.toDomain() = Ration(id, name, targetCategory, targetPhysiologicalStatus, notes, createdAt, updatedAt, deletedAt)
fun Ration.toEntity(s: SyncStamp) = RationEntity(id, name, targetCategory, targetPhysiologicalStatus, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun RationIngredientEntity.toDomain() = RationIngredient(id, rationId, feedstuffId, quantityKgPerDay, createdAt, updatedAt, deletedAt)
fun RationIngredient.toEntity(s: SyncStamp) = RationIngredientEntity(id, rationId, feedstuffId, quantityKgPerDay, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun FeedDistributionEntity.toDomain() = FeedDistribution(id, rationId, feedStockId, lotId, animalId, distributionDate, quantityKg, notes, createdAt, updatedAt, deletedAt)
fun FeedDistribution.toEntity(s: SyncStamp) = FeedDistributionEntity(id, rationId, feedStockId, lotId, animalId, distributionDate, quantityKg, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)

// ---- Production (LOT FINAL : session, lien de vente, livraisons) ----
fun ShearingRecordEntity.toDomain() = ShearingRecord(id, animalId, shearingDate, fleeceWeightKg, quality, stapleLengthCm, notes, createdAt, updatedAt, deletedAt, saleTransactionId)
fun ShearingRecord.toEntity(s: SyncStamp) = ShearingRecordEntity(id, animalId, shearingDate, fleeceWeightKg, quality, stapleLengthCm, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId, saleTransactionId)
fun MilkRecordEntity.toDomain() = MilkRecord(id, animalId, recordDate, quantityLiters, fatPct, proteinPct, lactationDay, notes, createdAt, updatedAt, deletedAt, session)
fun MilkRecord.toEntity(s: SyncStamp) = MilkRecordEntity(id, animalId, recordDate, quantityLiters, fatPct, proteinPct, lactationDay, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId, session)
fun MilkDeliveryEntity.toDomain() = MilkDelivery(id, deliveryDate, partnerId, liters, fatPct, proteinPct, basePricePerLiter, fatBonusPerPoint, proteinBonusPerPoint, pricePerLiter, amount, currency, transactionId, notes, createdAt, updatedAt, deletedAt)
fun MilkDelivery.toEntity(s: SyncStamp) = MilkDeliveryEntity(id, deliveryDate, partnerId, liters, fatPct, proteinPct, basePricePerLiter, fatBonusPerPoint, proteinBonusPerPoint, pricePerLiter, amount, currency, transactionId, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)

// ---- Économie ----
fun PartnerEntity.toDomain() = Partner(id, name, type, phone, address, notes, createdAt, updatedAt, deletedAt)
fun Partner.toEntity(s: SyncStamp) = PartnerEntity(id, name, type, phone, address, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun TransactionEntity.toDomain() = FinancialTransaction(id, type, category, transactionDate, amount, currency, label, partnerId, animalId, lotId, paymentMethod, notes, createdAt, updatedAt, deletedAt)
fun FinancialTransaction.toEntity(s: SyncStamp) = TransactionEntity(id, type, category, transactionDate, amount, currency, label, partnerId, animalId, lotId, paymentMethod, notes, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)

// ---- Support ----
fun AttachmentEntity.toDomain() = Attachment(id, ownerType, ownerId, kind, fileName, relativePath, mimeType, sizeBytes, sha256, createdAt, updatedAt, deletedAt)
fun Attachment.toEntity(s: SyncStamp) = AttachmentEntity(id, ownerType, ownerId, kind, fileName, relativePath, mimeType, sizeBytes, sha256, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun EventEntity.toDomain() = FarmEvent(id, kind, eventDate, title, details, animalId, lotId, sourceType, sourceId, createdAt, updatedAt, deletedAt)
fun FarmEvent.toEntity(s: SyncStamp) = EventEntity(id, kind, eventDate, title, details, animalId, lotId, sourceType, sourceId, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)
fun AlertEntity.toDomain() = Alert(id, domain, severity, status, title, message, animalId, sourceType, sourceId, dueDate, resolvedAt, createdAt, updatedAt, deletedAt)
fun Alert.toEntity(s: SyncStamp) = AlertEntity(id, domain, severity, status, title, message, animalId, sourceType, sourceId, dueDate, resolvedAt, createdAt, updatedAt, deletedAt, s.deletedBy(deletedAt), s.version, s.deviceId)