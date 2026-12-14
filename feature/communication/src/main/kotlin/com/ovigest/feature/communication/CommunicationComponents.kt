package com.ovigest.feature.communication

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.domain.model.CommMediaKind
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.model.PartnerType

/** Erreurs du module (clés locales), sinon délégation au traducteur partagé (pattern GrowthError). */
@Composable
fun CommunicationError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "comm_error_contact_name" -> ErrorText(stringResource(R.string.comm_error_contact_name))
        "comm_error_email" -> ErrorText(stringResource(R.string.comm_error_email))
        "comm_error_phone" -> ErrorText(stringResource(R.string.comm_error_phone))
        "comm_error_subject" -> ErrorText(stringResource(R.string.comm_error_subject))
        "comm_error_import" -> ErrorText(stringResource(R.string.comm_error_import))
        "comm_error_too_large" -> ErrorText(stringResource(R.string.comm_error_too_large))
        "comm_error_camera" -> ErrorText(stringResource(R.string.comm_error_camera))
        "comm_error_no_app" -> ErrorText(stringResource(R.string.comm_error_no_app))
        "comm_error_pdf" -> ErrorText(stringResource(R.string.comm_error_pdf))
        "comm_error_storage" -> ErrorText(stringResource(R.string.comm_error_storage))
        "comm_error_recorder" -> ErrorText(stringResource(R.string.comm_error_recorder))
        "comm_error_vcard_empty" -> ErrorText(stringResource(R.string.comm_error_vcard_empty))
        "comm_dossier_invalid" -> ErrorText(stringResource(R.string.comm_dossier_invalid))
        else -> ErrorText(errorKey)
    }
}

@Composable
fun categoryLabelRes(category: ContactCategory): String = stringResource(
    when (category) {
        ContactCategory.VETERINARIAN -> R.string.comm_cat_vet
        ContactCategory.ADVISOR -> R.string.comm_cat_advisor
        ContactCategory.SUPPLIER -> R.string.comm_cat_supplier
        ContactCategory.BUYER -> R.string.comm_cat_buyer
        ContactCategory.LABORATORY -> R.string.comm_cat_lab
        ContactCategory.COOPERATIVE -> R.string.comm_cat_coop
        ContactCategory.OTHER -> R.string.comm_cat_other
    }
)

@Composable
fun channelLabelRes(channel: ExchangeChannel): String = stringResource(
    when (channel) {
        ExchangeChannel.CALL -> R.string.comm_channel_call
        ExchangeChannel.VISIT -> R.string.comm_channel_visit
        ExchangeChannel.SMS -> R.string.comm_channel_sms
        ExchangeChannel.EMAIL -> R.string.comm_channel_email
        ExchangeChannel.MESSAGING -> R.string.comm_channel_messaging
        ExchangeChannel.SHARE -> R.string.comm_channel_share
        ExchangeChannel.NOTE -> R.string.comm_channel_note
    }
)

@Composable
fun mediaKindLabel(kind: CommMediaKind): String = stringResource(
    when (kind) {
        CommMediaKind.PHOTO -> R.string.comm_kind_photo
        CommMediaKind.VIDEO -> R.string.comm_kind_video
        CommMediaKind.AUDIO -> R.string.comm_kind_audio
        CommMediaKind.DOCUMENT -> R.string.comm_kind_document
    }
)

/** LOT C5 — libellés de tri de l'annuaire. */
@Composable
fun sortLabelRes(sort: ContactSort): String = stringResource(
    when (sort) {
        ContactSort.NAME -> R.string.comm_sort_name
        ContactSort.RECENT -> R.string.comm_sort_recent
        ContactSort.CATEGORY -> R.string.comm_sort_category
    }
)

/** LOT C5 — libellés de période du journal. */
@Composable
fun journalPeriodLabelRes(period: JournalPeriod): String = stringResource(
    when (period) {
        JournalPeriod.ALL -> R.string.comm_period_all
        JournalPeriod.DAYS30 -> R.string.comm_period_30
        JournalPeriod.DAYS90 -> R.string.comm_period_90
        JournalPeriod.YEAR -> R.string.comm_period_year
    }
)

/** LOT C5 — types de partenaire économique (module Économie, affichage local). */
@Composable
fun partnerTypeLabelRes(type: PartnerType): String = stringResource(
    when (type) {
        PartnerType.CLIENT -> R.string.comm_partner_type_client
        PartnerType.SUPPLIER -> R.string.comm_partner_type_supplier
        PartnerType.VETERINARIAN -> R.string.comm_partner_type_vet
        PartnerType.OTHER -> R.string.comm_partner_type_other
    }
)

@Composable
fun CategoryBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}

/** Badge d'avertissement (doublon probable) — container tertiaire, distinct des catégories. */
@Composable
fun WarningBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}

/** Titre de section local (équivalent SectionTitle, alignements relatifs → RTL automatique). */
@Composable
fun CommSectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(top = 16.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** Dialogue de choix générique (catégorie, canal, destinataire) — Material3, RTL natif. */
@Composable
fun ChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (id, label) ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = id == selectedId, onClick = { onSelect(id); onDismiss() })
                        Text(label, Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.comm_close)) } },
    )
}

/** LOT C5 — sélection multiple avec recherche (animaux liés à un échange). */
@Composable
fun MultiChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    searchLabel: String? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val visible = options.filter { query.isBlank() || it.second.contains(query, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (searchLabel != null) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        label = { Text(searchLabel) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    stringResource(R.string.comm_selected_count, selectedIds.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(visible, key = { it.first }) { (id, label) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onToggle(id) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = id in selectedIds, onCheckedChange = { onToggle(id) })
                            Text(label, Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.comm_close)) } },
    )
}

/**
 * LOT C5 — dialogue de saisie d'un échange, PARTAGÉ par l'onglet Journal et la fiche
 * interlocuteur (source unique, anciennement dupliqué). [lockContact] fige le destinataire
 * (fiche) ; la sélection multi-animaux alimente Exchange.animalIds.
 */
@Composable
fun ExchangeEntryDialog(
    contacts: Map<String, String>,
    animals: List<Pair<String, String>>,
    onSave: (String, ExchangeChannel, String?, String?, List<String>) -> Unit,
    onDismiss: () -> Unit,
    initialContactId: String? = null,
    lockContact: Boolean = false,
) {
    var subject by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var channel by rememberSaveable { mutableStateOf(ExchangeChannel.NOTE) }
    var contactId by rememberSaveable { mutableStateOf(initialContactId) }
    var selectedAnimals by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var showChannel by remember { mutableStateOf(false) }
    var showContact by remember { mutableStateOf(false) }
    var showAnimals by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.comm_journal_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    subject, { subject = it },
                    label = { Text(stringResource(R.string.comm_field_subject)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    notes, { notes = it },
                    label = { Text(stringResource(R.string.comm_field_notes)) },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showChannel = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("${stringResource(R.string.comm_field_channel)} : ${channelLabelRes(channel)}")
                }
                if (!lockContact) {
                    OutlinedButton(onClick = { showContact = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${stringResource(R.string.comm_contact_optional)} : " +
                                (contactId?.let { contacts[it] } ?: stringResource(R.string.comm_none)),
                        )
                    }
                }
                OutlinedButton(onClick = { showAnimals = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.comm_animals_button, selectedAnimals.size))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(subject, channel, notes.ifBlank { null }, contactId, selectedAnimals.toList()) },
                enabled = subject.isNotBlank(),
            ) { Text(stringResource(R.string.comm_save)) }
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
    if (showContact && !lockContact) {
        ChoiceDialog(
            stringResource(R.string.comm_contact_optional),
            listOf("null" to stringResource(R.string.comm_none)) + contacts.map { it.key to it.value },
            contactId,
            { id -> contactId = id?.takeIf { it != "null" } },
            { showContact = false },
        )
    }
    if (showAnimals) {
        MultiChoiceDialog(
            title = stringResource(R.string.comm_animals_link_title),
            options = animals,
            selectedIds = selectedAnimals.toSet(),
            onToggle = { id ->
                selectedAnimals = if (id in selectedAnimals) {
                    ArrayList(selectedAnimals.filterNot { it == id })
                } else {
                    ArrayList(selectedAnimals + id)
                }
            },
            onDismiss = { showAnimals = false },
            searchLabel = stringResource(R.string.comm_search_animal),
        )
    }
}