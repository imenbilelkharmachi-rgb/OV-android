package com.ovigest.feature.communication

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.ovigest.core.designsystem.interop.ExternalApps
import com.ovigest.core.designsystem.interop.ShareTarget
import java.io.File

/**
 * Partage 100 % natif du module Communication : ACTION_SEND / SEND_MULTIPLE + FileProvider
 * (grant lecture par URI, ClipData pour les fichiers multiples).
 *
 * LOT INTEROP+ — les ciblages d'applications et les replis sont délégués à [ExternalApps]
 * (design system, source unique) : WhatsApp / Messenger / Gmail directs si installés,
 * sinon repli transparent sur le sélecteur Android. Aucun envoi réseau par OVIGEST :
 * l'app tierce choisie par l'éleveur fait la transmission.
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

    fun shareText(context: Context, text: String, whatsappOnly: Boolean): Boolean =
        if (whatsappOnly) ExternalApps.shareTextTo(context, text, ShareTarget.WHATSAPP)
        else ExternalApps.shareText(context, text)

    /** LOT INTEROP+ — partage texte vers Messenger (repli sélecteur si absent). */
    fun messenger(context: Context, text: String): Boolean =
        ExternalApps.shareTextTo(context, text, ShareTarget.MESSENGER)

    /** ACTION_DIAL : ouvre le composeur SANS permission CALL_PHONE (l'éleveur valide l'appel). */
    fun dial(context: Context, phone: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' })))
        true
    } catch (_: ActivityNotFoundException) { false }

    fun sms(context: Context, phone: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + phone.filter { it.isDigit() || it == '+' })))
        true
    } catch (_: ActivityNotFoundException) { false }

    /**
     * LOT INTEROP+ — e-mail pré-rempli (objet + corps) via Gmail ou tout client mail.
     * [body] optionnel : conserve l'appel historique email(context, address, subject).
     */
    fun email(context: Context, address: String, subject: String, body: String? = null): Boolean =
        ExternalApps.composeEmail(context, address = address, subject = subject, body = body)

    /**
     * LOT INTEROP+ — e-mail avec pièces jointes (dossier PDF + médias) via FileProvider.
     * Gmail ciblé d'abord (mailto ignore les attachments), puis sélecteur des clients mail.
     * [address] null = composeur libre (l'éleveur choisit le destinataire).
     */
    fun emailFiles(
        context: Context,
        authority: String,
        files: List<File>,
        mime: String,
        subject: String,
        body: String,
        address: String?,
    ): Boolean = ExternalApps.composeEmail(
        context = context,
        address = address,
        subject = subject,
        body = body,
        files = files,
        mime = mime,
        authority = authority,
    )
}