package com.ovigest.feature.economics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import com.ovigest.core.designsystem.theme.LocalOvigestDarkTheme
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.format.TextStyle
import java.util.Locale


/**
 * E4 — graphiques LOCAUX du module Économie (Canvas natif, conventions DashboardCharts /
 * ProductionCharts : aucune dépendance inter-features, animations tween 650 ms,
 * axes temporels volontairement LTR même en locale arabe).
 */

/** Palette économique locale (ambre/vert/terre), variantes sombres systématiques. */
@Composable
internal fun econChartColor(index: Int): Color {
    val palette = if (LocalOvigestDarkTheme.current) {
        listOf(0xFFFFE082, 0xFF9CD49B, 0xFF80CBC4, 0xFF81D4FA, 0xFF9FA8DA, 0xFFF48FB1, 0xFFD7CCC8, 0xFFFFB95C)
    } else {
        listOf(0xFF9A7D0A, 0xFF2E7D32, 0xFF00695C, 0xFF0277BD, 0xFF283593, 0xFFAD1457, 0xFF6D4C41, 0xFFB26A00)
    }
    return Color(palette[index.mod(palette.size)])
}

// ==================== Donut de répartition des dépenses ====================

internal data class DonutSlice(val label: String, val value: Double, val color: Color)

@Composable
internal fun ExpenseDonutChart(
    slices: List<DonutSlice>,
    centerLabel: String,
    valueFormat: (Double) -> String,
    modifier: Modifier = Modifier,
) {
    val total = slices.sumOf { it.value }
    if (total <= 0.0) return
    val fractions = slices.map { slice ->
        animateFloatAsState(
            targetValue = (slice.value / total).toFloat(),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "econ-donut-${slice.label}",
        ).value
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(140.dp)) {
            val stroke = 22.dp.toPx()
            val diameter = minOf(size.width, size.height) - stroke
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            var start = -90f
            slices.forEachIndexed { i, slice ->
                val sweep = fractions[i] * 360f
                if (sweep > 0.01f) {
                    drawArc(
                        color = slice.color,
                        startAngle = start,
                        sweepAngle = (sweep - 2f).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Butt),
                    )
                }
                start += sweep
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            slices.forEach { slice ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(slice.color))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        slice.label,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(valueFormat(slice.value), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                "$centerLabel : ${valueFormat(total)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ==================== Tendance 12 mois (recettes / dépenses) ====================

internal data class DualBarPoint(
    val label: String,
    val fullLabel: String,
    val income: Double,
    val expense: Double,
)

@Composable
internal fun IncomeExpenseTrendChart(
    points: List<DualBarPoint>,
    labelIncome: String,
    labelExpense: String,
    valueFormat: (Double) -> String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    val maxValue = points.maxOfOrNull { maxOf(it.income, it.expense) } ?: 0.0
    val barMax = 96.dp
    val colorA = MaterialTheme.colorScheme.primary
    val colorB = MaterialTheme.colorScheme.error
    val fractionsA = points.map { p ->
        animateFloatAsState(
            targetValue = if (maxValue <= 0.0 || p.income <= 0.0) 0f
            else (p.income / maxValue).toFloat().coerceAtLeast(0.05f),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "econ-in-${p.label}",
        ).value
    }
    val fractionsB = points.map { p ->
        animateFloatAsState(
            targetValue = if (maxValue <= 0.0 || p.expense <= 0.0) 0f
            else (p.expense / maxValue).toFloat().coerceAtLeast(0.05f),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "econ-out-${p.label}",
        ).value
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colorA))
                Spacer(Modifier.width(4.dp))
                Text(labelIncome, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colorB))
                Spacer(Modifier.width(4.dp))
                Text(labelExpense, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // Lecture temporelle gauche → droite conservée même en RTL (convention du projet).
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
                            .padding(vertical = 4.dp),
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        val caption = if (selected in points.indices) {
            val p = points[selected]
            "${p.fullLabel} · $labelIncome : ${valueFormat(p.income)} · $labelExpense : ${valueFormat(p.expense)}"
        } else {
            hint
        }
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ==================== Courbe de trésorerie projetée ====================

@Composable
internal fun CashFlowChart(
    months: List<CashMonth>,
    axisFormat: (Double) -> String,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val error = MaterialTheme.colorScheme.error
    val outline = MaterialTheme.colorScheme.outline
    val textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer()
    val locale = Locale.getDefault()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier.fillMaxWidth().height(200.dp)) {
            if (months.isEmpty()) return@Canvas
            val leftPad = 52.dp.toPx()
            val bottomPad = 26.dp.toPx()
            val topPad = 10.dp.toPx()
            val rightPad = 12.dp.toPx()
            // Le zéro est TOUJOURS inclus dans l'échelle : la ligne de référence est visible.
            val values = months.map { it.balance } + 0.0
            val maxV = values.max()
            val minV = values.min()
            val range = (maxV - minV).takeIf { it > 0.0 } ?: 1.0
            fun x(i: Int): Float =
                if (months.size == 1) leftPad + (size.width - leftPad - rightPad) / 2f
                else leftPad + i.toFloat() / (months.size - 1) * (size.width - leftPad - rightPad)
            fun y(v: Double): Float =
                topPad + (1f - ((v - minV) / range).toFloat()) * (size.height - topPad - bottomPad)
            drawLine(outline, Offset(leftPad, y(0.0)), Offset(size.width - rightPad, y(0.0)), 1.dp.toPx())
            if (months.size >= 2) {
                val path = Path()
                months.forEachIndexed { i, m ->
                    if (i == 0) path.moveTo(x(i), y(m.balance)) else path.lineTo(x(i), y(m.balance))
                }
                drawPath(path, primary, style = Stroke(width = 2.dp.toPx()))
            }
            months.forEachIndexed { i, m ->
                drawCircle(
                    color = if (m.balance < 0.0) error else primary,
                    radius = 4.dp.toPx(),
                    center = Offset(x(i), y(m.balance)),
                )
            }
            drawText(textMeasurer, axisFormat(maxV), topLeft = Offset(0f, topPad), style = textStyle)
            drawText(
                textMeasurer, axisFormat(minV),
                topLeft = Offset(0f, size.height - bottomPad - 14.dp.toPx()), style = textStyle,
            )
            val firstLabel = months.first().month.month.getDisplayName(TextStyle.SHORT, locale)
            val lastLabel = months.last().month.month.getDisplayName(TextStyle.SHORT, locale)
            drawText(
                textMeasurer, firstLabel,
                topLeft = Offset(leftPad, size.height - bottomPad + 4.dp.toPx()), style = textStyle,
            )
            val lastWidth = textMeasurer.measure(lastLabel, textStyle).size.width
            drawText(
                textMeasurer, lastLabel,
                topLeft = Offset(size.width - rightPad - lastWidth, size.height - bottomPad + 4.dp.toPx()),
                style = textStyle,
            )
        }
    }
}