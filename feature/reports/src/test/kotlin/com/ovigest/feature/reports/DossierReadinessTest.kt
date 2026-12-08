package com.ovigest.feature.reports

import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Treatment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DossierReadinessTest {

    private val e = Instant.EPOCH
    private val today = LocalDate.of(2026, 11, 30)

    private fun treatment(meat: LocalDate? = null, milk: LocalDate? = null, deleted: Boolean = false) = Treatment(
        "t", "a", null, null, "X", null, null, null, today.minusDays(5), 1, 7, 3,
        meat, milk, null, null, null, e, e, if (deleted) e else null,
    )

    private fun quarantine(active: Boolean) = Quarantine(
        "q", "a", null, today.minusDays(10), today.plusDays(4), null,
        if (active) QuarantineStatus.ACTIVE else QuarantineStatus.RELEASED, null, null, e, e, null,
    )

    @Test fun noConstraint_ready() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, emptyList(), emptyList(), today)
        assertEquals(SaleStatus.READY, r.status)
        assertNull(r.meatUntil)
    }

    @Test fun withdrawal_active_inclusiveOnEndDay() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, listOf(treatment(meat = today)), emptyList(), today)
        assertEquals(SaleStatus.WITHDRAWAL, r.status)
        assertEquals(today, r.meatUntil)
    }

    @Test fun withdrawal_expired_ignored() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, listOf(treatment(meat = today.minusDays(1))), emptyList(), today)
        assertEquals(SaleStatus.READY, r.status)
    }

    @Test fun milkWithdrawal_alsoBlocks() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, listOf(treatment(milk = today.plusDays(2))), emptyList(), today)
        assertEquals(SaleStatus.WITHDRAWAL, r.status)
        assertEquals(today.plusDays(2), r.milkUntil)
    }

    @Test fun deletedTreatment_ignored() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, listOf(treatment(meat = today.plusDays(5), deleted = true)), emptyList(), today)
        assertEquals(SaleStatus.READY, r.status)
    }

    @Test fun activeQuarantine_blocks() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, emptyList(), listOf(quarantine(active = true)), today)
        assertEquals(SaleStatus.QUARANTINE, r.status)
    }

    @Test fun releasedQuarantine_ignored() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, emptyList(), listOf(quarantine(active = false)), today)
        assertEquals(SaleStatus.READY, r.status)
    }

    @Test fun withdrawal_hasPriorityOverQuarantine() {
        val r = DossierReadiness.evaluate(LifeStatus.ALIVE, listOf(treatment(meat = today)), listOf(quarantine(true)), today)
        assertEquals(SaleStatus.WITHDRAWAL, r.status)
    }

    @Test fun notAlive_overridesEverything() {
        val r = DossierReadiness.evaluate(LifeStatus.SOLD, listOf(treatment(meat = today)), listOf(quarantine(true)), today)
        assertEquals(SaleStatus.NOT_ALIVE, r.status)
    }

    @Test fun maxOfMultipleTreatments() {
        val r = DossierReadiness.evaluate(
            LifeStatus.ALIVE,
            listOf(treatment(meat = today.plusDays(1)), treatment(meat = today.plusDays(6))),
            emptyList(), today,
        )
        assertEquals(today.plusDays(6), r.meatUntil)
    }
}