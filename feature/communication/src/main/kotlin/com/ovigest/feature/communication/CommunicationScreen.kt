package com.ovigest.feature.communication

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.interop.ExternalApps
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Module Communication & partage : 3 onglets (Interlocuteurs, Journal, Dossiers & partage). */
@Composable
fun CommunicationScreen(
    initialTab: Int = 0,
    onAddContact: () -> Unit,
    onOpenContact: (String) -> Unit,
    viewModel: CommunicationViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.comm_title),
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            style = MaterialTheme.typography.headlineSmall,
        )
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.comm_tab_contacts)) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.comm_tab_journal)) })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(R.string.comm_tab_dossier)) })
        }
        when (tab) {
            0 -> ContactsTab(viewModel, onAddContact, onOpenContact)
            1 -> JournalTab(viewModel)
            else -> DossierTab()
        }
    }
}

@Composable
private fun ContactsTab(
    viewModel: CommunicationViewModel,
    onAddContact: () -> Unit,
    onOpenContact: (String) -> Unit,
) {
    val state by viewModel.contactsState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var toDelete by remember { mutableStateOf<Contact?>(null) }
    var nearbyError by remember { mutableStateOf<String?>(null) }
    val nearbyQuery = stringResource(R.string.comm_nearby_query)

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.search, onValueChange = viewModel::setSearch,
                label = { Text(stringResource(R.string.comm_search_contact)) },
                singleLine = true, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onClick = onAddContact) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.comm_contact_add))
            }
        }
        // LOT INTEROP+ — recherche « vétérinaire à proximité » dans l'app carto de l'éleveur.
        // OVIGEST ne lit PAS la position : c'est l'application de cartographie qui localise
        // la recherche avec sa propre permission (aucune permission ajoutée à OVIGEST).
        OutlinedButton(
            onClick = {
                if (!ExternalApps.openMapsSearch(context, nearbyQuery)) nearbyError = "comm_error_no_app"
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Icon(Icons.Filled.Place, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.comm_nearby_vet))
        }
        CommunicationError(nearbyError)
        LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(
                    selected = state.category == null, onClick = { viewModel.setCategory(null) },
                    label = { Text(stringResource(R.string.comm_all)) },
                )
            }
            items(ContactCategory.entries.toList()) { cat ->
                FilterChip(
                    selected = state.category == cat,
                    onClick = { viewModel.setCategory(if (state.category == cat) null else cat) },
                    label = { Text(categoryLabelRes(cat)) },
                )
            }
        }
        if (state.contacts.isEmpty()) {
            EmptyText(stringResource(R.string.comm_contacts_empty))
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.contacts, key = { it.id }) { contact ->
                    ElevatedCard(Modifier.fillMaxWidth().clickable { onOpenContact(contact.id) }) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(contact.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                CategoryBadge(categoryLabelRes(contact.category))
                            }
                            contact.organization?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            contact.phone?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(Modifier.padding(top = 4.dp)) {
                                if (!contact.phone.isNullOrBlank()) {
                                    IconButton(onClick = { ShareLauncher.dial(context, contact.phone!!) }) {
                                        Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.comm_action_call))
                                    }
                                }
                                if (!contact.email.isNullOrBlank()) {
                                    IconButton(onClick = { ShareLauncher.email(context, contact.email!!, contact.name) }) {
                                        Icon(Icons.Filled.Email, contentDescription = stringResource(R.string.comm_action_email))
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { toDelete = contact }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.comm_contact_delete))
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    toDelete?.let { contact ->
        ConfirmDialog(
            stringResource(R.string.comm_contact_delete),
            stringResource(R.string.comm_contact_delete_msg, contact.name),
            { viewModel.deleteContact(contact.id); toDelete = null },
            { toDelete = null },
        )
    }
}

@Composable
private fun JournalTab(viewModel: CommunicationViewModel) {
    val state by viewModel.journalState.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Exchange?>(null) }
    val dateFmt = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    val zone = remember { ZoneId.systemDefault() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.comm_tab_journal), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = { showAdd = true }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.comm_journal_add))
            }
        }
        LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(
                    selected = state.channel == null, onClick = { viewModel.setChannel(null) },
                    label = { Text(stringResource(R.string.comm_all)) },
                )
            }
            items(ExchangeChannel.entries.toList()) { ch ->
                FilterChip(
                    selected = state.channel == ch,
                    onClick = { viewModel.setChannel(if (state.channel == ch) null else ch) },
                    label = { Text(channelLabelRes(ch)) },
                )
            }
        }
        CommunicationError(state.errorKey)
        if (state.exchanges.isEmpty()) {
            EmptyText(stringResource(R.string.comm_exchanges_empty))
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.exchanges, key = { it.id }) { exchange ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(exchange.subject, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                CategoryBadge(channelLabelRes(exchange.channel))
                            }
                            Text(
                                dateFmt.format(exchange.date.atZone(zone)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            exchange.contactId?.let { id ->
                                state.contactNames[id]?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            exchange.notes?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            if (exchange.animalIds.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.comm_animals_count, exchange.animalIds.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row {
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { toDelete = exchange }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.comm_exchange_delete))
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    if (showAdd) {
        ExchangeDialog(
            contacts = state.contactNames,
            onSave = { subject, channel, notes, contactId ->
                viewModel.addExchange(subject, channel, notes, contactId)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }
    toDelete?.let { exchange ->
        ConfirmDialog(
            stringResource(R.string.comm_exchange_delete),
            stringResource(R.string.comm_exchange_delete_msg, exchange.subject),
            { viewModel.deleteExchange(exchange.id); toDelete = null },
            { toDelete = null },
        )
    }
}

@Composable
private fun ExchangeDialog(
    contacts: Map<String, String>,
    onSave: (String, ExchangeChannel, String?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var subject by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var channel by rememberSaveable { mutableStateOf(ExchangeChannel.NOTE) }
    var contactId by rememberSaveable { mutableStateOf<String?>(null) }
    var showChannel by remember { mutableStateOf(false) }
    var showContact by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.comm_journal_add)) },
        text = {
            Column {
                OutlinedTextField(subject, { subject = it }, label = { Text(stringResource(R.string.comm_field_subject)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.comm_field_notes)) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showChannel = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("${stringResource(R.string.comm_field_channel)} : ${channelLabelRes(channel)}")
                }
                OutlinedButton(onClick = { showContact = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("${stringResource(R.string.comm_contact_optional)} : ${contactId?.let { contacts[it] } ?: stringResource(R.string.comm_none)}")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(subject, channel, notes, contactId) }, enabled = subject.isNotBlank()) {
                Text(stringResource(R.string.comm_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.comm_close)) } },
    )

    if (showChannel) {
        ChoiceDialog(
            stringResource(R.string.comm_field_channel),
            ExchangeChannel.entries.map { it.name to channelLabelRes(it) },
            channel.name,
            { id -> id?.let { channel = ExchangeChannel.valueOf(it) } },
            { showChannel = false },
        )
    }
    if (showContact) {
        ChoiceDialog(
            stringResource(R.string.comm_contact_optional),
            listOf(null.toString() to stringResource(R.string.comm_none)) + contacts.map { it.key to it.value },
            contactId,
            { id -> contactId = id?.takeIf { it != "null" } },
            { showContact = false },
        )
    }
}