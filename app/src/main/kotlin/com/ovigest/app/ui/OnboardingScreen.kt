package com.ovigest.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.FarmCountry

/**
 * Onboarding : choix de langue puis création de l'exploitation (100 % hors ligne).
 *
 * CORRECTIF A1 — edge-to-edge (enableEdgeToEdge dans MainActivity) :
 * safeDrawingPadding applique les insets barres système + encoches + IME.
 * Sans lui, le titre passait sous la barre d'état et le clavier masquait les champs
 * (adjustResize est inopérant en edge-to-edge sur API 30+). Placé AVANT verticalScroll :
 * le viewport rétrécit clavier ouvert et le champ focus reste atteignable par défilement.
 *
 * LOT PAYSAGE — formulaire centré à largeur maîtrisée (640 dp max, pattern site web
 * responsive) : en paysage / tablette les champs ne sont plus étirés sur toute la
 * largeur ; en téléphone portrait le gabarit dépasse la largeur disponible → rendu
 * STRICTEMENT identique. Le défilement vertical reste disponible (paysage téléphone :
 * hauteur réduite + clavier).
 */
@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.onboarding_subtitle), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.onboarding_language), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LanguageChip(stringResource(R.string.language_system), state.language == null) { viewModel.setLanguage(null) }
                LanguageChip(stringResource(R.string.language_french), state.language == AppLanguage.FRENCH) { viewModel.setLanguage(AppLanguage.FRENCH) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LanguageChip(stringResource(R.string.language_arabic), state.language == AppLanguage.ARABIC) { viewModel.setLanguage(AppLanguage.ARABIC) }
                LanguageChip(stringResource(R.string.language_english), state.language == AppLanguage.ENGLISH) { viewModel.setLanguage(AppLanguage.ENGLISH) }
            }
            OutlinedTextField(
                value = state.farmName,
                onValueChange = viewModel::setFarmName,
                label = { Text(stringResource(R.string.onboarding_farm_name)) },
                isError = state.errorKey != null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.ownerName,
                onValueChange = viewModel::setOwnerName,
                label = { Text(stringResource(R.string.onboarding_owner)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.onboarding_country), style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CountryChip(stringResource(R.string.country_tunisia), state.country == FarmCountry.TUNISIA) { viewModel.setCountry(FarmCountry.TUNISIA) }
                    CountryChip(stringResource(R.string.country_algeria), state.country == FarmCountry.ALGERIA) { viewModel.setCountry(FarmCountry.ALGERIA) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CountryChip(stringResource(R.string.country_morocco), state.country == FarmCountry.MOROCCO) { viewModel.setCountry(FarmCountry.MOROCCO) }
                    CountryChip(stringResource(R.string.country_other), state.country == FarmCountry.OTHER) { viewModel.setCountry(FarmCountry.OTHER) }
                }
            }
            state.errorKey?.let { key ->
                val message = when (key) {
                    "error_farm_name_required" -> stringResource(R.string.error_farm_name_required)
                    else -> stringResource(R.string.error_unexpected)
                }
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Button(
                onClick = viewModel::submit,
                enabled = !state.saving && state.farmName.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                Text(stringResource(if (state.saving) R.string.onboarding_saving else R.string.onboarding_start))
            }
        }
    }
}

@Composable private fun LanguageChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable private fun CountryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}