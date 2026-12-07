package com.ovigest.feature.production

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import java.time.LocalDate
import java.util.Locale

/** Point de tendance mensuelle : axe court + légende complète au tap (pattern Dashboard). */
data class ProductionTrendPoint(val label: String, val fullLabel: String, val value: Double)

/**
 * Tendance mensuelle (12 mois) — Canvas/Compose natif, AUCUNE dépendance externe.
 * Lecture temporelle gauche → droite conservée même en RTL (convention WeightCurveChart).
 * Mois sans activité = 0 (absence d'activité réelle, pas une estimation).
 */
@Composable
fun ProductionTrendChart(
    points: List<ProductionTrendPoint>,
    color: Color,
    valueFormat: (Double) -> String,
    hint: String,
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
            label = "prod-trend-${p.label}",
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
                    val isSelected = selected == index
                    Column(
                        Modifier.weight(1f)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { selected = if (isSelected) -1 else index }
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            )
                            .padding(vertical = 4.dp)
                            .semantics { contentDescription = "${p.fullLabel} : ${valueFormat(p.value)}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(barMax).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                            if (p.value > 0.0) {
                                Box(
                                    Modifier.fillMaxWidth().padding(horizontal = 3.dp)
                                        .height(barMax * fractions[index])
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
            hint
        }
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Courbe de lactation (totaux journaliers) — Canvas natif, pattern WeightCurveChart.
 * Points = jours réellement enregistrés ; le tracé relie les mesures sans inventer
 * de valeur intermédiaire (lecture visuelle, aucune donnée interpolée n'est persistée).
 */
@Composable
fun LactationCurveChart(curve: List<DailyMilk>, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer()
    val locale = Locale.getDefault()
    val sorted = curve.sortedBy { it.date }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier.fillMaxWidth().height(200.dp)) {
            if (sorted.size < 2) return@Canvas
            val leftPad = 44.dp.toPx()
            val bottomPad = 26.dp.toPx()
            val topPad = 10.dp.toPx()
            val rightPad = 12.dp.toPx()
            val maxW = sorted.maxOf { it.liters }
            val wRange = maxW.takeIf { it > 0.0 } ?: 1.0
            val minD = sorted.first().date.toEpochDay()
            val maxD = sorted.last().date.toEpochDay()
            val dRange = (maxD - minD).takeIf { it > 0L } ?: 1L
            fun x(date: LocalDate): Float =
                leftPad + ((date.toEpochDay() - minD).toFloat() / dRange.toFloat()) * (size.width - leftPad - rightPad)
            fun y(liters: Double): Float =
                topPad + (1f - (liters / wRange).toFloat()) * (size.height - topPad - bottomPad)
            drawLine(outline, Offset(leftPad, topPad), Offset(leftPad, size.height - bottomPad), 1.dp.toPx())
            drawLine(
                outline, Offset(leftPad, size.height - bottomPad),
                Offset(size.width - rightPad, size.height - bottomPad), 1.dp.toPx(),
            )
            val path = Path()
            sorted.forEachIndexed { index, p ->
                if (index == 0) path.moveTo(x(p.date), y(p.liters)) else path.lineTo(x(p.date), y(p.liters))
            }
            drawPath(path, primary, style = Stroke(width = 2.dp.toPx()))
            sorted.forEach { p -> drawCircle(primary, radius = 3.5.dp.toPx(), center = Offset(x(p.date), y(p.liters))) }
            drawText(textMeasurer, Formatters.number(maxW, locale, 1), topLeft = Offset(0f, topPad), style = textStyle)
            drawText(
                textMeasurer, Formatters.date(sorted.first().date, locale),
                topLeft = Offset(leftPad, size.height - bottomPad + 4.dp.toPx()), style = textStyle,
            )
            val lastLabel = Formatters.date(sorted.last().date, locale)
            val lastWidth = textMeasurer.measure(lastLabel, textStyle).size.width
            drawText(
                textMeasurer, lastLabel,
                topLeft = Offset(size.width - rightPad - lastWidth, size.height - bottomPad + 4.dp.toPx()),
                style = textStyle,
            )
        }
    }
}