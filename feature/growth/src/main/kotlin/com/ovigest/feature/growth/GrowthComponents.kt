package com.ovigest.feature.growth

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.designsystem.component.ErrorText

/** Erreurs du module (clés locales), sinon délégation au traducteur partagé (pattern LambingError). */
@Composable
internal fun GrowthError(errorKey: String?) {
    when (errorKey) {
        null -> Unit
        "growth_error_session_empty" -> ModuleError(R.string.growth_error_session_empty)
        "growth_error_session_invalid" -> ModuleError(R.string.growth_error_session_invalid)
        "growth_error_no_lot" -> ModuleError(R.string.growth_error_no_lot)
        "growth_error_target_duplicate" -> ModuleError(R.string.growth_error_target_duplicate)
        "growth_error_bcs_invalid" -> ModuleError(R.string.growth_error_bcs_invalid)
        "growth_error_bcs_session_empty" -> ModuleError(R.string.growth_error_bcs_session_empty)
        "growth_error_bcs_session_invalid" -> ModuleError(R.string.growth_error_bcs_session_invalid)
        "growth_error_bcs_no_animal" -> ModuleError(R.string.growth_error_bcs_no_animal)
        "error_bcs_range" -> ModuleError(R.string.error_bcs_range)
        "growth_error_girth_invalid" -> ModuleError(R.string.growth_error_girth_invalid)
        "growth_error_girth_range" -> ModuleError(R.string.growth_error_girth_range)
        "growth_error_calibration_range" -> ModuleError(R.string.growth_error_calibration_range)
        else -> ErrorText(errorKey)
    }
}

@Composable
private fun ModuleError(@StringRes res: Int) {
    Text(
        stringResource(res),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
internal fun growthMessage(key: String, args: List<Any>): String = when (key) {
    "growth_session_saved" -> stringResource(R.string.growth_session_saved, args.getOrElse(0) { 0 })
    "growth_bcs_saved" -> stringResource(R.string.growth_bcs_saved)
    "growth_bcs_session_saved" -> stringResource(R.string.growth_bcs_session_saved, args.getOrElse(0) { 0 })
    "growth_barymetry_saved" -> stringResource(R.string.growth_barymetry_saved)
    "growth_barymetry_calibrated" -> stringResource(R.string.growth_barymetry_calibrated)
    "growth_barymetry_calibration_reset" -> stringResource(R.string.growth_barymetry_calibration_reset_done)
    else -> key
}