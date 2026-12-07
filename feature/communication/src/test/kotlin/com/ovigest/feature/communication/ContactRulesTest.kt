package com.ovigest.feature.communication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactRulesTest {

    @Test fun name_required() {
        assertEquals("comm_error_contact_name", ContactRules.validateName("   "))
        assertNull(ContactRules.validateName("Dr Amine"))
    }

    @Test fun email_optionalButValidated() {
        assertNull(ContactRules.validateEmail(""))
        assertNull(ContactRules.validateEmail("vet@clinique.tn"))
        assertEquals("comm_error_email", ContactRules.validateEmail("vet@"))
    }

    @Test fun phone_optionalButValidated() {
        assertNull(ContactRules.validatePhone(""))
        assertNull(ContactRules.validatePhone("+216 71 123 456"))
        assertEquals("comm_error_phone", ContactRules.validatePhone("12"))
        assertEquals("comm_error_phone", ContactRules.validatePhone("abc123456"))
    }

    @Test fun subject_required() {
        assertEquals("comm_error_subject", ContactRules.validateSubject(""))
        assertNull(ContactRules.validateSubject("Visite sanitaire"))
    }
}