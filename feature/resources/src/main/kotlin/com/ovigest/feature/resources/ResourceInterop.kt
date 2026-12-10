package com.ovigest.feature.resources

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.ovigest.core.common.interop.GeoLinks
import com.ovigest.core.common.interop.GeoPoint
import com.ovigest.core.designsystem.interop.ExternalApps
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import java.io.File

/**
 * LOT RESSOURCES / INTEROP+ — ouverture et partage 100 % natifs (aucun envoi réseau par OVIGEST).
 * - Lieu : URI geo: vers l'app carto installée, repli Google Maps web si absente ;
 *   itinéraire via [openDirections] (navigation Google Maps, repli geo: puis web).
 * - Lien / vidéo : délégué à [ExternalApps.openUrl] — app YouTube d'abord pour les vidéos,
 *   app Maps pour les lieux, navigateur sinon (App Links : app officielle si installée).
 * - Fichier : FileProvider applicatif (grant lecture temporaire), ACTION_VIEW / ACTION_SEND.
 * Toute absence d'app compatible est signalée par un retour false (jamais de crash).
 */
object ResourceInterop {

    fun openResource(context: Context, resource: Resource): Boolean {
        if (resource.kind == ResourceKind.PLACE) {
            val lat = resource.latitude ?: return false
            val lng = resource.longitude ?: return false
            val point = GeoPoint(lat, lng, resource.title)
            if (launchView(context, Uri.parse(GeoLinks.uriFor(point)))) return true
            return launchView(context, Uri.parse(GeoLinks.webUrlFor(point)))
        }
        val url = resource.url ?: return false
        return ExternalApps.openUrl(context, url)
    }

    /** LOT INTEROP+ — itinéraire vers un lieu enregistré (réservé aux ressources PLACE). */
    fun openDirections(context: Context, resource: Resource): Boolean {
        if (resource.kind != ResourceKind.PLACE) return false
        val lat = resource.latitude ?: return false
        val lng = resource.longitude ?: return false
        return ExternalApps.openDirections(context, lat, lng, resource.title)
    }

    fun resourceShareText(resource: Resource): String = buildString {
        append(resource.title)
        resource.url?.let { append('\n').append(it) }
        val lat = resource.latitude
        val lng = resource.longitude
        if (lat != null && lng != null) {
            append('\n').append(GeoLinks.webUrlFor(GeoPoint(lat, lng, resource.title)))
        }
        resource.note?.let { append('\n').append(it) }
    }

    fun shareText(context: Context, text: String): Boolean = try {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, null))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    fun openFile(context: Context, file: File, mimeType: String?): Boolean {
        val uri = providerUri(context, file) ?: return false
        return try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, mimeType ?: "*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String?): Boolean {
        val uri = providerUri(context, file) ?: return false
        return try {
            val send = Intent(Intent.ACTION_SEND)
                .setType(mimeType ?: "*/*")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun providerUri(context: Context, file: File): Uri? = try {
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun launchView(context: Context, uri: Uri): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}