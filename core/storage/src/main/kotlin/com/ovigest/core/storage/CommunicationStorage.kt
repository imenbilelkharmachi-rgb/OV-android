package com.ovigest.core.storage

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT COMMUNICATION — stockage privé dédié (même politique que PrivateStorage : aucun stockage externe public).
 *   filesDir/communication/media   photos/vidéos/audio/documents importés (copies privées)
 *   filesDir/communication/outbox  dossiers PDF générés (nettoyage automatique > 7 jours)
 *   filesDir/communication/exports exports vCard du carnet (LOT C5, nettoyage > 7 jours)
 * Partage UNIQUEMENT via FileProvider, autorité dédiée (aucune collision avec le provider des rapports).
 *
 * CORRECTIF — les erreurs métier sont levées via [AppException] (seul sous-type de Throwable
 * reconnu par appResultOf). appError(...) retourne un AppError (PAS un Throwable) : il doit
 * être enveloppé dans AppException, jamais lancé directement.
 */
@Singleton
class CommunicationStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    val authority: String = "${context.packageName}.communication.fileprovider"

    private val mediaDir = File(context.filesDir, "communication/media").apply { mkdirs() }
    private val outboxDir = File(context.filesDir, "communication/outbox").apply { mkdirs() }
    private val exportsDir = File(context.filesDir, "communication/exports").apply { mkdirs() }

    data class Imported(val file: File, val mimeType: String, val sizeBytes: Long)

    fun mediaFile(fileName: String): File = File(mediaDir, fileName)

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, authority, file)

    /** Cible d'une capture photo (TakePicture) : fichier privé + URI partageable vers l'app caméra. */
    suspend fun newCameraTarget(): Pair<String, Uri> = withContext(io) {
        val file = File(mediaDir, "${newUuid()}.jpg")
        file.name to FileProvider.getUriForFile(context, authority, file)
    }

    /** Copie bornée d'un contenu (galerie/SAF/enregistreur) vers le stockage privé. Rejet > 25 Mo. */
    suspend fun import(uri: Uri): AppResult<Imported> = appResultOf {
        withContext(io) {
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
            val target = File(mediaDir, "${newUuid()}.$ext")
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw AppException(appError("comm_import", "comm_error_import"))
                var total = 0L
                input.use { src ->
                    FileOutputStream(target).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = src.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) {
                                throw AppException(appError("comm_too_large", "comm_error_too_large"))
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
                Imported(target, mime, total)
            } catch (ce: CancellationException) {
                target.delete()
                throw ce
            } catch (e: AppException) {
                target.delete()
                throw e
            } catch (e: Exception) {
                target.delete()
                throw AppException(appError("comm_import", "comm_error_import").copy(cause = e))
            }
        }
    }

    /** Fichier de sortie PDF + nettoyage des dossiers de plus de 7 jours. */
    suspend fun newOutboxFile(baseName: String): File = withContext(io) {
        val cutoff = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        outboxDir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
        File(outboxDir, "$baseName.pdf")
    }

    /**
     * LOT C5 — fichier d'export texte (carnet vCard) + nettoyage > 7 jours
     * (même politique que l'outbox). Déclaré dans comm_file_paths.xml du FileProvider.
     */
    suspend fun newExportFile(baseName: String, extension: String): File = withContext(io) {
        val cutoff = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        exportsDir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
        File(exportsDir, "$baseName.$extension")
    }

    suspend fun deleteMediaFile(fileName: String) = withContext(io) {
        // Défense en profondeur : refuse tout chemin sortant du dossier média.
        val f = mediaFile(fileName)
        if (f.parentFile == mediaDir) f.delete()
        Unit
    }

    private companion object {
        const val MAX_BYTES = 25L * 1024 * 1024
    }
}