package com.ovigest.feature.communication

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.repository.CommunicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

data class ContactDetailUiState(
    val contact: Contact? = null,
    val exchanges: List<Exchange> = emptyList(),
)

@HiltViewModel
class ContactDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CommunicationRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ContactDetailRoute>()

    val state: StateFlow<ContactDetailUiState> =
        combine(repository.observeContact(route.contactId), repository.observeExchangesForContact(route.contactId)) { c, ex ->
            ContactDetailUiState(c, ex)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactDetailUiState())

    /** Consigne honnête : l'action est PRÉPARÉE (composeur ouvert), l'envoi réel n'est pas garanti. */
    fun logQuickAction(channel: ExchangeChannel, subject: String) {
        viewModelScope.launch {
            val now = clock.now()
            repository.recordExchange(
                Exchange(id = newUuid(), contactId = route.contactId, channel = channel,
                    subject = subject, date = now, createdAt = now)
            )
        }
    }
}

@Composable
fun ContactDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onPrepareDossier: (String) -> Unit,
    viewModel: ContactDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val contact = state.contact
    val dateFmt = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    val zone = remember { ZoneId.systemDefault() }

    val callSubject = stringResource(R.string.comm_log_call)
    val smsSubject = stringResource(R.string.comm_log_sms)
    val emailSubject = stringResource(R.string.comm_log_email)
    val waSubject = stringResource(R.string.comm_log_whatsapp)

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.comm_back))
            }
            Text(contact?.name ?: "…", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            contact?.let {
                IconButton(onClick = { onEdit(it.id) }) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.comm_contact_edit))
                }
            }
        }
        if (contact == null) return@Column

        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge(categoryLabelRes(contact.category))
                    contact.organization?.let {
                        Text(it, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                contact.phone?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                contact.email?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                contact.notes?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            contact.phone?.let { phone ->
                OutlinedButton(onClick = {
                    if (ShareLauncher.dial(context, phone)) viewModel.logQuickAction(ExchangeChannel.CALL, callSubject)
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Call, contentDescription = null); Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.comm_action_call))
                }
                OutlinedButton(onClick = {
                    if (ShareLauncher.sms(context, phone)) viewModel.logQuickAction(ExchangeChannel.SMS, smsSubject)
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Send, contentDescription = null); Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.comm_action_sms))
                }
            }
            contact.email?.let { mail ->
                OutlinedButton(onClick = {
                    if (ShareLauncher.email(context, mail, contact.name)) viewModel.logQuickAction(ExchangeChannel.EMAIL, emailSubject)
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Email, contentDescription = null); Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.comm_action_email))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = {
                val text = buildString {
                    append(contact.name)
                    contact.phone?.let { append("\n").append(it) }
                    contact.email?.let { append("\n").append(it) }
                }
                if (ShareLauncher.shareText(context, text, whatsappOnly = true)) {
                    viewModel.logQuickAction(ExchangeChannel.MESSAGING, waSubject)
                }
            }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.comm_action_whatsapp))
            }
            Button(onClick = { onPrepareDossier(contact.id) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Share, contentDescription = null); Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.comm_prepare_dossier))
            }
        }
        Text(
            stringResource(R.string.comm_quick_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        CommSectionTitle(stringResource(R.string.comm_tab_journal))
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.exchanges, key = { it.id }) { exchange ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(exchange.subject, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            CategoryBadge(channelLabelRes(exchange.channel))
                        }
                        Text(dateFmt.format(exchange.date.atZone(zone)), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        exchange.notes?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}