package com.ovigest.feature.genetics

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.zootech.PedigreeIssueKind
import com.ovigest.core.zootech.RiskLevel
import com.ovigest.core.zootech.RiskReason
import java.util.Locale

/** Pourcentage localisé à partir d'une fraction (null → tiret). Jamais de valeur non finie en entrée. */
internal fun formatPercent(value: Double?, locale: Locale, decimals: Int = 2): String =
    value?.let { Formatters.number(it * 100.0, locale, decimals) + " %" } ?: "—"

/** Badge de niveau de risque coloré (mêmes couleurs que la carte d'évaluation LOT 1). */
@Composable
internal fun RiskBadge(level: RiskLevel, modifier: Modifier = Modifier) {
    val (labelRes, color) = when (level) {
        RiskLevel.LOW -> DesignR.string.risk_low to MaterialTheme.colorScheme.primary
        RiskLevel.MODERATE -> DesignR.string.risk_moderate to MaterialTheme.colorScheme.tertiary
        RiskLevel.HIGH -> DesignR.string.risk_high to MaterialTheme.colorScheme.error
        RiskLevel.UNKNOWN -> DesignR.string.risk_unknown to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = MaterialTheme.shapes.small, color = color.copy(alpha = 0.12f), modifier = modifier) {
        Text(
            stringResource(labelRes),
            color = color,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Carte indicateur compacte (synthèse du troupeau, résumé du plan). */
@Composable
internal fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    ElevatedCard(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

/**
 * Sélecteur avec RECHERCHE (indispensable sur un cheptel professionnel de plusieurs
 * centaines d'animaux). Même contrat que SelectorDialog du design system, en local
 * au module pour ne pas modifier l'API partagée.
 */
@Composable
internal fun SearchableSelectorDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedId: String?,
    allowNone: Boolean = true,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(options, query) {
        val needle = query.trim()
        if (needle.isEmpty()) options else options.filter { it.second.contains(needle, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.genetics_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    if (allowNone) {
                        item {
                            TextButton(onClick = { onSelect(null); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(DesignR.string.none))
                            }
                        }
                    }
                    items(filtered, key = { it.first }) { (id, label) ->
                        TextButton(onClick = { onSelect(id); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (id == selectedId) "✓ $label" else label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) } },
    )
}

/** Libellés des raisons de risque (clés design system existantes, réutilisées). */
internal fun riskReasonLabel(reason: RiskReason): Int = when (reason) {
    RiskReason.PARENT_OFFSPRING -> DesignR.string.reason_parent_offspring
    RiskReason.FULL_SIBS -> DesignR.string.reason_full_sibs
    RiskReason.HALF_SIBS -> DesignR.string.reason_half_sibs
    RiskReason.ELEVATED_INBREEDING -> DesignR.string.reason_elevated
    RiskReason.UNKNOWN_PEDIGREE -> DesignR.string.reason_unknown
}

/** Libellés des anomalies d'intégrité de la généalogie (nouvelles clés du module). */
internal fun issueLabel(kind: PedigreeIssueKind): Int = when (kind) {
    PedigreeIssueKind.CYCLE -> R.string.issue_cycle
    PedigreeIssueKind.SELF_PARENT -> R.string.issue_self_parent
    PedigreeIssueKind.UNKNOWN_PARENT -> R.string.issue_unknown_parent
    PedigreeIssueKind.SEX_MISMATCH -> R.string.issue_sex_mismatch
    PedigreeIssueKind.PARENT_NOT_OLDER -> R.string.issue_parent_not_older
}