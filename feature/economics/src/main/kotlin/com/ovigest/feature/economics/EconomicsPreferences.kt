package com.ovigest.feature.economics

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.ovigest.core.common.id.newUuid
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Vente attendue (planification, PAS une recette : aucune transaction n'est créée). */
@Serializable
data class ExpectedSaleEntry(
    val id: String,
    val dateIso: String,
    val label: String,
    val amount: Double,
)

/** Prix marché relevé (carnet personnel — conseil sourcé econ_price_record). */
@Serializable
data class MarketPriceEntry(
    val id: String,
    val dateIso: String,
    val product: String,
    val unit: String,
    val price: Double,
)

/**
 * LOT E7 — taux de change SAISI par l'éleveur : 1 unité de la devise CLÉ de la map
 * [EconomicsPlanningSnapshot.fxRates] = [rate] unités de la devise active des Réglages,
 * relevé le [dateIso]. Fait daté local (aucune cotation téléchargée, aucune écriture
 * comptable) ; résolu défensivement côté moteur (CurrencyIntegrity.parseRates).
 */
@Serializable
data class FxRateEntry(
    val rate: Double,
    val dateIso: String,
)

/**
 * LOT E6 — règlement enregistré sur un suivi (fait saisi : date ≤ aujourd'hui, montant > 0).
 * Artefact LOCAL de suivi : aucune transaction métier n'est créée (la vente/achat d'origine
 * reste l'unique écriture comptable, l'encaissement est suivi ici sans double comptage).
 */
@Serializable
data class SettlementPaymentEntry(
    val id: String,
    val dateIso: String,
    val amount: Double,
    val method: String? = null,
    val note: String? = null,
)

/**
 * LOT E6 — suivi de règlement attendu (créance client / dette fournisseur).
 * [direction] porte un NOM d'enum SettlementDirection, résolu défensivement côté moteur
 * (une valeur inconnue d'une version future est ignorée, jamais crash — pattern budgets).
 * [transactionId] : liaison OPTIONNELLE à une transaction existante (lecture seule, la
 * transaction n'est jamais modifiée) ; au plus UN suivi par transaction (garde atomique).
 */
@Serializable
data class SettlementEntry(
    val id: String,
    val direction: String,
    val partnerId: String,
    val transactionId: String? = null,
    val label: String,
    val totalAmount: Double,
    val dueDateIso: String,
    val createdDateIso: String? = null,
    val notes: String? = null,
    val payments: List<SettlementPaymentEntry> = emptyList(),
)

/** Résultat d'une écriture de suivi (garde-fous ATOMIQUES dans la transaction DataStore). */
enum class SettlementWriteResult { OK, NOT_FOUND, LIMIT, EXCEEDS, EXISTS, TOTAL_BELOW_PAID }

/**
 * Instantané de planification. [budgetsByCategory] : nom d'enum TransactionCategory →
 * enveloppe mensuelle. Les noms sont résolus défensivement côté ViewModel (une catégorie
 * inconnue d'une version future est ignorée, jamais crash).
 * E6 : [settlements] = suivis de règlements (créances/dettes), même contrat local.
 * E7 : [fxRates] = taux de change saisis (code devise → taux vers la devise active) ;
 * [showConvertedTotals] = affichage des totaux convertis (ESTIMATION) dans la Synthèse.
 * Champs ADDITIFS à défaut neutre : un fichier d'une version antérieure reste lisible
 * (ignoreUnknownKeys + défauts), aucun artefact historique n'est perdu.
 */
@Serializable
data class EconomicsPlanningSnapshot(
    val budgetsByCategory: Map<String, Double> = emptyMap(),
    val expectedSales: List<ExpectedSaleEntry> = emptyList(),
    val prices: List<MarketPriceEntry> = emptyList(),
    val cashOnHand: Double? = null,
    val settlements: List<SettlementEntry> = emptyList(),
    val fxRates: Map<String, FxRateEntry> = emptyMap(),
    val showConvertedTotals: Boolean = false,
)

/**
 * Préférences PROPRES au module Économie (fichier DataStore dédié « economics_prefs »).
 * Précédent exact : AdvicePreferences (core/advice). Un seul clé JSON = éditions atomiques.
 * Listes bornées (anti-gonflement du fichier). Aucune identité d'appareil, aucun montant
 * de transaction réelle : uniquement des artefacts de PLANIFICATION saisis par l'éleveur.
 *
 * E6 : les suivis de règlements sont bornés par REJET explicite (jamais de suppression
 * silencieuse d'une créance ancienne, contrairement aux ventes attendues/prix qui sont
 * des relevés remplaçables) : la limite est remontée à l'éleveur via une clé d'erreur.
 *
 * E7 : les taux de change suivent le contrat des enveloppes (upsert simple, validation
 * côté ViewModel — pattern setBudget) ; un taux null ou ≤ 0 retire l'entrée. Ils ne
 * créent ni ne modifient AUCUNE transaction : la conversion reste une estimation locale.
 */
@Singleton
class EconomicsPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val ds = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("economics_prefs") },
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val snapshot: Flow<EconomicsPlanningSnapshot> = ds.data.map { prefs ->
        prefs[KEY]?.let { raw ->
            runCatching { json.decodeFromString(EconomicsPlanningSnapshot.serializer(), raw) }
                .getOrDefault(EconomicsPlanningSnapshot())
        } ?: EconomicsPlanningSnapshot()
    }

    /** amount null ou ≤ 0 = retrait de l'enveloppe. */
    suspend fun setBudget(categoryName: String, amount: Double?) = edit { s ->
        val budgets = s.budgetsByCategory.toMutableMap()
        if (amount == null || amount <= 0.0) budgets.remove(categoryName) else budgets[categoryName] = amount
        s.copy(budgetsByCategory = budgets)
    }

    suspend fun setCashOnHand(amount: Double?) = edit { it.copy(cashOnHand = amount) }

    suspend fun addExpectedSale(dateIso: String, label: String, amount: Double) = edit { s ->
        s.copy(
            expectedSales = (s.expectedSales + ExpectedSaleEntry(newUuid(), dateIso, label, amount))
                .takeLast(MAX_SALES),
        )
    }

    suspend fun deleteExpectedSale(id: String) = edit { s ->
        s.copy(expectedSales = s.expectedSales.filterNot { it.id == id })
    }

    suspend fun addPrice(dateIso: String, product: String, unit: String, price: Double) = edit { s ->
        s.copy(
            prices = (s.prices + MarketPriceEntry(newUuid(), dateIso, product, unit, price))
                .takeLast(MAX_PRICES),
        )
    }

    suspend fun deletePrice(id: String) = edit { s ->
        s.copy(prices = s.prices.filterNot { it.id == id })
    }

    // ==================== E6 : suivis de règlements (créances / dettes) ====================

    /** Ajout gardé : limite de suivis, unicité de la liaison transaction (atomique). */
    suspend fun addSettlement(entry: SettlementEntry): SettlementWriteResult = editWithResult { s ->
        when {
            s.settlements.size >= MAX_SETTLEMENTS -> s to SettlementWriteResult.LIMIT
            entry.transactionId != null && s.settlements.any { it.transactionId == entry.transactionId } ->
                s to SettlementWriteResult.EXISTS
            s.settlements.any { it.id == entry.id } -> s to SettlementWriteResult.OK
            else -> s.copy(settlements = s.settlements + entry) to SettlementWriteResult.OK
        }
    }

    /** Édition gardée : le nouveau total ne peut pas descendre sous les règlements enregistrés. */
    suspend fun updateSettlement(entry: SettlementEntry): SettlementWriteResult = editWithResult { s ->
        val current = s.settlements.firstOrNull { it.id == entry.id }
        when {
            current == null -> s to SettlementWriteResult.NOT_FOUND
            entry.totalAmount + EconomicsSettlements.EPS < current.payments.sumOf { it.amount } ->
                s to SettlementWriteResult.TOTAL_BELOW_PAID
            else -> s.copy(
                settlements = s.settlements.map { if (it.id == entry.id) entry.copy(payments = current.payments) else it },
            ) to SettlementWriteResult.OK
        }
    }

    /** Retrait du suivi UNIQUEMENT : la transaction liée n'est jamais touchée. */
    suspend fun deleteSettlement(id: String) = edit { s ->
        s.copy(settlements = s.settlements.filterNot { it.id == id })
    }

    /** Règlement gardé : existence, limite par suivi, montant ≤ restant dû (atomique). */
    suspend fun addPayment(settlementId: String, payment: SettlementPaymentEntry): SettlementWriteResult =
        editWithResult { s ->
            val current = s.settlements.firstOrNull { it.id == settlementId }
            when {
                current == null -> s to SettlementWriteResult.NOT_FOUND
                current.payments.size >= MAX_PAYMENTS -> s to SettlementWriteResult.LIMIT
                current.payments.any { it.id == payment.id } -> s to SettlementWriteResult.OK
                payment.amount > current.totalAmount - current.payments.sumOf { it.amount } + EconomicsSettlements.EPS ->
                    s to SettlementWriteResult.EXCEEDS
                else -> s.copy(
                    settlements = s.settlements.map {
                        if (it.id == settlementId) it.copy(payments = it.payments + payment) else it
                    },
                ) to SettlementWriteResult.OK
            }
        }

    suspend fun deletePayment(settlementId: String, paymentId: String) = edit { s ->
        s.copy(
            settlements = s.settlements.map { entry ->
                if (entry.id == settlementId) entry.copy(payments = entry.payments.filterNot { it.id == paymentId }) else entry
            },
        )
    }

    // ==================== E7 : taux de change saisis & affichage converti ====================

    /**
     * Upsert d'un taux (1 unité de [currency] = [rate] unités de la devise active).
     * rate null, non fini ou ≤ 0 = retrait de l'entrée (pattern setBudget). La validation
     * métier (devise supportée, date non future) est faite côté ViewModel.
     */
    suspend fun setFxRate(currency: String, rate: Double?, dateIso: String) = edit { s ->
        val rates = s.fxRates.toMutableMap()
        if (rate == null || !rate.isFinite() || rate <= 0.0) rates.remove(currency)
        else rates[currency] = FxRateEntry(rate, dateIso)
        s.copy(fxRates = rates)
    }

    /** Retrait du taux saisi pour [currency] (aucune transaction touchée). */
    suspend fun removeFxRate(currency: String) = edit { s ->
        s.copy(fxRates = s.fxRates - currency)
    }

    /** Préférence d'affichage des totaux convertis (estimation) dans la Synthèse. */
    suspend fun setShowConvertedTotals(enabled: Boolean) = edit { s ->
        s.copy(showConvertedTotals = enabled)
    }

    private suspend fun edit(transform: (EconomicsPlanningSnapshot) -> EconomicsPlanningSnapshot) {
        editWithResult { s -> transform(s) to Unit }
    }

    /** Édition atomique avec résultat (les garde-fous sont évalués DANS la transaction). */
    private suspend fun <T> editWithResult(
        transform: (EconomicsPlanningSnapshot) -> Pair<EconomicsPlanningSnapshot, T>,
    ): T {
        var result: T? = null
        ds.edit { prefs ->
            val current = prefs[KEY]
                ?.let { runCatching { json.decodeFromString(EconomicsPlanningSnapshot.serializer(), it) }.getOrNull() }
                ?: EconomicsPlanningSnapshot()
            val (next, outcome) = transform(current)
            prefs[KEY] = json.encodeToString(EconomicsPlanningSnapshot.serializer(), next)
            result = outcome
        }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private companion object {
        val KEY = stringPreferencesKey("planning")
        const val MAX_SALES = 100
        const val MAX_PRICES = 240
        const val MAX_SETTLEMENTS = 200
        const val MAX_PAYMENTS = 60
    }
}