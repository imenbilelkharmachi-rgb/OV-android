package com.ovigest.core.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.security.Sha256
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Descripteur d'un fichier copié dans le stockage privé (métadonnées pour la table attachments). */
data class StoredFile(
    val fileName: String,
    val relativePath: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val sha256: String,
)

/**
 * Copie TOUT fichier importé (photo, document vétérinaire…) dans le stockage privé.
 * - limite de taille appliquée PENDANT la copie (pas de lecture intégrale en mémoire) ;
 * - SHA-256 calculé en flux ;
 * - nom assaini (aucun chemin client conservé) ;
 * - échec → temporaire supprimé, AppResult.Failure.
 *
 * CORRECTIF CRITIQUE S1 : le fichier temporaire est nommé par UUID (et non par
 * System.currentTimeMillis()). Deux imports concurrents dans la même milliseconde
 * partageaient le MÊME temporaire : octets entrelacés → fichier publié corrompu,
 * SHA-256 en base incompatible avec le contenu réel → pièce jointe définitivement
 * rejetée par la sync (vérification SHA) et par la vérification de sauvegarde.
 * L'UUID garantit l'unicité quel que soit le degré de concurrence.
 */
@Singleton
class ImportedFileCopier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: PrivateStorage,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun import(uri: Uri, maxBytes: Long = DEFAULT_MAX_BYTES): AppResult<StoredFile> = appResultOf {
        withContext(io) {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)
            var displayName = "import"
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) displayName = cursor.getString(index) ?: "import"
            }
            val safeName = sanitizeName(displayName)
            val extension = safeName.substringAfterLast('.', "").ifBlank { extensionFor(mimeType) }
            val temp = File(storage.tempDir, "import-${newUuid()}")
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                val input = resolver.openInputStream(uri)
                    ?: throw AppException(appError("import_unreadable", "error_import_unreadable"))
                input.use { source ->
                    FileOutputStream(temp).use { out ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = source.read(buffer)
                            if (read == -1) break
                            if (read == 0) continue
                            total += read
                            if (total > maxBytes) throw AppException(appError("import_too_large", "error_import_too_large"))
                            digest.update(buffer, 0, read)
                            out.write(buffer, 0, read)
                        }
                    }
                }
                if (total == 0L) throw AppException(appError("import_empty", "error_import_empty"))
                val relativePath = storage.newRelativePath(extension)
                val target = storage.resolve(relativePath)
                target.parentFile?.mkdirs()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                StoredFile(
                    fileName = safeName,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    sizeBytes = total,
                    sha256 = digest.digest().joinToString("") { "%02x".format(it) },
                )
            } catch (t: Throwable) {
                temp.delete()
                throw t
            }
        }
    }

    /**
     * LOT 1 (A11) : préserve les lettres/chiffres UNICODE (arabe inclus) — une app
     * arabe-first ne doit pas effacer les noms de fichiers arabes. Seuls les caractères
     * dangereux/parasites sont remplacés ; aucun séparateur de chemin ne subsiste.
     */
    private fun sanitizeName(name: String): String =
        name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^\\p{L}\\p{N}._\\-]"), "_")
            .take(120)
            .ifBlank { "import" }

    private fun extensionFor(mime: String?): String = when {
        mime == null -> "bin"
        mime.startsWith("image/") -> mime.substringAfterLast('/').replace("jpeg", "jpg")
        mime == "application/pdf" -> "pdf"
        mime.startsWith("text/") -> "txt"
        else -> "bin"
    }

    private companion object { const val DEFAULT_MAX_BYTES = 25L * 1024 * 1024 }
}