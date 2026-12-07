package com.ovigest.core.storage

import android.content.Context
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.appError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Layout du stockage privé (aucun stockage externe public) :
 *  filesDir/attachments   photos & documents métier (inclus dans la sauvegarde chiffrée LOT 2)
 *  filesDir/backups       archives exportées
 *  filesDir/reports       rapports générés (LOT 1 : CSV/JSON, partage FileProvider contrôlé)
 *  filesDir/sync/incoming chunks reçus (LOT 3)
 *  cacheDir/tmp           temporaires d'import (nettoyables)
 *
 * [resolve] est la SEULE porte d'entrée pour convertir un chemin relatif en File :
 * protection zip-slip (traversée de chemin) pour les restaurations et la sync.
 */
@Singleton
class PrivateStorage @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val attachmentsDir: File get() = dir("attachments")
    val backupsDir: File get() = dir("backups")
    val reportsDir: File get() = dir("reports")
    val syncIncomingDir: File get() = File(dir("sync"), "incoming").apply { mkdirs() }
    val tempDir: File get() = File(context.cacheDir, "tmp").apply { mkdirs() }

    fun newRelativePath(extension: String): String = "attachments/${newUuid()}.$extension"

    /** Résout un chemin relatif sous filesDir en refusant toute sortie du répertoire (zip-slip). */
    fun resolve(relativePath: String): File {
        val normalized = relativePath.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.split('/').any { it == ".." || it.isEmpty() }) {
            throw AppException(appError("path_traversal", "error_path_traversal"))
        }
        val base = context.filesDir.canonicalFile
        val target = File(base, normalized).canonicalFile
        if (!target.toPath().startsWith(base.toPath())) {
            throw AppException(appError("path_traversal", "error_path_traversal"))
        }
        return target
    }

    fun delete(relativePath: String): Boolean = resolve(relativePath).delete()
    fun sizeOf(relativePath: String): Long = resolve(relativePath).length()

    private fun dir(name: String): File = File(context.filesDir, name).apply { mkdirs() }
}