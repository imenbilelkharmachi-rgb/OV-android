package com.ovigest.feature.communication

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.designsystem.interop.ExternalApps
import com.ovigest.core.domain.model.Contact
import com.ovigest.core.domain.model.ContactCategory
import com.ovigest.core.domain.repository.CommunicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContactEditUiState(
    val name: String = "",
    val category: ContactCategory = ContactCategory.VETERINARIAN,
    val phone: String = "",
    val email: String = "",
    val organization: String = "",
    val notes: String = "",
    val saving: Boolean = false,
    val saved: Boolean = false,
    val errorKey: String? = null,
    val editingId: String? = null,
    val createdAt: java.time.Instant? = null,
)

@HiltViewModel
class ContactEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CommunicationRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ContactEditRoute>()
    private val _state = MutableStateFlow(ContactEditUiState())
    val state: StateFlow<ContactEditUiState> = _state.asStateFlow()

    init {
        route.contactId?.let { id ->
            viewModelScope.launch {
                repository.observeContact(id).first()?.let { c ->
                    _state.update {
                        it.copy(
                            name = c.name, category = c.category, phone = c.phone.orEmpty(),
                            email = c.email.orEmpty(), organization = c.organization.orEmpty(),
                            notes = c.notes.orEmpty(), editingId = c.id, createdAt = c.createdAt,
                        )
                    }
                }
            }
        }
    }

    fun update(transform: (ContactEditUiState) -> ContactEditUiState) { _state.update(transform) }

    fun save() {
        val s = _state.value
        val error = ContactRules.validateName(s.name)
            ?: ContactRules.validateEmail(s.email)
            ?: ContactRules.validatePhone(s.phone)
        if (error != null) { _state.update { it.copy(errorKey = error) }; return }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorKey = null) }
            val now = clock.now()
            val contact = Contact(
                id = s.editingId ?: newUuid(),
                name = s.name.trim(), category = s.category,
                phone = s.phone.trim().ifBlank { null },
                email = s.email.trim().ifBlank { null },
                organization = s.organization.trim().ifBlank { null },
                notes = s.notes.trim().ifBlank { null },
                createdAt = s.createdAt ?: now, updatedAt = now,
            )
            when (val result = repository.saveContact(contact)) {
                is AppResult.Success -> _state.update { it.copy(saving = false, saved = true) }
                is AppResult.Failure -> _state.update { it.copy(saving = false, errorKey = result.error.messageKey) }
            }
        }
    }
}

@Composable
fun ContactEditScreen(onDone: () -> Unit, viewModel: ContactEditViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showCategory by remember { mutableStateOf(false) }
    LaunchedEffect(state.saved) { if (state.saved) onDone() }

    // LOT INTEROP+ — import depuis les contacts système (ACTION_PICK, AUCUNE permission
    // READ_CONTACTS : le sélecteur octroie un accès temporaire à la ligne choisie).
    // Le nom n'est pré-rempli que s'il est encore vide ; le numéro est toujours repris.
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            ExternalApps.readPickedPhone(context, uri)?.let { picked ->
                viewModel.update {
                    it.copy(
                        name = it.name.ifBlank { picked.name.orEmpty() },
                        phone = picked.phone,
                    )
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(
            stringResource(if (state.editingId == null) R.string.comm_contact_add else R.string.comm_contact_edit),
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = {
                // CORRECTIF INTEROP-1 — launch() lève ActivityNotFoundException si aucun
                // sélecteur de contacts n'est installé/activé (appareil AOSP/TV, app Contacts
                // désactivée, profil restreint) : crash du process et perte du formulaire en cours.
                // Même garde que les autres lancements externes du module (audioRecorder,
                // ExternalApps.launch) : absence d'app → message localisé, jamais de crash.
                try {
                    pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                } catch (_: ActivityNotFoundException) {
                    viewModel.update { it.copy(errorKey = "comm_error_no_app") }
                } catch (_: SecurityException) {
                    viewModel.update { it.copy(errorKey = "comm_error_no_app") }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.comm_import_contact))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(state.name, { v -> viewModel.update { it.copy(name = v) } },
            label = { Text(stringResource(R.string.comm_field_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { showCategory = true }, modifier = Modifier.fillMaxWidth()) {
            Text("${stringResource(R.string.comm_field_category)} : ${categoryLabelRes(state.category)}")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(state.phone, { v -> viewModel.update { it.copy(phone = v) } },
            label = { Text(stringResource(R.string.comm_field_phone)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(state.email, { v -> viewModel.update { it.copy(email = v) } },
            label = { Text(stringResource(R.string.comm_field_email)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(state.organization, { v -> viewModel.update { it.copy(organization = v) } },
            label = { Text(stringResource(R.string.comm_field_org)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(state.notes, { v -> viewModel.update { it.copy(notes = v) } },
            label = { Text(stringResource(R.string.comm_field_notes)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        CommunicationError(state.errorKey)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.comm_close)) }
            Spacer(Modifier.width(8.dp))
            Button(onClick = viewModel::save, enabled = !state.saving) {
                Text(stringResource(if (state.saving) R.string.comm_saving else R.string.comm_save))
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    if (showCategory) {
        ChoiceDialog(
            stringResource(R.string.comm_field_category),
            ContactCategory.entries.map { it.name to categoryLabelRes(it) },
            state.category.name,
            { id -> id?.let { sel -> viewModel.update { it.copy(category = ContactCategory.valueOf(sel)) } } },
            { showCategory = false },
        )
    }
}