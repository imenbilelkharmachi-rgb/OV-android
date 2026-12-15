package com.ovigest.feature.economics

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT E6 — suivi des RÈGLEMENTS attendus (créances clients / dettes fournisseurs).
 *
 * Complète le ledger de flux (EconomicsAnalytics / PartnerFlows) qui, lui, mesure des
 * recettes/dépenses enregistrées : ici on suit ce qui RESTE À ENCAISSER / À PAYER sur une
 * vente ou un achat (souvent à crédit en élevage ovin : solde Aïd, avance chez le chevillard,
 * achat d'aliment à échéance — conseil sourcé econ_payment_terms du module Conseils).
 *
 * Garanties d'honnêteté (alignées sur core/zootech et EconomicsPlanning) :
 * - artefacts de SUIVI locaux au module (DataStore « economics_prefs », pattern E3/E4) :
 *   aucune transaction métier n'est créée ni modifiée, aucune migration Room, aucun core touché ;
 * - un règlement est un FAIT saisi (date ≤ aujourd'hui, montant > 0, ≤ restant dû) ;
 * - restant = total − Σ règlements (borné à 0 défensivement si un fichier futur corrompu
 *   contenait des règlements excédentaires : jamais de restant négatif affiché) ;
 * - un solde négatif d'exposition (dettes > créances) est un résultat VALIDE ;
 * - les KPI portent sur TOUT le suivi ; les filtres ne s'appliquent qu'à la liste (pattern E5).
 *
 * Moteur PUR (testé JVM, pattern EconomicsAnalytics / EconomicsPlanning).
 */

/** Sens d'un suivi : RECEIVABLE = un tiers nous doit ; PAYABLE = nous devons à un tiers. */
enum class SettlementDirection { RECEIVABLE, PAYABLE }

/** Statut calculé. L'ordre des constantes est l'ordre d'affichage (retards d'abord). */
enum class SettlementStatus { OVERDUE, DUE_SOON, OPEN, SETTLED }

/** Tranches de la balance âgée, par jours de retard (encours uniquement). */
enum class AgingBucket { NOT_DUE, DAYS_1_30, DAYS_31_60, DAYS_61_90, OVER_90 }

/** Règlement enregistré (fait saisi par l'éleveur). */
data class SettlementPaymentUi(
    val id: String,
    val date: LocalDate,
    val amount: Double,
    val method: String?,
    val note: String?,
)

/** Suivi évalué (entrée persistée parsée + indicateurs calculés). */
data class SettlementRow(
    val id: String,
    val direction: SettlementDirection,
    val partnerId: String,
    val transactionId: String?,
    val label: String,
    val totalAmount: Double,
    val dueDate: LocalDate,
    val createdDate: LocalDate?,
    val notes: String?,
    val payments: List<SettlementPaymentUi>,
    val paidAmount: Double,
    val remainingAmount: Double,
    val status: SettlementStatus,
    /** Jours de retard (> 0) ; null si non échu ou réglé. */
    val daysOverdue: Long?,
    /** Jours avant échéance (≥ 0) ; null si échu ou réglé. */
    val daysUntilDue: Long?,
)

/** Ligne de balance âgée : encours restants par tranche de retard. */
data class AgingRow(
    val bucket: AgingBucket,
    val receivable: Double,
    val payable: Double,
    val count: Int,
)

/** Encours par partenaire (créances − dettes). net < 0 = nous devons plus qu'on nous doit. */
data class PartnerSettlementBalance(
    val partnerId: String,
    val receivable: Double,
    val payable: Double,
    val net: Double,
    val overdueCount: Int,
)

/** Synthèse du suivi (tout le périmètre, jamais la liste filtrée). */
data class SettlementSummary(
    val receivableOutstanding: Double,
    val payableOutstanding: Double,
    val netExposure: Double,
    val overdueReceivable: Double,
    val overduePayable: Double,
    val dueSoonReceivable: Double,
    val dueSoonPayable: Double,
    val openCount: Int,
    val overdueCount: Int,
    val settledCount: Int,
    val aging: List<AgingRow>,
    val partnerBalances: List<PartnerSettlementBalance>,
)

/** Filtres combinables de la LISTE (null/vide = ignoré) — pattern EconomicsFilter. */
data class SettlementFilter(
    val direction: SettlementDirection? = null,
    val status: SettlementStatus? = null,
    val partnerId: String? = null,
    val query: String = "",
) {
    val isActive: Boolean
        get() = direction != null || status != null || partnerId != null || query.isNotBlank()
}

internal object EconomicsSettlements {

    /** Fenêtre « à échoir » (jours, aujourd'hui inclus) — alignée sur les horizons du module. */
    const val DUE_SOON_DAYS = 30L

    /** Tolérance de comparaison monétaire (évite les faux « dépassement » sur flottants). */
    const val EPS = 1e-9

    /**
     * Parse défensif des entrées persistées → lignes évaluées et triées.
     * Une entrée invalide (sens inconnu d'une version future, date illisible, montant non
     * fini ou ≤ 0, partenaire/libellé vide) est IGNORÉE, jamais crash (pattern budgets E3).
     * Règlements invalides ignorés individuellement ; total réglé borné au total dû.
     * Tri : retards d'abord, puis échéance croissante, puis libellé/id (stable).
     */
    fun rows(entries: List<SettlementEntry>, today: LocalDate): List<SettlementRow> =
        entries.mapNotNull { entry -> parse(entry, today) }
            .sortedWith(
                compareBy<SettlementRow> { it.status.ordinal }
                    .thenBy { it.dueDate }
                    .thenBy { it.label }
                    .thenBy { it.id },
            )

    private fun parse(entry: SettlementEntry, today: LocalDate): SettlementRow? {
        val direction = runCatching { SettlementDirection.valueOf(entry.direction) }.getOrNull() ?: return null
        if (entry.partnerId.isBlank() || entry.label.isBlank()) return null
        val total = entry.totalAmount.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val dueDate = runCatching { LocalDate.parse(entry.dueDateIso) }.getOrNull() ?: return null
        val createdDate = entry.createdDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val payments = entry.payments.mapNotNull { p ->
            val date = runCatching { LocalDate.parse(p.dateIso) }.getOrNull() ?: return@mapNotNull null
            val amount = p.amount.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
            SettlementPaymentUi(p.id, date, amount, p.method?.trim()?.ifBlank { null }, p.note?.trim()?.ifBlank { null })
        }.sortedWith(compareBy({ it.date }, { it.id }))
        val paid = payments.sumOf { it.amount }.coerceAtMost(total)
        val remaining = (total - paid).coerceAtLeast(0.0)
        val settled = remaining <= EPS
        val overdue = !settled && dueDate.isBefore(today)
        val daysUntil = if (!settled && !overdue) ChronoUnit.DAYS.between(today, dueDate) else null
        val status = when {
            settled -> SettlementStatus.SETTLED
            overdue -> SettlementStatus.OVERDUE
            daysUntil != null && daysUntil <= DUE_SOON_DAYS -> SettlementStatus.DUE_SOON
            else -> SettlementStatus.OPEN
        }
        return SettlementRow(
            id = entry.id,
            direction = direction,
            partnerId = entry.partnerId,
            transactionId = entry.transactionId?.trim()?.ifBlank { null },
            label = entry.label.trim(),
            totalAmount = total,
            dueDate = dueDate,
            createdDate = createdDate,
            notes = entry.notes?.trim()?.ifBlank { null },
            payments = payments,
            paidAmount = paid,
            remainingAmount = remaining,
            status = status,
            daysOverdue = if (overdue) ChronoUnit.DAYS.between(dueDate, today) else null,
            daysUntilDue = daysUntil,
        )
    }

    /** Tranche d'âge d'un encours (null = pas de retard). */
    fun bucketFor(daysOverdue: Long?): AgingBucket = when {
        daysOverdue == null || daysOverdue <= 0L -> AgingBucket.NOT_DUE
        daysOverdue <= 30L -> AgingBucket.DAYS_1_30
        daysOverdue <= 60L -> AgingBucket.DAYS_31_60
        daysOverdue <= 90L -> AgingBucket.DAYS_61_90
        else -> AgingBucket.OVER_90
    }

    /**
     * Synthèse sur TOUT le suivi. Les encours (balance âgée, soldes partenaires) excluent
     * les suivis réglés ; un net négatif est un résultat valide. Soldes partenaires triés
     * par exposition totale décroissante (créances + dettes), puis id (stable).
     */
    fun summarize(rows: List<SettlementRow>): SettlementSummary {
        val outstanding = rows.filter { it.remainingAmount > EPS }
        fun sum(direction: SettlementDirection, status: SettlementStatus? = null): Double =
            outstanding.filter { it.direction == direction && (status == null || it.status == status) }
                .sumOf { it.remainingAmount }
        val receivable = sum(SettlementDirection.RECEIVABLE)
        val payable = sum(SettlementDirection.PAYABLE)
        val aging = AgingBucket.entries.map { bucket ->
            val inBucket = outstanding.filter { bucketFor(it.daysOverdue) == bucket }
            AgingRow(
                bucket = bucket,
                receivable = inBucket.filter { it.direction == SettlementDirection.RECEIVABLE }.sumOf { it.remainingAmount },
                payable = inBucket.filter { it.direction == SettlementDirection.PAYABLE }.sumOf { it.remainingAmount },
                count = inBucket.size,
            )
        }
        val balances = outstanding.groupBy { it.partnerId }.map { (partnerId, list) ->
            val rec = list.filter { it.direction == SettlementDirection.RECEIVABLE }.sumOf { it.remainingAmount }
            val pay = list.filter { it.direction == SettlementDirection.PAYABLE }.sumOf { it.remainingAmount }
            PartnerSettlementBalance(
                partnerId = partnerId,
                receivable = rec,
                payable = pay,
                net = rec - pay,
                overdueCount = list.count { it.status == SettlementStatus.OVERDUE },
            )
        }.sortedWith(compareByDescending<PartnerSettlementBalance> { it.receivable + it.payable }.thenBy { it.partnerId })
        return SettlementSummary(
            receivableOutstanding = receivable,
            payableOutstanding = payable,
            netExposure = receivable - payable,
            overdueReceivable = sum(SettlementDirection.RECEIVABLE, SettlementStatus.OVERDUE),
            overduePayable = sum(SettlementDirection.PAYABLE, SettlementStatus.OVERDUE),
            dueSoonReceivable = sum(SettlementDirection.RECEIVABLE, SettlementStatus.DUE_SOON),
            dueSoonPayable = sum(SettlementDirection.PAYABLE, SettlementStatus.DUE_SOON),
            openCount = rows.count { it.status != SettlementStatus.SETTLED },
            overdueCount = rows.count { it.status == SettlementStatus.OVERDUE },
            settledCount = rows.count { it.status == SettlementStatus.SETTLED },
            aging = aging,
            partnerBalances = balances,
        )
    }

    /**
     * Flux attendus pour la projection de trésorerie (E3) : restant dû de chaque suivi NON
     * réglé, à sa date d'échéance ; créance = entrée (+), dette = sortie (−). Le calage des
     * échéances passées sur le premier mois projeté est fait par EconomicsPlanning.
     */
    fun scheduledFlows(rows: List<SettlementRow>): List<Pair<LocalDate, Double>> =
        rows.filter { it.remainingAmount > EPS }
            .map { it.dueDate to if (it.direction == SettlementDirection.RECEIVABLE) it.remainingAmount else -it.remainingAmount }

    /** Filtrage PUR de la liste (les KPI restent sur tout le suivi). */
    fun apply(rows: List<SettlementRow>, filter: SettlementFilter): List<SettlementRow> {
        val q = filter.query.trim()
        return rows.filter { row ->
            (filter.direction == null || row.direction == filter.direction) &&
                (filter.status == null || row.status == filter.status) &&
                (filter.partnerId == null || row.partnerId == filter.partnerId) &&
                (q.isEmpty() ||
                    row.label.contains(q, ignoreCase = true) ||
                    row.notes?.contains(q, ignoreCase = true) == true)
        }
    }

    /**
     * Validation PURE d'un règlement (clés d'erreur traduisibles, pattern ContactRules).
     * null = valide. Un règlement est un fait : date ≤ aujourd'hui, montant fini > 0 et
     * ≤ restant dû ; un suivi déjà réglé n'accepte plus de règlement.
     */
    fun validatePayment(amountText: String, remaining: Double, date: LocalDate, today: LocalDate): String? {
        if (remaining <= EPS) return "economics_error_already_settled"
        val amount = EconomicsPlanning.parsePositive(amountText) ?: return "economics_error_amount"
        if (date.isAfter(today)) return "economics_error_payment_future"
        if (amount > remaining + EPS) return "economics_error_payment_exceeds"
        return null
    }
}