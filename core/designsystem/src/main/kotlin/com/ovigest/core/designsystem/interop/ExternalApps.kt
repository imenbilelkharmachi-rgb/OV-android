package com.ovigest.core.designsystem.interop

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.core.content.FileProvider
import com.ovigest.core.common.interop.AppLinks
import com.ovigest.core.common.interop.ExternalLinkKind
import com.ovigest.core.common.interop.ExternalLinks
import com.ovigest.core.common.interop.GeoLinks
import com.ovigest.core.common.interop.GeoPoint
import java.io.File

/** Applications cibles d'un partage rapide (repli transparent sur le sélecteur Android). */
enum class ShareTarget { WHATSAPP, MESSENGER, FACEBOOK, GMAIL }

/**
 * LOT INTEROP+ — lanceur UNIQUE des interactions natives avec les applications externes
 * (YouTube, Gmail, Google Maps, Facebook, Messenger, WhatsApp, agenda, contacts système).
 *
 * Principes (alignés sur le reste de l'application) :
 *  - 100 % hors ligne pour OVIGEST : aucun envoi réseau par l'app ; l'application tierce
 *    choisie par l'éleveur fait la transmission, après une action explicite ;
 *  - aucune permission dangereuse : ACTION_VIEW / SEND / SENDTO / INSERT / PICK uniquement
 *    (l'agenda et les contacts reçoivent des valeurs pré-remplies, l'utilisateur valide) ;
 *  - robustesse : toute absence d'application compatible renvoie false, jamais de crash ;
 *  - ciblage direct (setPackage) déclaré dans le manifeste du design system (queries),
 *    avec repli systématique sur le sélecteur Android ou le navigateur.
 *
 * La construction des URI est déléguée à [AppLinks] / [GeoLinks] / [ExternalLinks]
 * (core:common, JVM pur, testé unitairement) : une seule source de vérité.
 */
object ExternalApps {

    private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    private const val MAPS_PACKAGE = "com.google.android.apps.maps"

    private val TARGET_PACKAGES: Map<ShareTarget, List<String>> = mapOf(
        ShareTarget.WHATSAPP to listOf("com.whatsapp", "com.whatsapp.w4b"),
        ShareTarget.MESSENGER to listOf("com.facebook.orca"),
        ShareTarget.FACEBOOK to listOf("com.facebook.katana", "com.facebook.lite"),
        ShareTarget.GMAIL to listOf("com.google.android.gm"),
    )

    /**
     * Ouvre un lien http/https avec l'application la plus pertinente :
     *  - YouTube : app YouTube d'abord (URI native puis URL), navigateur en repli ;
     *  - Maps : coordonnées extraites → URI geo: (toute app carto), sinon app Maps, sinon web ;
     *  - autre : navigateur (les App Links ouvrent l'app officielle si installée, ex. Facebook).
     * Seuls les schémas http/https sont acceptés (normalisation ExternalLinks : sécurité).
     */
    fun openUrl(context: Context, rawUrl: String): Boolean {
        val url = ExternalLinks.normalizeUrl(rawUrl) ?: return false
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return when (ExternalLinks.classify(url)) {
            ExternalLinkKind.YOUTUBE -> {
                val appUri = ExternalLinks.youTubeVideoId(url)?.let { AppLinks.youTubeAppUri(it) }
                (appUri != null && launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(appUri)).setPackage(YOUTUBE_PACKAGE))) ||
                    launch(context, Intent(view).setPackage(YOUTUBE_PACKAGE)) ||
                    launch(context, view)
            }
            ExternalLinkKind.MAPS -> {
                val geoOk = GeoLinks.parse(url)?.let { point ->
                    launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(GeoLinks.uriFor(point))))
                } == true
                geoOk ||
                    launch(context, Intent(view).setPackage(MAPS_PACKAGE)) ||
                    launch(context, view)
            }
            ExternalLinkKind.WEB -> launch(context, view)
        }
    }

    /** Recherche YouTube (app YouTube si installée, sinon navigateur). Requêtes bornées. */
    fun openYouTubeSearch(context: Context, query: String): Boolean {
        val url = AppLinks.youTubeSearchUrl(query) ?: return false
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return launch(context, Intent(view).setPackage(YOUTUBE_PACKAGE)) || launch(context, view)
    }

    /** Recherche « à proximité » dans l'app carto de l'éleveur, SANS permission de localisation OVIGEST. */
    fun openMapsSearch(context: Context, query: String): Boolean {
        AppLinks.mapsSearchGeoUri(query)?.let { geo ->
            if (launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(geo)))) return true
        }
        val web = AppLinks.mapsSearchWebUrl(query) ?: return false
        return launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(web)))
    }

    /**
     * Itinéraire vers un lieu de l'exploitation : navigation Google Maps si installée,
     * sinon URI geo: (toute app carto), sinon Google Maps web. Coordonnées validées.
     */
    fun openDirections(context: Context, latitude: Double, longitude: Double, label: String? = null): Boolean {
        val nav = AppLinks.navigationUri(latitude, longitude) ?: return false
        if (launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(nav)).setPackage(MAPS_PACKAGE))) return true
        val geo = GeoLinks.uriFor(GeoPoint(latitude, longitude, label))
        if (launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(geo)))) return true
        val web = AppLinks.directionsWebUrl(latitude, longitude) ?: return false
        return launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(web)))
    }

    /**
     * Compose un e-mail (Gmail ou tout client mail) : destinataire, objet et corps pré-remplis,
     * pièces jointes optionnelles via FileProvider (grant de lecture temporaire, ClipData).
     * Sans pièce jointe : ACTION_SENDTO mailto (le plus compatible) ; avec pièces jointes :
     * ACTION_SEND ciblé Gmail d'abord (mailto ignore les attachments), puis sélecteur.
     * L'éleveur valide l'envoi dans son client : OVIGEST n'envoie rien lui-même.
     */
    fun composeEmail(
        context: Context,
        address: String? = null,
        subject: String? = null,
        body: String? = null,
        files: List<File> = emptyList(),
        mime: String = "*/*",
        authority: String? = null,
    ): Boolean {
        if (files.isEmpty()) {
            val mailto = Intent(Intent.ACTION_SENDTO, Uri.parse(AppLinks.mailtoUri(address, subject, body)))
            subject?.let { mailto.putExtra(Intent.EXTRA_SUBJECT, it) }
            body?.let { mailto.putExtra(Intent.EXTRA_TEXT, it) }
            if (launch(context, mailto)) return true
            val send = Intent(Intent.ACTION_SEND).setType("message/rfc822")
            address?.takeIf { it.isNotBlank() }?.let { send.putExtra(Intent.EXTRA_EMAIL, arrayOf(it)) }
            subject?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
            body?.let { send.putExtra(Intent.EXTRA_TEXT, it) }
            return launchTargeted(context, send, ShareTarget.GMAIL) || launchChooser(context, send)
        }
        val effectiveAuthority = authority ?: defaultAuthority(context)
        val uris = files.mapNotNull { providerUri(context, effectiveAuthority, it) }
        if (uris.isEmpty()) return false
        val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE)
        if (uris.size == 1) {
            send.putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        send.type = mime
        send.clipData = ClipData.newRawUri(subject ?: "OVIGEST", uris[0]).also { clip ->
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        address?.takeIf { it.isNotBlank() }?.let { send.putExtra(Intent.EXTRA_EMAIL, arrayOf(it)) }
        subject?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
        body?.let { send.putExtra(Intent.EXTRA_TEXT, it) }
        return launchTargeted(context, send, ShareTarget.GMAIL) || launchChooser(context, send)
    }

    /** Partage texte via le sélecteur Android (aucune application imposée). */
    fun shareText(context: Context, text: String, subject: String? = null): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        subject?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
        return launchChooser(context, send)
    }

    /** Partage texte vers une application cible (WhatsApp, Messenger, Gmail…), repli sélecteur. */
    fun shareTextTo(context: Context, text: String, target: ShareTarget, subject: String? = null): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        subject?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
        return launchTargeted(context, send, target) || launchChooser(context, send)
    }

    /**
     * Partage une image (ex. QR de fiche) vers une application cible. Facebook n'accepte
     * que les images/vidéos en ACTION_SEND : le texte passe par Messenger ou le sélecteur.
     * Fichier servi par FileProvider (non exporté, lecture seule temporaire).
     */
    fun shareImageTo(
        context: Context,
        file: File,
        authority: String,
        target: ShareTarget,
        subject: String? = null,
        mime: String = "image/png",
    ): Boolean {
        val uri = providerUri(context, authority, file) ?: return false
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(subject ?: file.name, uri)
        subject?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
        return launchTargeted(context, send, target) || launchChooser(context, send)
    }

    /**
     * Pré-remplit un événement dans l'agenda système (Google Agenda ou tout agenda compatible)
     * via ACTION_INSERT : AUCUNE permission calendrier n'est requise, l'utilisateur valide.
     * [allDay] : événement « journée entière » (bornes UTC, convention Android).
     */
    fun insertCalendarEvent(
        context: Context,
        title: String,
        description: String?,
        location: String?,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
    ): Boolean {
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
        description?.takeIf { it.isNotBlank() }?.let { intent.putExtra(CalendarContract.Events.DESCRIPTION, it) }
        location?.takeIf { it.isNotBlank() }?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
        if (allDay) intent.putExtra(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
        return launch(context, intent)
    }

    /**
     * Enregistre un interlocuteur (vétérinaire, conseiller…) dans les contacts système via
     * ACTION_INSERT : aucune permission contacts requise, l'utilisateur valide la création.
     */
    fun insertSystemContact(
        context: Context,
        name: String,
        phone: String?,
        email: String?,
        organization: String?,
        notes: String?,
    ): Boolean {
        val intent = Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.NAME, name)
        phone?.takeIf { it.isNotBlank() }?.let {
            intent.putExtra(ContactsContract.Intents.Insert.PHONE, it)
            intent.putExtra(ContactsContract.Intents.Insert.PHONE_TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_WORK)
        }
        email?.takeIf { it.isNotBlank() }?.let {
            intent.putExtra(ContactsContract.Intents.Insert.EMAIL, it)
            intent.putExtra(ContactsContract.Intents.Insert.EMAIL_TYPE, ContactsContract.CommonDataKinds.Email.TYPE_WORK)
        }
        organization?.takeIf { it.isNotBlank() }?.let { intent.putExtra(ContactsContract.Intents.Insert.COMPANY, it) }
        notes?.takeIf { it.isNotBlank() }?.let { intent.putExtra(ContactsContract.Intents.Insert.NOTES, it) }
        return launch(context, intent)
    }

    /** Fiche sélectionnée dans le sélecteur de contacts système (nom + numéro). */
    data class PickedContact(val name: String?, val phone: String)

    /**
     * Lit le numéro choisi via ACTION_PICK (URI phone_v2). Le sélecteur octroie un accès
     * temporaire à la ligne choisie : AUCUNE permission READ_CONTACTS n'est nécessaire.
     * Null si l'URI est illisible ou vide (jamais de crash).
     */
    fun readPickedPhone(context: Context, uri: Uri): PickedContact? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ),
                null, null, null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val phone = cursor.getString(0)?.trim().orEmpty()
                if (phone.isEmpty()) return null
                PickedContact(cursor.getString(1)?.trim()?.ifEmpty { null }, phone)
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    // ─────────────────────────────── Helpers privés ───────────────────────────────

    private fun launch(context: Context, intent: Intent): Boolean = try {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun launchTargeted(context: Context, intent: Intent, target: ShareTarget): Boolean {
        for (pkg in TARGET_PACKAGES[target].orEmpty()) {
            if (launch(context, Intent(intent).setPackage(pkg))) return true
        }
        return false
    }

    private fun launchChooser(context: Context, intent: Intent): Boolean {
        val chooser = Intent.createChooser(intent, null)
        if (intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launch(context, chooser)
    }

    private fun providerUri(context: Context, authority: String, file: File): Uri? = try {
        FileProvider.getUriForFile(context, authority, file)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun defaultAuthority(context: Context): String = context.packageName + ".fileprovider"
}