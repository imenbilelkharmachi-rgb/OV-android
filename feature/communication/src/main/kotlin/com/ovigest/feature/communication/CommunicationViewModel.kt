package com.ovigest.feature.communication

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.CommunicationRepository
import com.ovigest.core.domain.repository.FlockRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class ContactsUiState(
    val search: String = "",
    val category: ContactCategory? = null,
    val sort: ContactSort = ContactSort.NAME,
    val contacts: List<Contact> = emptyList(),
    val totalCount: Int = 0,
    val categoryCounts: Map<ContactCategory, Int> = emptyMap(),
    val activity: Map<String, ContactActivity> = emptyMap(),
    val duplicateIds: Set<String> = emptySet(),
)

data class JournalUiState(
    val channel: ExchangeChannel? = null,
    val query: String = "",
    val period: JournalPeriod = JournalPeriod.ALL,
    val contactId: String? = null,
    val animalId: String? = null,
    val exchanges: List<Exchange> = emptyList(),
    val contactNames: Map<String, String> = emptyMap(),
    /** Codes de TOUS les animaux (y compris sortis/supprimés : historique lisible). */
    val animalCodes: Map<String, String> = emptyMap(),
    /** Animaux vivants sélectionnables à la saisie (id → code, trié par code). */
    val animalOptions: List<Pair<String, String>> = emptyList(),
    val totalCount: Int = 0,
    val errorKey: String? = null,
)

/** Événements vCard consommés par l'UI (partage = geste explicite de l'éleveur). */
sealed interface VCardEvent {
    data class Exported(val file: File) : VCardEvent
    data class Imported(val added: Int, val skipped: Int, val failed: Int) : VCardEvent
    data object Saved : VCardEvent
    data class Failed(val messageKey: String) : VCardEvent
}

/**
 * LOT C5 — carnet professionnel.
 *
 * Contacts : recherche élargie (structure, téléphone, e-mail, notes), tri nom/activité/
 * catégorie, compteurs par catégorie, activité dérivée du journal, doublons probables
 * signalés (jamais supprimés automatiquement).
 *
 * Journal : filtres combinables PURS (ContactAnalytics) — canal, période, interlocuteur,
 * animal, texte — et liaison multi-animaux à la saisie (Exchange.animalIds enfin exploité).
 * Les codes d'affichage viennent des maillons pedigree (lecture seule, source unique).
 *
 * vCard : export/partage/enregistrement SAF + import borné et dédupliqué. Aucune écriture
 * hors CommunicationRepository ; aucune permission ajoutée.
 */
@HiltViewModel
class CommunicationViewModel @Inject constructor(
    private val repository: CommunicationRepository,
    flockRepository: FlockRepository,
    private val vcard: ContactVCardManager,
    private val clock: AppClock,
) : ViewModel() {

    private val today: LocalDate = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
    private val zone: ZoneId = ZoneId.systemDefault()

    private val search = MutableStateFlow("")
    private val category = MutableStateFlow<ContactCategory?>(null)
    private val sort = MutableStateFlow(ContactSort.NAME)
    private val channel = MutableStateFlow<ExchangeChannel?>(null)
    private val journalQuery = MutableStateFlow("")
    private val journalPeriod = MutableStateFlow(JournalPeriod.ALL)
    private val journalContact = MutableStateFlow<String?>(null)
    private val journalAnimal = MutableStateFlow<String?>(null)
    private val journalError = MutableStateFlow<String?>(null)
    private val _vcardEvent = MutableStateFlow<VCardEvent?>(null)

    val vcardEvent: StateFlow<VCardEvent?> = _vcardEvent.asStateFlow()
    val fileAuthority: String get() = vcard.authority

    val contactsState: StateFlow<ContactsUiState> = combine(
        repository.observeContacts(),
        repository.observeExchanges(),
        search,
        category,
        sort,
    ) { list, exchanges, q, cat, s ->
        val activity = ContactAnalytics.activityByContact(exchanges)
        val filter = ContactFilter(query = q, category = cat, sort = s)
        ContactsUiState(
            search = q,
            category = cat,
            sort = s,
            contacts = ContactAnalytics.applyContacts(list, filter, activity),
            totalCount = list.count { it.deletedAt == null },
            categoryCounts = ContactAnalytics.categoryCounts(list),
            activity = activity,
            duplicateIds = ContactAnalytics.duplicateIds(list),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactsUiState())

    private data class JournalSelection(
        val channel: ExchangeChannel?,
        val query: String,
        val period: JournalPeriod,
        val contactId: String?,
        val animalId: String?,
    )

    private val journalSelection = combine(
        channel, journalQuery, journalPeriod, journalContact, journalAnimal,
    ) { ch, q, p, c, a -> JournalSelection(ch, q, p, c, a) }

    private val animalData = combine(
        flockRepository.observePedigreeLinks(),
        flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
    ) { links, alive ->
        links.associate { it.id to it.code } to alive.map { it.id to it.internalCode }.sortedBy { it.second }
    }

    val journalState: StateFlow<JournalUiState> = combine(
        repository.observeExchanges(),
        repository.observeContacts(),
        animalData,
        journalSelection,
        journalError,
    ) { exchanges, contacts, animals, sel, err ->
        val filter = JournalFilter(
            query = sel.query, channel = sel.channel,
            contactId = sel.contactId, animalId = sel.animalId, period = sel.period,
        )
        JournalUiState(
            channel = sel.channel,
            query = sel.query,
            period = sel.period,
            contactId = sel.contactId,
            animalId = sel.animalId,
            exchanges = ContactAnalytics.applyJournal(exchanges, filter, today, zone),
            contactNames = contacts.associate { it.id to it.name },
            animalCodes = animals.first,
            animalOptions = animals.second,
            totalCount = exchanges.count { it.deletedAt == null },
            errorKey = err,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JournalUiState())

    fun setSearch(value: String) { search.value = value }
    fun setCategory(value: ContactCategory?) { category.value = value }
    fun setSort(value: ContactSort) { sort.value = value }
    fun setChannel(value: ExchangeChannel?) { channel.value = value }
    fun setJournalQuery(value: String) { journalQuery.value = value }
    fun setJournalPeriod(value: JournalPeriod) { journalPeriod.value = value }
    fun setJournalContact(value: String?) { journalContact.value = value }
    fun setJournalAnimal(value: String?) { journalAnimal.value = value }
    fun clearJournalError() { journalError.value = null }
    fun clearVCardEvent() { _vcardEvent.value = null }

    fun deleteContact(id: String) = viewModelScope.launch { repository.deleteContact(id) }

    fun deleteExchange(id: String) = viewModelScope.launch { repository.deleteExchange(id) }

    /** LOT C5 — [animalIds] alimente enfin la traçabilité animale du journal (défaut = ancien comportement). */
    fun addExchange(
        subject: String,
        channel: ExchangeChannel,
        notes: String?,
        contactId: String?,
        animalIds: List<String> = emptyList(),
    ) {
        ContactRules.validateSubject(subject)?.let { journalError.value = it; return }
        viewModelScope.launch {
            val now = clock.now()
            val result = repository.recordExchange(
                Exchange(
                    id = newUuid(), contactId = contactId, channel = channel,
                    subject = subject.trim(), notes = notes?.trim()?.ifBlank { null },
                    animalIds = animalIds, date = now, createdAt = now,
                )
            )
            if (result is AppResult.Failure) journalError.update { result.error.messageKey }
        }
    }

    // ==================== vCard (export / partage / enregistrement / import) ====================

    /** Export du carnet COMPLET (actif) vers le stockage privé ; l'UI déclenche le partage. */
    fun exportVCard() {
        viewModelScope.launch {
            val contacts = repository.observeContacts().first()
            if (contacts.isEmpty()) {
                _vcardEvent.value = VCardEvent.Failed("comm_error_vcard_empty")
                return@launch
            }
            when (val result = vcard.exportFile("ovigest-contacts", VCardCodec.encode(contacts))) {
                is AppResult.Success -> _vcardEvent.value = VCardEvent.Exported(result.data)
                is AppResult.Failure -> _vcardEvent.value = VCardEvent.Failed(result.error.messageKey)
            }
        }
    }

    /** Enregistrement direct du carnet vers une destination SAF choisie par l'éleveur. */
    fun saveVCardTo(uri: Uri) {
        viewModelScope.launch {
            val contacts = repository.observeContacts().first()
            if (contacts.isEmpty()) {
                _vcardEvent.value = VCardEvent.Failed("comm_error_vcard_empty")
                return@launch
            }
            when (val result = vcard.writeTo(uri, VCardCodec.encode(contacts))) {
                is AppResult.Success -> _vcardEvent.value = VCardEvent.Saved
                is AppResult.Failure -> _vcardEvent.value = VCardEvent.Failed(result.error.messageKey)
            }
        }
    }

    /**
     * Import borné : cartes sans nom ignorées, champs invalides écartés (ContactRules),
     * doublons probables ignorés (identité nom/téléphone/e-mail), échecs comptés honnêtement.
     */
    fun importVCard(uri: Uri) {
        viewModelScope.launch {
            when (val read = vcard.readBounded(uri)) {
                is AppResult.Failure -> _vcardEvent.value = VCardEvent.Failed(read.error.messageKey)
                is AppResult.Success -> {
                    val drafts = VCardCodec.parse(read.data)
                    if (drafts.isEmpty()) {
                        _vcardEvent.value = VCardEvent.Failed("comm_error_vcard_empty")
                        return@launch
                    }
                    val existing = repository.observeContacts().first().toMutableList()
                    var added = 0
                    var skipped = 0
                    var failed = 0
                    val now = clock.now()
                    drafts.forEach { draft ->
                        if (ContactRules.validateName(draft.name) != null) {
                            skipped++
                            return@forEach
                        }
                        val phone = draft.phone?.takeIf { ContactRules.validatePhone(it) == null }
                        val email = draft.email?.takeIf { ContactRules.validateEmail(it) == null }
                        val duplicate = existing.any {
                            ContactAnalytics.sameIdentity(it.name, it.phone, it.email, draft.name, phone, email)
                        }
                        if (duplicate) {
                            skipped++
                            return@forEach
                        }
                        val contact = Contact(
                            id = newUuid(),
                            name = draft.name.trim(),
                            category = draft.category ?: ContactCategory.OTHER,
                            phone = phone,
                            email = email,
                            organization = draft.organization?.trim()?.ifBlank { null },
                            notes = draft.notes?.trim()?.ifBlank { null },
                            createdAt = now,
                            updatedAt = now,
                        )
                        when (repository.saveContact(contact)) {
                            is AppResult.Success -> { added++; existing += contact }
                            is AppResult.Failure -> failed++
                        }
                    }
                    _vcardEvent.value = VCardEvent.Imported(added, skipped, failed)
                }
            }
        }
    }
}