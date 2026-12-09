package com.ovigest.feature.flock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ovigest.core.common.interop.DeepLinks
import com.ovigest.core.common.interop.NfcUid
import com.ovigest.core.designsystem.R as DesignR
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LOT INTEROP — badges NFC pour le cheptel (implémentation réelle, matériel requis).
 *
 * Lecture : le mode lecteur (`enableReaderMode`) lit l'UID de tout tag NFC-A/B/F/V
 * présenté ; l'UID est normalisé (NfcUid) puis recherché dans le cheptel (rfidCode).
 * Écriture : un enregistrement NDEF URI `ovigest://animal/<id>` est encodé sur le
 * badge (Ndef writable, ou NdefFormatable pour un badge vierge). Un scan ultérieur
 * du badge par le téléphone ouvre directement la fiche animal (navDeepLink).
 *
 * Garantie de cycle de vie : le mode lecteur est activé à l'entrée du dialogue et
 * DÉSACTIVÉ à sa sortie (DisposableEffect.onDispose), y compris rotation/annulation.
 * Aucun tag n'est traité deux fois (AtomicBoolean) ; les E/S NFC restent sur le
 * thread du callback système, jamais sur le thread principal.
 */

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private val READER_FLAGS =
    NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
        NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
        NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

/** Dialogue de LECTURE : approche du badge → [onUid] (UID hex canonique) une seule fois. */
@Composable
fun NfcReadDialog(onUid: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val adapter = remember { context.getSystemService(NfcAdapter::class.java) }
    val activity = remember { context.findActivity() }
    if (adapter == null || activity == null) {
        NfcMessageDialog(stringResource(DesignR.string.interop_nfc_unavailable), onDismiss)
        return
    }
    if (!adapter.isEnabled) {
        NfcMessageDialog(stringResource(DesignR.string.interop_nfc_disabled), onDismiss)
        return
    }
    DisposableEffect(adapter, activity) {
        val delivered = AtomicBoolean(false)
        val callback = NfcAdapter.ReaderCallback { tag ->
            val uid = NfcUid.format(tag.id ?: ByteArray(0))
            if (uid.isNotEmpty() && delivered.compareAndSet(false, true)) {
                activity.runOnUiThread { onUid(uid) }
            }
        }
        adapter.enableReaderMode(activity, callback, READER_FLAGS, null)
        onDispose { adapter.disableReaderMode(activity) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.interop_nfc_title)) },
        text = { Text(stringResource(DesignR.string.interop_nfc_waiting)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) } },
    )
}

private sealed interface NfcWriteStatus {
    data object Waiting : NfcWriteStatus
    data object Success : NfcWriteStatus
    data object Error : NfcWriteStatus
}

/** Dialogue d'ÉCRITURE : encode le lien de fiche [animalId] sur le badge présenté. */
@Composable
fun NfcWriteDialog(animalId: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val adapter = remember { context.getSystemService(NfcAdapter::class.java) }
    val activity = remember { context.findActivity() }
    if (adapter == null || activity == null) {
        NfcMessageDialog(stringResource(DesignR.string.interop_nfc_unavailable), onDismiss)
        return
    }
    if (!adapter.isEnabled) {
        NfcMessageDialog(stringResource(DesignR.string.interop_nfc_disabled), onDismiss)
        return
    }
    var status by remember { mutableStateOf<NfcWriteStatus>(NfcWriteStatus.Waiting) }
    DisposableEffect(adapter, activity, animalId) {
        val handled = AtomicBoolean(false)
        val callback = NfcAdapter.ReaderCallback { tag ->
            if (handled.compareAndSet(false, true)) {
                // E/S bloquantes sur le thread du callback NFC (jamais le main thread).
                val ok = writeUriTag(tag, DeepLinks.animal(animalId))
                activity.runOnUiThread { status = if (ok) NfcWriteStatus.Success else NfcWriteStatus.Error }
            }
        }
        adapter.enableReaderMode(activity, callback, READER_FLAGS, null)
        onDispose { adapter.disableReaderMode(activity) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.interop_nfc_write)) },
        text = {
            Text(
                stringResource(
                    when (status) {
                        NfcWriteStatus.Waiting -> DesignR.string.interop_nfc_write_hint
                        NfcWriteStatus.Success -> DesignR.string.interop_nfc_success
                        NfcWriteStatus.Error -> DesignR.string.interop_nfc_error
                    },
                ),
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) } },
    )
}

@Composable
private fun NfcMessageDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.interop_nfc_title)) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) } },
    )
}

/**
 * Écriture NDEF réelle : tag déjà formaté (Ndef writable, capacité vérifiée) ou
 * tag vierge (NdefFormatable.format). Toute erreur (E/S, tag retiré, verrouillé,
 * capacité insuffisante, technologie non supportée) → false, jamais de crash.
 */
private fun writeUriTag(tag: Tag, uri: String): Boolean = runCatching {
    val message = NdefMessage(arrayOf(NdefRecord.createUri(uri)))
    val ndef = Ndef.get(tag)
    if (ndef != null) {
        ndef.connect()
        try {
            if (!ndef.isWritable || ndef.maxSize < message.toByteArray().size) return@runCatching false
            ndef.writeNdefMessage(message)
        } finally {
            runCatching { ndef.close() }
        }
        true
    } else {
        val formatable = NdefFormatable.get(tag) ?: return@runCatching false
        formatable.connect()
        try {
            formatable.format(message)
        } finally {
            runCatching { formatable.close() }
        }
        true
    }
}.getOrDefault(false)