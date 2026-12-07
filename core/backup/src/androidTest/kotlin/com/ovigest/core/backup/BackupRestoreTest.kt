package com.ovigest.core.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.repository.GrowthRepositoryImpl
import com.ovigest.core.database.repository.HealthRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.datastore.SettingsSnapshotStore
import com.ovigest.core.domain.model.*
import com.ovigest.core.security.KdfAlgorithm
import com.ovigest.core.security.LocalKeystore
import com.ovigest.core.security.PasswordKeyDerivation
import com.ovigest.core.security.SecurityAuditLog
import com.ovigest.core.storage.PrivateStorage
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.util.Base64
import java.util.UUID

/**
 * LOT 1 — tests instrumentés bout en bout : complète, incrémentale, sélective,
 * mode appareil, mauvais mot de passe, altération.
 * + NON-RÉGRESSION des correctifs critiques B1 (upsert sans REPLACE),
 *   B2 (paramètres KDF hostiles bornés) et B3 (plancher de versions sync).
 * Exécution : ./gradlew :core:backup:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreTest {
    private lateinit var context: Context
    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var health: HealthRepositoryImpl
    private lateinit var growth: GrowthRepositoryImpl
    private lateinit var storage: PrivateStorage
    private lateinit var manager: BackupManager
    private val fixedNow: Instant = Instant.parse("2026-11-26T10:00:00Z")
    private val clock = object : AppClock { override fun now(): Instant = fixedNow }
    private val device = object : DeviceIdProvider { override suspend fun deviceId(): String = "test-device" }
    private val password = "motdepasse-test".toCharArray()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, OvigestDatabase::class.java)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = SeedData.seed(db)
            })
            .build()
        val tracker = SyncVersionTracker(Lazy { db }, device)
        val writer = SyncWriter(db, clock, device, tracker)
        flock = FlockRepositoryImpl(db.flockDao(), db.eventDao(), writer)
        health = HealthRepositoryImpl(db.healthDao(), db.flockDao(), db.eventDao(), writer)
        growth = GrowthRepositoryImpl(db.growthDao(), db.eventDao(), writer)
        storage = PrivateStorage(context)
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { File(context.cacheDir, "test-settings-${UUID.randomUUID()}.preferences_pb") },
        )
        manager = BackupManager(
            context = context, database = db, storage = storage,
            settings = SettingsSnapshotStore(dataStore),
            keys = BackupKeyManager(PasswordKeyDerivation(Dispatchers.Default), LocalKeystore(Dispatchers.IO)),
            audit = SecurityAuditLog(context, clock, Dispatchers.IO),
            clock = clock, deviceIdProvider = device, io = Dispatchers.IO,
        )
    }

    @After
    fun teardown() {
        db.close()
        storage.backupsDir.listFiles()?.forEach { it.delete() }
        storage.attachmentsDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun animal(code: String) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    private suspend fun fullBackup(): BackupRecord {
        val result = manager.createManualBackup(password.copyOf(), incremental = false)
        assertTrue(result is AppResult.Success)
        return (result as AppResult.Success).data
    }

    @Test
    fun fullBackup_restore_roundTrip() = runTest {
        val a = animal("B001")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val record = fullBackup()
        // Perte simulée (test uniquement) : suppression physique.
        db.openHelper.writableDatabase.execSQL("DELETE FROM animals")
        assertEquals(0, db.flockDao().observeAnimals(null, null, null, null, null, null).first().size)
        val restored = manager.restore(BackupSource.Local(record.relativePath), password.copyOf(), RestoreSelection.Full)
        assertTrue(restored is AppResult.Success)
        assertNotNull(db.flockDao().getAnimal(a.id))
        // Les races préchargées voyagent aussi (37 tables).
        assertEquals(14, db.breedDao().observeActive().first().size)
    }

    @Test
    fun incrementalBackup_appliesOnlyChanges() = runTest {
        val a = animal("B002")
        flock.saveAnimal(a)
        val base = fullBackup()
        val b = animal("B003")
        flock.saveAnimal(b)
        val incremental = manager.createManualBackup(password.copyOf(), incremental = true)
        assertTrue(incremental is AppResult.Success)
        val incRecord = (incremental as AppResult.Success).data
        // Nouvel état vierge : restauration complète puis application incrémentale.
        db.openHelper.writableDatabase.execSQL("DELETE FROM animals")
        assertTrue(manager.restore(BackupSource.Local(base.relativePath), password.copyOf(), RestoreSelection.Full) is AppResult.Success)
        val applied = manager.restore(BackupSource.Local(incRecord.relativePath), password.copyOf(), RestoreSelection.ApplyIncremental)
        assertTrue(applied is AppResult.Success)
        assertNotNull(db.flockDao().getAnimal(b.id))
        // Idempotence : réappliquer ne casse rien.
        assertTrue(manager.restore(BackupSource.Local(incRecord.relativePath), password.copyOf(), RestoreSelection.ApplyIncremental) is AppResult.Success)
        assertNotNull(db.flockDao().getAnimal(b.id))
    }

    @Test
    fun incremental_withoutChanges_fails() = runTest {
        fullBackup()
        val result = manager.createManualBackup(password.copyOf(), incremental = true)
        assertTrue(result is AppResult.Failure)
        assertEquals("backup_no_changes", (result as AppResult.Failure).error.code)
    }

    @Test
    fun wrongPassword_fails() = runTest {
        val record = fullBackup()
        val result = manager.restore(BackupSource.Local(record.relativePath), "mauvais-mot-de-passe".toCharArray(), RestoreSelection.Full)
        assertTrue(result is AppResult.Failure)
        assertEquals("backup_invalid", (result as AppResult.Failure).error.code)
    }

    @Test
    fun deviceMode_roundTrip_andAutoBackup() = runTest {
        val a = animal("B004")
        flock.saveAnimal(a)
        val auto = manager.createAutomaticBackup()
        assertTrue(auto is AppResult.Success)
        db.openHelper.writableDatabase.execSQL("DELETE FROM animals")
        val restored = manager.restore(
            BackupSource.Local((auto as AppResult.Success).data.relativePath), null, RestoreSelection.Full,
        )
        assertTrue(restored is AppResult.Success)
        assertNotNull(db.flockDao().getAnimal(a.id))
    }

    @Test
    fun selectiveRestore_healthOnly_merges() = runTest {
        val a = animal("B005")
        flock.saveAnimal(a)
        val treatment = Treatment(
            id = newUuid(), animalId = a.id, healthRecordId = null, medicationId = null,
            medicationName = "Antibiotique", doseAmount = 5.0, doseUnit = "ml",
            route = AdministrationRoute.INTRAMUSCULAR, startDate = LocalDate.of(2026, 11, 20),
            durationDays = 1, withdrawalMeatDays = 7, withdrawalMilkDays = null,
            withdrawalMeatUntil = null, withdrawalMilkUntil = null, prescribedBy = null,
            protocolRef = null, notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
        )
        assertTrue(health.recordTreatment(treatment) is AppResult.Success)
        val record = fullBackup()
        db.openHelper.writableDatabase.execSQL("DELETE FROM treatments")
        val restored = manager.restore(
            BackupSource.Local(record.relativePath), password.copyOf(),
            RestoreSelection.Selective(setOf(BackupDomain.HEALTH)),
        )
        assertTrue(restored is AppResult.Success)
        assertNotNull(db.healthDao().getTreatment(treatment.id))
        // L'animal local n'a pas été touché par la fusion santé.
        assertNotNull(db.flockDao().getAnimal(a.id))
    }

    @Test
    fun tamperedArchive_restoreFails_andDataUntouched() = runTest {
        val a = animal("B006")
        flock.saveAnimal(a)
        val record = fullBackup()
        val file = storage.resolve(record.relativePath)
        val bytes = file.readBytes()
        bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x01).toByte()
        file.writeBytes(bytes)
        val result = manager.restore(BackupSource.Local(record.relativePath), password.copyOf(), RestoreSelection.Full)
        assertTrue(result is AppResult.Failure)
        // Aucune application : l'animal est toujours là.
        assertNotNull(db.flockDao().getAnimal(a.id))
    }

    @Test
    fun verify_reportsIntactArchive() = runTest {
        animal("B007").let { flock.saveAnimal(it) }
        val record = fullBackup()
        val verified = manager.verify(BackupSource.Local(record.relativePath), password.copyOf())
        assertTrue(verified is AppResult.Success)
        assertTrue((verified as AppResult.Success).data.manifest.entries.isNotEmpty())
    }

    @Test
    fun preRestoreSafetyBackup_isCreated() = runTest {
        flock.saveAnimal(animal("B008"))
        val record = fullBackup()
        assertTrue(manager.restore(BackupSource.Local(record.relativePath), password.copyOf(), RestoreSelection.Full) is AppResult.Success)
        assertTrue(db.backupDao().successfulByKind(BackupKind.PRE_RESTORE.name).isNotEmpty())
    }

    // ==================== NON-RÉGRESSION correctif B1 ====================

    /**
     * Avant correctif : CONFLICT_REPLACE sur `animals` déclenchait la FK CASCADE
     * d'`animal_names` → le nom local absent de l'archive était DÉTRUIT silencieusement.
     * La fusion sélective doit préserver les enfants locaux non couverts par l'archive.
     */
    @Test
    fun selectiveRestore_flockMerge_preservesLocalOnlyChildren() = runTest {
        val a = animal("B009")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val archiveName = AnimalName(newUuid(), a.id, "fr", "NomArchivé", true, fixedNow, fixedNow, null)
        assertTrue(flock.addName(archiveName) is AppResult.Success)
        val record = fullBackup()
        // Nom ajouté APRÈS la sauvegarde : absent de l'archive, il doit survivre à la fusion.
        val localOnly = AnimalName(newUuid(), a.id, "ar", "NomLocal", false, fixedNow, fixedNow, null)
        assertTrue(flock.addName(localOnly) is AppResult.Success)
        val restored = manager.restore(
            BackupSource.Local(record.relativePath), password.copyOf(),
            RestoreSelection.Selective(setOf(BackupDomain.FLOCK)),
        )
        assertTrue(restored is AppResult.Success)
        val names = db.flockDao().observeNames(a.id).first()
        assertTrue(names.any { it.id == archiveName.id })
        assertTrue("Le nom local absent de l'archive ne doit jamais être détruit.", names.any { it.id == localOnly.id })
    }

    /**
     * Avant correctif : CONFLICT_REPLACE sur `animals` butait sur la FK RESTRICT de
     * `weighings` → TOUTE restauration incrémentale échouait dès qu'un animal avait
     * une pesée. L'upsert met à jour la ligne sans toucher aux enfants.
     */
    @Test
    fun incrementalRestore_animalWithWeighing_succeedsAndKeepsChild() = runTest {
        val a = animal("B010")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val weighing = Weighing(
            newUuid(), a.id, null, LocalDate.of(2026, 11, 20), 30.0,
            WeightKind.MEASURED, WeightStage.GROWTH, null, fixedNow, fixedNow, null,
        )
        assertTrue(growth.addWeighing(weighing) is AppResult.Success)
        val base = fullBackup()
        assertTrue(flock.saveAnimal(a.copy(notes = "modifié")) is AppResult.Success)
        val incremental = manager.createManualBackup(password.copyOf(), incremental = true)
        assertTrue(incremental is AppResult.Success)
        val incRecord = (incremental as AppResult.Success).data
        assertTrue(manager.restore(BackupSource.Local(base.relativePath), password.copyOf(), RestoreSelection.Full) is AppResult.Success)
        val applied = manager.restore(BackupSource.Local(incRecord.relativePath), password.copyOf(), RestoreSelection.ApplyIncremental)
        assertTrue("L'incrémentale ne doit pas échouer sur les FK RESTRICT.", applied is AppResult.Success)
        assertEquals("modifié", db.flockDao().getAnimal(a.id)!!.notes)
        assertNotNull("La pesée locale ne doit être ni détruite ni bloquante.", db.growthDao().getWeighing(weighing.id))
    }

    // ==================== NON-RÉGRESSION correctif B2 ====================

    /**
     * Avant correctif : memoryKb = Int.MAX_VALUE dans l'en-tête (clair, non authentifié)
     * déclenchait l'allocation Argon2 AVANT toute vérification de mot de passe → OOM.
     * L'archive doit être refusée proprement (backup_invalid), sans crash.
     */
    @Test
    fun hostileKdfParameters_rejectedWithoutCrash() = runTest {
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val header = BackupHeader(
            kind = BackupKind.FULL, keyMode = BackupKeyMode.PASSWORD,
            kdf = BackupKdf(
                algorithm = KdfAlgorithm.ARGON2ID.name,
                saltBase64 = Base64.getEncoder().encodeToString(ByteArray(16)),
                iterations = 3, memoryKb = Int.MAX_VALUE, parallelism = 1,
            ),
            createdAtEpochMillis = 0, deviceId = "hostile",
            schemaVersion = OvigestDatabase.SCHEMA_VERSION, appVersion = "test",
        )
        val out = ByteArrayOutputStream()
        val writer = BackupArchiveWriter(out, BackupJson.instance.encodeToString(BackupHeader.serializer(), header), key)
        val manifestBytes = "{}".toByteArray()
        writer.writeEntry(BackupFormat.MANIFEST_ENTRY, manifestBytes.size.toLong(), ByteArrayInputStream(manifestBytes))
        writer.finish()
        val file = File(storage.backupsDir, "hostile.ovgbak")
        file.writeBytes(out.toByteArray())
        val result = manager.restore(BackupSource.Local("backups/hostile.ovgbak"), password.copyOf(), RestoreSelection.Full)
        assertTrue(result is AppResult.Failure)
        assertEquals("backup_invalid", (result as AppResult.Failure).error.code)
    }

    // ==================== NON-RÉGRESSION correctif B3 ====================

    /**
     * Avant correctif : une restauration complète remplaçait sync_changelog → le
     * compteur de versions de CET appareil régressait (réinitialisé à 0 si l'archive
     * vient d'un autre appareil). Les pairs ignoraient alors définitivement toutes
     * les futures écritures locales (versions réutilisées → sameAuthor Skip).
     * Le plancher local doit être préservé : MAX(version) local après restauration
     * ≥ MAX(version) local avant restauration.
     */
    @Test
    fun fullRestore_neverRegressesLocalSyncVersionFloor() = runTest {
        val a = animal("B011")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val record = fullBackup()
        // Écritures locales APRÈS la sauvegarde (versions au-delà du contenu de l'archive).
        assertTrue(flock.saveAnimal(a.copy(notes = "après sauvegarde")) is AppResult.Success)
        val floorBefore = db.syncDao().maxLocalVersion("test-device") ?: 0L
        assertTrue(manager.restore(BackupSource.Local(record.relativePath), password.copyOf(), RestoreSelection.Full) is AppResult.Success)
        val floorAfter = db.syncDao().maxLocalVersion("test-device") ?: 0L
        assertTrue("Le plancher de versions local ne doit jamais régresser.", floorAfter >= floorBefore)
        // Les versions restent uniques par appareil (paging incrémental sûr).
        val versions = db.syncDao().changesSince("test-device", 0, 1000).map { it.version }
        assertEquals(versions.size, versions.distinct().size)
    }
}