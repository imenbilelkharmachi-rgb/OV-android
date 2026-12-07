package com.ovigest.core.domain.model

import java.time.Instant

/** Langue explicite ; null dans les préférences = suivre la langue du système. */
enum class AppLanguage(val tag: String) {
    FRENCH("fr"), ARABIC("ar"), ENGLISH("en");
    companion object {
        fun fromTag(tag: String): AppLanguage =
            entries.firstOrNull { tag.startsWith(it.tag) } ?: FRENCH
    }
}

/** Pays d'exploitation (Afrique du Nord prioritaire) avec devise par défaut. */
enum class FarmCountry(val code: String, val defaultCurrency: String) {
    TUNISIA("TN", "TND"), ALGERIA("DZ", "DZD"), MOROCCO("MA", "MAD"), OTHER("XX", "EUR");
    companion object {
        fun fromCode(code: String?): FarmCountry = entries.firstOrNull { it.code == code } ?: TUNISIA
    }
}

data class CurrencySpec(val code: String, val symbol: String, val decimals: Int)
object CurrencyCatalog {
    val supported: List<CurrencySpec> = listOf(
        CurrencySpec("TND", "DT", 3),
        CurrencySpec("DZD", "DA", 2),
        CurrencySpec("MAD", "DH", 2),
        CurrencySpec("EUR", "€", 2),
        CurrencySpec("USD", "$", 2),
    )
    fun isSupported(code: String): Boolean = supported.any { it.code == code }
}

/** Exploitation créée à l'onboarding (stockée en préférences, pas en base métier). */
data class FarmProfile(
    val name: String,
    val ownerName: String?,
    val country: FarmCountry,
    val createdAt: Instant,
)

data class AppPreferences(
    val language: AppLanguage? = null,
    val currencyCode: String = "TND",
    val farm: FarmProfile? = null,
    val onboardingCompleted: Boolean = false,
    val highContrast: Boolean = false,
    val dynamicColor: Boolean = false,
    val milkRecordingEnabled: Boolean = false,
    /** LOT 1 — sauvegarde automatique quotidienne (chiffrée, liée à l'appareil). */
    val autoBackupEnabled: Boolean = true,
    val lastAutoBackupAtEpochMillis: Long? = null,
    /** MODULE CONSEILS — assistant pédagogique intégré (activé par défaut, choix persistant). */
    val adviceEnabled: Boolean = true,
    /** LOT ASSISTANT — rappels quotidiens (WorkManager). Désactivés par défaut. */
    val taskRemindersEnabled: Boolean = false,
    /** Heure indicative de la notification quotidienne (0–23). */
    val taskReminderHour: Int = 7,

)