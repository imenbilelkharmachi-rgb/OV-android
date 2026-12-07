package com.ovigest.feature.communication

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Partage 100 % natif : ACTION_SEND / SEND_MULTIPLE + FileProvider (grant lecture par URI, ClipData
 * pour les fichiers multiples). WhatsApp direct si installé (queries manifest), sinon repli chooser.
 * Aucun envoi réseau par OVIGEST : l'app tierce choisie par l'éleveur fait la transmission.
 */
object ShareLauncher {

    fun shareFiles(
        context: Context,
        authority: String,
        files: List<File>,
        mime: String,
        subject: String,
        text: String,
        whatsappOnly: Boolean = false,
    ): Boolean {
        if (files.isEmpty()) return false
        val uris = try {
            files.map { FileProvider.getUriForFile(context, authority, it) }
        } catch (_: IllegalArgumentException) {
            // Fichier hors des chemins déclarés du FileProvider : partage impossible, pas de crash.
            return false
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = mime
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(subject, uris[0]).also { clip ->
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        }
        intent.putExtra(Intent.EXTRA_SUBJECT, subject)
        intent.putExtra(Intent.EXTRA_TEXT, text)

        if (whatsappOnly) {
            for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                val wa = Intent(intent).setPackage(pkg)
                try {
                    context.startActivity(wa)
                    return true
                } catch (_: ActivityNotFoundException) {
                    /* essaie le suivant */
                } catch (_: SecurityException) {
                    /* essaie le suivant */
                }
            }
            // WhatsApp absent → repli transparent sur le sélecteur Android.
        }
        val chooser = Intent.createChooser(intent, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun shareText(context: Context, text: String, whatsappOnly: Boolean): Boolean {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        if (whatsappOnly) {
            for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                try {
                    context.startActivity(Intent(intent).setPackage(pkg))
                    return true
                } catch (_: ActivityNotFoundException) { }
            }
        }
        return try {
            context.startActivity(Intent.createChooser(intent, null))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** ACTION_DIAL : ouvre le composeur SANS permission CALL_PHONE (l'éleveur valide l'appel). */
    fun dial(context: Context, phone: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' })))
        true
    } catch (_: ActivityNotFoundException) { false }

    fun sms(context: Context, phone: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + phone.filter { it.isDigit() || it == '+' })))
        true
    } catch (_: ActivityNotFoundException) { false }

    fun email(context: Context, address: String, subject: String): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(address)))
                .putExtra(Intent.EXTRA_SUBJECT, subject)
        )
        true
    } catch (_: ActivityNotFoundException) { false }
}