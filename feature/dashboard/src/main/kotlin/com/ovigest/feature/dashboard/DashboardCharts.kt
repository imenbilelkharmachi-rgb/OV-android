package com.ovigest.feature.dashboard

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.zootech.AgeClass
import java.util.Locale
import kotlin.math.atan2

/**
 * Graphiques du Dashboard — Canvas natif + Compose, AUCUNE dépendance externe
 * (même convention que WeightCurveChart). Tous interactifs : un tap applique/retire
 * le filtre correspondant. Animations liées aux données réelles (tween 650 ms).
 *
 * CORRECTIF COMPILATION (ligne 175) : `Modifier.background(color, alpha = …)` n'existe PAS.
 * Seule la surcharge `background(brush: Brush, shape, alpha)` accepte `alpha` ; l'argument
 * nommé forçait donc la résolution vers Brush → « actual type is Color, but Brush was
 * expected ». L'opacité est désormais appliquée via `couleur.copy(alpha = …)` sur la
 * surcharge Color (couleurs de palette opaques : rendu visuel STRICTEMENT identique).
 * Les 3 sites fautifs (barres catégories, colonnes d'âge, barre empilée) sont corrigés,
 * et les composants de tendance utilisent le même motif sûr.
 */

// ==================== Donut (sexe) ====================

data class DonutSegment(
    val key: String,
    val label: String,
    val value: Int,
    val color: Color,
    val selected: Boolean,
)

@Composable
fun DonutChart(
    segments: List<DonutSegment>,
    centerValue: Int,
    centerLabel: String,
    onSegmentClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = segments.sumOf { it.value }
    val anySelected = segments.any { it.selected }
    // Fractions animées calculées HORS layout (taille de liste stable : 3 sexes).
    val fractions = segments.map { seg ->
        animateFloatAsState(
            targetValue = if (total == 0) 0f else seg.value.toFloat() / total,
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "donut-${seg.key}",
        ).value
    }
    val animatedCenter by animateIntAsState(centerValue, tween(650), label = "donut-center")
    val ring = 24.dp
    val description = segments.joinToString(" · ") { "${it.label} : ${it.value}" }
    val locale = Locale.getDefault()

    Box(modifier.semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(segments, total) {
                detectTapGestures { offset ->
                    if (total == 0) return@detectTapGestures
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val d = offset - c
                    val r = d.getDistance()
                    val outer = minOf(size.width, size.height) / 2f
                    val inner = outer - ring.toPx() - 10.dp.toPx()
                    if (r < inner || r > outer + 6.dp.toPx()) return@detectTapGestures
                    var angle = Math.toDegrees(atan2(d.y.toDouble(), d.x.toDouble())).toFloat() + 90f
                    if (angle < 0f) angle += 360f
                    var acc = 0f
                    segments.forEach { seg ->
                        val sweep = seg.value.toFloat() / total * 360f
                        if (seg.value > 0 && angle >= acc && angle < acc + sweep) onSegmentClick(seg.key)
                        acc += sweep
                    }
                }
            },
        ) {
            val stroke = ring.toPx()
            val diameter = minOf(size.width, size.height) - stroke - 6.dp.toPx()
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            val gap = if (segments.count { it.value > 0 } > 1) 2.5f else 0f
            var start = -90f
            segments.forEachIndexed { i, seg ->
                val sweep = fractions[i] * 360f
                if (sweep > 0.01f) {
                    // drawArc (DrawScope) possède BIEN un paramètre alpha : inchangé.
                    drawArc(
                        color = seg.color,
                        startAngle = start + gap / 2f,
                        sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        alpha = if (anySelected && !seg.selected) 0.30f else 1f,
                        style = Stroke(
                            width = if (seg.selected) stroke + 5.dp.toPx() else stroke,
                            cap = StrokeCap.Butt,
                        ),
                    )
                }
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                Formatters.number(animatedCenter.toDouble(), locale, 0),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
                centerLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ==================== Barres horizontales (catégories) ====================

data class BarRow(
    val key: String,
    val label: String,
    val value: Int,
    val sharePercent: Double?,
    val color: Color,
    val selected: Boolean,
)

@Composable
fun AnimatedBarRows(
    rows: List<BarRow>,
    total: Int,
    onRowClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = Locale.getDefault()
    val anySelected = rows.any { it.selected }
    val fractions = rows.associate { row ->
        row.key to animateFloatAsState(
            targetValue = if (total == 0) 0f else row.value.toFloat() / total,
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "bar-${row.key}",
        ).value
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            val fraction = fractions[row.key] ?: 0f
            Surface(
                onClick = { onRowClick(row.key) },
                shape = MaterialTheme.shapes.small,
                color = if (row.selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            row.label,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (anySelected && !row.selected) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            Formatters.number(row.value.toDouble(), locale, 0),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            row.sharePercent?.let { Formatters.number(it, locale, 1) + " %" } ?: "—",
                            Modifier.width(72.dp),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        // CORRECTIF : copy(alpha = …) au lieu de background(color, alpha = …).
                        Box(
                            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape)
                                .background(row.color.copy(alpha = if (anySelected && !row.selected) 0.35f else 1f)),
                        )
                    }
                }
            }
        }
    }
}

// ==================== Colonnes (classes d'âge) ====================

data class AgeColumn(
    val ageClass: AgeClass?,
    val shortLabel: String,
    val fullLabel: String,
    val value: Int,
    val color: Color,
    val selected: Boolean,
)

@Composable
fun AgeColumnChart(
    columns: List<AgeColumn>,
    onColumnClick: (AgeClass) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxVal = columns.maxOfOrNull { it.value } ?: 0
    val anySelected = columns.any { it.selected }
    val barMax = 110.dp
    val locale = Locale.getDefault()
    val fractions = columns.associate { col ->
        col.shortLabel to animateFloatAsState(
            targetValue = if (maxVal == 0 || col.value == 0) 0f
            else (col.value.toFloat() / maxVal).coerceAtLeast(0.05f),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "age-${col.shortLabel}",
        ).value
    }
    // Lecture chronologique gauche → droite conservée même en RTL (convention WeightCurveChart).
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            columns.forEach { col ->
                val fraction = fractions[col.shortLabel] ?: 0f
                val clickable = col.ageClass != null
                Column(
                    Modifier.weight(1f)
                        .clip(MaterialTheme.shapes.small)
                        .then(if (clickable) Modifier.clickable { col.ageClass?.let(onColumnClick) } else Modifier)
                        .background(if (col.selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .padding(vertical = 6.dp)
                        .semantics { contentDescription = "${col.fullLabel} : ${col.value}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        Formatters.number(col.value.toDouble(), locale, 0),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (anySelected && !col.selected) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.height(barMax).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        if (col.value > 0) {
                            // CORRECTIF : copy(alpha = …) au lieu de background(color, alpha = …).
                            Box(
                                Modifier.fillMaxWidth().padding(horizontal = 5.dp)
                                    .height(barMax * fraction)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(col.color.copy(alpha = if (anySelected && !col.selected) 0.35f else 1f)),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        col.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ==================== Barre empilée (statuts de vie) ====================

data class StackSegment(
    val key: String,
    val label: String,
    val value: Int,
    val color: Color,
    val selected: Boolean,
)

@Composable
fun StackedStatusBar(
    segments: List<StackSegment>,
    onSegmentClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = segments.sumOf { it.value }
    val anySelected = segments.any { it.selected }
    val visible = segments.filter { it.value > 0 }
    val fractions = visible.associate { seg ->
        seg.key to animateFloatAsState(
            targetValue = if (total == 0) 0f else seg.value.toFloat() / total,
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "stack-${seg.key}",
        ).value
    }
    Row(modifier.fillMaxWidth().height(22.dp).clip(CircleShape)) {
        visible.forEach { seg ->
            val fraction = fractions[seg.key] ?: 0f
            // CORRECTIF : copy(alpha = …) au lieu de background(color, alpha = …).
            Box(
                Modifier.weight(fraction.coerceAtLeast(0.0001f)).fillMaxHeight()
                    .background(seg.color.copy(alpha = if (anySelected && !seg.selected) 0.35f else 1f))
                    .clickable { onSegmentClick(seg.key) }
                    .semantics { contentDescription = "${seg.label} : ${seg.value}" },
            )
        }
    }
}

// ==================== Tendance mensuelle (1 série) ====================

/** Point de tendance : [label] court (axe), [fullLabel] complet (légende au tap). */
data class TrendPoint(val label: String, val fullLabel: String, val value: Double)

@Composable
fun TrendColumnChart(
    points: List<TrendPoint>,
    color: Color,
    valueFormat: (Double) -> String,
    hint: String? = null,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    val maxValue = points.maxOfOrNull { it.value } ?: 0.0
    val barMax = 96.dp
    val fractions = points.map { p ->
        animateFloatAsState(
            targetValue = if (maxValue <= 0.0 || p.value <= 0.0) 0f
            else (p.value / maxValue).toFloat().coerceAtLeast(0.05f),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "trend-${p.label}",
        ).value
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                points.forEachIndexed { index, p ->
                    val fraction = fractions[index]
                    val isSelected = selected == index
                    Column(
                        Modifier.weight(1f)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { selected = if (isSelected) -1 else index }
                            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .padding(vertical = 4.dp)
                            .semantics { contentDescription = "${p.fullLabel} : ${valueFormat(p.value)}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(barMax).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                            if (p.value > 0.0) {
                                Box(
                                    Modifier.fillMaxWidth().padding(horizontal = 3.dp)
                                        .height(barMax * fraction)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(color.copy(alpha = if (selected >= 0 && !isSelected) 0.40f else 1f)),
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            p.label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        val caption = if (selected in points.indices) {
            "${points[selected].fullLabel} : ${valueFormat(points[selected].value)}"
        } else {
            hint ?: ""
        }
        if (caption.isNotEmpty()) {
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ==================== Tendance mensuelle (2 séries : recettes / dépenses) ====================

/** Point double : [a] et [b] sont les deux séries comparées (mêmes unités). */
data class DualPoint(val label: String, val fullLabel: String, val a: Double, val b: Double)

@Composable
fun DualTrendChart(
    points: List<DualPoint>,
    colorA: Color,
    colorB: Color,
    labelA: String,
    labelB: String,
    valueFormat: (Double) -> String,
    hint: String? = null,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    val maxValue = points.maxOfOrNull { maxOf(it.a, it.b) } ?: 0.0
    val barMax = 96.dp
    val fractionsA = points.map { p ->
        animateFloatAsState(
            targetValue = if (maxValue <= 0.0 || p.a <= 0.0) 0f else (p.a / maxValue).toFloat().coerceAtLeast(0.05f),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "dualA-${p.label}",
        ).value
    }
    val fractionsB = points.map { p ->
        animateFloatAsState(
            targetValue = if (maxValue <= 0.0 || p.b <= 0.0) 0f else (p.b / maxValue).toFloat().coerceAtLeast(0.05f),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "dualB-${p.label}",
        ).value
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colorA))
                Spacer(Modifier.width(4.dp))
                Text(labelA, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colorB))
                Spacer(Modifier.width(4.dp))
                Text(labelB, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                points.forEachIndexed { index, p ->
                    val isSelected = selected == index
                    val dim = if (selected >= 0 && !isSelected) 0.40f else 1f
                    Column(
                        Modifier.weight(1f)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { selected = if (isSelected) -1 else index }
                            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .padding(vertical = 4.dp)
                            .semantics {
                                contentDescription = "${p.fullLabel} · $labelA : ${valueFormat(p.a)} · $labelB : ${valueFormat(p.b)}"
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            Modifier.height(barMax).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Box(
                                Modifier.weight(1f).fillMaxHeight(fractionsA[index])
                                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                                    .background(colorA.copy(alpha = dim)),
                            )
                            Box(
                                Modifier.weight(1f).fillMaxHeight(fractionsB[index])
                                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                                    .background(colorB.copy(alpha = dim)),
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            p.label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        val caption = if (selected in points.indices) {
            val p = points[selected]
            "${p.fullLabel} · $labelA : ${valueFormat(p.a)} · $labelB : ${valueFormat(p.b)}"
        } else {
            hint ?: ""
        }
        if (caption.isNotEmpty()) {
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}