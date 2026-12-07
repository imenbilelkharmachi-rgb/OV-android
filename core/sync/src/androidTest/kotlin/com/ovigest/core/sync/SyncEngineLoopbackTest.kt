package com.ovigest.core.sync

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.id.referenceUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.repository.AttachmentRepositoryImpl
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.repository.GrowthRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.domain.model.*
import com.ovigest.core.security.SecurityAuditLog
import com.ovigest.core.security.Sha256
import com.ovigest.core.storage.PrivateStorage
import com.ovigest.core.sync.apply.SyncApplier
import com.ovigest.core.sync.files.SyncFileTransfer
import com.ovigest.core.sync.transport.LoopbackTransport
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import com.ovigest.core.sync.nearby.NearbyController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch


@RunWith(AndroidJUnit4::class)
class SyncEngineLoopbackTest {

    private class TestClock(@Volatile var instant: Instant) : AppClock { override fun now(): Instant = instant }

    private class IsolatedContext(base: Context, private val root: File) : ContextWrapper(base) {
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(root, "nobackup").apply { mkdirs() }
    }

    private class Side(context: Context, name: String, val clock: TestClock) {
        val device = object : DeviceIdProvider { override suspend fun deviceId(): String = name }
        val db: OvigestDatabase = Room.inMemoryDatabaseBuilder(context, OvigestDatabase::class.java)
            .addCallback(object : RoomDatabase.Callback() { override fun onCreate(db: SupportSQLiteDatabase) = SeedData.seed(db) })
            .build()
        val writer = SyncWriter(db, clock, device, SyncVersionTracker(Lazy { db }, device))
        val flock = FlockRepositoryImpl(db.flockDao(), db.eventDao(), writer)
        val growth = GrowthRepositoryImpl(db.growthDao(), db.eventDao(), writer)
        val attachments = AttachmentRepositoryImpl(db.attachmentDao(), writer)
        val storage = PrivateStorage(context)
        val engine = SyncEngine(
            context, db, SyncFileTransfer(storage, db, Dispatchers.IO), SyncApplier(db, clock),
            device, clock, SecurityAuditLog(context, clock, Dispatchers.IO), Dispatchers.IO,
        )
    }

    private lateinit var baseContext: Context
    private lateinit var rootA: File
    private lateinit var rootB: File
    private lateinit var a: Side
    private lateinit var b: Side

    @Before fun setup() {
        baseContext = ApplicationProvider.getApplicationContext()
        rootA = File(baseContext.cacheDir, "sync-test-A-${newUuid()}").apply { mkdirs() }
        rootB = File(baseContext.cacheDir, "sync-test-B-${newUuid()}").apply { mkdirs() }
        a = Side(IsolatedContext(baseContext, rootA), "device-A", TestClock(Instant.parse("2026-11-26T10:00:00Z")))
        b = Side(IsolatedContext(baseContext, rootB), "device-B", TestClock(Instant.parse("2026-11-26T10:05:00Z")))
    }

    @After fun teardown() {
        a.db.close(); b.db.close()
        rootA.deleteRecursively(); rootB.deleteRecursively()
    }

    private fun animal(code: String, now: Instant) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = now, updatedAt = now, deletedAt = null,
    )

    private suspend fun sync(
        hooksA: LoopbackTransport.Hooks = LoopbackTransport.Hooks(),
        hooksB: LoopbackTransport.Hooks = LoopbackTransport.Hooks(),
        approvedA: Boolean = true, approvedB: Boolean = true,
    ): Pair<AppResult<SyncReport>, AppResult<SyncReport>> {
        val (ta, tb) = LoopbackTransport.pair(hooksA, hooksB)
        val results = arrayOfNulls<AppResult<SyncReport>>(2)
        val jobA = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            results[0] = a.engine.run(ta, initiator = true, userApproved = approvedA) {}
        }
        val jobB = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            results[1] = b.engine.run(tb, initiator = false, userApproved = approvedB) {}
        }
        jobA.join(); jobB.join()
        @Suppress("UNCHECKED_CAST")
        return results[0]!! to results[1]!!
    }

    @Test fun incremental_idempotent_andBidirectional() = runTest {
        val nowA = a.clock.now(); val nowB = b.clock.now()
        val x = animal("A001", nowA); assertTrue(a.flock.saveAnimal(x) is AppResult.Success)
        assertTrue(a.growth.addWeighing(Weighing(newUuid(), x.id, null, LocalDate.of(2026, 11, 20), 32.0, WeightKind.MEASURED, WeightStage.GROWTH, null, nowA, nowA, null)) is AppResult.Success)
        val y = animal("B001", nowB); assertTrue(b.flock.saveAnimal(y) is AppResult.Success)

        val (ra, rb) = sync()
        assertTrue(ra is AppResult.Success && rb is AppResult.Success)
        assertNotNull(b.db.flockDao().getAnimal(x.id))
        assertNotNull(a.db.flockDao().getAnimal(y.id))
        assertEquals(1, b.db.growthDao().observeWeighings(x.id).first().size)
        // Curseurs persistés et changelog miroir.
        assertTrue(b.db.syncDao().getPeer("device-A")!!.lastReceivedRemoteVersion > 0)
        assertTrue(a.db.syncDao().getPeer("device-B")!!.lastReceivedRemoteVersion > 0)

        // Rejeu : zéro application, zéro doublon (idempotence).
        val (ra2, _) = sync()
        val report = (ra2 as AppResult.Success).data
        assertEquals(0, report.received.applied)
        assertEquals(0, report.sent.applied)
        assertEquals(1, b.db.growthDao().observeWeighings(x.id).first().size)
        assertEquals(2, b.db.flockDao().observeAnimals(null, null, null, null, null, null).first().size)
    }

    @Test fun softDelete_propagatesAsTombstone() = runTest {
        val x = animal("A002", a.clock.now()); a.flock.saveAnimal(x)
        sync()
        assertTrue(a.flock.deleteAnimal(x.id) is AppResult.Success)
        sync()
        val stored = b.db.flockDao().getAnimal(x.id)!!
        assertNotNull(stored.deletedAt) // jamais de DELETE physique
        assertEquals("device-A", stored.deletedByDeviceId)
        assertEquals(0, b.db.flockDao().observeAnimals(null, null, null, null, null, null).first().size)
    }

    @Test fun concurrentEdits_conflictPreserved_thenResolutionConverges() = runTest {
        val x = animal("A003", a.clock.now()); a.flock.saveAnimal(x)
        sync() // base commune
        a.flock.saveAnimal(x.copy(notes = "local-A"))
        b.flock.saveAnimal(x.copy(notes = "remote-B"))

        val (ra, rb) = sync()
        assertTrue(ra is AppResult.Success && rb is AppResult.Success)
        // B plus récent (10:05 > 10:00) : gagnant LWW identique des deux côtés.
        assertEquals("remote-B", a.db.flockDao().getAnimal(x.id)!!.notes)
        assertEquals("remote-B", b.db.flockDao().getAnimal(x.id)!!.notes)
        // Le perdant n'est PAS perdu : conflit OPEN avec les deux payloads.
        val conflictsA = a.db.syncDao().observeOpenConflicts().first()
        assertTrue(conflictsA.any { it.entityId == x.id && it.localPayload!!.contains("local-A") && it.remotePayload!!.contains("remote-B") })

        // Résolution manuelle côté A : garder local, horodatée APRÈS l'édition B.
        a.clock.instant = Instant.parse("2026-11-26T10:10:00Z")
        // Contrôleur RÉEL mais inactif : resolveConflict n'utilise que engine/database/writer.
        // Le client Nearby (by lazy) n'est jamais initialisé ; scope annulé après usage.
        val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val manager = SyncManager(
            controller = NearbyController(baseContext, Dispatchers.IO, managerScope),
            engine = a.engine, database = a.db, writer = a.writer, clock = a.clock,
            scope = managerScope,
        )
        try {
            assertTrue(manager.resolveConflict(conflictsA.first { it.entityId == x.id }.id, useRemote = false) is AppResult.Success)
        } finally {
            managerScope.cancel()
        }
        sync()
        assertEquals("local-A", a.db.flockDao().getAnimal(x.id)!!.notes)
        assertEquals("local-A", b.db.flockDao().getAnimal(x.id)!!.notes)
        assertEquals(
            ConflictStatus.RESOLVED_LOCAL,
            a.db.syncDao().getConflict(conflictsA.first { it.entityId == x.id }.id)!!.status,
        )
    }

    @Test fun fileTransfer_resumeAfterInterruption_noLossNoDuplicate() = runTest {
        val x = animal("A004", a.clock.now()); a.flock.saveAnimal(x)
        val bytes = ByteArray(64 * 1024).also { SecureRandom().nextBytes(it) }
        val relative = a.storage.newRelativePath("jpg")
        val file = a.storage.resolve(relative); file.parentFile?.mkdirs(); file.writeBytes(bytes)
        val now = a.clock.now()
        assertTrue(a.attachments.saveAttachment(
            Attachment(newUuid(), "animal", x.id, AttachmentKind.PHOTO, "photo.jpg", relative, "image/jpeg", bytes.size.toLong(), Sha256.ofFile(file), now, now, null),
        ) is AppResult.Success)

        // 1) Session interrompue EN PLEIN fichier (flux échoue après 1 Kio).
        val (ra, _) = sync(hooksA = LoopbackTransport.Hooks(failStreamAfterBytes = 1024))
        assertTrue(ra is AppResult.Failure)
        val partial = File(b.storage.syncIncomingDir, b.db.attachmentDao().allActive().first().id + ".part")
        assertTrue(partial.exists() && partial.length() in 1..bytes.size)

        // 2) Reprise automatique : offset = taille du .part, SHA-256 vérifié, publication.
        val (ra2, _) = sync()
        assertTrue(ra2 is AppResult.Success)
        val att = b.db.attachmentDao().allActive().first()
        val received = b.storage.resolve(att.relativePath)
        assertTrue(received.isFile)
        assertEquals(bytes.size.toLong(), received.length())
        assertEquals(Sha256.hex(bytes), Sha256.ofFile(received))
        assertNull(b.storage.syncIncomingDir.listFiles()?.firstOrNull { it.name.endsWith(".part") })

        // Rejeu : fichier déjà présent → aucun retransfert.
        val (ra3, _) = sync()
        assertEquals(0, (ra3 as AppResult.Success).data.received.files)
    }

    @Test fun midSessionCut_resumesFromPersistedCursor() = runTest {
        val now = a.clock.now()
        repeat(5) { i -> a.flock.saveAnimal(animal("C$i", now)) }
        // Coupure après 3 messages de contrôle côté B (handshake/pages).
        val (ra, _) = sync(hooksB = LoopbackTransport.Hooks(cutAfterControls = 3))
        assertTrue(ra is AppResult.Failure)
        // Reprise : tout converge, aucun doublon.
        val (ra2, _) = sync()
        assertTrue(ra2 is AppResult.Success)
        assertEquals(5, b.db.flockDao().observeAnimals(null, null, null, null, null, null).first().size)
        val versions = b.db.syncDao().changesSince("device-A", 0, 500).map { it.version }
        assertEquals(versions.size, versions.distinct().size)
    }

    @Test fun unapprovedUnknownDevice_isRefused() = runTest {
        a.flock.saveAnimal(animal("U001", a.clock.now()))
        val (ra, rb) = sync(approvedB = false)
        assertTrue(ra is AppResult.Failure && rb is AppResult.Failure)
        assertEquals("sync_untrusted", (ra as AppResult.Failure).error.code)
        assertEquals(0, b.db.flockDao().observeAnimals(null, null, null, null, null, null).first().size)
    }
}