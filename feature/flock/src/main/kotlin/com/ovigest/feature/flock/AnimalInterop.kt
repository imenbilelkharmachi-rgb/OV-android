package com.ovigest.feature.flock

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.common.interop.DeepLinks
import com.ovigest.core.designsystem.component.QrImage
import com.ovigest.core.designsystem.component.categoryLabel
import com.ovigest.core.designsystem.component.lifeStatusLabel
import com.ovigest.core.designsystem.component.qrBitmap
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.domain.model.Animal
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * LOT INTEROP — QR de fiche, partage et badge NFC (fiche animal).
 *
 * - QR : encode `ovigest://animal/<id>` (DeepLinks, source de vérité commune avec
 *   les badges NFC et les navDeepLink). Affiché, partageable en PNG (FileProvider
 *   existant, dossier cache tmp/ déjà déclaré dans file_paths.xml), imprimable.
 * - Partage de fiche : résumé textuel localisé (ACTION_SEND + chooser système),
 *   réutilisable dans SMS/e-mail/WhatsApp — aucune donnée envoyée sans action de l'utilisateur.
 * - Badge NFC : délègue à NfcWriteDialog (NDEF URI réel).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimalInteropSection(animal: Animal, breedName: String?, lotName: String?) {
    var showQr by remember { mutableStateOf(false) }
    var showNfc by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { showQr = true }) { Text(stringResource(DesignR.string.interop_qr_share)) }
        OutlinedButton(onClick = { showNfc = true }) { Text(stringResource(DesignR.string.interop_nfc_write)) }
    }
    if (showQr) QrShareDialog(animal, breedName, lotName) { showQr = false }
    if (showNfc) NfcWriteDialog(animal.id) { showNfc = false }
}

@Composable
private fun QrShareDialog(animal: Animal, breedName: String?, lotName: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uri = remember(animal.id) { DeepLinks.animal(animal.id) }
    val sheet = animalSheetText(animal, breedName, lotName)
    val shareQrTitle = stringResource(DesignR.string.interop_share_qr)
    val shareSheetTitle = stringResource(DesignR.string.interop_share_sheet)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.interop_qr_title)) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QrImage(uri)
                Text(
                    stringResource(DesignR.string.interop_qr_hint),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    uri,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { shareQrPng(context, animal.internalCode, uri, shareQrTitle) }) {
                        Text(stringResource(DesignR.string.interop_share_qr))
                    }
                    OutlinedButton(onClick = { shareText(context, sheet, shareSheetTitle) }) {
                        Text(stringResource(DesignR.string.interop_share_sheet))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) } },
    )
}

/** Résumé de fiche localisé, construit avec les libellés du design system (fr/ar/en). */
@Composable
private fun animalSheetText(animal: Animal, breedName: String?, lotName: String?): String {
    val locale = Locale.getDefault()
    val lines = mutableListOf<String>()
    lines += stringResource(DesignR.string.app_name) + " — " + stringResource(DesignR.string.tab_identity)
    lines += stringResource(DesignR.string.internal_code) + ": " + animal.internalCode
    animal.earTag?.let { lines += stringResource(DesignR.string.ear_tag) + ": " + it }
    breedName?.let { lines += stringResource(DesignR.string.breed) + ": " + it }
    lines += stringResource(DesignR.string.sex) + ": " + stringResource(sexLabel(animal.sex))
    lines += stringResource(DesignR.string.category) + ": " + stringResource(categoryLabel(animal.category))
    lines += stringResource(DesignR.string.life_status) + ": " + stringResource(lifeStatusLabel(animal.lifeStatus))
    animal.birthDate?.let { lines += stringResource(DesignR.string.birth_date) + ": " + Formatters.date(it, locale) }
    lotName?.let { lines += stringResource(DesignR.string.lot) + ": " + it }
    lines += DeepLinks.animal(animal.id)
    return lines.joinToString("\n")
}

/** Partage texte via le chooser système (SMS, e-mail, WhatsApp… aucun destinataire imposé). */
private fun shareText(context: Context, text: String, title: String) {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, title))
    }
}

/**
 * Partage du QR en PNG : fichier temporaire dans cache/tmp (déjà couvert par
 * file_paths.xml), URI FileProvider non exportée, lecture seule accordée au chooser.
 */
private fun shareQrPng(context: Context, code: String, content: String, title: String) {
    runCatching {
        val bitmap = qrBitmap(content) ?: return
        val dir = File(context.cacheDir, "tmp").apply { mkdirs() }
        val safe = code.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "qr-$safe.png")
        FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}