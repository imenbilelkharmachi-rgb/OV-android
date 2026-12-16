package com.ovigest.feature.resources

import android.net.Uri
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppError
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.repository.AttachmentRepository
import com.ovigest.core.storage.ImportedFileCopier
import com.ovigest.core.storage.PrivateStorage
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LOT RESSOURCES+ — pipeline d'import de fichiers UNIQUE du module (correctif G9 :
 * la logique était dupliquée entre ResourcesViewModel.importFile et
 * ResourceSaveViewModel.save). Les deux écrans consomment désormais ce composant.
 *
 * Étapes (inchangées côté stockage) : copie bornée vers le stockage privé + SHA-256
 * en flux (ImportedFileCopier), puis enregistrement via AttachmentRepository
 * (transaction + changelog + tombstones — sync intacte).
 *
 * DÉ-DUPLICATION (G8) : si un fichier actif de MÊME contenu (SHA-256) existe DÉJÀ
 * pour la MÊME association, la copie fraîche est supprimée et aucun doublon n'est
 * créé (message informationnel côté UI). La dé-duplication est volontairement
 * limitée à une même association : pas de fichier physique partagé entre plusieurs
 * lignes, donc aucune référence comptée à gérer à la suppression — zéro risque sync.
 * En cas d'échec d'enregistrement, la copie fraîche orpheline est nettoyée.
 */
@Singleton
class ResourceFileImporter @Inject constructor(
    private val fileCopier: ImportedFileCopier,
    private val attachmentRepository: AttachmentRepository,
    private val storage: PrivateStorage,
    private val clock: AppClock,
) {

    sealed interface Outcome {
        /** Nouveau fichier enregistré (métadonnées à jour). */
        data class Imported(val attachment: Attachment) : Outcome
        /** Contenu déjà présent pour cette association : aucun doublon créé. */
        data class Duplicate(val existing: Attachment) : Outcome
        /** Échec (copie ou enregistrement) : clé d'erreur stable, jamais silencieuse. */
        data class Failed(val error: AppError) : Outcome
    }

    suspend fun import(uri: Uri, ownerType: String?, ownerId: String?): Outcome {
        val targetType = ownerType ?: EntityTypes.FARM
        val targetId = ownerId ?: EntityTypes.FARM
        return when (val copied = fileCopier.import(uri)) {
            is AppResult.Failure -> Outcome.Failed(copied.error)
            is AppResult.Success -> {
                val file = copied.data
                val existing = attachmentRepository.allActive().firstOrNull {
                    it.sha256 == file.sha256 && it.ownerType == targetType && it.ownerId == targetId
                }
                if (existing != null) {
                    runCatching { storage.delete(file.relativePath) }
                    Outcome.Duplicate(existing)
                } else {
                    val kind = if (file.mimeType?.startsWith("image/") == true) AttachmentKind.PHOTO else AttachmentKind.DOCUMENT
                    val now = clock.now()
                    val result = attachmentRepository.saveAttachment(
                        Attachment(
                            id = newUuid(), ownerType = targetType, ownerId = targetId,
                            kind = kind, fileName = file.fileName, relativePath = file.relativePath,
                            mimeType = file.mimeType, sizeBytes = file.sizeBytes, sha256 = file.sha256,
                            createdAt = now, updatedAt = now,
                        ),
                    )
                    when (result) {
                        is AppResult.Success -> Outcome.Imported(result.data)
                        is AppResult.Failure -> {
                            runCatching { storage.delete(file.relativePath) }
                            Outcome.Failed(result.error)
                        }
                    }
                }
            }
        }
    }
}