package com.ovigest.core.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.id.referenceUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.repository.AttachmentRepositoryImpl
import com.ovigest.core.database.repository.FlockRepositoryImpl
import com.ovigest.core.database.seed.SeedData
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import com.ovigest.core.datastore.SettingsSnapshotStore
import com.ovigest.core.domain.model.*
import com.ovigest.core.security.LocalKeystore
import com.ovigest.core.security.PasswordKeyDerivation
import com.ovigest.core.security.SecurityAuditLog
import com.ovigest.core.security.Sha256
import com.ovigest.core.storage.PrivateStorage
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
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
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * CORRECTIF RESTORE-FILES — intégrité pièces jointes / sauvegarde / restauration.
 *
 * Diagnostic du ticket « stageIncremental n'inclut pas les photos ajoutées via l'entité
 * propriétaire » : INFIRMÉ. AttachmentRepositoryImpl.saveAttachment journalise TOUJOURS
 * (entityType=attachment, entityId=attachment.id) dans la MÊME transaction ; les tests 2 et 3
 * le prouvent et PASSENT sur le code actuel.
 *
 * Vrai point de rupture : stageAttachmentFiles tolère silencieusement un binaire absent du
 * disque, et AUCUNE validation ne vérifie à la restauration que chaque ligne `attachments`
 * active référence un fichier réellement présent avec le bon SHA-256 → succès partiel
 * silencieux. Les tests 5 et 6 ÉCHOUENT sur le code actuel et passent après le correctif
 * (validateAttachmentPayloads dans BackupManager).
 *
 * Exécution : ./gradlew :core:backup:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class BackupAttachmentIntegrityTest {
    private lateinit var context: Context
    private lateinit var db: OvigestDatabase
    private lateinit var flock: FlockRepositoryImpl
    private lateinit var attachments: AttachmentRepositoryImpl
    private lateinit var storage: PrivateStorage
    private lateinit var manager: BackupManager
    private val fixedNow: Instant = Instant.parse("2026-12-25T10:00:00Z")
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
        attachments = AttachmentRepositoryImpl(db.attachmentDao(), writer)
        storage = PrivateStorage(context)
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { File(context.cacheDir, "test-att-settings-${UUID.randomUUID()}.preferences_pb") },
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

    // ==================== Outils ====================

    private fun animal(code: String) = Animal(
        id = newUuid(), internalCode = code, earTag = null, rfidCode = null, qrCode = null,
        species = Species.SHEEP, breedId = referenceUuid("breed", "Barbarine"), sex = Sex.FEMALE,
        birthDate = LocalDate.of(2024, 1, 1), birthWeightKg = 3.5,
        category = AnimalCategory.BREEDING_EWE, physiologicalStatus = PhysiologicalStatus.OPEN,
        lifeStatus = LifeStatus.ALIVE, motherId = null, fatherId = null, lotId = null, locationId = null,
        notes = null, createdAt = fixedNow, updatedAt = fixedNow, deletedAt = null,
    )

    /** Copie un binaire dans le stockage privé puis enregistre la pièce jointe via le dépôt (chemin UI réel). */
    private suspend fun newPhoto(ownerType: String, ownerId: String, bytes: ByteArray): Attachment {
        val relativePath = storage.newRelativePath("jpg")
        val file = storage.resolve(relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        val attachment = Attachment(
            id = newUuid(), ownerType = ownerType, ownerId = ownerId, kind = AttachmentKind.PHOTO,
            fileName = "photo.jpg", relativePath = relativePath, mimeType = "image/jpeg",
            sizeBytes = bytes.size.toLong(), sha256 = Sha256.ofFile(file),
            createdAt = fixedNow, updatedAt = fixedNow,
        )
        assertTrue(attachments.saveAttachment(attachment) is AppResult.Success)
        return attachment
    }

    private suspend fun fullBackup(): BackupRecord {
        val result = manager.createManualBackup(password.copyOf(), incremental = false)
        assertTrue(result is AppResult.Success)
        return (result as AppResult.Success).data
    }

    private suspend fun incrementalBackup(): BackupRecord {
        val result = manager.createManualBackup(password.copyOf(), incremental = true)
        assertTrue(result is AppResult.Success)
        return (result as AppResult.Success).data
    }

    private suspend fun manifestOf(record: BackupRecord): BackupManifest {
        val result = manager.inspect(BackupSource.Local(record.relativePath), password.copyOf())
        assertTrue(result is AppResult.Success)
        return (result as AppResult.Success).data.manifest
    }

    /** Base vide + stockage vide (perte simulée, test uniquement). */
    private fun wipe() {
        db.openHelper.writableDatabase.execSQL("DELETE FROM attachments")
        db.openHelper.writableDatabase.execSQL("DELETE FROM animals")
        db.openHelper.writableDatabase.execSQL("DELETE FROM sync_changelog")
        storage.attachmentsDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private suspend fun restoreFull(record: BackupRecord): AppResult<RestoreReport> =
        manager.restore(BackupSource.Local(record.relativePath), password.copyOf(), RestoreSelection.Full)

    private suspend fun applyIncremental(record: BackupRecord): AppResult<RestoreReport> =
        manager.restore(BackupSource.Local(record.relativePath), password.copyOf(), RestoreSelection.ApplyIncremental)

    private fun assertFileRestored(photo: Attachment) {
        val file = storage.resolve(photo.relativePath)
        assertTrue("relativePath doit être résolvable après restauration : ${photo.relativePath}", file.isFile)
        assertEquals("SHA-256 du fichier restauré doit correspondre à la ligne.", photo.sha256, Sha256.ofFile(file))
    }

    // ==================== 1. Complète : tous les fichiers actifs ====================

    @Test
    fun fullBackup_allActiveFiles_inManifest_andRestoredWithSha() = runTest {
        val a = animal("A001")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val p1 = newPhoto(EntityTypes.ANIMAL, a.id, "photo-un".toByteArray())
        val p2 = newPhoto(EntityTypes.FARM, EntityTypes.FARM, "photo-deux".toByteArray())
        val record = fullBackup()
        val manifest = manifestOf(record)
        val fileEntries = manifest.entries.filter { it.name.startsWith(BackupFormat.ATTACHMENTS_PREFIX) }
        assertEquals(2, fileEntries.size)
        assertEquals(2, manifest.fileCount)
        listOf(p1, p2).forEach { p ->
            val entry = fileEntries.first { it.name == BackupFormat.FILES_PREFIX + p.relativePath }
            assertEquals(p.sizeBytes, entry.sizeBytes)
            assertEquals(p.sha256, entry.sha256)
        }
        wipe()
        assertTrue(restoreFull(record) is AppResult.Success)
        listOf(p1, p2).forEach { p ->
            assertNotNull(db.attachmentDao().getById(p.id))
            assertFileRestored(p)
        }
    }

    // ==================== 2. Scénario EXACT du ticket (passe sur le code actuel) ====================

    @Test
    fun incremental_photoAddedViaOwnerEntity_afterFull_isIncludedAndRestored() = runTest {
        val a = animal("A002")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val base = fullBackup()
        // Photo ajoutée APRÈS la complète, via l'entité propriétaire (chemin AnimalDetailViewModel).
        val photo = newPhoto(EntityTypes.ANIMAL, a.id, "photo-apres-base".toByteArray())
        val inc = incrementalBackup()
        // Le changelog porte bien une ligne attachment/attachment.id (hypothèse du ticket infirmée).
        val changes = db.syncDao().changesSince("test-device", 0, 1000)
        assertTrue(changes.any { it.entityType == EntityTypes.ATTACHMENT && it.entityId == photo.id })
        // Manifeste : le fichier est listé avec taille + SHA-256.
        val manifest = manifestOf(inc)
        val entry = manifest.entries.firstOrNull { it.name == BackupFormat.FILES_PREFIX + photo.relativePath }
        assertNotNull("Le fichier de la pièce jointe doit être listé au manifeste incrémental.", entry)
        assertEquals(photo.sha256, entry!!.sha256)
        // Entrées ZIP réellement présentes : verify déchiffre et contrôle TOUTES les entrées.
        assertTrue(manager.verify(BackupSource.Local(inc.relativePath), password.copyOf()) is AppResult.Success)
        // Restauration sur base vide + stockage vide : complète puis incrément.
        wipe()
        assertTrue(restoreFull(base) is AppResult.Success)
        assertTrue(applyIncremental(inc) is AppResult.Success)
        assertNotNull(db.attachmentDao().getById(photo.id))
        assertFileRestored(photo)
    }

    // ==================== 3. Pièce jointe « directe » (aucune entité propriétaire touchée) ====================

    @Test
    fun incremental_attachmentSavedDirectly_withoutOwnerTouch_isIncluded() = runTest {
        val a = animal("A003")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val base = fullBackup()
        // Enregistrement direct dans attachments (propriétaire FARM : aucune entité métier modifiée).
        val photo = newPhoto(EntityTypes.FARM, EntityTypes.FARM, "photo-directe".toByteArray())
        val inc = incrementalBackup()
        assertNotNull(manifestOf(inc).entries.firstOrNull { it.name == BackupFormat.FILES_PREFIX + photo.relativePath })
        wipe()
        assertTrue(restoreFull(base) is AppResult.Success)
        assertTrue(applyIncremental(inc) is AppResult.Success)
        assertFileRestored(photo)
    }

    // ==================== 4. Suppression logique : tombstone propagé, pas de résurrection ====================

    @Test
    fun incremental_softDelete_propagatesTombstone_withoutBinary() = runTest {
        val a = animal("A004")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val photo = newPhoto(EntityTypes.ANIMAL, a.id, "photo-supprimee".toByteArray())
        val base = fullBackup()
        assertTrue(attachments.deleteAttachment(photo.id) is AppResult.Success)
        val inc = incrementalBackup()
        // Le binaire n'est pas requis pour un tombstone (allActive exclut la ligne supprimée).
        assertTrue(manifestOf(inc).entries.none { it.name == BackupFormat.FILES_PREFIX + photo.relativePath })
        wipe()
        assertTrue(restoreFull(base) is AppResult.Success)
        assertNotNull(db.attachmentDao().getById(photo.id))
        assertTrue(applyIncremental(inc) is AppResult.Success)
        val restored = db.attachmentDao().getById(photo.id)
        assertNotNull("Le tombstone doit voyager dans l'incrément.", restored)
        assertNotNull("La suppression doit être propagée (pas de résurrection silencieuse).", restored!!.deletedAt)
    }

    // ==================== 5. VRAI BUG : binaire manquant → échec explicite (échoue sur le code actuel) ====================

    @Test
    fun incremental_missingBinary_restoreFailsExplicitly_noPartialApply() = runTest {
        val a = animal("A005")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val base = fullBackup()
        val photo = newPhoto(EntityTypes.ANIMAL, a.id, "photo-perdue".toByteArray())
        // Perte de stockage simulée AVANT l'incrément : la ligne voyage, pas le binaire (toléré à la sauvegarde).
        assertTrue(storage.resolve(photo.relativePath).delete())
        val inc = incrementalBackup()
        assertEquals(0, manifestOf(inc).fileCount)
        wipe()
        assertTrue(restoreFull(base) is AppResult.Success)
        val applied = applyIncremental(inc)
        assertTrue(
            "RESTORE-FILES : une pièce jointe active dont le binaire est introuvable doit faire échouer explicitement la restauration, pas réussir silencieusement.",
            applied is AppResult.Failure,
        )
        assertEquals("backup_file_missing", (applied as AppResult.Failure).error.code)
        assertNull("Aucune application partielle : la ligne ne doit pas être insérée.", db.attachmentDao().getById(photo.id))
    }

    // ==================== 6. Divergence SHA-256 ligne/binaire → échec explicite (échoue sur le code actuel) ====================

    @Test
    fun fullRestore_shaMismatchBetweenRowAndBinary_failsExplicitly() = runTest {
        val a = animal("A006")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val photo = newPhoto(EntityTypes.ANIMAL, a.id, "photo-origine".toByteArray())
        // Corruption du stockage APRÈS l'enregistrement : la ligne garde le SHA-256 d'origine.
        storage.resolve(photo.relativePath).writeBytes("contenu-corrompu".toByteArray())
        val record = fullBackup()
        wipe()
        val restored = restoreFull(record)
        assertTrue(
            "RESTORE-FILES : un binaire dont le SHA-256 ne correspond pas à la ligne doit être refusé (backup_invalid).",
            restored is AppResult.Failure,
        )
        assertEquals("backup_invalid", (restored as AppResult.Failure).error.code)
        assertNull("Aucune application partielle.", db.attachmentDao().getById(photo.id))
    }

    // ==================== 7. Compatibilité : binaire absent de l'archive mais déjà présent localement ====================

    @Test
    fun incremental_missingBinaryInArchive_butPresentLocally_succeeds() = runTest {
        val a = animal("A007")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        val base = fullBackup()
        val bytes = "photo-locale".toByteArray()
        val photo = newPhoto(EntityTypes.ANIMAL, a.id, bytes)
        assertTrue(storage.resolve(photo.relativePath).delete())
        val inc = incrementalBackup() // archive SANS le binaire (toléré)
        // Le fichier est de nouveau présent dans le stockage privé (appareil source / chaîne complète).
        storage.resolve(photo.relativePath).apply { parentFile?.mkdirs() }.writeBytes(bytes)
        val applied = applyIncremental(inc)
        assertTrue("La validation doit accepter un binaire déjà présent dans le stockage privé.", applied is AppResult.Success)
        assertFileRestored(photo)
    }

    // ==================== 8. Non-régression : manifeste == fichiers réellement extraits ====================

    @Test
    fun manifest_fileCount_equalsActuallyExtractedFiles() = runTest {
        val a = animal("A008")
        assertTrue(flock.saveAnimal(a) is AppResult.Success)
        newPhoto(EntityTypes.ANIMAL, a.id, "fichier-un".toByteArray())
        newPhoto(EntityTypes.ANIMAL, a.id, "fichier-deux".toByteArray())
        val record = fullBackup()
        val manifest = manifestOf(record)
        val listed = manifest.entries.count { it.name.startsWith(BackupFormat.ATTACHMENTS_PREFIX) }
        assertEquals("fileCount doit égaler le nombre d'entrées fichiers du manifeste.", listed, manifest.fileCount)
        // verify() refuse toute divergence manifeste <-> archive (entrées manquantes ou surnuméraires).
        assertTrue(manager.verify(BackupSource.Local(record.relativePath), password.copyOf()) is AppResult.Success)
        wipe()
        assertTrue(restoreFull(record) is AppResult.Success)
        val extracted = storage.attachmentsDir.walkTopDown().filter { it.isFile }.count()
        assertEquals("Autant de fichiers extraits que listés au manifeste.", manifest.fileCount, extracted)
    }
}