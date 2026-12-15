package com.ovigest.feature.lambing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.component.DatePickerField
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.designsystem.component.kindlingEaseLabel
import com.ovigest.core.designsystem.component.lambOutcomeLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.Vitality
import com.ovigest.feature.lambing.R as LambingR
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale
import androidx.compose.ui.platform.LocalContext

/**
 * Détail d'un agnelage : compteurs, bilan néonatal (lot 2), bilan de portée (lot 3),
 * agneaux avec badges de soins, sevrage individuel ou de portée, édition des soins, mortalité.
 * LOT L5 — le dialogue de décès propose des causes SUGGÉRÉES (référentiel du module
 * Conseils) pour normaliser la saisie et alimenter le Pareto des pertes ; le champ
 * texte libre est conservé à l'identique (aucune cause imposée).
 */
@Composable
fun LambingDetailScreen(viewModel: LambingDetailViewModel = hiltViewModel()) {
    val kindling by viewModel.kindling.collectAsStateWithLifecycle()
    val lambs by viewModel.lambs.collectAsStateWithLifecycle()
    val codes by viewModel.codes.collectAsStateWithLifecycle()
    val neonatal by viewModel.neonatal.collectAsStateWithLifecycle()
    val litter by viewModel.litter.collectAsStateWithLifecycle()
    val fosterCandidates by viewModel.fosterCandidates.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val errorKey by viewModel.errorKey.collectAsStateWithLifecycle()
    val locale = Locale.getDefault()
    // CORRECTIF COMPILATION (84:9) : stringResource est @Composable et une fonction
    // LOCALE ne peut pas porter @Composable (restriction du compilateur Compose).
    // La chaîne formatée "%1$d j" est donc lue via Context.getString (non composable),
    // capturé ici dans le scope composable. Rendu STRICTEMENT identique : même
    // ressource, même argument, locale applicative active (fr/ar/en).
    val context = LocalContext.current
    val fosterOptions = fosterCandidates.map { it.id to it.internalCode }
    var weaning by remember { mutableStateOf<LambBirth?>(null) }
    var dying by remember { mutableStateOf<LambBirth?>(null) }
    var caring by remember { mutableStateOf<LambBirth?>(null) }
    var litterWeaning by remember { mutableStateOf(false) }

    val current = kindling
    if (current == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }

    fun num(value: Int): String = Formatters.number(value.toDouble(), locale, 0)
    fun kg(value: Double?): String = value?.let { Formatters.number(it, locale, 2) + " kg" } ?: "—"
    fun days(value: Double?): String =
        value?.let { context.getString(LambingR.string.lambing_days_short, it.toInt()) } ?: "—"
    fun pct(value: Double?): String = value?.let { Formatters.number(it, locale, 1) + " %" } ?: "—"

    val weanable = LambingCareLogic.weanableLambs(lambs)

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            LambingError(errorKey)
            LaunchedEffect(errorKey) {
                if (errorKey != null) { delay(4000); viewModel.clearError() }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.kindling_mother), codes[current.motherId])
                    InfoRow(stringResource(R.string.father), codes[current.fatherId])
                    InfoRow(stringResource(R.string.kindling_date), Formatters.date(current.kindlingDate, locale))
                    InfoRow(stringResource(R.string.kindling_ease), stringResource(kindlingEaseLabel(current.ease)))
                    InfoRow(stringResource(R.string.kindling_born_alive), num(current.bornAliveCount))
                    InfoRow(stringResource(R.string.kindling_stillborn), num(current.stillbornCount))
                    if (current.mummifiedCount > 0) {
                        InfoRow(stringResource(R.string.outcome_mummified), num(current.mummifiedCount))
                    }
                    current.notes?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(LambingR.string.lambing_litter_title), style = MaterialTheme.typography.titleMedium)
                    InfoRow(
                        stringResource(LambingR.string.lambing_litter_weaned),
                        "${num(litter.weanedCount)} / ${num(litter.liveCount)}",
                    )
                    InfoRow(stringResource(LambingR.string.lambing_litter_neonatal_deaths), num(litter.neonatalDeaths))
                    InfoRow(stringResource(LambingR.string.lambing_kpi_neonatal), pct(litter.neonatalMortalityPercent))
                    InfoRow(stringResource(LambingR.string.lambing_litter_birth_weight), kg(litter.meanBirthWeightKg))
                    InfoRow(stringResource(LambingR.string.lambing_litter_weaning_weight), kg(litter.meanWeaningWeightKg))
                    InfoRow(stringResource(LambingR.string.lambing_litter_weaning_age), days(litter.meanWeaningAgeDays))
                }
            }
        }
        if (neonatal.liveCount > 0) {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(LambingR.string.lambing_neonatal_summary), style = MaterialTheme.typography.titleMedium)
                        InfoRow(
                            stringResource(LambingR.string.lambing_summary_vitality),
                            "${num(neonatal.vitalityKnown)} / ${num(neonatal.liveCount)}",
                        )
                        InfoRow(stringResource(LambingR.string.lambing_vitality_vigorous), num(neonatal.vigorous))
                        InfoRow(stringResource(LambingR.string.lambing_vitality_weak), num(neonatal.weak))
                        InfoRow(stringResource(LambingR.string.lambing_vitality_critical), num(neonatal.critical))
                        InfoRow(
                            stringResource(LambingR.string.lambing_summary_colostrum),
                            "${num(neonatal.colostrumYes)} / ${num(neonatal.colostrumKnown)}",
                        )
                        InfoRow(stringResource(LambingR.string.lambing_summary_adoptions), num(neonatal.adoptions))
                        InfoRow(stringResource(LambingR.string.lambing_summary_artificial), num(neonatal.artificialRearing))
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.lambs_title))
            if (weanable.isNotEmpty()) {
                OutlinedButton(
                    onClick = { litterWeaning = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(LambingR.string.lambing_wean_litter)) }
            }
            if (lambs.isEmpty()) EmptyText(stringResource(R.string.lambs_empty))
        }
        items(lambs, key = { it.id }) { lamb ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = {}, label = { Text(stringResource(sexLabel(lamb.sex))) })
                        AssistChip(onClick = {}, label = { Text(stringResource(lambOutcomeLabel(lamb.outcome))) })
                    }
                    lamb.birthWeightKg?.let {
                        InfoRow(stringResource(R.string.lamb_birth_weight), Formatters.number(it, locale, 2))
                    }
                    val animalId = lamb.animalId
                    if (animalId != null) {
                        InfoRow(stringResource(R.string.label_animal), codes[animalId])
                    } else {
                        EmptyText(stringResource(R.string.lamb_no_animal))
                    }
                    NeonatalBadges(lamb, codes)
                    lamb.weaningDate?.let {
                        InfoRow(
                            stringResource(R.string.lamb_weaned),
                            Formatters.date(it, locale) +
                                (lamb.weaningWeightKg?.let { w -> " · ${Formatters.number(w, locale, 2)} kg" } ?: ""),
                        )
                    }
                    lamb.deathDate?.let {
                        InfoRow(
                            stringResource(R.string.lamb_dead),
                            Formatters.date(it, locale) + (lamb.deathCause?.let { c -> " · $c" } ?: ""),
                        )
                    }
                    if (lamb.outcome == LambOutcome.LIVE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { caring = lamb }, enabled = !busy) {
                                Text(stringResource(LambingR.string.lambing_edit_care))
                            }
                            if (animalId != null && lamb.weaningDate == null && lamb.deathDate == null) {
                                TextButton(onClick = { weaning = lamb }, enabled = !busy) {
                                    Text(stringResource(R.string.lamb_wean))
                                }
                            }
                            if (lamb.deathDate == null) {
                                TextButton(onClick = { dying = lamb }, enabled = !busy) {
                                    Text(stringResource(R.string.lamb_death))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (litterWeaning) {
        LitterWeanDialog(
            lambs = weanable,
            codes = codes,
            onSave = { date, weights -> viewModel.weanLitter(date, weights) },
            onDismiss = { litterWeaning = false },
        )
    }
    caring?.let { lamb ->
        CareDialog(
            lamb = lamb,
            fosterOptions = fosterOptions,
            codes = codes,
            onSave = { vitality, colostrum, adoption, foster, artificial, notes ->
                viewModel.saveCare(lamb, vitality, colostrum, adoption, foster, artificial, notes)
            },
            onDismiss = { caring = null },
        )
    }
    weaning?.let { lamb ->
        WeanDialog(onSave = { date, weight -> viewModel.wean(lamb, date, weight) }, onDismiss = { weaning = null })
    }
    dying?.let { lamb ->
        DeathDialog(onSave = { date, cause -> viewModel.recordDeath(lamb, date, cause) }, onDismiss = { dying = null })
    }
}

/** LOT 3 — sevrage de portée : date commune, poids optionnel par agneau. */
@Composable
private fun LitterWeanDialog(
    lambs: List<LambBirth>,
    codes: Map<String, String>,
    onSave: (LocalDate, Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(LocalDate.now()) }
    val weights = remember { mutableStateMapOf<String, String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(LambingR.string.lambing_wean_litter)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(LambingR.string.lambing_wean_litter_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                lambs.forEach { lamb ->
                    Text(
                        codes[lamb.animalId] ?: stringResource(R.string.lamb_label),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = weights[lamb.id] ?: "",
                        onValueChange = { weights[lamb.id] = it },
                        label = { Text(stringResource(LambingR.string.lambing_weaning_weight_optional)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(date, weights.toMap()); onDismiss() }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** LOT 3 — édition des soins néonatals d'un agneau enregistré. */
@Composable
private fun CareDialog(
    lamb: LambBirth,
    fosterOptions: List<Pair<String, String>>,
    codes: Map<String, String>,
    onSave: (Vitality?, Boolean?, Boolean, String?, Boolean, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var vitality by remember { mutableStateOf(lamb.vitality) }
    var colostrum by remember { mutableStateOf(lamb.colostrumReceived) }
    var adoption by remember { mutableStateOf(lamb.adoption) }
    var foster by remember { mutableStateOf(lamb.fosterMotherId) }
    var artificial by remember { mutableStateOf(lamb.artificialRearing) }
    var notes by remember { mutableStateOf(lamb.notes.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(LambingR.string.lambing_edit_care)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                NeonatalCareFields(
                    vitality = vitality,
                    colostrumReceived = colostrum,
                    adoption = adoption,
                    fosterMotherId = foster,
                    artificialRearing = artificial,
                    notes = notes,
                    fosterOptions = fosterOptions,
                    codes = codes,
                    onVitality = { vitality = it },
                    onColostrum = { colostrum = it },
                    onAdoption = { enabled ->
                        adoption = enabled
                        if (!enabled) foster = null
                    },
                    onFosterMother = { foster = it },
                    onArtificialRearing = { artificial = it },
                    onNotes = { notes = it },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(vitality, colostrum, adoption, foster, artificial, notes)
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun WeanDialog(onSave: (LocalDate, String) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(LocalDate.now()) }
    var weight by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lamb_wean)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                OutlinedTextField(weight, { weight = it }, label = { Text(stringResource(R.string.weaning_weight)) }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(date, weight); onDismiss() }, enabled = weight.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * LOT L5 — décès : causes SUGGÉRÉES (référentiel conseils lambing.neonatal_mortality :
 * faim, hypothermie, dystocie, infection, prédation, écrasement, abandon). Un toucher
 * pré-remplit le champ ; le texte libre reste entièrement modifiable (aucune cause imposée).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeathDialog(onSave: (LocalDate, String?) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(LocalDate.now()) }
    var cause by remember { mutableStateOf("") }
    val suggestions = listOf(
        stringResource(LambingR.string.lambing_cause_starvation),
        stringResource(LambingR.string.lambing_cause_hypothermia),
        stringResource(LambingR.string.lambing_cause_dystocia),
        stringResource(LambingR.string.lambing_cause_infection),
        stringResource(LambingR.string.lambing_cause_predation),
        stringResource(LambingR.string.lambing_cause_crushing),
        stringResource(LambingR.string.lambing_cause_abandon),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lamb_death)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DatePickerField(stringResource(R.string.label_date), date, { date = it }, allowFutureDates = false)
                Text(
                    stringResource(LambingR.string.lambing_cause_suggestions),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { label ->
                        AssistChip(onClick = { cause = label }, label = { Text(label) })
                    }
                }
                OutlinedTextField(cause, { cause = it }, label = { Text(stringResource(R.string.death_cause)) }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(date, cause); onDismiss() }) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}