package com.ovigest.core.decision

import com.ovigest.core.domain.model.TaskDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** LOT COPILOT TRANSVERSAL — contrat du catalogue public (miroir TaskCatalog). */
class ActionCatalogTest {

    @Test
    fun catalogKeysMatchHistoricalMapping() {
        assertEquals("growth_weigh", ActionCatalog.catalogKeyFor(ActionKind.WEIGHING_STALE))
        assertEquals("growth_weigh", ActionCatalog.catalogKeyFor(ActionKind.DATA_WEIGHING))
        assertEquals("repro_bcs", ActionCatalog.catalogKeyFor(ActionKind.BCS_SCORING_DUE))
        assertEquals("health_vaccine", ActionCatalog.catalogKeyFor(ActionKind.VACCINE_OVERDUE))
        assertEquals("health_vaccine", ActionCatalog.catalogKeyFor(ActionKind.PRE_LAMBING_VACCINE))
        assertEquals("health_deworm", ActionCatalog.catalogKeyFor(ActionKind.PARASITE_CLUSTER))
        assertEquals("nutrition_stock", ActionCatalog.catalogKeyFor(ActionKind.STOCK_ORDER))
        assertEquals("nutrition_ration", ActionCatalog.catalogKeyFor(ActionKind.RATION_COST_SWAP))
        assertEquals("lambing_prep", ActionCatalog.catalogKeyFor(ActionKind.KINDLING_SOON))
        assertEquals("health_withdrawal_end", ActionCatalog.catalogKeyFor(ActionKind.WITHDRAWAL_ACTIVE))
        assertEquals("health_quarantine_release", ActionCatalog.catalogKeyFor(ActionKind.QUARANTINE_OVERDUE))
        assertEquals("economics_review", ActionCatalog.catalogKeyFor(ActionKind.MARGIN_REVIEW))
        assertEquals("infra_clean", ActionCatalog.catalogKeyFor(ActionKind.STORAGE_CHECK))
        assertNull(ActionCatalog.catalogKeyFor(ActionKind.CULL_REVIEW))
        assertNull(ActionCatalog.catalogKeyFor(ActionKind.HEAT_STRESS_PREP))
    }

    @Test
    fun catalogDomainsMatchTaskCatalog() {
        assertEquals(TaskDomain.GROWTH, ActionCatalog.catalogDomainFor("growth_weigh"))
        assertEquals(TaskDomain.REPRODUCTION, ActionCatalog.catalogDomainFor("lambing_prep"))
        assertEquals(TaskDomain.HEALTH, ActionCatalog.catalogDomainFor("health_vaccine"))
        assertEquals(TaskDomain.NUTRITION, ActionCatalog.catalogDomainFor("nutrition_stock"))
        assertEquals(TaskDomain.ECONOMICS, ActionCatalog.catalogDomainFor("economics_review"))
        assertEquals(TaskDomain.INFRASTRUCTURE, ActionCatalog.catalogDomainFor("infra_clean"))
    }

    @Test
    fun catalogMinutesMatchTaskCatalog() {
        assertEquals(60, ActionCatalog.catalogMinutesFor("health_vaccine"))
        assertEquals(45, ActionCatalog.catalogMinutesFor("health_deworm"))
        assertEquals(30, ActionCatalog.catalogMinutesFor("nutrition_stock"))
        assertEquals(25, ActionCatalog.catalogMinutesFor("nutrition_ration"))
        assertEquals(40, ActionCatalog.catalogMinutesFor("repro_bcs"))
        assertEquals(90, ActionCatalog.catalogMinutesFor("lambing_prep"))
        assertEquals(60, ActionCatalog.catalogMinutesFor("growth_weigh"))
        assertEquals(30, ActionCatalog.catalogMinutesFor("economics_review"))
        assertEquals(90, ActionCatalog.catalogMinutesFor("infra_clean"))
    }

    @Test
    fun everyActionKindHasPositiveEstimatedDuration() {
        ActionKind.entries.forEach { kind ->
            assertTrue("durée positive pour $kind", ActionCatalog.estimatedMinutesFor(kind) > 0)
        }
    }

    @Test
    fun coveredKindsUseCatalogMinutes() {
        assertEquals(
            ActionCatalog.catalogMinutesFor("health_vaccine"),
            ActionCatalog.estimatedMinutesFor(ActionKind.VACCINE_DUE),
        )
        assertNotNull(ActionCatalog.catalogMinutesFor("growth_weigh"))
    }
}