package com.ovigest.feature.communication

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.concurrent.IoDispatcher
import com.ovigest.core.common.id.newUuid
import com.ovigest.core.common.result.AppException
import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.CommMedia
import com.ovigest.core.domain.model.CommMediaKind
import com.ovigest.core.domain.model.Exchange
import com.ovigest.core.domain.model.ExchangeChannel
import com.ovigest.core.domain.repository.CommunicationRepository
import com.ovigest.core.domain.repository.DossierSourceRepository
import com.ovigest.core.storage.CommunicationStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject

/** Résultat prêt à partager : PDF + fichiers sélectionnés (rien d'autre ne quitte l'appareil). */
data class SharePayload(
    val pdf: File,
    val pages: Int,
    val extraFiles: List<File>,
    val mimes: List<String>,
    val animalIds: List<String>,
    val animalCodes: List<String>,
    val mediaIds: List<String>,
)

data class DossierUiState(
    val selection: DossierSelection = DossierSelection(),
    val generating: Boolean = false,
    val errorKey: String? = null,
    val payload: SharePayload? = null,
    val shareLogged: Boolean = false,
)

@HiltViewModel
class DossierViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val dossierSource: DossierSourceRepository,
    private val communicationRepository: CommunicationRepository,
    private val storage: CommunicationStorage,
    private val renderer: DossierPdfRenderer,
    private val clock: AppClock,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<CommunicationRoute>()

    val animals: StateFlow<List<Animal>> = dossierSource.observeAnimals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val media: StateFlow<List<CommMedia>> = communicationRepository.observeMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val contacts = communicationRepository.observeContacts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow(
        DossierUiState(
            selection = DossierSelection(
                animalIds = route.dossierAnimalId?.let { setOf(it) } ?: emptySet(),
                contactId = route.dossierContactId,
            )
        )
    )
    val state: StateFlow<DossierUiState> = _state.asStateFlow()

    val authority: String get() = storage.authority

    /** Fichier privé d'un média (pour les vignettes Coil et la pièce jointe du partage). */
    fun fileFor(media: CommMedia): File = storage.mediaFile(media.fileName)

    fun updateSelection(transform: (DossierSelection) -> DossierSelection) {
        _state.update { it.copy(selection = transform(it.selection), payload = null, shareLogged = false, errorKey = null) }
    }

    fun clearError() { _state.update { it.copy(errorKey = null) } }
    fun dismissPayload() { _state.update { it.copy(payload = null, shareLogged = false) } }

    fun generate() {
        val sel = _state.value.selection
        if (!sel.isValid()) { _state.update { it.copy(errorKey = "comm_dossier_invalid") }; return }
        viewModelScope.launch {
            _state.update { it.copy(generating = true, errorKey = null, shareLogged = false) }
            try {
                val payload = withContext(io) { buildPayload(sel) }
                _state.update { it.copy(generating = false, payload = payload) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        generating = false,
                        errorKey = if (e is AppException) e.error.messageKey else "comm_error_pdf",
                    )
                }
            }
        }
    }

    private suspend fun buildPayload(sel: DossierSelection): SharePayload {
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())

        val selectedAnimals = animals.value.filter { it.id in sel.animalIds }.sortedBy { it.internalCode }
        val allMedia = media.value.filter { it.id in sel.mediaIds }
        val photosByAnimal = allMedia.filter { it.kind == CommMediaKind.PHOTO && it.animalId != null }
            .groupBy { it.animalId!! }
        // Photos sans animal lié : jointes au PREMIER animal sélectionné (visibles dans le PDF).
        val unlinkedPhotos = allMedia.filter { it.kind == CommMediaKind.PHOTO && it.animalId == null }

        val vaccineNames = dossierSource.vaccineNames()

        val mapped = selectedAnimals.mapIndexed { index, animal ->
            val photos = buildList {
                (photosByAnimal[animal.id] ?: emptyList()).forEach { add(DossierPhoto(storage.mediaFile(it.fileName), it.caption ?: it.fileName)) }
                if (index == 0) unlinkedPhotos.forEach { add(DossierPhoto(storage.mediaFile(it.fileName), it.caption ?: it.fileName)) }
            }
            DossierMapper.map(
                context, locale, animal,
                records = dossierSource.healthRecords(animal.id),
                treatments = dossierSource.treatments(animal.id),
                vaccinations = dossierSource.vaccinations(animal.id),
                photos = photos,
                vaccineNames = vaccineNames,
            )
        }

        val labels = DossierLabels(
            identity = context.getString(R.string.pdf_identity),
            treatments = context.getString(R.string.pdf_treatments),
            vaccinations = context.getString(R.string.pdf_vaccinations),
            observations = context.getString(R.string.pdf_observations),
            photos = context.getString(R.string.pdf_photos),
            notes = context.getString(R.string.pdf_notes),
            code = context.getString(R.string.pdf_code),
            name = context.getString(R.string.pdf_name),
            earTag = context.getString(R.string.pdf_ear_tag),
            sex = context.getString(R.string.pdf_sex),
            category = context.getString(R.string.pdf_category),
            birth = context.getString(R.string.pdf_birth),
            status = context.getString(R.string.pdf_status),
            dose = context.getString(R.string.pdf_dose),
            route = context.getString(R.string.pdf_route),
            wait = context.getString(R.string.pdf_wait),
            nextDue = context.getString(R.string.pdf_next_due),
            none = context.getString(R.string.pdf_none),
        )
        val title = context.getString(R.string.pdf_title)
        val document = DossierDocument(
            title = title,
            generatedLine = context.getString(R.string.pdf_generated, today.format(dateFmt)),
            footer = context.getString(R.string.pdf_footer),
            pageLabel = context.getString(R.string.pdf_page),
            labels = labels, locale = locale, animals = mapped, content = sel.content,
        )

        val codes = selectedAnimals.map { it.internalCode }
        val base = ShareComposer.sanitizeFileName("dossier-${codes.take(3).joinToString("-")}-$today")
        val target = storage.newOutboxFile(base)
        val outcome = renderer.render(document, target)

        // Tous les médias sélectionnés (photos, vidéos, audio, documents) accompagnent le PDF.
        val extras = allMedia.map { storage.mediaFile(it.fileName) }
        return SharePayload(
            pdf = outcome.file, pages = outcome.pages,
            extraFiles = extras,
            mimes = listOf("application/pdf") + allMedia.map { it.mimeType },
            animalIds = selectedAnimals.map { it.id }, animalCodes = codes,
            mediaIds = allMedia.map { it.id },
        )
    }

    /** Consigne le partage dans le journal (canal SHARE) + lie les médias à l'échange (traçabilité). */
    fun logShare(subject: String) {
        val payload = _state.value.payload ?: return
        val contactId = _state.value.selection.contactId
        viewModelScope.launch {
            val now = clock.now()
            val result = communicationRepository.recordExchange(
                Exchange(
                    id = newUuid(), contactId = contactId, channel = ExchangeChannel.SHARE,
                    subject = subject, animalIds = payload.animalIds, date = now, createdAt = now,
                )
            )
            if (result is AppResult.Success) {
                communicationRepository.linkMediaToExchange(payload.mediaIds, result.data.id)
                _state.update { it.copy(shareLogged = true) }
            }
        }
    }
}