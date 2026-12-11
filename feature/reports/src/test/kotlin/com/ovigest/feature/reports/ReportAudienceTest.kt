package com.ovigest.feature.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Catalogue des audiences : couverture complète, confidentialité par construction. */
class ReportAudienceTest {

    @Test fun everyType_isAllowedByAtLeastOneAudience() {
        assertTrue(ReportAudience.coversAllTypes())
    }

    @Test fun forType_returnsFirstAllowingAudience() {
        assertEquals(ReportAudience.MANAGER, ReportAudience.forType(ReportType.ECONOMICS))
        assertEquals(ReportAudience.MANAGER, ReportAudience.forType(ReportType.ZOOTECH))
        assertEquals(ReportAudience.MANAGER, ReportAudience.forType(ReportType.SANITARY_REGISTER))
        assertEquals(ReportAudience.STAFF, ReportAudience.forType(ReportType.STAFF_ACTIVITY))
        assertEquals(ReportAudience.BUYER, ReportAudience.forType(ReportType.BUYER_SHEET))
        assertEquals(ReportAudience.SUPPLIER, ReportAudience.forType(ReportType.SUPPLIER_REVIEW))
        assertEquals(ReportAudience.PUBLIC, ReportAudience.forType(ReportType.FARM_OVERVIEW))
    }

    @Test fun buyerAndPublic_neverSeeEconomics() {
        assertFalse(ReportAudience.BUYER.allows(ReportType.ECONOMICS))
        assertFalse(ReportAudience.PUBLIC.allows(ReportType.ECONOMICS))
        assertFalse(ReportAudience.BUYER.showsEconomics)
        assertFalse(ReportAudience.PUBLIC.showsEconomics)
        assertFalse(ReportAudience.BUYER.showsMedicalDetails)
        assertFalse(ReportAudience.PUBLIC.showsMedicalDetails)
    }

    @Test fun supplier_neverSeeEconomicsNorMedical() {
        assertFalse(ReportAudience.SUPPLIER.allows(ReportType.ECONOMICS))
        assertFalse(ReportAudience.SUPPLIER.showsMedicalDetails)
        assertTrue(ReportAudience.SUPPLIER.allows(ReportType.SUPPLIER_REVIEW))
        assertTrue(ReportAudience.SUPPLIER.allows(ReportType.NUTRITION))
    }

    @Test fun vetAndStaff_haveNoEconomicsTemplates() {
        assertFalse(ReportAudience.VETERINARIAN.allows(ReportType.ECONOMICS))
        assertFalse(ReportAudience.STAFF.allows(ReportType.ECONOMICS))
        assertTrue(ReportAudience.VETERINARIAN.allows(ReportType.ANIMAL_DOSSIER))
        assertTrue(ReportAudience.STAFF.allows(ReportType.STAFF_ACTIVITY))
    }

    @Test fun manager_hasFullAccess() {
        assertTrue(ReportAudience.MANAGER.showsEconomics)
        assertTrue(ReportAudience.MANAGER.showsMedicalDetails)
        assertTrue(ReportAudience.MANAGER.allows(ReportType.ECONOMICS))
        assertTrue(ReportAudience.MANAGER.allows(ReportType.SANITARY_REGISTER))
    }

    @Test fun requestScope_flags() {
        val dossier = ReportRequest(ReportType.ANIMAL_DOSSIER, ReportAudience.VETERINARIAN)
        assertTrue(dossier.needsAnimal())
        assertFalse(dossier.usesPeriod())
        val catalog = ReportRequest(ReportType.FARM_CATALOG, ReportAudience.PUBLIC)
        assertTrue(catalog.supportsLot())
        assertFalse(catalog.needsAnimal())
        val zootech = ReportRequest(ReportType.ZOOTECH, ReportAudience.MANAGER)
        assertTrue(zootech.usesPeriod())
        assertFalse(zootech.supportsLot())
    }
}