package com.ovigest.feature.resources

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.concurrent.DefaultDispatcher
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.interop.ExternalLinks
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import com.ovigest.core.domain.repository.AttachmentRepository
import com.ovigest.core.domain.repository.ResourceRepository
import com.ovigest.core.storage.PrivateStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Bibliothèque de ressources : liens/vidéos/lieux/notes (table resources) + fichiers
 * (table attachments, pipeline existant). Le filtre propriétaire vient de la route.
 *
 * LOT RESSOURCES+ — correctifs et ajouts (API historique conservée) :
 * - G1 : la recherche couvre AUSSI les fichiers (visibleAttachments) ;
 * - G2 : la vue globale affiche TOUTES les pièces jointes (observeAll), plus seulement
 *   FARM/FARM ; la vue filtrée par propriétaire reste strictement identique ;
 * - G3/G5 : tri persistant + favoris épinglés (ResourcesPreferences, DataStore local),
 *   filtre par association et filtre favoris (état de session) ;
 * - G7/G8 : aperçu + doublons + orphelins via ResourceAnalytics (pur, testé JVM) ;
 * - G9 : import délégué à ResourceFileImporter (pipeline unique, dé-duplication SHA-256) ;
 * - G10 : échec de suppression de fichier désormais VISIBLE ; édition des métadonnées
 *   d'un fichier (nom + association) via l'upsert synchronisé existant ;
 * - G11 : filtrage et analyses sur DefaultDispatcher (mapLatest annulable, pattern
 *   GeneticsViewModel) — jamais de calcul sur le thread principal.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ResourcesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val resourceRepository: ResourceRepository,
    private val attachmentRepository: AttachmentRepository,
    directory: ResourceOwnerDirectory,
    private val preferences: ResourcesPreferences,
    private val importer: ResourceFileImporter,
    private val storage: PrivateStorage,
    private val clock: AppClock,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ResourcesRoute>()
    val ownerType: String? = route.ownerType?.ifBlank { null }
    val ownerId: String? = route.ownerId?.ifBlank { null }
    private val ownerScoped: Boolean = ownerType != null && ownerId != null

    val filterKind = MutableStateFlow(ResourceFilterKind.ALL)
    val query = MutableStateFlow("")

    /** LOT RESSOURCES+ — filtres de session (non persistés : choix ponctuel de consultation). */
    val favoritesOnly = MutableStateFlow(false)
    val ownerFilter = MutableStateFlow<String?>(null)

    private val _errorKey = MutableStateFlow<String?>(null)
    val errorKey: StateFlow<String?> = _errorKey
    fun clearError() { _errorKey.value = null }
    fun setErrorNoApp() { _errorKey.value = "resources_error_no_app" }

    /** LOT RESSOURCES+ — messages de succès/information localisés (pattern Production/Growth). */
    private val _messageKey = MutableStateFlow<String?>(null)
    val messageKey: StateFlow<String?> = _messageKey
    fun clearMessage() { _messageKey.value = null }

    val resources: StateFlow<List<Resource>> = (
        if (ownerScoped) resourceRepository.observeForOwner(ownerType!!, ownerId!!)
        else resourceRepository.observeAll()
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * LOT RESSOURCES+ (G2) : vue globale = TOUTES les pièces jointes actives ;
     * vue filtrée = pièces jointes du propriétaire (comportement historique inchangé).
     */
    val attachments: StateFlow<List<Attachment>> = (
        if (ownerScoped) attachmentRepository.observeForOwner(ownerType!!, ownerId!!)
        else attachmentRepository.observeAll()
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ownerNames: StateFlow<Map<String, String>> =
        directory.names.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val ownerOptions: StateFlow<List<ResourceOwnerDirectory.OwnerOption>> =
        directory.options.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---- Préférences locales (tri + favoris + aperçu) ----

    val sort: StateFlow<ResourceSort> = preferences.snapshot
        .map { ResourceSort.fromName(it.sort) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ResourceSort.RECENT)

    val favorites: StateFlow<Set<String>> = preferences.snapshot
        .map { it.favoriteIds }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val overviewExpanded: StateFlow<Boolean> = preferences.snapshot
        .map { it.overviewExpanded }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setSort(value: ResourceSort) {
        viewModelScope.launch { preferences.setSort(value.name) }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch { preferences.toggleFavorite(id) }
    }

    fun setOverviewExpanded(expanded: Boolean) {
        viewModelScope.launch { preferences.setOverviewExpanded(expanded) }
    }

    // ---- Listes visibles (filtrage + tri hors thread principal) ----

    private data class LibraryFilters(
        val kind: ResourceFilterKind,
        val query: String,
        val ownerKey: String?,
        val favoritesOnly: Boolean,
        val sort: ResourceSort,
    )

    private val filters: Flow<LibraryFilters> =
        combine(filterKind, query, ownerFilter, favoritesOnly, sort) { kind, q, owner, favOnly, s ->
            // En vue filtrée par la route, le filtre d'association de session est sans objet.
            LibraryFilters(kind, q, if (ownerScoped) null else owner, favOnly, s)
        }

    val visibleResources: StateFlow<List<Resource>> =
        combine(resources, filters, favorites) { list, f, favs ->
            ResourceFilters.visibleResources(list, f.kind, f.query, f.ownerKey, f.favoritesOnly, favs, f.sort)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** LOT RESSOURCES+ (G1) : fichiers filtrés par la recherche, l'association et les favoris. */
    val visibleAttachments: StateFlow<List<Attachment>> =
        combine(attachments, filters, favorites) { list, f, favs ->
            ResourceFilters.visibleAttachments(list, f.kind, f.query, f.ownerKey, f.favoritesOnly, favs, f.sort)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---- Aperçu / doublons / orphelins (moteur pur, calcul annulable) ----

    private data class InsightsInput(
        val resources: List<Resource>,
        val attachments: List<Attachment>,
        val favorites: Set<String>,
        val knownOwnerKeys: Set<String>,
    )

    val insights: StateFlow<LibraryInsights?> =
        combine(resources, attachments, favorites, directory.knownOwnerKeys) { res, att, favs, keys ->
            InsightsInput(res, att, favs, keys)
        }.mapLatest { input ->
            ResourceAnalytics.insights(input.resources, input.attachments, input.favorites, input.knownOwnerKeys, clock.now())
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // ---- Accès fichiers ----

    fun attachmentFile(attachment: Attachment): File? =
        runCatching { storage.resolve(attachment.relativePath) }.getOrNull()?.takeIf { it.isFile }

    // ---- Écritures (repositories : transaction + changelog + tombstones) ----

    fun saveResource(
        existingId: String?,
        kind: ResourceKind,
        title: String,
        url: String?,
        latitude: Double?,
        longitude: Double?,
        note: String?,
        ownerType: String?,
        ownerId: String?,
    ) {
        viewModelScope.launch {
            val now = clock.now()
            val normalizedUrl = url?.let { ExternalLinks.normalizeUrl(it) ?: it }
            val resource = Resource(
                id = existingId ?: newUuid(),
                kind = kind,
                title = title,
                url = normalizedUrl,
                latitude = latitude,
                longitude = longitude,
                note = note,
                ownerType = ownerType,
                ownerId = ownerId,
                createdAt = now,
                updatedAt = now,
            )
            when (val result = resourceRepository.saveResource(resource)) {
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
                is AppResult.Success -> _messageKey.value = "resources_saved"
            }
        }
    }

    fun deleteResource(id: String) {
        viewModelScope.launch {
            when (val result = resourceRepository.deleteResource(id)) {
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
                is AppResult.Success -> _messageKey.value = "resources_deleted"
            }
        }
    }

    /** LOT RESSOURCES+ (G10) : un échec de suppression n'est plus silencieux. */
    fun deleteAttachment(id: String) {
        viewModelScope.launch {
            when (val result = attachmentRepository.deleteAttachment(id)) {
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
                is AppResult.Success -> _messageKey.value = "resources_deleted"
            }
        }
    }

    /**
     * LOT RESSOURCES+ (G10) — édition des métadonnées d'un fichier : nom affiché +
     * association. Le contenu physique (relativePath, SHA-256, taille, type) est
     * STRICTEMENT inchangé ; l'upsert existant préserve createdAt et journalise UPDATE
     * (sync intacte). null/null = exploitation générale (FARM/FARM, convention module).
     */
    fun updateAttachment(id: String, fileName: String, ownerType: String?, ownerId: String?) {
        viewModelScope.launch {
            val name = fileName.trim()
            if (name.isEmpty()) {
                _errorKey.value = "resources_error_filename_required"
                return@launch
            }
            val existing = attachmentRepository.getById(id)
            if (existing == null) {
                _errorKey.value = "error_not_found"
                return@launch
            }
            val updated = existing.copy(
                fileName = name.take(120),
                ownerType = ownerType ?: EntityTypes.FARM,
                ownerId = ownerId ?: EntityTypes.FARM,
            )
            when (val result = attachmentRepository.saveAttachment(updated)) {
                is AppResult.Failure -> _errorKey.value = result.error.messageKey
                is AppResult.Success -> _messageKey.value = "resources_file_updated"
            }
        }
    }

    /**
     * Import d'un fichier vers le stockage privé + table attachments.
     * LOT RESSOURCES+ : pipeline unique ResourceFileImporter (copie bornée + SHA-256 +
     * sync + dé-duplication par association). Signature historique conservée.
     */
    fun importFile(uri: Uri, ownerType: String?, ownerId: String?, onFinished: () -> Unit = {}) {
        viewModelScope.launch {
            when (val outcome = importer.import(uri, ownerType, ownerId)) {
                is ResourceFileImporter.Outcome.Imported -> _messageKey.value = "resources_file_imported"
                is ResourceFileImporter.Outcome.Duplicate -> _messageKey.value = "resources_file_duplicate"
                is ResourceFileImporter.Outcome.Failed -> _errorKey.value = outcome.error.messageKey
            }
            onFinished()
        }
    }
}