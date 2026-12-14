package com.ovigest.core.zootech

import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.TransactionType
import java.time.LocalDate

/**
 * LOT C5 — flux cumulés par partenaire économique (CALCULÉS, historique complet).
 *
 * Source UNIQUE partagée par feature:economics (EconomicsAnalytics.partnerLedgers délègue ici)
 * et feature:communication (fiche interlocuteur liée) : aucune duplication du calcul.
 *
 * Garanties d'honnêteté (alignées sur EconomicsMetrics) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - mesure des FLUX (recettes/dépenses), pas des créances : aucun « solde dû » inventé ;
 * - un net négatif est un résultat VALIDE ;
 * - aucune transaction → compte 0, dernière date null (« — » à l'affichage).
 * Devise agnostique : les montants restent dans la devise de chaque transaction
 * (l'UI affiche la devise active des réglages, convention du module Économie).
 */
data class PartnerFlow(
    val partnerId: String,
    val income: Double,
    val expenses: Double,
    val net: Double,
    val transactionCount: Int,
    val lastTransactionDate: LocalDate?,
)

object PartnerFlows {

    /** Flux d'UN partenaire (transactions actives qui le référencent). */
    fun forPartner(partnerId: String, transactions: List<FinancialTransaction>): PartnerFlow =
        flowOf(partnerId, transactions.filter { it.deletedAt == null && it.partnerId == partnerId })

    /**
     * Flux par partenaire. Ordre de [partners] CONSERVÉ (comportement historique de
     * EconomicsAnalytics.partnerLedgers) ; partenaires supprimés logiquement exclus.
     */
    fun summarize(partners: List<Partner>, transactions: List<FinancialTransaction>): List<PartnerFlow> {
        val byPartner = transactions
            .filter { it.deletedAt == null && it.partnerId != null }
            .groupBy { it.partnerId!! }
        return partners.filter { it.deletedAt == null }.map { partner ->
            flowOf(partner.id, byPartner[partner.id].orEmpty())
        }
    }

    private fun flowOf(partnerId: String, list: List<FinancialTransaction>): PartnerFlow {
        val income = list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expenses = list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        return PartnerFlow(
            partnerId = partnerId,
            income = income,
            expenses = expenses,
            net = income - expenses,
            transactionCount = list.size,
            lastTransactionDate = list.maxOfOrNull { it.transactionDate },
        )
    }
}