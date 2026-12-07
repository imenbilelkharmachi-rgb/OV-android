package com.ovigest.feature.communication

/** Validation PURE des saisies (testée JVM). Retourne une clé d'erreur traduisible, ou null si valide. */
object ContactRules {

    fun validateName(name: String): String? = when {
        name.isBlank() -> "comm_error_contact_name"
        name.trim().length > 120 -> "comm_error_contact_name"
        else -> null
    }

    fun validateEmail(email: String): String? {
        val v = email.trim()
        if (v.isEmpty()) return null
        return if (Regex("^\\S+@\\S+\\.\\S+$").matches(v)) null else "comm_error_email"
    }

    fun validatePhone(phone: String): String? {
        val v = phone.trim()
        if (v.isEmpty()) return null
        val digits = v.count { it.isDigit() }
        val allowed = v.all { it.isDigit() || it in "+ .-()" }
        return if (allowed && digits in 6..15) null else "comm_error_phone"
    }

    fun validateSubject(subject: String): String? =
        if (subject.isBlank() || subject.trim().length > 200) "comm_error_subject" else null
}