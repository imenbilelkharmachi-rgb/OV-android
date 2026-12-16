package com.ovigest.core.database.repository

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.database.dao.*
import com.ovigest.core.database.entity.*
import com.ovigest.core.database.mapper.*
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import com.ovigest.core.domain.repository.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT 1 — Économie : transactions CRUD validées, partenaires upsert/suppression gardée,
 * agrégats par catégorie, vente transactionnelle (animal supprimé logiquement refusé).
 *
 * LOT FINAL — [productionDao] permet la DÉLIAISON d'intégrité : annuler une recette
 * WOOL_SALE / MILK_SALE rend les tontes à l'état « non vendue » et retire le lien des
 * livraisons, dans la MÊME transaction Room (une version de changelog par entité).
 * Sans cette garde, une laine resterait « vendue » après annulation de la vente.
 *
 * CORRECTIF CRITIQUE NF-1 — toutes les valeurs réelles persistées doivent être FINIES.
 * `String.toDoubleOrNull()` accepte « Infinity » / fait déborder « 1e999 » ; le test
 * `amount <= 0.0` ne les rejette pas. SQLite stocke +∞ dans transactions.amount
 * (REAL NOT NULL) : les sommes mensuelles deviennent infinies, puis
 * DualTrendChart / IncomeExpenseTrendChart calculent une fraction NaN
 * (∞/∞) et appellent fillMaxHeight(NaN) → IllegalArgumentException à chaque
 * composition. Le crash survit au redémarrage et se propage par synchronisation.
 */
@Singleton
class EconomicsRepositoryImpl @Inject constructor(
    private val dao: EconomicsDao,
    private val flockDao: FlockDao,
    private val eventDao: EventDao,
    private val productionDao: ProductionDao,
    private val writer: SyncWriter,
) : EconomicsRepository {

    private fun SyncWriter.Tx.today(): LocalDate = now.atZone(ZoneId.systemDefault()).toLocalDate()

    private fun SyncWriter.Tx.validateTransaction(transaction: FinancialTransaction) {
        // NF-1 : fini ET strictement positif.
        if (!transaction.amount.isFinite() || transaction.amount <= 0.0) throw AppException(appError("amount_positive", "error_amount_positive"))
        if (transaction.label.isBlank()) throw AppException(appError("label_required", "error_label_required"))
        if (transaction.transactionDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
    }

    override fun observeTransactions(): Flow<List<FinancialTransaction>> = dao.observeTransactions().map { it.map(TransactionEntity::toDomain) }

    override fun observeTransactionsBetween(from: LocalDate, to: LocalDate): Flow<List<FinancialTransaction>> =
        dao.observeTransactionsBetween(from, to).map { it.map(TransactionEntity::toDomain) }

    override fun observeTransactionsForAnimal(animalId: String): Flow<List<FinancialTransaction>> =
        dao.observeTransactionsForAnimal(animalId).map { it.map(TransactionEntity::toDomain) }

    override suspend fun addTransaction(transaction: FinancialTransaction): AppResult<FinancialTransaction> = appResultOf {
        writer.transaction {
            validateTransaction(transaction)
            val model = transaction.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertTransaction(entity)
            logEntity(EntityTypes.TRANSACTION, entity.id, SyncOperation.CREATE, entity, stamp.version)
            model
        }
    }

    /** Upsert (édition) : createdAt d'origine préservé ; changelog CREATE ou UPDATE selon existence. */
    override suspend fun saveTransaction(transaction: FinancialTransaction): AppResult<FinancialTransaction> = appResultOf {
        writer.transaction {
            validateTransaction(transaction)
            val existing = dao.getTransaction(transaction.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val model = transaction.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertTransaction(entity) else dao.updateTransaction(entity)
            logEntity(EntityTypes.TRANSACTION, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /**
     * Suppression LOGIQUE (tombstone + changelog) : la donnée reste synchronisable.
     * LOT FINAL — déliaison des tontes et livraisons rattachées (pattern deleteLot) :
     * chaque entité déliée reçoit SA version et SON entrée de changelog.
     */
    override suspend fun deleteTransaction(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getTransaction(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteTransaction(id, now, deviceId, stamp.version)
            log(EntityTypes.TRANSACTION, id, SyncOperation.DELETE, null, stamp.version)
            productionDao.shearingsForSale(id).forEach { shearing ->
                val s = stamp()
                productionDao.setShearingSale(shearing.id, null, now, s.version, deviceId)
                logEntity(
                    EntityTypes.SHEARING_RECORD, shearing.id, SyncOperation.UPDATE,
                    productionDao.getShearing(shearing.id)!!, s.version,
                )
            }
            productionDao.deliveriesForTransaction(id).forEach { delivery ->
                val s = stamp()
                productionDao.setDeliveryTransaction(delivery.id, null, now, s.version, deviceId)
                logEntity(
                    EntityTypes.MILK_DELIVERY, delivery.id, SyncOperation.UPDATE,
                    productionDao.getDelivery(delivery.id)!!, s.version,
                )
            }
        }
    }

    override fun observeTotal(type: TransactionType, from: LocalDate, to: LocalDate): Flow<Double> = dao.observeTotal(type, from, to)

    override fun observeCategoryTotals(type: TransactionType, from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>> =
        dao.observeCategoryTotals(type, from, to).map { rows -> rows.map { CategoryTotal(it.category, it.total) } }

    override fun observePartners(): Flow<List<Partner>> = dao.observePartners().map { it.map(PartnerEntity::toDomain) }

    override suspend fun addPartner(partner: Partner): AppResult<Partner> = savePartner(partner)

    override suspend fun savePartner(partner: Partner): AppResult<Partner> = appResultOf {
        writer.transaction {
            if (partner.name.isBlank()) throw AppException(appError("label_required", "error_label_required"))
            val existing = dao.getPartner(partner.id)
            if (existing?.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val model = partner.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insertPartner(entity) else dao.updatePartner(entity)
            logEntity(EntityTypes.PARTNER, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    /** Suppression LOGIQUE refusée si des transactions actives référencent le partenaire. */
    override suspend fun deletePartner(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getPartner(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            if (dao.countActiveTransactionsForPartner(id) > 0) {
                throw AppException(appError("partner_in_use", "error_partner_in_use"))
            }
            val stamp = stamp()
            dao.softDeletePartner(id, now, deviceId, stamp.version)
            log(EntityTypes.PARTNER, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    /**
     * VENTE TRANSACTIONNELLE : animal vivant NON supprimé + SOLD + transaction INCOME
     * + événement SALE + changelog. Date non future, montant FINI > 0. Tout ou rien.
     */
    override suspend fun recordAnimalSale(animalId: String, transaction: FinancialTransaction): AppResult<FinancialTransaction> = appResultOf {
        writer.transaction {
            val animal = flockDao.getAnimal(animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
            if (animal.deletedAt != null) throw AppException(appError("animal_not_found", "error_not_found"))
            if (animal.lifeStatus != LifeStatus.ALIVE) throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
            // NF-1 : fini ET strictement positif.
            if (!transaction.amount.isFinite() || transaction.amount <= 0.0) throw AppException(appError("amount_positive", "error_amount_positive"))
            if (transaction.transactionDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val animalStamp = stamp()
            val sold = animal.toDomain().copy(lifeStatus = LifeStatus.SOLD, updatedAt = now).toEntity(animalStamp)
            flockDao.updateAnimal(sold)
            logEntity(EntityTypes.ANIMAL, animalId, SyncOperation.UPDATE, sold, animalStamp.version)
            val model = transaction.copy(
                type = TransactionType.INCOME, category = TransactionCategory.ANIMAL_SALE,
                animalId = animalId, label = transaction.label.ifBlank { "animal_sale" },
                createdAt = now, updatedAt = now,
            )
            val txStamp = stamp()
            val txEntity = model.toEntity(txStamp)
            dao.insertTransaction(txEntity)
            logEntity(EntityTypes.TRANSACTION, model.id, SyncOperation.CREATE, txEntity, txStamp.version)
            val event = FarmEvent(newUuid(), EventKind.SALE, now, "Vente", "${model.amount} ${model.currency}", animalId, animal.lotId, EntityTypes.TRANSACTION, model.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }
}

/**
 * Production.
 * LOT 1 : validations (animal vivant non supprimé, date non future, poids/quantité FINIS > 0,
 * taux lait 0–100, jour de lactation ≥ 0), suppressions LOGIQUES, vues globales et période.
 *
 * LOT FINAL :
 * - une tonte créée n'est JAMAIS pré-vendue (lien posé uniquement par recordWoolSale) ;
 * - vente de lot transactionnelle : recette WOOL_SALE + lien par tonte, double vente refusée ;
 * - livraisons de lait : montant RECALCULÉ, recette MILK_SALE optionnelle, partenaire vérifié ;
 * - chaque écriture : SyncWriter, une version de changelog PAR entité.
 *
 * CORRECTIF NF-1 : finitude de toutes les valeurs réelles (poids, litres, prix, bonus, montant).
 */
@Singleton
class ProductionRepositoryImpl @Inject constructor(
    private val dao: ProductionDao,
    private val flockDao: FlockDao,
    private val eventDao: EventDao,
    private val economicsDao: EconomicsDao,
    private val writer: SyncWriter,
) : ProductionRepository {

    private fun SyncWriter.Tx.today(): LocalDate = now.atZone(ZoneId.systemDefault()).toLocalDate()

    private suspend fun SyncWriter.Tx.requireAliveAnimal(animalId: String): AnimalEntity {
        val animal = flockDao.getAnimal(animalId) ?: throw AppException(appError("animal_not_found", "error_animal_not_found"))
        if (animal.deletedAt != null || animal.lifeStatus != LifeStatus.ALIVE) {
            throw AppException(appError("animal_not_alive", "error_animal_not_alive"))
        }
        return animal
    }

    // ==================== Tonte ====================

    override fun observeShearings(animalId: String): Flow<List<ShearingRecord>> = dao.observeShearings(animalId).map { it.map(ShearingRecordEntity::toDomain) }

    override fun observeAllShearings(): Flow<List<ShearingRecord>> = dao.observeAllShearings().map { it.map(ShearingRecordEntity::toDomain) }

    override fun observeShearingsBetween(from: LocalDate, to: LocalDate): Flow<List<ShearingRecord>> =
        dao.observeShearingsBetween(from, to).map { it.map(ShearingRecordEntity::toDomain) }

    override suspend fun addShearing(record: ShearingRecord): AppResult<ShearingRecord> = appResultOf {
        writer.transaction {
            requireAliveAnimal(record.animalId)
            if (record.shearingDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            // NF-1 : poids de toison et longueur de mèche FINIS.
            if (!record.fleeceWeightKg.isFinite() || record.fleeceWeightKg <= 0.0) throw AppException(appError("weight_positive", "error_weight_positive"))
            val staple = record.stapleLengthCm
            if (staple != null && (!staple.isFinite() || staple <= 0.0)) throw AppException(appError("weight_positive", "error_weight_positive"))
            val model = record.copy(saleTransactionId = null, createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertShearing(entity)
            logEntity(EntityTypes.SHEARING_RECORD, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val event = FarmEvent(newUuid(), EventKind.SHEARING, now, "Tonte", "${record.fleeceWeightKg} kg", record.animalId, null, EntityTypes.SHEARING_RECORD, record.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }

    override suspend fun deleteShearing(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getShearing(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteShearing(id, now, deviceId, stamp.version)
            log(EntityTypes.SHEARING_RECORD, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    /**
     * VENTE DE LOT TRANSACTIONNELLE. Gardes : liste non vide, montant FINI > 0, libellé non vide,
     * date non future, chaque tonte existante / non supprimée / JAMAIS déjà vendue.
     * Recette insérée AVANT les liens (FK), le tout dans une seule transaction Room.
     */
    override suspend fun recordWoolSale(
        shearingIds: List<String>,
        transaction: FinancialTransaction,
    ): AppResult<FinancialTransaction> = appResultOf {
        writer.transaction {
            if (shearingIds.isEmpty()) throw AppException(appError("sale_empty", "error_sale_empty"))
            // NF-1 : fini ET strictement positif (kg × prix peut déborder vers +∞).
            if (!transaction.amount.isFinite() || transaction.amount <= 0.0) throw AppException(appError("amount_positive", "error_amount_positive"))
            if (transaction.label.isBlank()) throw AppException(appError("label_required", "error_label_required"))
            if (transaction.transactionDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            val targets = shearingIds.distinct().map { id ->
                val shearing = dao.getShearing(id) ?: throw AppException(appError("not_found", "error_not_found"))
                if (shearing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
                if (shearing.saleTransactionId != null) {
                    throw AppException(appError("shearing_already_sold", "error_shearing_already_sold"))
                }
                shearing
            }
            val model = transaction.copy(
                type = TransactionType.INCOME,
                category = TransactionCategory.WOOL_SALE,
                animalId = null,
                createdAt = now,
                updatedAt = now,
            )
            val txStamp = stamp()
            val txEntity = model.toEntity(txStamp)
            economicsDao.insertTransaction(txEntity)
            logEntity(EntityTypes.TRANSACTION, model.id, SyncOperation.CREATE, txEntity, txStamp.version)
            targets.forEach { shearing ->
                val s = stamp()
                dao.setShearingSale(shearing.id, model.id, now, s.version, deviceId)
                logEntity(
                    EntityTypes.SHEARING_RECORD, shearing.id, SyncOperation.UPDATE,
                    dao.getShearing(shearing.id)!!, s.version,
                )
            }
            val event = FarmEvent(newUuid(), EventKind.SALE, now, "Vente laine", "${model.amount} ${model.currency}", null, null, EntityTypes.TRANSACTION, model.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }

    // ==================== Lait ====================

    override fun observeMilk(animalId: String): Flow<List<MilkRecord>> = dao.observeMilk(animalId).map { it.map(MilkRecordEntity::toDomain) }

    override fun observeAllMilk(): Flow<List<MilkRecord>> = dao.observeAllMilk().map { it.map(MilkRecordEntity::toDomain) }

    override fun observeMilkBetween(from: LocalDate, to: LocalDate): Flow<List<MilkRecord>> =
        dao.observeMilkBetween(from, to).map { it.map(MilkRecordEntity::toDomain) }

    override suspend fun addMilk(record: MilkRecord): AppResult<MilkRecord> = appResultOf {
        writer.transaction {
            requireAliveAnimal(record.animalId)
            if (record.recordDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            // NF-1 : litres FINIS (quantityLiters REAL NOT NULL → courbes et totaux lait).
            if (!record.quantityLiters.isFinite() || record.quantityLiters <= 0.0) throw AppException(appError("quantity_positive", "error_quantity_positive"))
            // Un intervalle 0..100 exclut déjà NaN et ±∞.
            val pctOk: (Double?) -> Boolean = { it == null || it in 0.0..100.0 }
            if (!pctOk(record.fatPct) || !pctOk(record.proteinPct)) throw AppException(appError("feed_values_invalid", "error_feed_values_invalid"))
            val lactationDay = record.lactationDay
            if (lactationDay != null && lactationDay < 0) throw AppException(appError("duration_invalid", "error_duration_invalid"))
            val model = record.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertMilk(entity)
            logEntity(EntityTypes.MILK_RECORD, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val event = FarmEvent(newUuid(), EventKind.MILK, now, "Production laitière", "${record.quantityLiters} L", record.animalId, null, EntityTypes.MILK_RECORD, record.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }

    override suspend fun deleteMilk(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getMilk(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteMilk(id, now, deviceId, stamp.version)
            log(EntityTypes.MILK_RECORD, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    // ==================== Livraisons (LOT FINAL) ====================

    override fun observeDeliveriesBetween(from: LocalDate, to: LocalDate): Flow<List<MilkDelivery>> =
        dao.observeDeliveriesBetween(from, to).map { it.map(MilkDeliveryEntity::toDomain) }

    /**
     * LIVRAISON TRANSACTIONNELLE : le montant est RECALCULÉ (litres × prix final),
     * jamais de montant incohérent stocké. Recette MILK_SALE créée uniquement si
     * [recordIncome] : une livraison transformée à la ferme ne génère AUCUNE recette inventée.
     * CORRECTIF NF-1 : litres, prix, bonus et montant produit FINIS.
     */
    override suspend fun recordMilkDelivery(delivery: MilkDelivery, recordIncome: Boolean): AppResult<MilkDelivery> = appResultOf {
        writer.transaction {
            if (delivery.deliveryDate.isAfter(today())) throw AppException(appError("date_future", "error_date_future"))
            if (!delivery.liters.isFinite() || delivery.liters <= 0.0) throw AppException(appError("quantity_positive", "error_quantity_positive"))
            if (!delivery.basePricePerLiter.isFinite() || delivery.basePricePerLiter <= 0.0 ||
                !delivery.pricePerLiter.isFinite() || delivery.pricePerLiter <= 0.0
            ) {
                throw AppException(appError("amount_positive", "error_amount_positive"))
            }
            val fatBonus = delivery.fatBonusPerPoint
            val proteinBonus = delivery.proteinBonusPerPoint
            if ((fatBonus != null && (!fatBonus.isFinite() || fatBonus < 0.0)) ||
                (proteinBonus != null && (!proteinBonus.isFinite() || proteinBonus < 0.0))
            ) {
                throw AppException(appError("amount_positive", "error_amount_positive"))
            }
            val pctOk: (Double?) -> Boolean = { it == null || it in 0.0..100.0 }
            if (!pctOk(delivery.fatPct) || !pctOk(delivery.proteinPct)) {
                throw AppException(appError("feed_values_invalid", "error_feed_values_invalid"))
            }
            val partnerId = delivery.partnerId
            if (partnerId != null) {
                val partner = economicsDao.getPartner(partnerId)
                if (partner == null || partner.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            }
            val amount = delivery.liters * delivery.pricePerLiter
            // NF-1 : le produit de deux doubles finis peut déborder vers +∞.
            if (!amount.isFinite()) throw AppException(appError("amount_positive", "error_amount_positive"))
            var transactionId: String? = null
            if (recordIncome) {
                val transaction = FinancialTransaction(
                    id = newUuid(),
                    type = TransactionType.INCOME,
                    category = TransactionCategory.MILK_SALE,
                    transactionDate = delivery.deliveryDate,
                    amount = amount,
                    currency = delivery.currency,
                    label = delivery.notes?.takeIf { it.isNotBlank() } ?: "milk_delivery",
                    partnerId = partnerId,
                    animalId = null,
                    lotId = null,
                    paymentMethod = null,
                    notes = "${delivery.liters} L × ${delivery.pricePerLiter}",
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                )
                val txStamp = stamp()
                val txEntity = transaction.toEntity(txStamp)
                economicsDao.insertTransaction(txEntity)
                logEntity(EntityTypes.TRANSACTION, transaction.id, SyncOperation.CREATE, txEntity, txStamp.version)
                transactionId = transaction.id
            }
            val model = delivery.copy(amount = amount, transactionId = transactionId, createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertDelivery(entity)
            logEntity(EntityTypes.MILK_DELIVERY, entity.id, SyncOperation.CREATE, entity, stamp.version)
            val event = FarmEvent(newUuid(), EventKind.MILK, now, "event_milk_delivery", "${delivery.liters} L", null, null, EntityTypes.MILK_DELIVERY, delivery.id, now, now, null)
            val eventStamp = stamp()
            val eventEntity = event.toEntity(eventStamp)
            eventDao.insertEvent(eventEntity)
            logEntity(EntityTypes.EVENT, event.id, SyncOperation.CREATE, eventEntity, eventStamp.version)
            model
        }
    }

    /** Suppression LOGIQUE ; la recette liée est CONSERVÉE (historique financier, pattern maintenance). */
    override suspend fun deleteMilkDelivery(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getDelivery(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDeleteDelivery(id, now, deviceId, stamp.version)
            log(EntityTypes.MILK_DELIVERY, id, SyncOperation.DELETE, null, stamp.version)
        }
    }
}

@Singleton
class AttachmentRepositoryImpl @Inject constructor(
    private val dao: AttachmentDao,
    private val writer: SyncWriter,
) : AttachmentRepository {

    override fun observeForOwner(ownerType: String, ownerId: String): Flow<List<Attachment>> =
        dao.observeForOwner(ownerType, ownerId).map { it.map(AttachmentEntity::toDomain) }

    /** LOT RESSOURCES+ (additif) : vue globale réactive, tous propriétaires, tombstones exclus. */
    override fun observeAll(): Flow<List<Attachment>> =
        dao.observeAll().map { it.map(AttachmentEntity::toDomain) }

    override suspend fun getById(id: String): Attachment? = dao.getById(id)?.toDomain()

    override suspend fun saveAttachment(attachment: Attachment): AppResult<Attachment> = appResultOf {
        writer.transaction {
            val existing = dao.getById(attachment.id)
            val model = attachment.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            if (existing == null) dao.insert(entity) else dao.update(entity)
            logEntity(EntityTypes.ATTACHMENT, entity.id, if (existing == null) SyncOperation.CREATE else SyncOperation.UPDATE, entity, stamp.version)
            model
        }
    }

    override suspend fun deleteAttachment(id: String): AppResult<Unit> = appResultOf {
        writer.transaction {
            val existing = dao.getById(id) ?: throw AppException(appError("not_found", "error_not_found"))
            if (existing.deletedAt != null) throw AppException(appError("not_found", "error_not_found"))
            val stamp = stamp()
            dao.softDelete(id, now, deviceId, stamp.version)
            log(EntityTypes.ATTACHMENT, id, SyncOperation.DELETE, null, stamp.version)
        }
    }

    override suspend fun allActive(): List<Attachment> = dao.allActive().map { it.toDomain() }
}

@Singleton
class EventRepositoryImpl @Inject constructor(
    private val dao: EventDao,
    private val writer: SyncWriter,
) : EventRepository {

    override fun observeRecentEvents(limit: Int): Flow<List<FarmEvent>> = dao.observeRecentEvents(limit).map { it.map(EventEntity::toDomain) }

    override fun observeEventsForAnimal(animalId: String): Flow<List<FarmEvent>> = dao.observeEventsForAnimal(animalId).map { it.map(EventEntity::toDomain) }

    override suspend fun recordEvent(event: FarmEvent): AppResult<FarmEvent> = appResultOf {
        writer.transaction {
            val model = event.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertEvent(entity)
            logEntity(EntityTypes.EVENT, entity.id, SyncOperation.CREATE, entity, stamp.version)
            model
        }
    }

    override fun observeActiveAlerts(): Flow<List<Alert>> = dao.observeActiveAlerts().map { it.map(AlertEntity::toDomain) }

    override fun observeActiveAlertCount(): Flow<Int> = dao.observeActiveAlertCount()

    override suspend fun recordAlert(alert: Alert): AppResult<Alert> = appResultOf {
        writer.transaction {
            val model = alert.copy(createdAt = now, updatedAt = now)
            val stamp = stamp()
            val entity = model.toEntity(stamp)
            dao.insertAlert(entity)
            logEntity(EntityTypes.ALERT, entity.id, SyncOperation.CREATE, entity, stamp.version)
            model
        }
    }

    override suspend fun setAlertStatus(id: String, status: AlertStatus): AppResult<Unit> = appResultOf {
        writer.transaction {
            val stamp = stamp()
            val resolvedAt = if (status == AlertStatus.ACTIVE) null else now
            dao.setAlertStatus(id, status, resolvedAt, now, stamp.version, deviceId)
            val updated = dao.getAlert(id)
            if (updated != null) logEntity(EntityTypes.ALERT, id, SyncOperation.UPDATE, updated, stamp.version)
        }
    }
}

@Singleton
class DashboardRepositoryImpl @Inject constructor(
    private val dao: DashboardDao,
    private val eventDao: EventDao,
    private val economicsDao: EconomicsDao,
) : DashboardRepository {

    override fun observeLifeStatusCounts(): Flow<Map<LifeStatus, Int>> =
        dao.observeLifeStatusCounts().map { rows -> rows.associate { it.lifeStatus to it.count } }

    override fun observeCategoryCounts(): Flow<Map<AnimalCategory, Int>> =
        dao.observeCategoryCounts().map { rows -> rows.associate { it.category to it.count } }

    override fun observeAliveCount(): Flow<Int> = dao.observeAliveCount()

    override fun observeLotCount(): Flow<Int> = dao.observeLotCount()

    override fun observeActiveAlertCount(): Flow<Int> = eventDao.observeActiveAlertCount()

    override fun observeIncome(from: LocalDate, to: LocalDate): Flow<Double> = economicsDao.observeTotal(TransactionType.INCOME, from, to)

    override fun observeExpenses(from: LocalDate, to: LocalDate): Flow<Double> = economicsDao.observeTotal(TransactionType.EXPENSE, from, to)
}