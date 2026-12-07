package com.ovigest.core.backup

import com.ovigest.core.common.result.AppException
import com.ovigest.core.security.Sha256
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.security.SecureRandom

/**
 * Tests JVM du conteneur d'archive (LOT 1) : round-trip, altération, troncature,
 * réordonnancement, mauvaise clé, header altéré. Exécution : ./gradlew :core:backup:testDebugUnitTest
 */
class BackupArchiveTest {

    private val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val header = BackupHeader(
        kind = BackupKind.FULL, keyMode = BackupKeyMode.PASSWORD,
        createdAtEpochMillis = 0, deviceId = "test-device", schemaVersion = 3, appVersion = "test",
    )
    private val headerJson = BackupJson.instance.encodeToString(BackupHeader.serializer(), header)

    private fun writeArchive(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = BackupArchiveWriter(out, headerJson, key)
        entries.forEach { (name, content) ->
            writer.writeEntry(name, content.size.toLong(), ByteArrayInputStream(content))
        }
        writer.finish()
        return out.toByteArray()
    }

    private fun readAll(bytes: ByteArray, readKey: ByteArray = key): List<Pair<String, ByteArray>> {
        val din = DataInputStream(ByteArrayInputStream(bytes))
        val (_, hash) = BackupArchiveReader.readHeader(din)
        val reader = BackupArchiveReader(din, readKey, hash)
        val result = mutableListOf<Pair<String, ByteArray>>()
        while (true) {
            val entry = reader.nextEntry() ?: break
            val buffer = ByteArrayOutputStream()
            BackupArchiveReader.copyExactly(reader.content, entry.size, buffer)
            result += entry.name to buffer.toByteArray()
        }
        return result
    }

    /** Offsets des frames chiffrées (après magic + longueur + header). */
    private fun frameOffsets(bytes: ByteArray): List<Int> {
        val headerLength = ((bytes[8].toInt() and 0xFF) shl 24) or ((bytes[9].toInt() and 0xFF) shl 16) or
            ((bytes[10].toInt() and 0xFF) shl 8) or (bytes[11].toInt() and 0xFF)
        var offset = 12 + headerLength
        val offsets = mutableListOf<Int>()
        while (offset < bytes.size) {
            offsets += offset
            val frameLength = ((bytes[offset].toInt() and 0xFF) shl 24) or ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or (bytes[offset + 3].toInt() and 0xFF)
            offset += 4 + frameLength
        }
        return offsets
    }

    @Test
    fun roundTrip_preservesEntriesAndChecksums() {
        val manifest = """{"entries":[]}""".toByteArray()
        val data = ByteArray(300_000).also { SecureRandom().nextBytes(it) }
        val archive = writeArchive(listOf("manifest.json" to manifest, "db/animals.json" to data))
        val read = readAll(archive)
        assertEquals(2, read.size)
        assertEquals("manifest.json", read[0].first)
        assertArrayEquals(manifest, read[0].second)
        assertEquals(Sha256.hex(data), Sha256.hex(read[1].second))
    }

    @Test
    fun wrongKey_fails() {
        val archive = writeArchive(listOf("manifest.json" to "{}".toByteArray()))
        val wrong = ByteArray(32).also { SecureRandom().nextBytes(it) }
        try {
            readAll(archive, wrong)
            fail("Une mauvaise clé doit être refusée.")
        } catch (expected: AppException) {
            assertEquals("backup_invalid", expected.error.code)
        }
    }

    @Test
    fun tamperedPayload_fails() {
        val archive = writeArchive(listOf("manifest.json" to ByteArray(2048)))
        val offsets = frameOffsets(archive)
        val target = offsets.first() + 20 // dans l'IV/ciphertext du premier chunk
        archive[target] = (archive[target].toInt() xor 0x01).toByte()
        try {
            readAll(archive)
            fail("Une altération doit être refusée.")
        } catch (expected: AppException) {
            assertEquals("backup_invalid", expected.error.code)
        }
    }

    @Test
    fun truncatedArchive_fails() {
        val archive = writeArchive(listOf("manifest.json" to ByteArray(2048)))
        val offsets = frameOffsets(archive)
        val truncated = archive.copyOf(offsets.last()) // supprime le chunk final authentifié
        try {
            readAll(truncated)
            fail("Une troncature doit être refusée.")
        } catch (expected: AppException) {
            assertEquals("backup_invalid", expected.error.code)
        }
    }

    @Test
    fun reorderedChunks_fails() {
        // Entrée > 2 Mio → au moins 2 chunks pleins ; on échange les deux premiers frames.
        val big = ByteArray(2_500_000).also { SecureRandom().nextBytes(it) }
        val archive = writeArchive(listOf("manifest.json" to big))
        val offsets = frameOffsets(archive)
        assertTrue(offsets.size >= 3)
        val first = archive.copyOfRange(offsets[0], offsets[1])
        val second = archive.copyOfRange(offsets[1], offsets[2])
        System.arraycopy(second, 0, archive, offsets[0], second.size)
        System.arraycopy(first, 0, archive, offsets[0] + second.size, first.size)
        try {
            readAll(archive)
            fail("Un réordonnancement doit être refusé (AAD index).")
        } catch (expected: AppException) {
            assertEquals("backup_invalid", expected.error.code)
        }
    }

    @Test
    fun tamperedHeader_fails() {
        val archive = writeArchive(listOf("manifest.json" to "{}".toByteArray()))
        archive[14] = (archive[14].toInt() xor 0x01).toByte() // dans le JSON header
        try {
            readAll(archive)
            fail("Un header altéré doit être refusé (AAD = SHA-256 header).")
        } catch (expected: AppException) {
            // JSON possiblement invalide ou AAD cassé : les deux sont des refus.
            assertTrue(expected.error.code == "backup_invalid" || expected.error.code == "backup_version")
        }
    }
}