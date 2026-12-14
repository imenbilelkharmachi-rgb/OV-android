package com.ovigest.feature.communication

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.ovigest.core.common.format.Formatters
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
import java.util.Locale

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactsTab(
    viewModel: CommunicationViewModel,
    onAddContact: () -> Unit,
    onOpenContact: (String) -> Unit,
) {
    val state by viewModel.contactsState.collectAsStateWithLifecycle()
    val event by viewModel.vcardEvent.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val zone = remember { ZoneId.systemDefault() }
    var toDelete by remember { mutableStateOf<Contact?>(null) }
    var nearbyError by remember { mutableStateOf<String?>(null) }
    var showSort by remember { mutableStateOf(false) }
    val nearbyQuery = stringResource(R.string.comm_nearby_query)
    val shareSubject = stringResource(R.string.comm_vcard_share_subject)
    val shareText = stringResource(R.string.comm_vcard_share_text)

    // LOT C5 — import SAF (aucune permission) et enregistrement SAF du carnet.
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { viewModel.importVCard(it) }
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/vcard")) { uri ->
        uri?.let { viewModel.saveVCardTo(it) }
    }

    // Export prêt → partage natif (FileProvider + sélecteur), puis acquittement.
    LaunchedEffect(event) {
        val current = event
        if (current is VCardEvent.Exported) {
            val ok = ShareLauncher.shareFiles(
                context = context,
                authority = viewModel.fileAuthority,
                files = listOf(current.file),
                mime = "text/vcard",
                subject = shareSubject,
                text = shareText,
            )
            if (!ok) nearbyError = "comm_error_no_app"
            viewModel.clearVCardEvent()
        }
    }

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
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { showSort = true }, modifier = Modifier.weight(1f)) {
                Text("${stringResource(R.string.comm_sort)} : ${sortLabelRes(state.sort)}")
            }
            Text(
                stringResource(R.string.comm_contacts_count, state.totalCount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // LOT C5 — portabilité du carnet (vCard) : importer / partager / enregistrer.
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(onClick = { importLauncher.launch("*/*") }) {
                Text(stringResource(R.string.comm_vcard_import))
            }
            OutlinedButton(onClick = viewModel::exportVCard) {
                Text(stringResource(R.string.comm_vcard_share))
            }
            OutlinedButton(onClick = { saveLauncher.launch("ovigest-contacts.vcf") }) {
                Text(stringResource(R.string.comm_vcard_save))
            }
        }
        when (val current = event) {
            is VCardEvent.Imported -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.comm_vcard_import_result, current.added, current.skipped, current.failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = viewModel::clearVCardEvent) { Text(stringResource(R.string.comm_ok)) }
            }
            is VCardEvent.Saved -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.comm_vcard_saved),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = viewModel::clearVCardEvent) { Text(stringResource(R.string.comm_ok)) }
            }
            is VCardEvent.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { CommunicationError(current.messageKey) }
                TextButton(onClick = viewModel::clearVCardEvent) { Text(stringResource(R.string.comm_ok)) }
            }
            else -> Unit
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
                    label = { Text("${stringResource(R.string.comm_all)} (${state.totalCount})") },
                )
            }
            items(ContactCategory.entries.toList()) { cat ->
                FilterChip(
                    selected = state.category == cat,
                    onClick = { viewModel.setCategory(if (state.category == cat) null else cat) },
                    label = { Text("${categoryLabelRes(cat)} (${state.categoryCounts[cat] ?: 0})") },
                )
            }
        }
        if (state.contacts.isEmpty()) {
            EmptyText(stringResource(R.string.comm_contacts_empty))
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.contacts, key = { it.id }) { contact ->
                    val activity = state.activity[contact.id]
                    ElevatedCard(Modifier.fillMaxWidth().clickable { onOpenContact(contact.id) }) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(contact.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (contact.id in state.duplicateIds) {
                                    WarningBadge(stringResource(R.string.comm_duplicate_badge))
                                    Spacer(Modifier.width(4.dp))
                                }
                                CategoryBadge(categoryLabelRes(contact.category))
                            }
                            contact.organization?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            contact.phone?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            val last = activity?.lastExchange
                            Text(
                                if (last != null) {
                                    stringResource(
                                        R.string.comm_last_exchange,
                                        Formatters.date(last.atZone(zone).toLocalDate(), locale),
                                    ) + " · " + stringResource(R.string.comm_exchanges_count, activity.exchangeCount)
                                } else {
                                    stringResource(R.string.comm_no_exchange)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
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

    if (showSort) {
        ChoiceDialog(
            stringResource(R.string.comm_sort),
            ContactSort.entries.map { it.name to sortLabelRes(it) },
            state.sort.name,
            { id -> id?.let { viewModel.setSort(ContactSort.valueOf(it)) } },
            { showSort = false },
        )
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
    var showContactFilter by remember { mutableStateOf(false) }
    var showAnimalFilter by remember { mutableStateOf(false) }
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
        OutlinedTextField(
            value = state.query, onValueChange = viewModel::setJournalQuery,
            label = { Text(stringResource(R.string.comm_journal_search)) },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(JournalPeriod.entries.toList()) { period ->
                FilterChip(
                    selected = state.period == period,
                    onClick = { viewModel.setJournalPeriod(period) },
                    label = { Text(journalPeriodLabelRes(period)) },
                )
            }
        }
        LazyRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showContactFilter = true }, modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(
                        R.string.comm_filter_contact,
                        state.contactId?.let { state.contactNames[it] } ?: stringResource(R.string.comm_all),
                    ),
                    maxLines = 1,
                )
            }
            OutlinedButton(onClick = { showAnimalFilter = true }, modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(
                        R.string.comm_filter_animal,
                        state.animalId?.let { state.animalCodes[it] ?: it } ?: stringResource(R.string.comm_all),
                    ),
                    maxLines = 1,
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
                                val codes = exchange.animalIds.mapNotNull { state.animalCodes[it] }
                                Text(
                                    if (codes.isNotEmpty()) {
                                        stringResource(R.string.comm_animals_label, codes.joinToString(", "))
                                    } else {
                                        stringResource(R.string.comm_animals_count, exchange.animalIds.size)
                                    },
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
        ExchangeEntryDialog(
            contacts = state.contactNames,
            animals = state.animalOptions,
            onSave = { subject, channel, notes, contactId, animalIds ->
                viewModel.addExchange(subject, channel, notes, contactId, animalIds)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }
    if (showContactFilter) {
        ChoiceDialog(
            stringResource(R.string.comm_contact_optional),
            listOf("null" to stringResource(R.string.comm_all)) + state.contactNames.map { it.key to it.value },
            state.contactId,
            { id -> viewModel.setJournalContact(id?.takeIf { it != "null" }) },
            { showContactFilter = false },
        )
    }
    if (showAnimalFilter) {
        ChoiceDialog(
            stringResource(R.string.comm_animals_link_title),
            listOf("null" to stringResource(R.string.comm_all)) + state.animalOptions,
            state.animalId,
            { id -> viewModel.setJournalAnimal(id?.takeIf { it != "null" }) },
            { showAnimalFilter = false },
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