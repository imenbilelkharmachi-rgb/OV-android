package com.ovigest.feature.growth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.designsystem.R as DesignR
import com.ovigest.core.zootech.ValueKind
import com.ovigest.core.zootech.WeightPoint
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

private val LeftPad = 48.dp
private val RightPad = 12.dp
private val TopPad = 10.dp
private val BottomPad = 26.dp

private fun xOf(date: LocalDate, minDay: Long, dayRange: Long, width: Float, left: Float, right: Float): Float =
    left + ((date.toEpochDay() - minDay).toFloat() / dayRange.toFloat()) * (width - left - right)

/**
 * Courbe de poids v2 (Canvas natif, aucune dépendance externe).
 * - Points MESURÉS en primaire, ESTIMÉS/CALCULÉS en tertiaire ; marqueurs naissance/sevrage cerclés.
 * - Overlay OBJECTIFS en pointillé (âge → date via la date de naissance, calculé par le ViewModel) ;
 *   l'échelle inclut les objectifs pour qu'ils restent visibles.
 * - Interactif : un tap sélectionne le point le plus proche, légende détaillée sous le graphique.
 * - Convention projet : lecture temporelle LTR conservée même en locale arabe.
 * Signature historique conservée (targetCurve et stageMarkers optionnels).
 */
@Composable
fun WeightCurveChart(
    points: List<WeightPoint>,
    modifier: Modifier = Modifier,
    targetCurve: List<WeightPoint> = emptyList(),
    stageMarkers: List<WeightPoint> = emptyList(),
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outline
    val textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer()
    val locale = Locale.getDefault()
    val sorted = remember(points) { points.sortedBy { it.date } }
    val sortedTargets = remember(targetCurve) { targetCurve.sortedBy { it.date } }
    val markers = remember(stageMarkers) { stageMarkers.map { it.date to it.weightKg }.toSet() }
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    val selectedIndex = if (sorted.isEmpty()) -1 else selected.coerceIn(-1, sorted.lastIndex)

    Column(modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(
                Modifier.fillMaxWidth().height(220.dp).pointerInput(sorted, sortedTargets) {
                    detectTapGestures { offset ->
                        if (sorted.size < 2) return@detectTapGestures
                        val left = LeftPad.toPx(); val right = RightPad.toPx()
                        val chartWidth = size.width.toFloat()          // PointerInputScope.size : IntSize
                        val allDates = sorted.map { it.date } + sortedTargets.map { it.date }
                        val minDay = allDates.minOf { it.toEpochDay() }
                        val maxDay = allDates.maxOf { it.toEpochDay() }
                        val dayRange = (maxDay - minDay).takeIf { it > 0L } ?: 1L
                        var best = -1
                        var bestDistance = Float.MAX_VALUE
                        sorted.forEachIndexed { index, p ->
                            val x = xOf(p.date, minDay, dayRange, chartWidth, left, right)
                            val d = abs(offset.x - x)
                            if (d < bestDistance) { bestDistance = d; best = index }
                        }
                        if (best >= 0 && bestDistance <= 48.dp.toPx()) {
                            selected = if (selected == best) -1 else best
                        }
                    }
                },
            ) {
                if (sorted.size < 2) return@Canvas
                val left = LeftPad.toPx(); val right = RightPad.toPx()
                val top = TopPad.toPx(); val bottom = BottomPad.toPx()
                val allWeights = sorted.map { it.weightKg } + sortedTargets.map { it.weightKg }
                val minW = allWeights.min()
                val maxW = allWeights.max()
                val wRange = (maxW - minW).takeIf { it > 0.0 } ?: 1.0
                val allDates = sorted.map { it.date } + sortedTargets.map { it.date }
                val minDay = allDates.minOf { it.toEpochDay() }
                val maxDay = allDates.maxOf { it.toEpochDay() }
                val dayRange = (maxDay - minDay).takeIf { it > 0L } ?: 1L
                fun x(date: LocalDate): Float = xOf(date, minDay, dayRange, size.width, left, right)
                fun y(weight: Double): Float =
                    top + (1f - ((weight - minW) / wRange).toFloat()) * (size.height - top - bottom)

                drawLine(outline, Offset(left, top), Offset(left, size.height - bottom), 1.dp.toPx())
                drawLine(outline, Offset(left, size.height - bottom), Offset(size.width - right, size.height - bottom), 1.dp.toPx())

                // Overlay objectifs (pointillé) — dessiné SOUS la courbe mesurée.
                if (sortedTargets.size >= 2) {
                    val targetPath = Path()
                    sortedTargets.forEachIndexed { index, p ->
                        if (index == 0) targetPath.moveTo(x(p.date), y(p.weightKg))
                        else targetPath.lineTo(x(p.date), y(p.weightKg))
                    }
                    drawPath(
                        targetPath, secondary,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                        ),
                    )
                    sortedTargets.forEach { p ->
                        drawCircle(secondary, radius = 3.dp.toPx(), center = Offset(x(p.date), y(p.weightKg)))
                    }
                }

                val path = Path()
                sorted.forEachIndexed { index, p ->
                    if (index == 0) path.moveTo(x(p.date), y(p.weightKg)) else path.lineTo(x(p.date), y(p.weightKg))
                }
                drawPath(path, primary, style = Stroke(width = 2.dp.toPx()))
                sorted.forEachIndexed { index, p ->
                    val center = Offset(x(p.date), y(p.weightKg))
                    drawCircle(
                        color = if (p.kind == ValueKind.MEASURED) primary else tertiary,
                        radius = if (index == selectedIndex) 6.dp.toPx() else 4.dp.toPx(),
                        center = center,
                    )
                    if (p.date to p.weightKg in markers) {
                        drawCircle(outline, radius = 8.dp.toPx(), center = center, style = Stroke(width = 1.5.dp.toPx()))
                    }
                    if (index == selectedIndex) {
                        drawCircle(primary, radius = 10.dp.toPx(), center = center, style = Stroke(width = 2.dp.toPx()))
                    }
                }

                drawText(textMeasurer, Formatters.number(maxW, locale, 1), topLeft = Offset(0f, top), style = textStyle)
                drawText(
                    textMeasurer, Formatters.number(minW, locale, 1),
                    topLeft = Offset(0f, size.height - bottom - 16.dp.toPx()), style = textStyle,
                )
                val firstDate = LocalDate.ofEpochDay(minDay)
                val lastDate = LocalDate.ofEpochDay(maxDay)
                drawText(
                    textMeasurer, Formatters.date(firstDate, locale),
                    topLeft = Offset(left, size.height - bottom + 4.dp.toPx()), style = textStyle,
                )
                val lastLabel = Formatters.date(lastDate, locale)
                val lastWidth = textMeasurer.measure(lastLabel, textStyle).size.width
                drawText(
                    textMeasurer, lastLabel,
                    topLeft = Offset(size.width - right - lastWidth, size.height - bottom + 4.dp.toPx()),
                    style = textStyle,
                )
            }
        }
        if (sortedTargets.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LegendDot(primary, stringResource(R.string.growth_curve_weight))
                LegendDot(secondary, stringResource(R.string.growth_curve_targets))
            }
        }
        val caption = if (selectedIndex in sorted.indices) {
            val p = sorted[selectedIndex]
            Formatters.date(p.date, locale) + " · " +
                Formatters.number(p.weightKg, locale, 2) + " kg · " +
                stringResource(kindLabelRes(p.kind))
        } else {
            stringResource(R.string.growth_curve_hint_tap)
        }
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun kindLabelRes(kind: ValueKind): Int = when (kind) {
    ValueKind.MEASURED -> DesignR.string.kind_measured
    ValueKind.ESTIMATED -> DesignR.string.kind_estimated
    ValueKind.CALCULATED -> DesignR.string.kind_calculated
}