package com.ovigest.feature.resources

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.interop.ExternalLinks
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import java.time.Instant

/**
 * LOT RESSOURCES+ — analyse PURE de la bibliothèque (testée JVM, pattern EconomicsAnalytics).
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - supprimés logiques exclus partout (tombstones = sync, jamais les statistiques) ;
 * - doublons d'URL : clés NORMALISÉES (id YouTube unique, hôte sans www/port, chemin
 *   minoré sans « / » final, paramètres de tracking exclus — liste documentée ci-dessous) ;
 *   deux URL différentes mais équivalentes sont signalées, jamais fusionnées automatiquement ;
 * - doublons de fichiers : SHA-256 identique (contenu réellement identique) ; les octets
 *   « gaspillés » = taille × (copies − 1), calculés, jamais estimés ;
 * - associations orphelines : propriétaire ABSENT de l'annuaire complet (animaux y compris
 *   supprimés logiquement, tous plans) — aucun faux positif sur un animal vendu/mort ;
 * - fenêtre « ajouts récents » : 30 jours glissants, borne incluse (Instant, sans fuseau).
 */

/** Aperçu de la bibliothèque (compteurs calculés, aucun stockage supplémentaire). */
data class LibraryOverview(
    val resourceCount: Int,
    val linkCount: Int,
    val videoCount: Int,
    val placeCount: Int,
    val noteCount: Int,
    val fileCount: Int,
    val photoCount: Int,
    val documentCount: Int,
    val fileBytes: Long,
    /** Éléments associés à un métier (animal, lot, emplacement, plan) — hors général. */
    val linkedCount: Int,
    /** Favoris réellement présents dans la bibliothèque (les ids orphelins ne comptent pas). */
    val favoriteCount: Int,
    /** Ajouts sur les 30 derniers jours (ressources + fichiers). */
    val recentCount: Int,
    /** Copies excédentaires d'URL équivalentes (groupes de doublons, taille − 1). */
    val duplicateUrlCount: Int,
    /** Copies excédentaires de fichiers de même contenu (SHA-256). */
    val duplicateFileCount: Int,
    /** Octets occupés en trop par les copies de fichiers identiques. */
    val duplicateFileBytes: Long,
    /** Éléments dont le propriétaire a été supprimé (association introuvable). */
    val orphanCount: Int,
)

/** Groupe de ressources pointant vers le même contenu web (clé normalisée). */
data class DuplicateUrlGroup(val key: String, val resourceIds: List<String>)

/** Groupe de fichiers de contenu identique (SHA-256) ; gaspillage = taille × (n − 1). */
data class DuplicateFileGroup(val sha256: String, val attachmentIds: List<String>, val wastedBytes: Long)

/** Synthèse complète consommée par le ViewModel (un seul flux, calcul annulable). */
data class LibraryInsights(
    val overview: LibraryOverview,
    val duplicateResourceIds: Set<String>,
    val duplicateAttachmentIds: Set<String>,
    val orphanResourceIds: Set<String>,
    val orphanAttachmentIds: Set<String>,
)

object ResourceAnalytics {

    const val RECENT_WINDOW_DAYS = 30L

    /**
     * Paramètres de requête IGNORÉS pour la clé d'URL (tracking / partage, sans effet
     * sur le contenu). Liste volontairement courte et documentée ; tout autre paramètre
     * est conservé (deux pages réellement différentes ne sont jamais confondues).
     */
    private val TRACKING_PARAMS = setOf("fbclid", "gclid", "igshid", "si", "feature", "ref", "mc_cid", "mc_eid", "spm", "share")

    /**
     * Clé de contenu d'une ressource LINK/VIDEO ; null si non applicable ou URL invalide.
     * YouTube : l'identifiant vidéo (11 caractères) est LA clé (youtu.be, watch, shorts,
     * embed, live, v → même vidéo). Autres sites : hôte normalisé + chemin + paramètres
     * utiles triés (fragment exclu, tracking exclu).
     */
    fun urlKey(resource: Resource): String? {
        if (resource.kind != ResourceKind.LINK && resource.kind != ResourceKind.VIDEO) return null
        val normalized = ExternalLinks.normalizeUrl(resource.url) ?: return null
        ExternalLinks.youTubeVideoId(normalized)?.let { return "youtube:$it" }
        val host = ExternalLinks.hostOf(normalized) ?: return null
        val path = normalized.substringAfter("://", "")
            .substringAfter('/', "")
            .substringBefore('?')
            .substringBefore('#')
            .trimEnd('/')
            .lowercase()
        val query = normalized.substringAfter('?', "").substringBefore('#')
        val kept = query.split('&')
            .filter { it.isNotEmpty() }
            .map { it.substringBefore('=') to it.substringAfter('=', "") }
            .filter { (name, _) ->
                val lower = name.lowercase()
                lower !in TRACKING_PARAMS && !lower.startsWith("utm_")
            }
            .sortedBy { it.first }
            .joinToString("&") { (name, value) -> "$name=$value" }
        return "$host/$path" + if (kept.isEmpty()) "" else "?$kept"
    }

    /** Groupes d'URL équivalentes (≥ 2 ressources actives). Tri : groupes les plus gros d'abord. */
    fun duplicateUrlGroups(resources: List<Resource>): List<DuplicateUrlGroup> =
        resources.filter { it.deletedAt == null }
            .mapNotNull { resource -> urlKey(resource)?.let { key -> key to resource.id } }
            .groupBy({ it.first }, { it.second })
            .map { (key, ids) -> DuplicateUrlGroup(key, ids.distinct()) }
            .filter { it.resourceIds.size >= 2 }
            .sortedWith(compareByDescending<DuplicateUrlGroup> { it.resourceIds.size }.thenBy { it.key })

    /** Groupes de fichiers de même SHA-256 (≥ 2 fichiers actifs). Tri : gaspillage décroissant. */
    fun duplicateFileGroups(attachments: List<Attachment>): List<DuplicateFileGroup> =
        attachments.filter { it.deletedAt == null && it.sha256.isNotBlank() }
            .groupBy { it.sha256 }
            .filter { (_, list) -> list.size >= 2 }
            .map { (sha, list) ->
                val size = list.maxOf { it.sizeBytes }
                DuplicateFileGroup(
                    sha256 = sha,
                    attachmentIds = list.map { it.id },
                    wastedBytes = size * (list.size - 1),
                )
            }
            .sortedWith(compareByDescending<DuplicateFileGroup> { it.wastedBytes }.thenBy { it.sha256 })

    /**
     * Synthèse complète. [knownOwnerKeys] = annuaire COMPLET des propriétaires existants
     * (ResourceOwnerDirectory.knownOwnerKeys : animaux y compris supprimés logiquement,
     * lots, emplacements, tous plans, clé FARM). Un favori dont l'élément a été supprimé
     * ne compte pas ; un élément FARM n'est jamais orphelin.
     */
    fun insights(
        resources: List<Resource>,
        attachments: List<Attachment>,
        favorites: Set<String>,
        knownOwnerKeys: Set<String>,
        now: Instant,
    ): LibraryInsights {
        val activeResources = resources.filter { it.deletedAt == null }
        val activeAttachments = attachments.filter { it.deletedAt == null }

        val urlGroups = duplicateUrlGroups(activeResources)
        val fileGroups = duplicateFileGroups(activeAttachments)
        val duplicateResourceIds = urlGroups.flatMap { it.resourceIds }.toSet()
        val duplicateAttachmentIds = fileGroups.flatMap { it.attachmentIds }.toSet()

        val orphanResourceIds = activeResources
            .mapNotNull { resource ->
                val key = ResourceFilters.ownerKeyOf(resource)
                if (key != null && key !in knownOwnerKeys) resource.id else null
            }
            .toSet()
        val orphanAttachmentIds = activeAttachments
            .mapNotNull { attachment ->
                val key = ResourceFilters.ownerKeyOf(attachment)
                if (attachment.ownerType != EntityTypes.FARM && key !in knownOwnerKeys) attachment.id else null
            }
            .toSet()

        val cutoff = now.minusSeconds(RECENT_WINDOW_DAYS * 24L * 3600L)
        val photoCount = activeAttachments.count { it.kind == AttachmentKind.PHOTO }
        val presentIds = activeResources.map { it.id } + activeAttachments.map { it.id }

        val overview = LibraryOverview(
            resourceCount = activeResources.size,
            linkCount = activeResources.count { it.kind == ResourceKind.LINK },
            videoCount = activeResources.count { it.kind == ResourceKind.VIDEO },
            placeCount = activeResources.count { it.kind == ResourceKind.PLACE },
            noteCount = activeResources.count { it.kind == ResourceKind.NOTE },
            fileCount = activeAttachments.size,
            photoCount = photoCount,
            documentCount = activeAttachments.size - photoCount,
            fileBytes = activeAttachments.sumOf { it.sizeBytes },
            linkedCount = activeResources.count { ResourceFilters.ownerKeyOf(it) != null } +
                activeAttachments.count { it.ownerType != EntityTypes.FARM },
            favoriteCount = presentIds.count { it in favorites },
            recentCount = activeResources.count { it.createdAt >= cutoff } +
                activeAttachments.count { it.createdAt >= cutoff },
            duplicateUrlCount = urlGroups.sumOf { it.resourceIds.size - 1 },
            duplicateFileCount = fileGroups.sumOf { it.attachmentIds.size - 1 },
            duplicateFileBytes = fileGroups.sumOf { it.wastedBytes },
            orphanCount = orphanResourceIds.size + orphanAttachmentIds.size,
        )
        return LibraryInsights(overview, duplicateResourceIds, duplicateAttachmentIds, orphanResourceIds, orphanAttachmentIds)
    }
}