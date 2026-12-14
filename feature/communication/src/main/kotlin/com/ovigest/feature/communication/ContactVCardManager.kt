package com.ovigest.feature.communication

import android.content.Context
import android.net.Uri
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.storage.CommunicationStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT C5 — IO vCard du carnet (lecture bornée SAF, export privé, écriture SAF).
 * Même politique que CommunicationStorage : erreurs métier via AppException, jamais
 * de crash, annulation propagée. Aucun envoi réseau : le partage passe par le
 * sélecteur Android (ShareLauncher) ou l'enregistrement choisi par l'éleveur (SAF).
 */
@Singleton
class ContactVCardManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: CommunicationStorage,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    val authority: String get() = storage.authority

    /** Lecture UTF-8 bornée (1 Mo) d'un contenu SAF ; BOM toléré. */
    suspend fun readBounded(uri: Uri): AppResult<String> = appResultOf {
        withContext(io) {
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw AppException(appError("comm_import", "comm_error_import"))
                input.use { src ->
                    val buffer = ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var total = 0
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_TEXT_BYTES) {
                            throw AppException(appError("comm_too_large", "comm_error_too_large"))
                        }
                        buffer.write(buf, 0, n)
                    }
                    String(buffer.toByteArray(), Charsets.UTF_8).removePrefix("\uFEFF")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: AppException) {
                throw e
            } catch (e: Exception) {
                throw AppException(appError("comm_import", "comm_error_import").copy(cause = e))
            }
        }
    }

    /** Écrit le carnet dans le stockage privé d'export (partageable via FileProvider). */
    suspend fun exportFile(baseName: String, content: String): AppResult<File> = appResultOf {
        withContext(io) {
            try {
                val file = storage.newExportFile(baseName, "vcf")
                file.writeText(content, Charsets.UTF_8)
                file
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                throw AppException(appError("comm_storage", "comm_error_storage").copy(cause = e))
            }
        }
    }

    /** Écriture directe vers une destination SAF choisie par l'éleveur (CreateDocument). */
    suspend fun writeTo(uri: Uri, content: String): AppResult<Unit> = appResultOf {
        withContext(io) {
            try {
                val out = context.contentResolver.openOutputStream(uri)
                    ?: throw AppException(appError("comm_storage", "comm_error_storage"))
                out.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: AppException) {
                throw e
            } catch (e: Exception) {
                throw AppException(appError("comm_storage", "comm_error_storage").copy(cause = e))
            }
        }
    }

    private companion object {
        const val MAX_TEXT_BYTES = 1 * 1024 * 1024
    }
}