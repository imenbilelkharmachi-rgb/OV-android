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
 * Instantané de planification. [budgetsByCategory] : nom d'enum TransactionCategory →
 * enveloppe mensuelle. Les noms sont résolus défensivement côté ViewModel (une catégorie
 * inconnue d'une version future est ignorée, jamais crash).
 */
@Serializable
data class EconomicsPlanningSnapshot(
    val budgetsByCategory: Map<String, Double> = emptyMap(),
    val expectedSales: List<ExpectedSaleEntry> = emptyList(),
    val prices: List<MarketPriceEntry> = emptyList(),
    val cashOnHand: Double? = null,
)

/**
 * Préférences PROPRES au module Économie (fichier DataStore dédié « economics_prefs »).
 * Précédent exact : AdvicePreferences (core/advice). Un seul clé JSON = éditions atomiques.
 * Listes bornées (anti-gonflement du fichier). Aucune identité d'appareil, aucun montant
 * de transaction réelle : uniquement des artefacts de PLANIFICATION saisis par l'éleveur.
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

    private suspend fun edit(transform: (EconomicsPlanningSnapshot) -> EconomicsPlanningSnapshot) {
        ds.edit { prefs ->
            val current = prefs[KEY]
                ?.let { runCatching { json.decodeFromString(EconomicsPlanningSnapshot.serializer(), it) }.getOrNull() }
                ?: EconomicsPlanningSnapshot()
            prefs[KEY] = json.encodeToString(EconomicsPlanningSnapshot.serializer(), transform(current))
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("planning")
        const val MAX_SALES = 100
        const val MAX_PRICES = 240
    }
}