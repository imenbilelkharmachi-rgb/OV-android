package com.ovigest.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.database.entity.ContactEntity
import com.ovigest.core.database.entity.ExchangeEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** LOT COMMUNICATION — CRUD DAO sur base en mémoire (schéma courant, aucune migration requise). */
@RunWith(AndroidJUnit4::class)
class CommunicationDaoTest {

    private lateinit var db: OvigestDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), OvigestDatabase::class.java
        ).build()
    }

    @After fun tearDown() { db.close() }

    private fun contact(id: String, name: String) =
        ContactEntity(id, name, "VETERINARIAN", null, null, null, null, 1L, 1L, null)

    @Test fun insert_observe_softDelete() = runTest {
        val dao = db.communicationDao()
        dao.insertContact(contact("c1", "Dr A"))
        dao.insertContact(contact("c2", "Dr B"))
        assertEquals(2, dao.observeContacts().first().size)
        dao.softDeleteContact("c1", 2L)
        val remaining = dao.observeContacts().first()
        assertEquals(1, remaining.size)
        assertEquals("c2", remaining[0].id)
        assertTrue(dao.observeContact("c1").first() == null)
    }

    @Test fun update_returnsRowCount() = runTest {
        val dao = db.communicationDao()
        assertEquals(0, dao.updateContact(contact("c1", "Dr A")))
        dao.insertContact(contact("c1", "Dr A"))
        assertEquals(1, dao.updateContact(contact("c1", "Dr A modifié")))
        assertEquals("Dr A modifié", dao.observeContact("c1").first()?.name)
    }

    @Test fun exchanges_filteredByContact_andMediaLinked() = runTest {
        val dao = db.communicationDao()
        dao.insertExchange(ExchangeEntity("e1", "c1", "SHARE", "Dossier", null, "a1,a2", 5L, 5L, null))
        dao.insertExchange(ExchangeEntity("e2", "c2", "NOTE", "Note", null, "", 6L, 6L, null))
        assertEquals(1, dao.observeExchangesForContact("c1").first().size)
        assertEquals(2, dao.observeExchanges().first().size)
        dao.insertMedia(com.ovigest.core.database.entity.CommMediaEntity("m1", "f.jpg", "image/jpeg", "PHOTO", 10, null, null, null, null, 1L, null))
        dao.linkMediaToExchange(listOf("m1"), "e1")
        // La liaison est vérifiée via la requête média (exchangeId non nul) :
        val media = dao.observeMedia().first().single()
        assertEquals("e1", media.exchangeId)
    }
}