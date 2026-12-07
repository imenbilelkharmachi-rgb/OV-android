package com.ovigest.feature.communication

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.repository.CommunicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContactsUiState(
    val search: String = "",
    val category: ContactCategory? = null,
    val contacts: List<Contact> = emptyList(),
)

data class JournalUiState(
    val channel: ExchangeChannel? = null,
    val exchanges: List<Exchange> = emptyList(),
    val contactNames: Map<String, String> = emptyMap(),
    val errorKey: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CommunicationViewModel @Inject constructor(
    private val repository: CommunicationRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val search = MutableStateFlow("")
    private val category = MutableStateFlow<ContactCategory?>(null)
    private val channel = MutableStateFlow<ExchangeChannel?>(null)
    private val journalError = MutableStateFlow<String?>(null)

    val contactsState: StateFlow<ContactsUiState> =
        combine(repository.observeContacts(), search, category) { list, q, cat ->
            ContactsUiState(
                search = q, category = cat,
                contacts = list.filter { c ->
                    (cat == null || c.category == cat) &&
                        (q.isBlank() || c.name.contains(q, true) ||
                            (c.organization ?: "").contains(q, true) ||
                            (c.phone ?: "").contains(q))
                },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactsUiState())

    val journalState: StateFlow<JournalUiState> =
        combine(repository.observeExchanges(), repository.observeContacts(), channel, journalError) { ex, contacts, ch, err ->
            JournalUiState(
                channel = ch,
                exchanges = ex.filter { ch == null || it.channel == ch },
                contactNames = contacts.associate { it.id to it.name },
                errorKey = err,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JournalUiState())

    fun setSearch(value: String) { search.value = value }
    fun setCategory(value: ContactCategory?) { category.value = value }
    fun setChannel(value: ExchangeChannel?) { channel.value = value }
    fun clearJournalError() { journalError.value = null }

    fun deleteContact(id: String) = viewModelScope.launch { repository.deleteContact(id) }

    fun deleteExchange(id: String) = viewModelScope.launch { repository.deleteExchange(id) }

    fun addExchange(subject: String, channel: ExchangeChannel, notes: String?, contactId: String?) {
        ContactRules.validateSubject(subject)?.let { journalError.value = it; return }
        viewModelScope.launch {
            val now = clock.now()
            val result = repository.recordExchange(
                Exchange(
                    id = newUuid(), contactId = contactId, channel = channel,
                    subject = subject.trim(), notes = notes?.trim()?.ifBlank { null },
                    date = now, createdAt = now,
                )
            )
            if (result is AppResult.Failure) journalError.update { result.error.messageKey }
        }
    }
}