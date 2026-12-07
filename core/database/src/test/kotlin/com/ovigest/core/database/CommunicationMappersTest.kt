package com.ovigest.core.database

import com.ovigest.core.database.mapper.toDomain
import com.ovigest.core.database.mapper.toEntity
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class CommunicationMappersTest {

    private val now = Instant.parse("2026-12-03T10:00:00Z")

    @Test fun contact_roundTrip() {
        val c = Contact("id1", "Dr Amine", ContactCategory.VETERINARIAN, "+21671123456",
            "vet@x.tn", "Clinique", null, now, now)
        assertEquals(c, c.toEntity().toDomain())
    }

    @Test fun exchange_animalIds_roundTrip() {
        val e = Exchange("e1", "id1", ExchangeChannel.SHARE, "Dossier", null,
            listOf("a1", "a2", "a3"), now, now)
        assertEquals(e, e.toEntity().toDomain())
        assertEquals("a1,a2,a3", e.toEntity().animalIds)
    }

    @Test fun exchange_emptyAnimalIds() {
        val e = Exchange("e1", null, ExchangeChannel.NOTE, "Note", null, emptyList(), now, now)
        assertEquals(emptyList<String>(), e.toEntity().toDomain().animalIds)
    }

    @Test fun unknownEnum_fallsBackDefensively() {
        val entity = Contact("id1", "X", "INCONNU", null, null, null, null, 0, 0, null)
        assertEquals(ContactCategory.OTHER, entity.toDomain().category)
    }
}