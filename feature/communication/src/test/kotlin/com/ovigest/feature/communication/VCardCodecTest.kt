package com.ovigest.feature.communication

import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** LOT C5 — codec vCard pur : round-trip, échappement, dépliage, bornes, tolérance. */
class VCardCodecTest {

    private val now: Instant = Instant.parse("2026-12-15T10:00:00Z")

    private fun contact(
        id: String = "1",
        name: String = "Dr Amine; Ben Salah",
        phone: String? = "+216 22 111 333",
        email: String? = "amine@vet.tn",
        organization: String? = "Cabinet, Nord",
        notes: String? = "Ligne 1\nLigne 2 \\ fin",
        category: ContactCategory = ContactCategory.VETERINARIAN,
        deleted: Boolean = false,
    ) = Contact(
        id = id, name = name, category = category, phone = phone, email = email,
        organization = organization, notes = notes,
        createdAt = now, updatedAt = now, deletedAt = if (deleted) now else null,
    )

    @Test
    fun `round trip preserve tous les champs et la categorie`() {
        val original = contact()
        val parsed = VCardCodec.parse(VCardCodec.encodeOne(original))
        assertEquals(1, parsed.size)
        val draft = parsed[0]
        assertEquals(original.name, draft.name)
        assertEquals(original.phone, draft.phone)
        assertEquals(original.email, draft.email)
        assertEquals(original.organization, draft.organization)
        assertEquals(original.notes, draft.notes)
        assertEquals(ContactCategory.VETERINARIAN, draft.category)
    }

    @Test
    fun `encodage echappe virgules points-virgules antislashs et sauts de ligne`() {
        val text = VCardCodec.encodeOne(contact())
        assertTrue(text.contains("FN:Dr Amine\\; Ben Salah"))
        assertTrue(text.contains("ORG:Cabinet\\, Nord"))
        assertTrue(text.contains("\\n"))
        assertTrue(text.contains("\\\\"))
        assertTrue(text.contains("VERSION:3.0"))
        assertTrue(text.contains("\r\n"))
    }

    @Test
    fun `les lignes longues sont pliees puis depliees sans perte`() {
        val longName = "Nom très long " + "x".repeat(200)
        val parsed = VCardCodec.parse(VCardCodec.encodeOne(contact(name = longName)))
        assertEquals(longName, parsed.single().name)
    }

    @Test
    fun `plusieurs cartes et exclusions des supprimes`() {
        val text = VCardCodec.encode(listOf(contact(id = "1"), contact(id = "2", name = "Beta"), contact(id = "3", deleted = true)))
        val parsed = VCardCodec.parse(text)
        assertEquals(2, parsed.size)
    }

    @Test
    fun `nombre de cartes borne`() {
        val many = (1..10).map { contact(id = "$it", name = "Contact $it") }
        val parsed = VCardCodec.parse(VCardCodec.encode(many), maxCards = 3)
        assertEquals(3, parsed.size)
    }

    @Test
    fun `carte etrangere FN absent utilise N et proprietes minuscules tolerees`() {
        val foreign = """
            BEGIN:VCARD
            VERSION:2.1
            n:Salah;Amine;;;
            tel;work:22111333
            email:amine@vet.tn
            org:Cabinet Nord
            note:Visite annuelle
            END:VCARD
        """.trimIndent()
        val draft = VCardCodec.parse(foreign).single()
        assertEquals("Amine Salah", draft.name)
        assertEquals("22111333", draft.phone)
        assertEquals("amine@vet.tn", draft.email)
        assertEquals("Cabinet Nord", draft.organization)
        assertNull(draft.category)
    }

    @Test
    fun `categories libelles courants acceptes et inconnues null`() {
        fun card(category: String) =
            "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Test\r\nCATEGORIES:$category\r\nEND:VCARD\r\n"
        assertEquals(ContactCategory.VETERINARIAN, VCardCodec.parse(card("Vétérinaire")).single().category)
        assertEquals(ContactCategory.BUYER, VCardCodec.parse(card("Acheteur")).single().category)
        assertEquals(ContactCategory.COOPERATIVE, VCardCodec.parse(card("COOP")).single().category)
        assertNull(VCardCodec.parse(card("INCONNU")).single().category)
    }

    @Test
    fun `cartes sans nom ignorees et texte vide ne plante pas`() {
        val text = "BEGIN:VCARD\r\nVERSION:3.0\r\nTEL:22111333\r\nEND:VCARD\r\n"
        assertTrue(VCardCodec.parse(text).isEmpty())
        assertTrue(VCardCodec.parse("").isEmpty())
        assertTrue(VCardCodec.parse("texte quelconque").isEmpty())
    }

    @Test
    fun ` premiere valeur TEL et EMAIL retenue`() {
        val text = "BEGIN:VCARD\r\nFN:Test\r\nTEL:111111\r\nTEL:222222\r\nEMAIL:a@b.c\r\nEMAIL:d@e.f\r\nEND:VCARD\r\n"
        val draft = VCardCodec.parse(text).single()
        assertEquals("111111", draft.phone)
        assertEquals("a@b.c", draft.email)
    }
}