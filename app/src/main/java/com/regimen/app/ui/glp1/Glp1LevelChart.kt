package com.regimen.app.ui.glp1

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.domain.DailyWeightPoint
import com.regimen.app.domain.Glp1DosingCalculator
import com.regimen.app.domain.Glp1PkCurve
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Glp1LevelChartCard(
    curve: Glp1PkCurve,
    shots: List<Glp1Shot>,
    weightPoints: List<DailyWeightPoint>,
    selectedRange: Glp1ChartRange,
    showWeightOverlay: Boolean,
    hasWeightPermission: Boolean,
    weightHistoryLimited: Boolean,
    onSelectRange: (Glp1ChartRange) -> Unit,
    onToggleWeightOverlay: () -> Unit,
    onRequestHealthConnectPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val zone = ZoneId.systemDefault()
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()) }

    val allCurvePoints = remember(curve) {
        (curve.historicalPoints + curve.projectedPoints).sortedBy { it.timestampMillis }
    }
    var scrubFraction by remember(curve) { mutableStateOf<Float?>(null) }

    val minTs = allCurvePoints.firstOrNull()?.timestampMillis ?: 0L
    val maxTs = allCurvePoints.lastOrNull()?.timestampMillis ?: 1L
    val spanTs = (maxTs - minTs).coerceAtLeast(1L)

    val visibleWeights = remember(weightPoints, minTs, maxTs, showWeightOverlay) {
        if (!showWeightOverlay) emptyList()
        else {
            val minDay = Instant.ofEpochMilli(minTs).atZone(zone).toLocalDate().toEpochDay()
            val maxDay = Instant.ofEpochMilli(maxTs).atZone(zone).toLocalDate().toEpochDay()
            weightPoints.filter { it.dateEpochDay in minDay..maxDay }
        }
    }

    val maxMg = remember(curve) { (curve.maxLevelMg * 1.15).coerceAtLeast(1.0) }
    val minWt = remember(visibleWeights) { (visibleWeights.minOfOrNull { it.weightLb } ?: 0.0) - 2.0 }
    val maxWt = remember(visibleWeights) { (visibleWeights.maxOfOrNull { it.weightLb } ?: 1.0) + 2.0 }
    val spanWt = (maxWt - minWt).coerceAtLeast(1.0)

    val scrubbedPoint = remember(scrubFraction, allCurvePoints, visibleWeights) {
        val frac = scrubFraction ?: return@remember null
        if (allCurvePoints.isEmpty()) return@remember null
        val targetTs = minTs + (spanTs * frac.coerceIn(0f, 1f)).toLong()
        val nearestCurve = allCurvePoints.minByOrNull { abs(it.timestampMillis - targetTs) } ?: return@remember null
        val targetDay = Instant.ofEpochMilli(nearestCurve.timestampMillis).atZone(zone).toLocalDate().toEpochDay()
        val nearestWeight = visibleWeights.minByOrNull { abs(it.dateEpochDay - targetDay) }
            ?.takeIf { abs(it.dateEpochDay - targetDay) <= 2L }
        Triple(nearestCurve.timestampMillis, nearestCurve.levelMg, nearestWeight?.weightLb)
    }

    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Est. Active Level & Weight",
                    style = MaterialTheme.typography.titleMedium
                )
                FilterChip(
                    selected = showWeightOverlay && hasWeightPermission,
                    onClick = {
                        if (hasWeightPermission) {
                            onToggleWeightOverlay()
                        } else {
                            onRequestHealthConnectPermissions()
                        }
                    },
                    label = {
                        Text(if (hasWeightPermission) "Weight" else "Connect HC Weight")
                    }
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Glp1ChartRange.entries.forEach { range ->
                    FilterChip(
                        selected = selectedRange == range,
                        onClick = {
                            scrubFraction = null
                            onSelectRange(range)
                        },
                        label = { Text(range.label) }
                    )
                }
            }

            if (allCurvePoints.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Log a shot to see your estimated medication curve.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = onSurfaceVariant
                    )
                }
            } else {
                // Scrub readout banner
                scrubbedPoint?.let { (ts, levelMg, weightLb) ->
                    val d = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = d.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = buildString {
                                    append("${Glp1DosingCalculator.formatDoseMg(levelMg)} mg")
                                    if (weightLb != null) {
                                        append("  •  ${String.format(Locale.US, "%.1f", weightLb)} lb")
                                    }
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .pointerInput(allCurvePoints) {
                                detectTapGestures { offset ->
                                    scrubFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                }
                            }
                            .pointerInput(allCurvePoints) {
                                detectHorizontalDragGestures(
                                    onDragEnd = { },
                                    onDragCancel = { },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        scrubFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    }
                                )
                            }
                    ) {
                        val padLeft = 8.dp.toPx()
                        val padRight = 8.dp.toPx()
                        val padTop = 10.dp.toPx()
                        val padBottom = 10.dp.toPx()
                        val chartW = (size.width - padLeft - padRight).coerceAtLeast(1f)
                        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

                        fun xForTs(ts: Long): Float = padLeft + ((ts - minTs).toFloat() / spanTs.toFloat()) * chartW
                        fun yForMg(mg: Double): Float = padTop + chartH - ((mg / maxMg).toFloat().coerceIn(0f, 1f) * chartH)
                        fun yForWt(lb: Double): Float = padTop + chartH - (((lb - minWt) / spanWt).toFloat().coerceIn(0f, 1f) * chartH)

                        // Horizontal guide lines
                        for (i in 0..3) {
                            val y = padTop + (chartH / 3f) * i
                            drawLine(
                                color = outlineColor.copy(alpha = 0.45f),
                                start = Offset(padLeft, y),
                                end = Offset(padLeft + chartW, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        // Historical PK curve + fill
                        val hist = curve.historicalPoints
                        if (hist.size >= 2) {
                            val linePath = Path()
                            val fillPath = Path()
                            hist.forEachIndexed { idx, pt ->
                                val x = xForTs(pt.timestampMillis)
                                val y = yForMg(pt.levelMg)
                                if (idx == 0) {
                                    linePath.moveTo(x, y)
                                    fillPath.moveTo(x, padTop + chartH)
                                    fillPath.lineTo(x, y)
                                } else {
                                    linePath.lineTo(x, y)
                                    fillPath.lineTo(x, y)
                                }
                            }
                            fillPath.lineTo(xForTs(hist.last().timestampMillis), padTop + chartH)
                            fillPath.close()

                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(primaryColor.copy(alpha = 0.25f), Color.Transparent),
                                    startY = padTop,
                                    endY = padTop + chartH
                                )
                            )
                            drawPath(
                                path = linePath,
                                color = primaryColor,
                                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }

                        // Projected dashed curve (next 7 days)
                        val proj = curve.projectedPoints
                        if (proj.size >= 2) {
                            val projPath = Path()
                            proj.forEachIndexed { idx, pt ->
                                val x = xForTs(pt.timestampMillis)
                                val y = yForMg(pt.levelMg)
                                if (idx == 0) projPath.moveTo(x, y) else projPath.lineTo(x, y)
                            }
                            drawPath(
                                path = projPath,
                                color = primaryColor.copy(alpha = 0.65f),
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                                )
                            )
                        }

                        // Health Connect Weight overlay
                        if (visibleWeights.size >= 2) {
                            val wtPath = Path()
                            visibleWeights.forEachIndexed { idx, pt ->
                                val ts = LocalDate.ofEpochDay(pt.dateEpochDay)
                                    .atTime(12, 0)
                                    .atZone(zone)
                                    .toInstant()
                                    .toEpochMilli()
                                val x = xForTs(ts)
                                val y = yForWt(pt.weightLb)
                                if (idx == 0) wtPath.moveTo(x, y) else wtPath.lineTo(x, y)
                            }
                            drawPath(
                                path = wtPath,
                                color = tertiaryColor,
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        } else if (visibleWeights.size == 1) {
                            val pt = visibleWeights.first()
                            val ts = LocalDate.ofEpochDay(pt.dateEpochDay).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                            drawCircle(
                                color = tertiaryColor,
                                radius = 4.dp.toPx(),
                                center = Offset(xForTs(ts), yForWt(pt.weightLb))
                            )
                        }

                        // Shot dots
                        val nowMax = hist.lastOrNull()?.timestampMillis ?: maxTs
                        for (shot in shots) {
                            if (shot.loggedAt in minTs..nowMax) {
                                val nearest = hist.minByOrNull { abs(it.timestampMillis - shot.loggedAt) }
                                if (nearest != null) {
                                    drawCircle(
                                        color = primaryColor,
                                        radius = 3.5.dp.toPx(),
                                        center = Offset(xForTs(shot.loggedAt), yForMg(nearest.levelMg))
                                    )
                                }
                            }
                        }

                        // Scrub vertical line
                        scrubFraction?.let { frac ->
                            val sx = padLeft + chartW * frac.coerceIn(0f, 1f)
                            drawLine(
                                color = onSurfaceVariant.copy(alpha = 0.7f),
                                start = Offset(sx, padTop),
                                end = Offset(sx, padTop + chartH),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                            )
                        }
                    }
                }

                // Axis labels row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = Instant.ofEpochMilli(minTs).atZone(zone).toLocalDate().format(dateFmt),
                        style = MaterialTheme.typography.labelSmall,
                        color = onSurfaceVariant
                    )
                    Text(
                        text = "Peak: ${Glp1DosingCalculator.formatDoseMg(curve.maxLevelMg)} mg" +
                            if (visibleWeights.isNotEmpty()) {
                                "  •  ${String.format(Locale.US, "%.1f", visibleWeights.first().weightLb)} → ${String.format(Locale.US, "%.1f", visibleWeights.last().weightLb)} lb"
                            } else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = onSurfaceVariant
                    )
                    Text(
                        text = Instant.ofEpochMilli(maxTs).atZone(zone).toLocalDate().format(dateFmt),
                        style = MaterialTheme.typography.labelSmall,
                        color = onSurfaceVariant
                    )
                }

                // Legend row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ChartLegendDot(color = primaryColor, label = "Est. mg (dashed = 7d proj.)")
                    if (visibleWeights.isNotEmpty()) {
                        ChartLegendDot(color = tertiaryColor, label = "Weight (HC)")
                    }
                }

                if (weightHistoryLimited && showWeightOverlay && hasWeightPermission) {
                    Text(
                        text = "Weight history limited to 30 days — grant Health Connect History access in Settings for multi-year trends.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            color = color,
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
        ) {}
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
