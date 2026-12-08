package com.ovigest.feature.reports

import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Treatment
import java.time.LocalDate

enum class SaleStatus { READY, WITHDRAWAL, QUARANTINE, NOT_ALIVE }

data class SaleReadiness(
    val status: SaleStatus,
    val meatUntil: LocalDate?,
    val milkUntil: LocalDate?,
)

/**
 * Aptitude à la vente d'un animal — PUR, aligné sur la requête SQL des délais actifs
 * (`withdrawalMeatUntil >= today` : le jour de fin inclus est ENCORE actif).
 * Priorité : animal non vivant > délai d'attente actif (viande OU lait) > quarantaine active.
 * Lecture seule : ne modifie JAMAIS la logique de vente du module Économie (hors périmètre).
 */
object DossierReadiness {

    fun evaluate(
        lifeStatus: LifeStatus,
        treatments: List<Treatment>,
        quarantines: List<Quarantine>,
        today: LocalDate,
    ): SaleReadiness {
        if (lifeStatus != LifeStatus.ALIVE) return SaleReadiness(SaleStatus.NOT_ALIVE, null, null)
        val active = treatments.filter { it.deletedAt == null }
        val meat = active.mapNotNull { it.withdrawalMeatUntil }.filter { !it.isBefore(today) }.maxOrNull()
        val milk = active.mapNotNull { it.withdrawalMilkUntil }.filter { !it.isBefore(today) }.maxOrNull()
        val quarantined = quarantines.any { it.deletedAt == null && it.status == QuarantineStatus.ACTIVE }
        val status = when {
            meat != null || milk != null -> SaleStatus.WITHDRAWAL
            quarantined -> SaleStatus.QUARANTINE
            else -> SaleStatus.READY
        }
        return SaleReadiness(status, meat, milk)
    }
}