@file:OptIn(ExperimentalLayoutApi::class)

package com.ovigest.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.advice.R as AdviceR
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.designsystem.component.ConfirmDialog
import com.ovigest.core.designsystem.component.EmptyText
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.component.InfoRow
import com.ovigest.core.designsystem.component.SectionTitle
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.model.CurrencyCatalog
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FarmProfile
import com.ovigest.core.domain.model.ThemeMode
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Écran Réglages — version professionnelle.
 *
 * Sections : Exploitation (éditable), Langue (RTL immédiat), Devise (confirmation
 * de changement : l'historique n'est PAS converti), Affichage (THÈME clair/sombre/
 * automatique persisté, contraste élevé appliqué à toute l'app, couleurs dynamiques),
 * Rappels quotidiens (activation + heure, permission POST_NOTIFICATIONS à l'exécution),
 * Données & assistance (lait, conseils, sauvegarde automatique + date de dernière
 * sauvegarde).
 *
 * UX : lignes d'options entièrement cliquables (Role.Switch, cible gantée),
 * descriptions par option, dialogues et champs survivant à la rotation
 * (rememberSaveable), retours erreur/succès auto-effacés (pattern du projet),
 * alignements relatifs → miroir RTL automatique en arabe.
 *
 * LOT ASSISTANT+ — les rappels partagent le MÊME DataStore que l'Assistant de tâches
 * (TaskAssistantPreferences) : un seul réglage, deux points d'accès cohérents. La
 * planification WorkManager reste l'apanage du collecteur de OvigestApplication.
 *
 * LOT THÈME — le choix clair/sombre/automatique est écrit via SettingsViewModel →
 * SettingsRepository (DataStore, même mécanisme que contraste/couleurs dynamiques) ;
 * OvigestApp l'observe et l'applique immédiatement à toute l'application.
 *
 * LOT PAYSAGE — à partir de 840 dp de largeur utile, les sections sont réparties en
 * DEUX colonnes équilibrées (pattern site web responsive) ; en dessous (téléphone
 * portrait ET paysage téléphone), la liste verticale historique est conservée à
 * l'identique. Les dialogues (rememberSaveable) survivent au changement d'orientation.
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    var farmDialog by rememberSaveable { mutableStateOf(false) }
    var currencyPending by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.errorKey) {
        if (state.errorKey != null) { delay(4000); viewModel.clearError() }
    }
    LaunchedEffect(state.messageKey) {
        if (state.messageKey != null) { delay(4000); viewModel.clearMessage() }
    }

    val prefs = state.preferences
    if (prefs == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val locale = Locale.getDefault()

    Column(Modifier.fillMaxSize()) {
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth < 840.dp) {
                // ── Téléphone (portrait et paysage) : liste verticale historique ──
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "subtitle") { SettingsSubtitle() }
                    item(key = "feedback") { SettingsFeedback(state) }
                    item(key = "farm") {
                        FarmCard(prefs.farm, locale, onEdit = { farmDialog = true })
                    }
                    item(key = "language") {
                        LanguageSection(prefs.language, viewModel::setLanguage)
                    }
                    item(key = "currency") {
                        CurrencySection(prefs.currencyCode) { code ->
                            if (SettingsLogic.isCurrencyChange(prefs.currencyCode, code)) currencyPending = code
                        }
                    }
                    item(key = "display") { DisplaySection(prefs, viewModel) }
                    item(key = "reminders") { RemindersSection(prefs, viewModel) }
                    item(key = "data") { DataSection(prefs, locale, viewModel) }
                }
            } else {
                // ── Grand écran / paysage large : deux colonnes équilibrées ──
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SettingsSubtitle()
                    SettingsFeedback(state)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            FarmCard(prefs.farm, locale, onEdit = { farmDialog = true })
                            LanguageSection(prefs.language, viewModel::setLanguage)
                            CurrencySection(prefs.currencyCode) { code ->
                                if (SettingsLogic.isCurrencyChange(prefs.currencyCode, code)) currencyPending = code
                            }
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            DisplaySection(prefs, viewModel)
                            RemindersSection(prefs, viewModel)
                            DataSection(prefs, locale, viewModel)
                        }
                    }
                }
            }
        }
    }

    if (farmDialog) {
        FarmDialog(
            farm = prefs.farm,
            busy = state.busy,
            onSave = viewModel::saveFarm,
            onDismiss = { farmDialog = false },
        )
    }

    // F3 — aucun changement de devise sans confirmation explicite :
    // les montants enregistrés gardent leur valeur numérique (non convertis).
    currencyPending?.let { code ->
        ConfirmDialog(
            title = stringResource(R.string.settings_currency_change_title),
            message = stringResource(R.string.settings_currency_change_message, prefs.currencyCode, code),
            onConfirm = { viewModel.setCurrency(code) },
            onDismiss = { currencyPending = null },
        )
    }
}

// ==================== En-tête & retours (partagés 1 colonne / 2 colonnes) ====================

@Composable
private fun SettingsSubtitle() {
    Text(
        stringResource(R.string.settings_module_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsFeedback(state: SettingsUiState) {
    Column {
        ErrorText(state.errorKey)
        state.messageKey?.let { key ->
            Text(
                settingsMessage(key, state.messageArgs),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

// ==================== Exploitation ====================

@Composable
private fun FarmCard(farm: FarmProfile?, locale: Locale, onEdit: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(DesignR.string.settings_farm),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onEdit) {
                    Text(stringResource(if (farm == null) R.string.settings_farm_create else DesignR.string.edit))
                }
            }
            if (farm == null) {
                EmptyText(stringResource(DesignR.string.settings_no_farm))
            } else {
                Text(farm.name, style = MaterialTheme.typography.titleLarge)
                farm.ownerName?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                InfoRow(stringResource(R.string.settings_farm_country), stringResource(countryLabel(farm.country)))
                InfoRow(
                    stringResource(R.string.settings_farm_created),
                    Formatters.date(LocalDate.ofInstant(farm.createdAt, ZoneId.systemDefault()), locale),
                )
            }
        }
    }
}

@Composable
private fun FarmDialog(
    farm: FarmProfile?,
    busy: Boolean,
    onSave: (String, String, FarmCountry) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(farm?.name ?: "") }
    var owner by rememberSaveable { mutableStateOf(farm?.ownerName ?: "") }
    var country by rememberSaveable { mutableStateOf(farm?.country ?: FarmCountry.TUNISIA) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_farm_dialog_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(DesignR.string.onboarding_farm_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = owner,
                    onValueChange = { owner = it },
                    label = { Text(stringResource(DesignR.string.onboarding_owner)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.settings_farm_country), style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FarmCountry.entries.forEach { c ->
                        ChoiceChip(stringResource(countryLabel(c)), country == c) { country = c }
                    }
                }
                Text(
                    stringResource(R.string.settings_farm_country_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, owner, country); onDismiss() },
                enabled = name.isNotBlank() && !busy,
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )
}

// ==================== Langue ====================

@Composable
private fun LanguageSection(current: AppLanguage?, onSelect: (AppLanguage?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(DesignR.string.settings_language))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ChoiceChip(stringResource(DesignR.string.language_system), current == null) { onSelect(null) }
            ChoiceChip(stringResource(DesignR.string.language_french), current == AppLanguage.FRENCH) { onSelect(AppLanguage.FRENCH) }
            ChoiceChip(stringResource(DesignR.string.language_arabic), current == AppLanguage.ARABIC) { onSelect(AppLanguage.ARABIC) }
            ChoiceChip(stringResource(DesignR.string.language_english), current == AppLanguage.ENGLISH) { onSelect(AppLanguage.ENGLISH) }
        }
        Text(
            stringResource(R.string.settings_language_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ==================== Devise ====================

@Composable
private fun CurrencySection(currentCode: String, onRequestChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(DesignR.string.settings_currency))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CurrencyCatalog.supported.forEach { spec ->
                ChoiceChip("${spec.code} (${spec.symbol})", currentCode == spec.code) { onRequestChange(spec.code) }
            }
        }
        SettingsLogic.decimalsOf(currentCode)?.let { decimals ->
            InfoRow(stringResource(R.string.settings_currency_decimals), decimals.toString())
        }
        Text(
            stringResource(R.string.settings_currency_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ==================== Affichage ====================

/**
 * LOT THÈME — sélecteur clair/sombre/automatique (même pattern que la langue :
 * puces de choix, persistance immédiate via le ViewModel, application globale par
 * OvigestApp). Le contraste élevé et les couleurs dynamiques restent inchangés ;
 * les couleurs dynamiques, si activées, demeurent prioritaires (contrat existant).
 */
@Composable
private fun DisplaySection(prefs: AppPreferences, viewModel: SettingsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(DesignR.string.settings_display))
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.settings_theme_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ChoiceChip(
                        stringResource(R.string.settings_theme_light),
                        prefs.themeMode == ThemeMode.LIGHT,
                    ) { viewModel.setThemeMode(ThemeMode.LIGHT) }
                    ChoiceChip(
                        stringResource(R.string.settings_theme_dark),
                        prefs.themeMode == ThemeMode.DARK,
                    ) { viewModel.setThemeMode(ThemeMode.DARK) }
                    ChoiceChip(
                        stringResource(R.string.settings_theme_system),
                        prefs.themeMode == ThemeMode.SYSTEM,
                    ) { viewModel.setThemeMode(ThemeMode.SYSTEM) }
                }
                Text(
                    stringResource(R.string.settings_theme_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                SettingToggle(
                    title = stringResource(DesignR.string.settings_high_contrast),
                    description = stringResource(R.string.settings_high_contrast_desc),
                    checked = prefs.highContrast,
                    onChange = viewModel::setHighContrast,
                )
                SettingToggle(
                    title = stringResource(DesignR.string.settings_dynamic_color),
                    description = stringResource(R.string.settings_dynamic_color_desc),
                    checked = prefs.dynamicColor,
                    onChange = viewModel::setDynamicColor,
                )
            }
        }
        Text(
            stringResource(R.string.settings_display_contrast_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ==================== Rappels quotidiens (LOT ASSISTANT+) ====================

/**
 * Activation + heure du rappel quotidien de tâches. Même préférence que l'Assistant
 * (DataStore partagé) ; la planification WorkManager est effectuée par le collecteur
 * de OvigestApplication, jamais ici. Permission POST_NOTIFICATIONS demandée à
 * l'exécution (pattern TaskAssistantScreen) : sans elle, pas d'activation silencieuse.
 * L'heure n'est écrite qu'en FIN de glissement (pas de rafale d'écritures DataStore).
 */
@Composable
private fun RemindersSection(prefs: AppPreferences, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) viewModel.setTaskRemindersEnabled(true)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.settings_reminders_title))
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                SettingToggle(
                    title = stringResource(R.string.settings_reminders_toggle),
                    description = stringResource(R.string.settings_reminders_desc),
                    checked = prefs.taskRemindersEnabled,
                    onChange = { enable ->
                        if (enable && !granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else viewModel.setTaskRemindersEnabled(enable)
                    },
                )
                if (!granted) {
                    Text(
                        stringResource(R.string.settings_reminders_permission),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    TextButton(
                        onClick = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) { Text(stringResource(R.string.settings_reminders_allow)) }
                }
                if (prefs.taskRemindersEnabled) {
                    var hourDraft by remember(prefs.taskReminderHour) {
                        mutableStateOf(prefs.taskReminderHour.toFloat())
                    }
                    Text(
                        stringResource(R.string.settings_reminder_hour, hourDraft.roundToInt()),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    Slider(
                        value = hourDraft,
                        onValueChange = { hourDraft = it },
                        onValueChangeFinished = { viewModel.setTaskReminderHour(hourDraft.roundToInt()) },
                        valueRange = 0f..23f,
                        steps = 22,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
        Text(
            stringResource(R.string.settings_reminders_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ==================== Données & assistance ====================

@Composable
private fun DataSection(prefs: AppPreferences, locale: Locale, viewModel: SettingsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.settings_data_title))
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                SettingToggle(
                    title = stringResource(DesignR.string.settings_milk),
                    description = stringResource(R.string.settings_milk_desc),
                    checked = prefs.milkRecordingEnabled,
                    onChange = viewModel::setMilkRecording,
                )
                SettingToggle(
                    title = stringResource(AdviceR.string.advice_settings_title),
                    description = stringResource(AdviceR.string.advice_settings_desc),
                    checked = prefs.adviceEnabled,
                    onChange = viewModel::setAdviceEnabled,
                )
                SettingToggle(
                    title = stringResource(R.string.settings_backup_title),
                    description = stringResource(R.string.settings_backup_desc),
                    checked = prefs.autoBackupEnabled,
                    onChange = viewModel::setAutoBackupEnabled,
                )
                val last = prefs.lastAutoBackupAtEpochMillis?.let {
                    Formatters.date(LocalDate.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()), locale)
                } ?: stringResource(DesignR.string.backup_never)
                Text(
                    stringResource(DesignR.string.backup_last_auto, last),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }
}

// ==================== Composants locaux ====================

/**
 * Ligne d'option ENTIÈREMENT cliquable (cible tactile gantée) : toggleable +
 * Role.Switch fusionne la sémantique ; le Switch visuel n'a pas son propre
 * onCheckedChange (pas de double activation ni de double annonce TalkBack).
 */
@Composable
private fun SettingToggle(
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

private fun countryLabel(country: FarmCountry): Int = when (country) {
    FarmCountry.TUNISIA -> DesignR.string.country_tunisia
    FarmCountry.ALGERIA -> DesignR.string.country_algeria
    FarmCountry.MOROCCO -> DesignR.string.country_morocco
    FarmCountry.OTHER -> DesignR.string.country_other
}

@Composable
private fun settingsMessage(key: String, args: List<Any>): String = when (key) {
    "settings_farm_saved" -> stringResource(R.string.settings_farm_saved)
    "settings_currency_changed" -> stringResource(R.string.settings_currency_changed, args.getOrElse(0) { "" })
    else -> key
}