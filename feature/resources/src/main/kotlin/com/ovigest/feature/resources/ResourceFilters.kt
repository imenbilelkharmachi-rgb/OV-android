package com.ovigest.feature.resources

import com.ovigest.core.advice.markdown.TextNormalizer
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind

/** Filtre de la bibliothèque (onglets de type + recherche plein texte). */
enum class ResourceFilterKind { ALL, LINK, VIDEO, PLACE, NOTE, FILE }

/**
 * LOT RESSOURCES+ — tri de la bibliothèque, persisté LOCALEMENT (ResourcesPreferences).
 * RECENT = comportement historique (createdAt décroissant). Les favoris sont toujours
 * épinglés EN TÊTE quel que soit le tri ; des départages déterministes (titre puis id)
 * garantissent un ordre stable (clés LazyColumn stables, aucune recomposition parasite).
 */
enum class ResourceSort {
    RECENT, OLDEST, TITLE, KIND;

    companion object {
        /** Lecture défensive : nom inconnu (version future / fichier corrompu) → RECENT. */
        fun fromName(name: String?): ResourceSort =
            entries.firstOrNull { it.name == name } ?: RECENT
    }
}

/**
 * Filtrage PUR (testé JVM) : aucun accès Android, aucune dépendance UI.
 *
 * LOT RESSOURCES+ (additif — l'API historique est strictement conservée) :
 * - recherche TOLÉRANTE via TextNormalizer.searchFold (core/advice, source unique) :
 *   diacritiques arabes, chiffres arabo-indiens, formes alef/hamza, casse, espaces ;
 * - la recherche couvre désormais AUSSI les fichiers (nom de fichier) ;
 * - filtre par association (clé « type:id », clé FARM = éléments généraux) ;
 * - filtre favoris + tri avec favoris épinglés.
 */
object ResourceFilters {

    /** Clé du propriétaire « exploitation entière » (fichiers généraux + ressources sans association). */
    const val FARM_KEY = "${EntityTypes.FARM}:${EntityTypes.FARM}"

    /** Clé d'association d'une ressource ; null = ressource générale de l'exploitation. */
    fun ownerKeyOf(resource: Resource): String? {
        val type = resource.ownerType ?: return null
        val id = resource.ownerId ?: return null
        return "$type:$id"
    }

    /** Clé d'association d'un fichier (toujours définie : FARM/FARM par défaut). */
    fun ownerKeyOf(attachment: Attachment): String = "${attachment.ownerType}:${attachment.ownerId}"

    /** Repli de recherche partagé (trim + repli Unicode du moteur Conseils). */
    fun foldQuery(query: String): String = TextNormalizer.searchFold(query.trim())

    private fun queryMatches(foldedQuery: String, vararg fields: String?): Boolean {
        if (foldedQuery.isEmpty()) return true
        return fields.any { it != null && TextNormalizer.searchFold(it).contains(foldedQuery) }
    }

    private fun kindMatches(resource: Resource, filter: ResourceFilterKind): Boolean = when (filter) {
        ResourceFilterKind.ALL -> true
        ResourceFilterKind.FILE -> false // les fichiers viennent de la table attachments
        ResourceFilterKind.LINK -> resource.kind == ResourceKind.LINK
        ResourceFilterKind.VIDEO -> resource.kind == ResourceKind.VIDEO
        ResourceFilterKind.PLACE -> resource.kind == ResourceKind.PLACE
        ResourceFilterKind.NOTE -> resource.kind == ResourceKind.NOTE
    }

    private fun ownerMatches(itemKey: String?, filterKey: String?): Boolean = when {
        filterKey == null -> true
        filterKey == FARM_KEY -> itemKey == null || itemKey == FARM_KEY
        else -> itemKey == filterKey
    }

    /**
     * API HISTORIQUE conservée (source-compatible, tests existants inchangés).
     * Délègue au moteur unifié : le repli Unicode est un sur-ensemble strict de
     * l'ancienne recherche « lowercase contains » (aucun résultat historique perdu).
     */
    fun matches(resource: Resource, filter: ResourceFilterKind, query: String): Boolean =
        matches(resource, filter, query, ownerKey = null, favoritesOnly = false, favorites = emptySet())

    /** Filtre COMPLET d'une ressource (type + recherche tolérante + association + favoris). */
    fun matches(
        resource: Resource,
        filter: ResourceFilterKind,
        query: String,
        ownerKey: String?,
        favoritesOnly: Boolean,
        favorites: Set<String>,
    ): Boolean {
        if (!kindMatches(resource, filter)) return false
        if (favoritesOnly && resource.id !in favorites) return false
        if (!ownerMatches(ownerKeyOf(resource), ownerKey)) return false
        return queryMatches(foldQuery(query), resource.title, resource.url, resource.note)
    }

    /** Filtre COMPLET d'un fichier : le nom de fichier est enfin cherchable (correctif G1). */
    fun matchesAttachment(
        attachment: Attachment,
        filter: ResourceFilterKind,
        query: String,
        ownerKey: String?,
        favoritesOnly: Boolean,
        favorites: Set<String>,
    ): Boolean {
        if (filter != ResourceFilterKind.ALL && filter != ResourceFilterKind.FILE) return false
        if (favoritesOnly && attachment.id !in favorites) return false
        if (!ownerMatches(ownerKeyOf(attachment), ownerKey)) return false
        return queryMatches(foldQuery(query), attachment.fileName)
    }

    /** Les fichiers (attachments) ne sont affichés que sur « Tous » ou « Fichiers ». */
    fun showFiles(filter: ResourceFilterKind): Boolean =
        filter == ResourceFilterKind.ALL || filter == ResourceFilterKind.FILE

    private fun sortResources(list: List<Resource>, sort: ResourceSort, favorites: Set<String>): List<Resource> {
        val base = compareByDescending<Resource> { it.id in favorites }
        val comparator = when (sort) {
            ResourceSort.RECENT -> base.thenByDescending { it.createdAt }.thenBy { it.title }.thenBy { it.id }
            ResourceSort.OLDEST -> base.thenBy { it.createdAt }.thenBy { it.title }.thenBy { it.id }
            ResourceSort.TITLE -> base.thenBy { TextNormalizer.titleKey(it.title) }.thenByDescending { it.createdAt }.thenBy { it.id }
            ResourceSort.KIND -> base.thenBy { it.kind.ordinal }.thenByDescending { it.createdAt }.thenBy { it.id }
        }
        return list.sortedWith(comparator)
    }

    private fun sortAttachments(list: List<Attachment>, sort: ResourceSort, favorites: Set<String>): List<Attachment> {
        val base = compareByDescending<Attachment> { it.id in favorites }
        val comparator = when (sort) {
            ResourceSort.RECENT -> base.thenByDescending { it.createdAt }.thenBy { it.fileName }.thenBy { it.id }
            ResourceSort.OLDEST -> base.thenBy { it.createdAt }.thenBy { it.fileName }.thenBy { it.id }
            ResourceSort.TITLE -> base.thenBy { TextNormalizer.titleKey(it.fileName) }.thenByDescending { it.createdAt }.thenBy { it.id }
            ResourceSort.KIND -> base.thenBy { it.kind.ordinal }.thenByDescending { it.createdAt }.thenBy { it.id }
        }
        return list.sortedWith(comparator)
    }

    /** Pipeline complet ressources : filtrage puis tri (favoris épinglés). Pur, annulable. */
    fun visibleResources(
        list: List<Resource>,
        filter: ResourceFilterKind,
        query: String,
        ownerKey: String?,
        favoritesOnly: Boolean,
        favorites: Set<String>,
        sort: ResourceSort,
    ): List<Resource> = sortResources(
        list.filter { matches(it, filter, query, ownerKey, favoritesOnly, favorites) },
        sort, favorites,
    )

    /** Pipeline complet fichiers : filtrage puis tri (favoris épinglés). Pur, annulable. */
    fun visibleAttachments(
        list: List<Attachment>,
        filter: ResourceFilterKind,
        query: String,
        ownerKey: String?,
        favoritesOnly: Boolean,
        favorites: Set<String>,
        sort: ResourceSort,
    ): List<Attachment> = sortAttachments(
        list.filter { matchesAttachment(it, filter, query, ownerKey, favoritesOnly, favorites) },
        sort, favorites,
    )
}