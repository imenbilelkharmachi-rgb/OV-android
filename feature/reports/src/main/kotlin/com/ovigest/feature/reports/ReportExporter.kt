package com.ovigest.feature.reports

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.common.result.appResultOf
import com.ovigest.core.storage.PrivateStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ExportedReport(val uri: Uri, val mimeType: String, val fileName: String)

/** Métadonnées de rendu communes CSV/PDF (libellés dans la langue active, RTL arabe). */
data class ReportRenderMeta(
    val farmName: String?,
    val generatedAtLabel: String,
    val periodLabel: String,
    val pageLabel: String,
    val locale: Locale,
    val rtl: Boolean,
)

/**
 * Écrit le rapport dans le stockage PRIVÉ (filesDir/reports) puis fournit une Uri
 * FileProvider partageable (lecture seule, temporaire). Aucun stockage public.
 * PDF natif paginé (PdfReportRenderer), CSV localisé (ReportCsvRenderer pur), JSON sérialisé.
 * Rétention 30 fichiers, re-partage depuis l'historique.
 */
@Singleton
class ReportExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: PrivateStorage,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    suspend fun export(
        document: ReportDocument,
        format: ReportFormat,
        baseName: String,
        meta: ReportRenderMeta,
    ): AppResult<ExportedReport> = appResultOf {
        withContext(io) {
            val fileName = "$baseName-${System.currentTimeMillis()}.${format.extension}"
            val file = File(storage.reportsDir, fileName)
            when (format) {
                ReportFormat.CSV -> file.writeText(
                    ReportCsvRenderer.render(document, meta.generatedAtLabel, meta.periodLabel),
                    Charsets.UTF_8,
                )
                ReportFormat.JSON -> file.writeText(
                    json.encodeToString(ReportDocument.serializer(), document),
                    Charsets.UTF_8,
                )
                ReportFormat.PDF -> FileOutputStream(file).use { out ->
                    PdfReportRenderer().render(document, meta, out)
                }
            }
            prune()
            exported(file, format.mimeType)
        }
    }

    /** Re-partage d'un fichier déjà exporté (historique). Nom validé, existence vérifiée. */
    suspend fun historyShare(fileName: String): AppResult<ExportedReport> = appResultOf {
        withContext(io) {
            if (!ReportStore.isSafeName(fileName)) {
                throw AppException(appError("not_found", "error_not_found"))
            }
            val file = File(storage.reportsDir, fileName)
            if (!file.isFile) throw AppException(appError("not_found", "error_not_found"))
            exported(file, mimeOf(fileName.substringAfterLast('.', "")))
        }
    }

    /**
     * Intent de partage ACTION_SEND.
     * CORRECTIF : ClipData + grant de lecture propagé AU CHOISER (pattern ShareLauncher) —
     * sans cela, certaines apps cibles ne reçoivent pas le grant temporaire sur l'Uri.
     */
    fun shareIntent(exported: ExportedReport): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = exported.mimeType
            putExtra(Intent.EXTRA_STREAM, exported.uri)
            putExtra(Intent.EXTRA_SUBJECT, exported.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(exported.fileName, exported.uri)
        }
        return Intent.createChooser(send, exported.fileName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun exported(file: File, mimeType: String): ExportedReport {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return ExportedReport(uri, mimeType, file.name)
    }

    /** Rétention : les 30 exports les plus récents sont conservés, les autres purgés. */
    private fun prune() {
        storage.reportsDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(ReportStore.RETENTION)
            ?.forEach { it.delete() }
    }

    private fun mimeOf(extension: String): String = when (extension.lowercase(Locale.ROOT)) {
        "csv" -> "text/csv"
        "json" -> "application/json"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }
}