package com.ovigest.feature.communication

import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.PartnerType
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Tri de l'annuaire (LOT C5). */
enum class ContactSort { NAME, RECENT, CATEGORY }

/** Période du journal (LOT C5). ALL = historique complet (comportement historique). */
enum class JournalPeriod { ALL, DAYS30, DAYS90, YEAR }

data class ContactFilter(
    val query: String = "",
    val category: ContactCategory? = null,
    val sort: ContactSort = ContactSort.NAME,
)

data class JournalFilter(
    val query: String = "",
    val channel: ExchangeChannel? = null,
    val contactId: String? = null,
    val animalId: String? = null,
    val period: JournalPeriod = JournalPeriod.ALL,
)

/** Activité observée d'un interlocuteur (dérivée du journal, jamais stockée). */
data class ContactActivity(val lastExchange: Instant?, val exchangeCount: Int)

/**
 * LOT C5 — noyau analytique PUR du carnet professionnel (testé JVM, pattern LambingAnalytics).
 *
 * Garanties : supprimés logiques exclus ; aucune donnée inventée (pas d'activité → null) ;
 * la détection de doublons est un SIGNAL (badge), jamais une suppression automatique ;
 * l'appariement partenaire est une SUGGESTION (téléphone normalisé prioritaire, puis nom
 * sans diacritiques) — la liaison reste un geste explicite de l'éleveur.
 */
internal object ContactAnalytics {

    const val PARTNER_SUGGESTION_LIMIT = 5
    private const val MIN_PHONE_DIGITS = 6

    /** Téléphone réduit à ses chiffres (indicatifs/espaces/points ignorés). */
    fun normalizePhone(phone: String?): String = phone?.filter { it.isDigit() }.orEmpty()

    /** Nom normalisé : sans diacritiques, minuscule, espaces compactés (comparaisons tolérantes). */
    fun normalizeName(name: String?): String =
        Normalizer.normalize(name.orEmpty(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .trim()
            .replace(Regex("\\s+"), " ")

    /** Activité par interlocuteur : dernier échange + nombre d'échanges actifs. */
    fun activityByContact(exchanges: List<Exchange>): Map<String, ContactActivity> =
        exchanges.filter { it.deletedAt == null && it.contactId != null }
            .groupBy { it.contactId!! }
            .mapValues { (_, list) -> ContactActivity(list.maxOfOrNull { it.date }, list.size) }

    fun matchesContact(contact: Contact, filter: ContactFilter): Boolean {
        if (filter.category != null && contact.category != filter.category) return false
        val q = filter.query.trim().lowercase()
        if (q.isEmpty()) return true
        return listOfNotNull(contact.name, contact.organization, contact.phone, contact.email, contact.notes)
            .any { it.lowercase().contains(q) }
    }

    /**
     * Tri stable. RECENT : activité décroissante, sans activité en FIN (sentinelle EPOCH,
     * documentée) ; départage par nom normalisé puis id (ordre déterministe).
     */
    fun sortContacts(
        contacts: List<Contact>,
        sort: ContactSort,
        activity: Map<String, ContactActivity>,
    ): List<Contact> = when (sort) {
        ContactSort.NAME -> contacts.sortedWith(
            compareBy({ normalizeName(it.name) }, { it.id }),
        )
        ContactSort.CATEGORY -> contacts.sortedWith(
            compareBy({ it.category.ordinal }, { normalizeName(it.name) }, { it.id }),
        )
        ContactSort.RECENT -> contacts.sortedWith(
            compareByDescending<Contact> { activity[it.id]?.lastExchange ?: Instant.EPOCH }
                .thenBy { normalizeName(it.name) }
                .thenBy { it.id },
        )
    }

    fun applyContacts(
        contacts: List<Contact>,
        filter: ContactFilter,
        activity: Map<String, ContactActivity>,
    ): List<Contact> = sortContacts(
        contacts.filter { it.deletedAt == null && matchesContact(it, filter) },
        filter.sort,
        activity,
    )

    fun categoryCounts(contacts: List<Contact>): Map<ContactCategory, Int> =
        contacts.filter { it.deletedAt == null }.groupingBy { it.category }.eachCount()

    /**
     * Identité probable : même téléphone normalisé (≥ 6 chiffres), OU même e-mail,
     * OU même nom normalisé. Utilisé pour le badge doublon ET la déduplication d'import.
     */
    fun sameIdentity(
        nameA: String?, phoneA: String?, emailA: String?,
        nameB: String?, phoneB: String?, emailB: String?,
    ): Boolean {
        val pa = normalizePhone(phoneA)
        val pb = normalizePhone(phoneB)
        if (pa.length >= MIN_PHONE_DIGITS && pa == pb) return true
        val ea = emailA?.trim()?.lowercase().orEmpty()
        val eb = emailB?.trim()?.lowercase().orEmpty()
        if (ea.isNotEmpty() && ea == eb) return true
        val na = normalizeName(nameA)
        val nb = normalizeName(nameB)
        return na.isNotEmpty() && na == nb
    }

    /** Ids des contacts appartenant à un groupe de doublons probables (annuaire = petites listes). */
    fun duplicateIds(contacts: List<Contact>): Set<String> {
        val active = contacts.filter { it.deletedAt == null }
        val result = mutableSetOf<String>()
        for (i in active.indices) {
            for (j in i + 1 until active.size) {
                val a = active[i]
                val b = active[j]
                if (sameIdentity(a.name, a.phone, a.email, b.name, b.phone, b.email)) {
                    result += a.id
                    result += b.id
                }
            }
        }
        return result
    }

    /** Bornes de la période du journal (null = historique complet). */
    fun journalRange(period: JournalPeriod, today: LocalDate): Pair<LocalDate, LocalDate>? = when (period) {
        JournalPeriod.ALL -> null
        JournalPeriod.DAYS30 -> today.minusDays(29) to today
        JournalPeriod.DAYS90 -> today.minusDays(89) to today
        JournalPeriod.YEAR -> today.withDayOfYear(1) to today
    }

    /** Filtre combinable du journal (les échanges restent triés du plus récent au plus ancien). */
    fun applyJournal(
        exchanges: List<Exchange>,
        filter: JournalFilter,
        today: LocalDate,
        zone: ZoneId,
    ): List<Exchange> {
        val range = journalRange(filter.period, today)
        val q = filter.query.trim().lowercase()
        return exchanges.filter { ex ->
            ex.deletedAt == null &&
                (filter.channel == null || ex.channel == filter.channel) &&
                (filter.contactId == null || ex.contactId == filter.contactId) &&
                (filter.animalId == null || filter.animalId in ex.animalIds) &&
                (range == null || isWithin(ex.date.atZone(zone).toLocalDate(), range)) &&
                (q.isEmpty() || ex.subject.lowercase().contains(q) || (ex.notes ?: "").lowercase().contains(q))
        }.sortedByDescending { it.date }
    }

    private fun isWithin(date: LocalDate, range: Pair<LocalDate, LocalDate>): Boolean =
        !date.isBefore(range.first) && !date.isAfter(range.second)

    /**
     * Partenaires économiques suggérés pour un contact : correspondance de téléphone
     * normalisé d'abord (signal fort), puis de nom normalisé. Liste bornée, sans doublon.
     */
    fun partnerSuggestions(contact: Contact, partners: List<Partner>): List<Partner> {
        val phone = normalizePhone(contact.phone)
        val name = normalizeName(contact.name)
        val active = partners.filter { it.deletedAt == null }
        val phoneMatches = active.filter {
            phone.length >= MIN_PHONE_DIGITS && normalizePhone(it.phone) == phone
        }
        val phoneIds = phoneMatches.mapTo(mutableSetOf()) { it.id }
        val nameMatches = active.filter {
            it.id !in phoneIds && name.isNotEmpty() && normalizeName(it.name) == name
        }
        return (phoneMatches.sortedBy { normalizeName(it.name) } + nameMatches.sortedBy { normalizeName(it.name) })
            .take(PARTNER_SUGGESTION_LIMIT)
    }

    /** Mapping honnête Contact → Partenaire (les catégories sans équivalent restent OTHER). */
    fun mapPartnerType(category: ContactCategory): PartnerType = when (category) {
        ContactCategory.VETERINARIAN -> PartnerType.VETERINARIAN
        ContactCategory.SUPPLIER -> PartnerType.SUPPLIER
        ContactCategory.BUYER -> PartnerType.CLIENT
        else -> PartnerType.OTHER
    }
}