package com.ovigest.core.zootech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneticsMetricsTest {

    private fun node(id: String, sire: String? = null, dam: String? = null) = PedigreeAnimal(id, sire, dam)

    @Test
    fun founder_inbreedingZero() {
        val pedigree = mapOf("A" to node("A"))
        val result = GeneticsMetrics.inbreedingCoefficient("A", pedigree)
        assertTrue(result is ZootechResult.Calculated)
        assertEquals(0.0, (result as ZootechResult.Calculated).value, 1e-9)
    }

    @Test
    fun unknownAnimal_insufficient() {
        assertEquals(
            ZootechResult.Undefined(UndefinedReason.INSUFFICIENT_DATA),
            GeneticsMetrics.inbreedingCoefficient("X", mapOf("A" to node("A"))),
        )
    }

    @Test
    fun fullSibMating_offspringQuarter() {
        val pedigree = mapOf(
            "S" to node("S"), "D" to node("D"),
            "A" to node("A", "S", "D"),
            "B" to node("B", "S", "D"),
            "X" to node("X", "A", "B"),
        )
        assertEquals(0.25, (GeneticsMetrics.inbreedingCoefficient("X", pedigree) as ZootechResult.Calculated).value, 1e-9)
    }

    @Test
    fun parentOffspringMating_offspringQuarter() {
        val pedigree = mapOf(
            "S" to node("S"), "D" to node("D"),
            "A" to node("A", "S", "D"),
            "X" to node("X", "S", "A"),
        )
        assertEquals(0.25, (GeneticsMetrics.inbreedingCoefficient("X", pedigree) as ZootechResult.Calculated).value, 1e-9)
    }

    @Test
    fun halfSibMating_offspringEighth() {
        val pedigree = mapOf(
            "S" to node("S"), "D1" to node("D1"), "D2" to node("D2"),
            "A" to node("A", "S", "D1"),
            "B" to node("B", "S", "D2"),
            "X" to node("X", "A", "B"),
        )
        assertEquals(0.125, (GeneticsMetrics.inbreedingCoefficient("X", pedigree) as ZootechResult.Calculated).value, 1e-9)
    }

    @Test
    fun firstCousinMating_offspringSixteenth() {
        val pedigree = mapOf(
            "G1" to node("G1"), "G2" to node("G2"),
            "P1" to node("P1", "G1", "G2"),
            "P2" to node("P2", "G1", "G2"),
            "U1" to node("U1"), "U2" to node("U2"),
            "C1" to node("C1", "P1", "U1"),
            "C2" to node("C2", "P2", "U2"),
            "X" to node("X", "C1", "C2"),
        )
        assertEquals(0.0625, (GeneticsMetrics.inbreedingCoefficient("X", pedigree) as ZootechResult.Calculated).value, 1e-9)
    }

    @Test
    fun unrelatedMating_zero() {
        val pedigree = mapOf("A" to node("A"), "B" to node("B"))
        assertEquals(0.0, (GeneticsMetrics.inbreedingCoefficient("X", pedigree + ("X" to node("X", "A", "B"))) as ZootechResult.Calculated).value, 1e-9)
    }

    @Test
    fun cyclicPedigree_invalid() {
        val pedigree = mapOf(
            "A" to node("A", sire = "B"),
            "B" to node("B", sire = "A"),
        )
        assertEquals(ZootechResult.Undefined(UndefinedReason.INVALID_INPUT), GeneticsMetrics.inbreedingCoefficient("A", pedigree))
    }

    @Test
    fun risk_fullSibs_high() {
        val pedigree = mapOf(
            "S" to node("S"), "D" to node("D"),
            "A" to node("A", "S", "D"),
            "B" to node("B", "S", "D"),
        )
        val risk = GeneticsMetrics.assessMatingRisk("A", "B", pedigree)
        assertEquals(RiskLevel.HIGH, risk.level)
        assertTrue(risk.reasons.contains(RiskReason.FULL_SIBS))
        assertEquals(0.25, risk.offspringInbreedingCoefficient!!, 1e-9)
        assertTrue(risk.commonAncestors.containsAll(setOf("S", "D")))
    }

    @Test
    fun risk_halfSibs_moderate() {
        val pedigree = mapOf(
            "S" to node("S"), "D1" to node("D1"), "D2" to node("D2"),
            "A" to node("A", "S", "D1"),
            "B" to node("B", "S", "D2"),
        )
        val risk = GeneticsMetrics.assessMatingRisk("A", "B", pedigree)
        assertEquals(RiskLevel.MODERATE, risk.level)
        assertTrue(risk.reasons.contains(RiskReason.HALF_SIBS))
    }

    @Test
    fun risk_unrelated_low() {
        val pedigree = mapOf("A" to node("A"), "B" to node("B"))
        val risk = GeneticsMetrics.assessMatingRisk("A", "B", pedigree)
        assertEquals(RiskLevel.LOW, risk.level)
        assertEquals(0.0, risk.offspringInbreedingCoefficient!!, 1e-9)
    }

    @Test
    fun risk_unknownPedigree() {
        val risk = GeneticsMetrics.assessMatingRisk("A", "B", emptyMap())
        assertEquals(RiskLevel.UNKNOWN, risk.level)
        assertTrue(risk.reasons.contains(RiskReason.UNKNOWN_PEDIGREE))
    }

    /**
     * NON-RÉGRESSION (correctif A) : pedigree PARTIELLEMENT connu.
     * Avant le correctif, kinship("A","B") levait NoSuchElementException
     * (identifiant "B" absent de orderIndex) au lieu de retourner UNKNOWN.
     */
    @Test
    fun risk_partiallyKnownPedigree_unknown_noCrash() {
        val pedigree = mapOf("A" to node("A"))
        val risk = GeneticsMetrics.assessMatingRisk("A", "B", pedigree)
        assertEquals(RiskLevel.UNKNOWN, risk.level)
        assertNull(risk.offspringInbreedingCoefficient)
        assertTrue(risk.reasons.contains(RiskReason.UNKNOWN_PEDIGREE))
        assertTrue(risk.commonAncestors.isEmpty())
    }

    /**
     * NON-RÉGRESSION (correctif B) : la borne HIGH est exclusive.
     * Demi-fratrie F = 0,125 : MODERATE avec le seuil par défaut (0.125),
     * HIGH dès que le seuil configuré est strictement inférieur (0.10).
     */
    @Test
    fun risk_highThreshold_isExclusive_andConfigurable() {
        val pedigree = mapOf(
            "S" to node("S"), "D1" to node("D1"), "D2" to node("D2"),
            "A" to node("A", "S", "D1"),
            "B" to node("B", "S", "D2"),
        )
        assertEquals(RiskLevel.MODERATE, GeneticsMetrics.assessMatingRisk("A", "B", pedigree).level)
        assertEquals(
            RiskLevel.HIGH,
            GeneticsMetrics.assessMatingRisk("A", "B", pedigree, highThreshold = 0.10).level,
        )
    }
}