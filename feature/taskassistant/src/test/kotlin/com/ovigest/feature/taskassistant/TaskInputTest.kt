package com.ovigest.feature.taskassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Validation pure des saisies (pattern NF-1 : coût fini, jamais NaN/infini). */
class TaskInputTest {

    @Test fun cost_blank_isNull() {
        assertNull(TaskInput.parseCost(""))
        assertNull(TaskInput.parseCost("   "))
    }

    @Test fun cost_commaDecimal_isAccepted() {
        assertEquals(12.5, TaskInput.parseCost("12,5")!!, 0.0)
        assertEquals(12.5, TaskInput.parseCost(" 12.5 ")!!, 0.0)
    }

    @Test fun cost_zero_isValid_negative_isRejected() {
        assertEquals(0.0, TaskInput.parseCost("0")!!, 0.0)
        assertNull(TaskInput.parseCost("-3"))
    }

    @Test fun cost_nonFinite_orGarbage_isRejected() {
        assertNull(TaskInput.parseCost("NaN"))
        assertNull(TaskInput.parseCost("Infinity"))
        assertNull(TaskInput.parseCost("1e999"))
        assertNull(TaskInput.parseCost("abc"))
    }

    @Test fun names_andTitles_areTrimmed_andBounded() {
        assertEquals("Ali", TaskInput.workerName("  Ali  "))
        assertNull(TaskInput.workerName("   "))
        assertNull(TaskInput.workerName("x".repeat(81)))
        assertEquals("Titre", TaskInput.templateTitle(" Titre "))
        assertNull(TaskInput.templateTitle("x".repeat(121)))
    }

    @Test fun expenseLabel_requiredWhenRecording() {
        assertNull(TaskInput.expenseLabel("   "))
        assertEquals("Vaccins", TaskInput.expenseLabel(" Vaccins "))
        assertNull(TaskInput.expenseLabel("x".repeat(121)))
    }

    @Test fun optionalFields_blankToNull() {
        assertNull(TaskInput.phone("  "))
        assertEquals("0600000000", TaskInput.phone(" 0600000000 "))
        assertNull(TaskInput.notes("   "))
        assertEquals("RAS", TaskInput.notes(" RAS  "))
    }
}