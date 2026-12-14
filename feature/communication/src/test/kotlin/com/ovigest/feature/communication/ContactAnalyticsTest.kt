package com.ovigest.feature.communication

import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.model.PartnerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** LOT C5 — noyau pur du carnet (filtres, tri, activité, doublons, journal, appariement). */
class ContactAnalyticsTest {

    private val now: Instant = Instant.parse("2026-12-15T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 15)

    private fun contact(
        id: String,
        name: String,
        category: ContactCategory = ContactCategory.OTHER,
        phone: String? = null,
        email: String? = null,
        organization: String? = null,
        notes: String? = null,
        deleted: Boolean = false,
    ) = Contact(
        id = id, name = name, category = category, phone = phone, email = email,
        organization = organization, notes = notes,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    private fun exchange(
        id: String,
        contactId: String?,
        date: Instant,
        subject: String = "Sujet",
        notes: String? = null,
        channel: ExchangeChannel = ExchangeChannel.NOTE,
        animalIds: List<String> = emptyList(),
        deleted: Boolean = false,
    ) = Exchange(
        id = id, contactId = contactId, channel = channel, subject = subject, notes = notes,
        animalIds = animalIds, date = date, createdAt = now, deletedAt = if (deleted) now else null,
    )

    private fun partner(id: String, name: String, phone: String? = null, deleted: Boolean = false) = Partner(
        id = id, name = name, type = PartnerType.OTHER, phone = phone,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    @Test
    fun `recherche elargie nom structure telephone email notes`() {
        val c = contact("1", "Dr Amine", phone = "22111333", email = "amine@vet.tn", organization = "Cabinet Nord", notes = "Urgences nuit")
        assertTrue(ContactAnalytics.matchesContact(c, ContactFilter(query = "amine")))
        assertTrue(ContactAnalytics.matchesContact(c, ContactFilter(query = "nord")))
        assertTrue(ContactAnalytics.matchesContact(c, ContactFilter(query = "22111")))
        assertTrue(ContactAnalytics.matchesContact(c, ContactFilter(query = "VET.TN")))
        assertTrue(ContactAnalytics.matchesContact(c, ContactFilter(query = "urgences")))
        assertFalse(ContactAnalytics.matchesContact(c, ContactFilter(query = "berger")))
    }

    @Test
    fun `filtre categorie et tri par nom normalise`() {
        val a = contact("a", "Éleveur Alpha", category = ContactCategory.BUYER)
        val b = contact("b", "Beta Coop", category = ContactCategory.COOPERATIVE)
        val c = contact("c", "alpha elevage", category = ContactCategory.BUYER)
        val result = ContactAnalytics.applyContacts(
            listOf(b, a, c),
            ContactFilter(category = ContactCategory.BUYER, sort = ContactSort.NAME),
            emptyMap(),
        )
        assertEquals(listOf("a", "c"), result.map { it.id })
    }

    @Test
    fun `tri activite recente sans activite en fin`() {
        val a = contact("a", "Alpha")
        val b = contact("b", "Beta")
        val c = contact("c", "Gamma")
        val activity = mapOf(
            "b" to ContactActivity(now, 2),
            "a" to ContactActivity(now.minusSeconds(3600), 1),
        )
        val result = ContactAnalytics.sortContacts(listOf(a, b, c), ContactSort.RECENT, activity)
        assertEquals(listOf("b", "a", "c"), result.map { it.id })
    }

    @Test
    fun `activite derivee du journal tombstones exclus`() {
        val exchanges = listOf(
            exchange("1", "a", now.minusSeconds(7200)),
            exchange("2", "a", now),
            exchange("3", "a", now, deleted = true),
            exchange("4", null, now),
        )
        val activity = ContactAnalytics.activityByContact(exchanges)
        assertEquals(2, activity["a"]?.exchangeCount)
        assertEquals(now, activity["a"]?.lastExchange)
        assertNull(activity["b"])
    }

    @Test
    fun `compteurs par categorie ignorent les supprimes`() {
        val counts = ContactAnalytics.categoryCounts(
            listOf(
                contact("1", "A", category = ContactCategory.VETERINARIAN),
                contact("2", "B", category = ContactCategory.VETERINARIAN),
                contact("3", "C", category = ContactCategory.BUYER, deleted = true),
            ),
        )
        assertEquals(2, counts[ContactCategory.VETERINARIAN])
        assertNull(counts[ContactCategory.BUYER])
    }

    @Test
    fun `doublons detectes par telephone formate differemment et par email`() {
        val a = contact("a", "Cabinet Nord", phone = "+216 22 111 333")
        val b = contact("b", "Cabinet du Nord", phone = "0021622111333")
        val c = contact("c", "Autre", email = "X@Y.TN")
        val d = contact("d", "Encore", email = "x@y.tn")
        val e = contact("e", "Unique", phone = "99888777")
        val duplicates = ContactAnalytics.duplicateIds(listOf(a, b, c, d, e))
        assertEquals(setOf("a", "b", "c", "d"), duplicates)
    }

    @Test
    fun `journal filtre periode canal contact animal et texte`() {
        val recent = exchange("r", "a", now, subject = "Visite sanitaire", animalIds = listOf("an1"))
        val old = exchange("o", "a", now.minusSeconds(60L * 24 * 3600), subject = "Ancienne note")
        val other = exchange("x", "b", now, subject = "Visite commerciale", channel = ExchangeChannel.CALL)
        val all = listOf(recent, old, other)

        val byPeriod = ContactAnalytics.applyJournal(all, JournalFilter(period = JournalPeriod.DAYS30), today, ZoneOffset.UTC)
        assertEquals(listOf("r", "x"), byPeriod.map { it.id })

        val byChannel = ContactAnalytics.applyJournal(all, JournalFilter(channel = ExchangeChannel.CALL), today, ZoneOffset.UTC)
        assertEquals(listOf("x"), byChannel.map { it.id })

        val byContact = ContactAnalytics.applyJournal(all, JournalFilter(contactId = "a"), today, ZoneOffset.UTC)
        assertEquals(listOf("r", "o"), byContact.map { it.id })

        val byAnimal = ContactAnalytics.applyJournal(all, JournalFilter(animalId = "an1"), today, ZoneOffset.UTC)
        assertEquals(listOf("r"), byAnimal.map { it.id })

        val byText = ContactAnalytics.applyJournal(all, JournalFilter(query = "sanitaire"), today, ZoneOffset.UTC)
        assertEquals(listOf("r"), byText.map { it.id })
    }

    @Test
    fun `suggestions partenaire telephone prioritaire puis nom sans diacritiques`() {
        val c = contact("c", "Coopérative El Baraka", phone = "22 111 333")
        val byPhone = partner("p1", "Baraka SARL", phone = "+21622111333")
        val byName = partner("p2", "cooperative el baraka")
        val unrelated = partner("p3", "Autre fournisseur", phone = "99000111")
        val deleted = partner("p4", "Coopérative El Baraka", deleted = true)
        val suggestions = ContactAnalytics.partnerSuggestions(c, listOf(unrelated, byName, byPhone, deleted))
        assertEquals(listOf("p1", "p2"), suggestions.map { it.id })
    }

    @Test
    fun `mapping de type honnete`() {
        assertEquals(PartnerType.VETERINARIAN, ContactAnalytics.mapPartnerType(ContactCategory.VETERINARIAN))
        assertEquals(PartnerType.SUPPLIER, ContactAnalytics.mapPartnerType(ContactCategory.SUPPLIER))
        assertEquals(PartnerType.CLIENT, ContactAnalytics.mapPartnerType(ContactCategory.BUYER))
        assertEquals(PartnerType.OTHER, ContactAnalytics.mapPartnerType(ContactCategory.COOPERATIVE))
        assertEquals(PartnerType.OTHER, ContactAnalytics.mapPartnerType(ContactCategory.LABORATORY))
    }
}