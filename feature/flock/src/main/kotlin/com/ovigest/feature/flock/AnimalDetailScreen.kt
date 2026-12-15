package com.ovigest.feature.flock

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.*
import com.ovigest.core.domain.model.*
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.feature.flock.R as FlockR
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * LOT CHEPTEL+ : âge + classe d'âge (identité), descendants cliquables (généalogie),
 * diagnostics de gestation (reproduction) et vaccinations avec rappels (santé) —
 * données déjà collectées par le ViewModel, désormais affichées. Tous les correctifs
 * historiques (A1 caméra, A2 parents, A3 zones, A4 pesées, A12 erreurs) sont conservés.
 *
 * LOT FICHE 360 (additif) : deux onglets NEUFS en fin de liste (Économie, Production) —
 * les 7 onglets historiques gardent leur ordre et leur contenu — et des sections greffées :
 * chaleurs (repro), coprologie + quarantaine (santé), médias Communication (documents),
 * sortie du cheptel (historique). Édition des pesées (parité G3 du module Croissance).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimalDetailScreen(
    animalId: String,
    onEdit: (String) -> Unit,
    onBack: () -> Unit,
    onOpenResources: (String) -> Unit = {},
    onOpenAnimal: (String) -> Unit = {},
    viewModel: AnimalDetailViewModel = hiltViewModel(),
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val names by viewModel.referenceNames.collectAsStateWithLifecycle()
    val codes by viewModel.animalCodes.collectAsStateWithLifecycle()
    val progeny by viewModel.progeny.collectAsStateWithLifecycle()
    val history by viewModel.lotHistory.collectAsStateWithLifecycle()
    val repro by viewModel.repro.collectAsStateWithLifecycle()
    val health by viewModel.health.collectAsStateWithLifecycle()
    val lots by viewModel.lots.collectAsStateWithLifecycle()
    val errorKey by viewModel.errorKey.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val economics by viewModel.economics.collectAsStateWithLifecycle()
    val production by viewModel.production.collectAsStateWithLifecycle()
    val healthPlus by viewModel.healthPlus.collectAsStateWithLifecycle()
    val exits by viewModel.exits.collectAsStateWithLifecycle()
    val heats by viewModel.heats.collectAsStateWithLifecycle()
    val media by viewModel.media.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val today = LocalDate.now()

    LaunchedEffect(deleted) { if (deleted) onBack() }

    var tab by remember { mutableIntStateOf(0) }
    var showWeighing by remember { mutableStateOf(false) }
    var editWeighing by remember { mutableStateOf<Weighing?>(null) }
    var showTransfer by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showName by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.importFile(it) }
    }
    val pickDocument = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { viewModel.importFile(it) }
    }
    // CORRECTIF A1 : le fichier temporaire de la caméra n'est supprimé qu'APRÈS
    // la fin de l'import (callback onFinished), jamais avant la copie privée.
    // En cas d'annulation de la prise de vue, le temporaire est purgé immédiatement.
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = cameraFile
        val uri = cameraUri
        cameraFile = null
        cameraUri = null
        if (success && uri != null) {
            viewModel.importFile(uri) { file?.delete() }
        } else {
            file?.delete()
        }
    }

    val current = profile
    if (current == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val animal = current.animal

    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            listOf(
                R.string.tab_identity, R.string.tab_pedigree, R.string.tab_repro, R.string.tab_weights,
                R.string.tab_health, R.string.tab_docs, R.string.tab_history,
                FlockR.string.flock_tab_economics, FlockR.string.flock_tab_production,
            ).forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
            }
        }
        ErrorText(errorKey)
        // LOT 1 (A12) : l'auto-effacement ne se déclenche QUE si une erreur est présente.
        LaunchedEffect(errorKey) {
            if (errorKey != null) {
                delay(4000)
                viewModel.clearError()
            }
        }
        when (tab) {
            0 -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onEdit(animalId) }) { Text(stringResource(R.string.edit)) }
                        OutlinedButton(onClick = { showTransfer = true }) { Text(stringResource(R.string.transfer)) }
                        TextButton(onClick = { showDelete = true }) { Text(stringResource(R.string.delete)) }
                    }
                    SectionTitle(stringResource(R.string.tab_identity))
                    InfoRow(stringResource(R.string.internal_code), animal.internalCode)
                    InfoRow(stringResource(R.string.ear_tag), animal.earTag)
                    InfoRow(stringResource(R.string.rfid), animal.rfidCode)
                    InfoRow(stringResource(R.string.qr_code), animal.qrCode)
                    InfoRow(stringResource(R.string.breed), names[animal.breedId])
                    InfoRow(stringResource(R.string.sex), stringResource(sexLabel(animal.sex)))
                    InfoRow(stringResource(R.string.birth_date), animal.birthDate?.let { Formatters.date(it, locale) })
                    InfoRow(
                        stringResource(FlockR.string.flock_age),
                        buildString {
                            append(ageLabel(animal.birthDate, today))
                            FlockMetrics.ageClass(animal.birthDate, today)?.let {
                                append(" · ")
                                append(stringResource(ageClassShortLabel(it)))
                            }
                        },
                    )
                    InfoRow(stringResource(R.string.birth_weight), animal.birthWeightKg?.let { Formatters.number(it, locale, 2) + " kg" })
                    InfoRow(stringResource(R.string.category), stringResource(categoryLabel(animal.category)))
                    InfoRow(stringResource(R.string.physio), stringResource(physioLabel(animal.physiologicalStatus)))
                    InfoRow(stringResource(R.string.life_status), stringResource(lifeStatusLabel(animal.lifeStatus)))
                    InfoRow(stringResource(R.string.lot), names[animal.lotId])
                    InfoRow(stringResource(R.string.location), names[animal.locationId])
                    InfoRow(stringResource(R.string.notes), animal.notes)
                    SectionTitle(stringResource(R.string.names))
                    if (current.names.isEmpty()) EmptyText(stringResource(R.string.no_names)) else current.names.forEach { n -> InfoRow(n.language, n.name) }
                    TextButton(onClick = { showName = true }) { Text(stringResource(R.string.add_name)) }
                    SectionTitle(stringResource(R.string.interop_section))
                    AnimalInteropSection(animal, names[animal.breedId], names[animal.lotId])
                    OutlinedButton(
                        onClick = { onOpenResources(animalId) },
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text(stringResource(R.string.interop_resources)) }
                }
            }
            1 -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item {
                    SectionTitle(stringResource(R.string.tab_pedigree))
                    // CORRECTIF A2 : les parents sont des ANIMAUX — résolus via les codes
                    // de généalogie (jamais via la map races/lots/emplacements, qui
                    // affichait l'UUID brut en fallback). Parent inconnu → « — ».
                    InfoRow(stringResource(R.string.mother), codes[animal.motherId])
                    InfoRow(stringResource(R.string.father), codes[animal.fatherId])
                    SectionTitle(stringResource(FlockR.string.flock_progeny))
                }
                if (progeny.isEmpty()) item { EmptyText(stringResource(FlockR.string.flock_no_progeny)) }
                items(progeny, key = { it.id }) { child ->
                    ElevatedCard(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onOpenAnimal(child.id) },
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(child.code, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = listOfNotNull(
                                        child.sex?.let { stringResource(sexLabel(it)) },
                                        child.birthDate?.let { Formatters.date(it, locale) },
                                    ).joinToString(" · ").ifBlank { "—" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            child.lifeStatus?.let { LifeStatusBadge(it) }
                        }
                    }
                }
                item { EmptyText(stringResource(R.string.pedigree_note)) }
            }
            2 -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item { SectionTitle(stringResource(R.string.matings)) }
                if (repro.matings.isEmpty()) item { EmptyText(stringResource(R.string.no_matings)) }
                items(repro.matings) { m -> InfoRow(Formatters.date(m.matingDate, locale), m.expectedKindlingDate?.let { Formatters.date(it, locale) }) }
                item { SectionTitle(stringResource(R.string.repro_tab_gestation)) }
                if (repro.checks.isEmpty()) item { EmptyText(stringResource(R.string.check_empty)) }
                items(repro.checks.sortedByDescending { it.checkDate }, key = { it.id }) { c ->
                    InfoRow(
                        Formatters.date(c.checkDate, locale),
                        buildString {
                            append(stringResource(pregnancyResultLabel(c.result)))
                            c.expectedKindlingDate?.let {
                                append(" · ")
                                append(Formatters.date(it, locale))
                            }
                        },
                    )
                }
                item { SectionTitle(stringResource(R.string.kindlings)) }
                if (repro.kindlings.isEmpty()) item { EmptyText(stringResource(R.string.no_kindlings)) }
                items(repro.kindlings) { k -> InfoRow(Formatters.date(k.kindlingDate, locale), "${k.bornAliveCount} ✓ / ${k.stillbornCount} ✗") }
                animalHeatsSection(heats, locale)
            }
            3 -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item {
                    SectionTitle(stringResource(R.string.tab_weights))
                    InfoRow(stringResource(R.string.latest_weight), metrics.latestWeightKg?.let { Formatters.number(it, locale, 2) + " kg" })
                    InfoRow(stringResource(R.string.gmq_overall), metrics.overallGmqKgPerDay?.let { Formatters.number(it, locale, 3) + " kg/j" })
                    InfoRow(stringResource(R.string.gmq_recent), metrics.recentGmqKgPerDay?.let { Formatters.number(it, locale, 3) + " kg/j" })
                    InfoRow(stringResource(R.string.commercial_forecast), metrics.commercialDate?.let { Formatters.date(it, locale) })
                    Button(onClick = { showWeighing = true }) { Text(stringResource(R.string.add_weighing)) }
                }
                items(current.weighings.sortedByDescending { it.weighingDate }) { w ->
                    ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(Formatters.date(w.weighingDate, locale), style = MaterialTheme.typography.titleMedium)
                                Text("${Formatters.number(w.weightKg, locale, 2)} kg · ${stringResource(weightKindLabel(w.kind))} · ${stringResource(weightStageLabel(w.stage))}", style = MaterialTheme.typography.bodyMedium)
                            }
                            TextButton(onClick = { editWeighing = w }) { Text(stringResource(R.string.edit)) }
                            TextButton(onClick = { viewModel.deleteWeighing(w.id) }) { Text(stringResource(R.string.delete)) }
                        }
                    }
                }
            }
            4 -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item { SectionTitle(stringResource(R.string.health_records)) }
                if (health.records.isEmpty()) item { EmptyText(stringResource(R.string.no_health)) }
                items(health.records) { r -> InfoRow(Formatters.date(r.recordDate, locale), r.diagnosis ?: r.type.name) }
                item { SectionTitle(stringResource(R.string.treatments)) }
                if (health.treatments.isEmpty()) item { EmptyText(stringResource(R.string.no_treatments)) }
                items(health.treatments) { t ->
                    InfoRow(t.medicationName, buildString {
                        append(Formatters.date(t.startDate, locale))
                        t.withdrawalMeatUntil?.let { append(" · ${stringResource(R.string.withdrawal_meat)} ${Formatters.date(it, locale)}") }
                        t.withdrawalMilkUntil?.let { append(" · ${stringResource(R.string.withdrawal_milk)} ${Formatters.date(it, locale)}") }
                    })
                }
                item { SectionTitle(stringResource(R.string.health_tab_vaccines)) }
                if (health.vaccinations.isEmpty()) item { EmptyText(stringResource(FlockR.string.flock_no_vaccinations)) }
                items(health.vaccinations.sortedByDescending { it.vaccinationDate }, key = { it.id }) { v ->
                    val vaccineName = health.vaccines.firstOrNull { it.id == v.vaccineId }?.name ?: "—"
                    InfoRow(vaccineName, buildString {
                        append(Formatters.date(v.vaccinationDate, locale))
                        v.nextDueDate?.let { due ->
                            append(" · ")
                            append(stringResource(R.string.vaccination_next_due))
                            append(" ")
                            append(Formatters.date(due, locale))
                            if (due.isBefore(today)) append(stringResource(FlockR.string.flock_overdue))
                        }
                    })
                }
                animalCoprologySection(healthPlus.coprology, locale)
                animalQuarantineSection(healthPlus.quarantines, locale)
            }
            5 -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item {
                    SectionTitle(stringResource(R.string.tab_docs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(stringResource(R.string.pick_photo)) }
                        OutlinedButton(onClick = {
                            val file = File(context.cacheDir, "tmp/camera-${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            cameraFile = file; cameraUri = uri
                            takePicture.launch(uri)
                        }) { Text(stringResource(R.string.take_photo)) }
                        OutlinedButton(onClick = { pickDocument.launch("*/*") }) { Text(stringResource(R.string.pick_document)) }
                    }
                }
                items(current.attachments) { att ->
                    ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (att.kind == AttachmentKind.PHOTO) {
                                AsyncImage(
                                    model = viewModel.attachmentFile(att),
                                    contentDescription = att.fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)),
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(att.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text("${att.sizeBytes / 1024} Ko · SHA-256 ${att.sha256.take(8)}…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { viewModel.deleteAttachment(att.id) }) { Text(stringResource(R.string.delete)) }
                        }
                    }
                }
                animalMediaSection(media, locale)
            }
            6 -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item { SectionTitle(stringResource(R.string.movements)) }
                if (history.isEmpty()) item { EmptyText(stringResource(R.string.no_movements)) }
                items(history) { h ->
                    // CORRECTIF A3 : ZoneId.systemDefault() (déclarée sur ZoneId),
                    // aligné sur le reste de l'application.
                    InfoRow(Formatters.date(h.movedAt.atZone(ZoneId.systemDefault()).toLocalDate(), locale), "${names[h.fromLotId] ?: "—"} → ${names[h.toLotId] ?: "—"}")
                }
                item { SectionTitle(stringResource(R.string.tab_history)) }
                if (current.events.isEmpty()) item { EmptyText(stringResource(R.string.no_events)) }
                items(current.events) { e -> InfoRow(Formatters.date(e.eventDate.atZone(ZoneId.systemDefault()).toLocalDate(), locale), e.title + (e.details?.let { " · $it" } ?: "")) }
                animalExitSection(exits, animal.lifeStatus, locale)
            }
            7 -> AnimalEconomicsTabContent(economics, locale)
            8 -> AnimalProductionTabContent(production, locale)
        }
    }

    if (showWeighing) WeighingDialog(onSave = viewModel::addWeighing, onDismiss = { showWeighing = false })
    editWeighing?.let { initial ->
        EditWeighingDialog(
            initial = initial,
            onSave = viewModel::saveWeighing,
            onDismiss = { editWeighing = null },
        )
    }
    if (showTransfer) TransferDialog(lots, names, animal.lotId, onSave = viewModel::transfer, onDismiss = { showTransfer = false })
    if (showName) NameDialog(onSave = viewModel::addName, onDismiss = { showName = false })
    if (showDelete) ConfirmDialog(stringResource(R.string.delete_animal), stringResource(R.string.delete_animal_message, animal.internalCode), { viewModel.deleteAnimal() }, { showDelete = false })
}

/**
 * CORRECTIF A4 : champ de date via le composant partagé DatePickerField avec
 * allowFutureDates = false — cohérent avec le module Croissance et la validation
 * du use case (AddWeighingUseCase rejette les dates futures). Le DatePicker
 * manuel local n'appliquait aucune restriction.
 */
@Composable
private fun WeighingDialog(onSave: (LocalDate, String, WeightKind, WeightStage) -> Unit, onDismiss: () -> Unit) {
    var weight by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var kind by remember { mutableStateOf(WeightKind.MEASURED) }
    var stage by remember { mutableStateOf(WeightStage.GROWTH) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_weighing)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(weight, { weight = it }, label = { Text(stringResource(R.string.weight_kg)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(kind == WeightKind.MEASURED, { kind = WeightKind.MEASURED }, { Text(stringResource(R.string.kind_measured)) })
                    FilterChip(kind == WeightKind.ESTIMATED, { kind = WeightKind.ESTIMATED }, { Text(stringResource(R.string.kind_estimated)) })
                }
                Column { WeightStage.entries.forEach { s -> FilterChip(stage == s, { stage = s }, { Text(stringResource(weightStageLabel(s))) }) } }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(date, weight, kind, stage); onDismiss() }, enabled = weight.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * LOT FICHE 360 — édition d'une pesée existante (parité G3 du module Croissance).
 * Champs pré-remplis depuis la pesée ; mêmes gardes que l'ajout (date non future,
 * poids fini > 0 côté ViewModel). createdAt préservé par GrowthRepository.saveWeighing.
 */
@Composable
private fun EditWeighingDialog(
    initial: Weighing,
    onSave: (Weighing, LocalDate, String, WeightKind, WeightStage) -> Unit,
    onDismiss: () -> Unit,
) {
    var weight by remember(initial.id) { mutableStateOf(initial.weightKg.toString()) }
    var date by remember(initial.id) { mutableStateOf(initial.weighingDate) }
    var kind by remember(initial.id) { mutableStateOf(initial.kind) }
    var stage by remember(initial.id) { mutableStateOf(initial.stage) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(FlockR.string.flock_edit_weighing)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(weight, { weight = it }, label = { Text(stringResource(R.string.weight_kg)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(kind == WeightKind.MEASURED, { kind = WeightKind.MEASURED }, { Text(stringResource(R.string.kind_measured)) })
                    FilterChip(kind == WeightKind.ESTIMATED, { kind = WeightKind.ESTIMATED }, { Text(stringResource(R.string.kind_estimated)) })
                }
                Column { WeightStage.entries.forEach { s -> FilterChip(stage == s, { stage = s }, { Text(stringResource(weightStageLabel(s))) }) } }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(initial, date, weight, kind, stage); onDismiss() }, enabled = weight.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun TransferDialog(lots: List<Lot>, names: Map<String, String>, currentLotId: String?, onSave: (String?, String?) -> Unit, onDismiss: () -> Unit) {
    var target by remember { mutableStateOf(currentLotId) }
    var reason by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transfer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) { Text(names[target] ?: stringResource(R.string.none)) }
                OutlinedTextField(reason, { reason = it }, label = { Text(stringResource(R.string.reason)) })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(target, reason); onDismiss() }) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (picker) SelectorDialog(stringResource(R.string.lot), lots.map { it.id to it.name }, target, true, { target = it }, { picker = false })
}

@Composable
private fun NameDialog(onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("fr") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("fr", "ar", "en").forEach { lang -> FilterChip(language == lang, { language = lang }, { Text(lang.uppercase()) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, language); onDismiss() }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}