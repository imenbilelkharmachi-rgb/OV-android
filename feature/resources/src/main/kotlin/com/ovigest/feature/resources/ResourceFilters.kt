package com.ovigest.feature.resources

import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind

/** Filtre de la bibliothèque (onglets de type + recherche plein texte). */
enum class ResourceFilterKind { ALL, LINK, VIDEO, PLACE, NOTE, FILE }

/** Filtrage PUR (testé JVM) : aucun accès Android, aucune dépendance UI. */
object ResourceFilters {

    fun matches(resource: Resource, filter: ResourceFilterKind, query: String): Boolean {
        val kindOk = when (filter) {
            ResourceFilterKind.ALL -> true
            ResourceFilterKind.FILE -> false // les fichiers viennent de la table attachments
            ResourceFilterKind.LINK -> resource.kind == ResourceKind.LINK
            ResourceFilterKind.VIDEO -> resource.kind == ResourceKind.VIDEO
            ResourceFilterKind.PLACE -> resource.kind == ResourceKind.PLACE
            ResourceFilterKind.NOTE -> resource.kind == ResourceKind.NOTE
        }
        if (!kindOk) return false
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return listOfNotNull(resource.title, resource.url, resource.note)
            .any { it.lowercase().contains(q) }
    }

    /** Les fichiers (attachments) ne sont affichés que sur « Tous » ou « Fichiers ». */
    fun showFiles(filter: ResourceFilterKind): Boolean =
        filter == ResourceFilterKind.ALL || filter == ResourceFilterKind.FILE
}