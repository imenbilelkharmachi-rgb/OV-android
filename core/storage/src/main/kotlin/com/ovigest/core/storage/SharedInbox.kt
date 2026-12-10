package com.ovigest.core.storage

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Contenu partagé vers OVIGEST PRO depuis une application externe (ACTION_SEND / SEND_MULTIPLE).
 * Les [uris] sont des URI `content://` octroyées par l'app source (lecture temporaire) : elles
 * sont COPIÉES en stockage privé par ImportedFileCopier pendant que l'activité est vivante.
 */
data class SharedDraft(
    val text: String?,
    val subject: String?,
    val uris: List<Uri>,
    val mimeType: String?,
)

/**
 * LOT RESSOURCES — boîte de réception ÉPHÉMÈRE des partages entrants (singleton mémoire).
 * MainActivity publie le brouillon ; l'écran d'enregistrement le consomme puis le vide.
 * Aucune persistance : un partage est une intention ponctuelle, jamais une donnée durable.
 * [navigationPending] déclenche une navigation unique vers l'écran d'enregistrement.
 */
@Singleton
class SharedInbox @Inject constructor() {

    private val _draft = MutableStateFlow<SharedDraft?>(null)
    val draft: StateFlow<SharedDraft?> = _draft.asStateFlow()

    private val _navigationPending = MutableStateFlow(false)
    val navigationPending: StateFlow<Boolean> = _navigationPending.asStateFlow()

    fun publish(draft: SharedDraft) {
        _draft.value = draft
        _navigationPending.value = true
    }

    fun acknowledgeNavigation() {
        _navigationPending.value = false
    }

    fun clear() {
        _draft.value = null
        _navigationPending.value = false
    }

    companion object {
        const val MAX_TEXT_LENGTH = 20_000
        const val MAX_SUBJECT_LENGTH = 200
        const val MAX_FILES = 10
    }
}