package com.ovigest.feature.communication

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.domain.model.CommMediaKind
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.model.ExchangeChannel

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