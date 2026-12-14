package com.ovigest.feature.communication

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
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
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.interop.ExternalApps
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.model.FinancialTransaction
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Partner
import com.ovigest.core.domain.repository.AnimalFilter
import com.ovigest.core.domain.repository.CommunicationRepository
import com.ovigest.core.domain.repository.EconomicsRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.SettingsRepository
import com.ovigest.core.zootech.PartnerFlow
import com.ovigest.core.zootech.PartnerFlows
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject

data class ContactDetailUiState(
    val contact: Contact? = null,
    val exchanges: List<Exchange> = emptyList(),
    val animalCodes: Map<String, String> = emptyMap(),
    val animalOptions: List<Pair<String, String>> = emptyList(),
    val currencyCode: String = "TND",
    /** Partenaire lié résolu (lien orphelin/supprimé → null, jamais d'affichage fantôme). */
    val linkedPartner: Partner? = null,
    val partnerFlow: PartnerFlow? = null,
    val partnerSuggestions: List<Partner> = emptyList(),
    val errorKey: String? = null,
)

/**
 * LOT C5 — fiche interlocuteur : actions natives conservées + pont Économie.
 * Le partenaire lié affiche ses FLUX (PartnerFlows, moteur partagé) ; la liaison est
 * un geste explicite (suggestion ou création), persistée localement au module.
 */
@HiltViewModel
class ContactDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CommunicationRepository,
    private val economicsRepository: EconomicsRepository,
    flockRepository: FlockRepository,
    settingsRepository: SettingsRepository,
    private val preferences: CommunicationPreferences,
    private val vcard: ContactVCardManager,
    private val clock: AppClock,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ContactDetailRoute>()
    private val _error = MutableStateFlow<String?>(null)
    private val _vcardEvent = MutableStateFlow<VCardEvent?>(null)
    val vcardEvent: StateFlow<VCardEvent?> = _vcardEvent.asStateFlow()
    val fileAuthority: String get() = vcard.authority

    private data class Refs(
        val partners: List<Partner>,
        val transactions: List<FinancialTransaction>,
        val currency: String,
        val links: Map<String, String>,
    )

    private val refs = combine(
        economicsRepository.observePartners(),
        economicsRepository.observeTransactions(),
        settingsRepository.observePreferences(),
        preferences.snapshot,
    ) { partners, transactions, prefs, snap ->
        Refs(partners, transactions, prefs.currencyCode, snap.partnerLinks)
    }

    private val animalData = combine(
        flockRepository.observePedigreeLinks(),
        flockRepository.observeAnimals(AnimalFilter(lifeStatus = LifeStatus.ALIVE)),
    ) { links, alive ->
        links.associate { it.id to it.code } to alive.map { it.id to it.internalCode }.sortedBy { it.second }
    }

    val state: StateFlow<ContactDetailUiState> = combine(
        repository.observeContact(route.contactId),
        repository.observeExchangesForContact(route.contactId),
        animalData,
        refs,
        _error,
    ) { contact, exchanges, animals, r, error ->
        val linked = contact?.let { c ->
            r.links[c.id]?.let { pid -> r.partners.firstOrNull { it.id == pid && it.deletedAt == null } }
        }
        ContactDetailUiState(
            contact = contact,
            exchanges = exchanges,
            animalCodes = animals.first,
            animalOptions = animals.second,
            currencyCode = r.currency,
            linkedPartner = linked,
            partnerFlow = linked?.let { PartnerFlows.forPartner(it.id, r.transactions) },
            partnerSuggestions = if (contact != null && linked == null) {
                ContactAnalytics.partnerSuggestions(contact, r.partners)
            } else {
                emptyList()
            },
            errorKey = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactDetailUiState())

    fun clearError() { _error.value = null }
    fun clearVCardEvent() { _vcardEvent.value = null }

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

    /** LOT C5 — échange consigné depuis la fiche, avec animaux liés. */
    fun addExchange(subject: String, channel: ExchangeChannel, notes: String?, animalIds: List<String>) {
        ContactRules.validateSubject(subject)?.let { _error.value = it; return }
        viewModelScope.launch {
            val now = clock.now()
            val result = repository.recordExchange(
                Exchange(
                    id = newUuid(), contactId = route.contactId, channel = channel,
                    subject = subject.trim(), notes = notes?.trim()?.ifBlank { null },
                    animalIds = animalIds, date = now, createdAt = now,
                )
            )
            if (result is AppResult.Failure) _error.value = result.error.messageKey
        }
    }

    fun deleteExchange(id: String) = viewModelScope.launch { repository.deleteExchange(id) }

    fun linkPartner(partnerId: String) {
        viewModelScope.launch { preferences.setPartnerLink(route.contactId, partnerId) }
    }

    fun unlinkPartner() {
        viewModelScope.launch { preferences.setPartnerLink(route.contactId, null) }
    }

    /** Crée le partenaire Économie depuis la fiche (nom, téléphone, type mappé) puis le lie. */
    fun createPartnerFromContact() {
        val s = state.value
        val contact = s.contact ?: return
        if (s.linkedPartner != null) return
        viewModelScope.launch {
            val now = clock.now()
            val partner = Partner(
                id = newUuid(),
                name = contact.name,
                type = ContactAnalytics.mapPartnerType(contact.category),
                phone = contact.phone,
                address = null,
                notes = null,
                createdAt = now,
                updatedAt = now,
            )
            when (val result = economicsRepository.savePartner(partner)) {
                is AppResult.Success -> preferences.setPartnerLink(contact.id, result.data.id)
                is AppResult.Failure -> _error.value = result.error.messageKey
            }
        }
    }

    /** Export vCard de CETTE fiche (partage déclenché par l'UI). */
    fun exportVCard() {
        val contact = state.value.contact ?: return
        viewModelScope.launch {
            when (val result = vcard.exportFile("ovigest-contact-${contact.id.take(8)}", VCardCodec.encodeOne(contact))) {
                is AppResult.Success -> _vcardEvent.value = VCardEvent.Exported(result.data)
                is AppResult.Failure -> _vcardEvent.value = VCardEvent.Failed(result.error.messageKey)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onPrepareDossier: (String) -> Unit,
    viewModel: ContactDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.vcardEvent.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val contact = state.contact
    val locale = Locale.getDefault()
    val dateFmt = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    val zone = remember { ZoneId.systemDefault() }
    var showAddExchange by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Exchange?>(null) }

    val callSubject = stringResource(R.string.comm_log_call)
    val smsSubject = stringResource(R.string.comm_log_sms)
    val emailSubject = stringResource(R.string.comm_log_email)
    val waSubject = stringResource(R.string.comm_log_whatsapp)
    val messengerSubject = stringResource(R.string.comm_log_messenger)
    val shareSubject = stringResource(R.string.comm_vcard_share_subject)
    val shareText = stringResource(R.string.comm_vcard_share_text)
    var actionError by remember { mutableStateOf<String?>(null) }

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
            if (!ok) actionError = "comm_error_no_app"
            viewModel.clearVCardEvent()
        }
    }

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

        // Corps d'e-mail pré-rempli (résolu en scope composable, pas dans le onClick).
        val emailBody = stringResource(R.string.comm_email_body_hello, contact.name)

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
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

            // LOT INTEROP+ — actions natives (appel, SMS, e-mail pré-rempli, WhatsApp, Messenger,
            // enregistrement dans les contacts système). Chaque action ouvre l'app choisie ;
            // l'envoi réel reste validé par l'éleveur. Absence d'app → message d'erreur localisé.
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                contact.phone?.let { phone ->
                    OutlinedButton(onClick = {
                        if (ShareLauncher.dial(context, phone)) viewModel.logQuickAction(ExchangeChannel.CALL, callSubject)
                        else actionError = "comm_error_no_app"
                    }) {
                        Icon(Icons.Filled.Call, contentDescription = null); Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.comm_action_call))
                    }
                    OutlinedButton(onClick = {
                        if (ShareLauncher.sms(context, phone)) viewModel.logQuickAction(ExchangeChannel.SMS, smsSubject)
                        else actionError = "comm_error_no_app"
                    }) {
                        Icon(Icons.Filled.Send, contentDescription = null); Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.comm_action_sms))
                    }
                }
                contact.email?.let { mail ->
                    OutlinedButton(onClick = {
                        if (ShareLauncher.email(context, mail, contact.name, emailBody)) {
                            viewModel.logQuickAction(ExchangeChannel.EMAIL, emailSubject)
                        } else actionError = "comm_error_no_app"
                    }) {
                        Icon(Icons.Filled.Email, contentDescription = null); Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.comm_action_email))
                    }
                }
                OutlinedButton(onClick = {
                    val text = contactCardText(contact)
                    if (ShareLauncher.shareText(context, text, whatsappOnly = true)) {
                        viewModel.logQuickAction(ExchangeChannel.MESSAGING, waSubject)
                    } else actionError = "comm_error_no_app"
                }) {
                    Text(stringResource(R.string.comm_action_whatsapp))
                }
                OutlinedButton(onClick = {
                    val text = contactCardText(contact)
                    if (ShareLauncher.messenger(context, text)) {
                        viewModel.logQuickAction(ExchangeChannel.MESSAGING, messengerSubject)
                    } else actionError = "comm_error_no_app"
                }) {
                    Text(stringResource(R.string.comm_action_messenger))
                }
                OutlinedButton(onClick = {
                    val ok = ExternalApps.insertSystemContact(
                        context = context,
                        name = contact.name,
                        phone = contact.phone,
                        email = contact.email,
                        organization = contact.organization,
                        notes = contact.notes,
                    )
                    if (!ok) actionError = "comm_error_no_app"
                }) {
                    Icon(Icons.Filled.Person, contentDescription = null); Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.comm_action_save_contact))
                }
                OutlinedButton(onClick = viewModel::exportVCard) {
                    Text(stringResource(R.string.comm_vcard_contact_share))
                }
                Button(onClick = { onPrepareDossier(contact.id) }) {
                    Icon(Icons.Filled.Share, contentDescription = null); Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.comm_prepare_dossier))
                }
            }
            CommunicationError(actionError)
            (event as? VCardEvent.Failed)?.let { CommunicationError(it.messageKey) }
            Text(
                stringResource(R.string.comm_quick_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )

            // LOT C5 — pont Économie : partenaire lié + flux cumulés (moteur partagé PartnerFlows).
            CommSectionTitle(stringResource(R.string.comm_partner_section))
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    val partner = state.linkedPartner
                    if (partner != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(partner.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            CategoryBadge(partnerTypeLabelRes(partner.type))
                        }
                        state.partnerFlow?.let { flow ->
                            InfoRow(stringResource(R.string.comm_partner_purchases), Formatters.money(flow.expenses, state.currencyCode, locale))
                            InfoRow(stringResource(R.string.comm_partner_sales), Formatters.money(flow.income, state.currencyCode, locale))
                            InfoRow(stringResource(R.string.comm_partner_net), Formatters.money(flow.net, state.currencyCode, locale))
                            InfoRow(stringResource(R.string.comm_partner_count), flow.transactionCount.toString())
                            InfoRow(
                                stringResource(R.string.comm_partner_last),
                                flow.lastTransactionDate?.let { Formatters.date(it, locale) },
                            )
                        }
                        Text(
                            stringResource(R.string.comm_partner_flow_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = viewModel::unlinkPartner) {
                            Text(stringResource(R.string.comm_partner_unlink))
                        }
                    } else {
                        Text(
                            stringResource(R.string.comm_partner_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.partnerSuggestions.forEach { suggestion ->
                            OutlinedButton(
                                onClick = { viewModel.linkPartner(suggestion.id) },
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            ) {
                                Text(stringResource(R.string.comm_partner_link_to, suggestion.name))
                            }
                        }
                        OutlinedButton(
                            onClick = viewModel::createPartnerFromContact,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        ) {
                            Text(stringResource(R.string.comm_partner_create))
                        }
                        Text(
                            stringResource(R.string.comm_partner_create_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            CommunicationError(state.errorKey)

            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CommSectionTitle(stringResource(R.string.comm_tab_journal))
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onClick = { showAddExchange = true }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.comm_journal_add))
                }
            }
            state.exchanges.forEach { exchange ->
                ElevatedCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(exchange.subject, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            CategoryBadge(channelLabelRes(exchange.channel))
                        }
                        Text(dateFmt.format(exchange.date.atZone(zone)), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAddExchange) {
        ExchangeEntryDialog(
            contacts = emptyMap(),
            animals = state.animalOptions,
            onSave = { subject, channel, notes, _, animalIds ->
                viewModel.addExchange(subject, channel, notes, animalIds)
                showAddExchange = false
            },
            onDismiss = { showAddExchange = false },
            initialContactId = contact?.id,
            lockContact = true,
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

/** Carte de contact textuelle (nom, structure, téléphone, e-mail) pour WhatsApp / Messenger. */
private fun contactCardText(contact: Contact): String = buildString {
    append(contact.name)
    contact.organization?.let { append("\n").append(it) }
    contact.phone?.let { append("\n").append(it) }
    contact.email?.let { append("\n").append(it) }
}