package app.biocodex.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.biocodex.android.core.domain.BiomarkerFlag
import app.biocodex.android.core.domain.UnitConversionEngine
import app.biocodex.android.core.domain.ValueQualifier
import app.biocodex.android.ui.theme.LocalClinicalColors
import app.biocodex.android.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

@Composable
fun BiomarkerStatusBadge(
    flag: BiomarkerFlag,
    modifier: Modifier = Modifier
) {
    val c = LocalClinicalColors.current
    val (bg, fg, glyph) = when (flag) {
        BiomarkerFlag.OPTIMAL -> Triple(c.optimalContainer, c.optimal, "●")
        BiomarkerFlag.NORMAL -> Triple(c.normalContainer, c.normal, "●")
        BiomarkerFlag.LOW -> Triple(c.warningContainer, c.warning, "▼")
        BiomarkerFlag.HIGH -> Triple(c.warningContainer, c.warning, "▲")
        BiomarkerFlag.CRITICAL_LOW -> Triple(c.criticalContainer, c.critical, "▼▼")
        BiomarkerFlag.CRITICAL_HIGH -> Triple(c.criticalContainer, c.critical, "▲▲")
        BiomarkerFlag.UNKNOWN -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "•"
        )
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(0.75.dp, fg.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Text(
            text = "$glyph ${flag.label}",
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun InlineSparklineCanvas(
    values: List<Double>,
    refLow: Double?,
    refHigh: Double?,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    val bandColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    Canvas(modifier = modifier) {
        if (values.isEmpty()) return@Canvas
        val all = buildList {
            addAll(values)
            if (refLow != null) add(refLow)
            if (refHigh != null) add(refHigh)
        }
        val minV = all.min()
        val maxV = all.max()
        val span = (maxV - minV).takeIf { it > 1e-6 } ?: 1.0
        val padY = 4.dp.toPx()
        val usableH = (size.height - padY * 2).coerceAtLeast(4f)

        fun yFor(v: Double): Float {
            val norm = ((v - minV) / span).toFloat().coerceIn(0f, 1f)
            return padY + usableH * (1f - norm)
        }

        if (refLow != null && refHigh != null) {
            val topY = yFor(refHigh)
            val botY = yFor(refLow)
            drawRect(
                color = bandColor,
                topLeft = Offset(0f, topY),
                size = Size(size.width, (botY - topY).coerceAtLeast(2f))
            )
        }

        if (values.size == 1) {
            drawCircle(lineColor, radius = 3.5.dp.toPx(), center = Offset(size.width * 0.5f, yFor(values[0])))
            return@Canvas
        }

        val stepX = size.width / (values.size - 1)
        val path = Path()
        val fillPath = Path()
        values.forEachIndexed { idx, v ->
            val pt = Offset(idx * stepX, yFor(v))
            if (idx == 0) {
                path.moveTo(pt.x, pt.y)
                fillPath.moveTo(pt.x, size.height)
                fillPath.lineTo(pt.x, pt.y)
            } else {
                path.lineTo(pt.x, pt.y)
                fillPath.lineTo(pt.x, pt.y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.20f), Color.Transparent)
            )
        )
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawCircle(
            color = lineColor,
            radius = 3.5.dp.toPx(),
            center = Offset(size.width, yFor(values.last()))
        )
    }
}

data class TrendChartPoint(
    val resultId: String,
    val timestamp: Long,
    val displayValue: Double,
    val formattedValue: String,
    val flag: BiomarkerFlag,
    val qualifier: ValueQualifier,
    val labRefLowDisplay: Double?,
    val labRefHighDisplay: Double?
)

data class ChartInterventionEvent(
    val id: String,
    val timestamp: Long,
    val label: String
)

/**
 * Custom Compose Canvas Multi-Year Clinical Biomarker Trend Chart:
 * - Stepped historical Lab Normal reference bands
 * - Toggleable Personal Optimal reference band
 * - Toggleable Medication/Clinical Event vertical dashed overlays
 * - Colorblind-safe distinct point shapes (circle, ▲, ▼, ◆)
 * - Pinch-to-zoom, horizontal pan, and tap-to-inspect callout selection
 */
@Composable
fun MultiYearTrendChart(
    biomarkerName: String,
    unitLabel: String,
    points: List<TrendChartPoint>,
    optimalLowDisplay: Double?,
    optimalHighDisplay: Double?,
    interventionEvents: List<ChartInterventionEvent>,
    showLabBand: Boolean,
    showOptimalBand: Boolean,
    showEvents: Boolean,
    selectedResultId: String?,
    onSelectPoint: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clinicalColors = LocalClinicalColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val eventLineColor = MaterialTheme.colorScheme.tertiary
    val selectedRingColor = MaterialTheme.colorScheme.onSurface

    var zoomX by remember(points) { mutableFloatStateOf(1f) }
    var panX by remember(points) { mutableFloatStateOf(0f) }

    val dateFmt = remember { SimpleDateFormat("MMM yy", Locale.US) }
    val talkBackSummary = remember(points, biomarkerName, unitLabel) {
        if (points.isEmpty()) {
            "$biomarkerName chart: no data points recorded."
        } else {
            val first = points.first()
            val last = points.last()
            val direction = when {
                points.size < 2 -> "single reading"
                last.displayValue > first.displayValue -> "trending upward"
                last.displayValue < first.displayValue -> "trending downward"
                else -> "stable"
            }
            "$biomarkerName trend: ${points.size} results from ${first.formattedValue} to ${last.formattedValue} $unitLabel, $direction."
        }
    }

    val allYValues = remember(points, optimalLowDisplay, optimalHighDisplay, showLabBand, showOptimalBand) {
        buildList {
            points.forEach { pt ->
                add(pt.displayValue)
                if (showLabBand) {
                    pt.labRefLowDisplay?.let { add(it) }
                    pt.labRefHighDisplay?.let { add(it) }
                }
            }
            if (showOptimalBand) {
                optimalLowDisplay?.let { add(it) }
                optimalHighDisplay?.let { add(it) }
            }
        }
    }

    val rawMinY = allYValues.minOrNull() ?: 0.0
    val rawMaxY = allYValues.maxOrNull() ?: 10.0
    val paddingY = ((rawMaxY - rawMinY) * 0.16).takeIf { it > 1e-4 } ?: (abs(rawMaxY) * 0.2).coerceAtLeast(1.0)
    val minY = (rawMinY - paddingY).coerceAtLeast(if (rawMinY >= 0) 0.0 else rawMinY - paddingY)
    val maxY = rawMaxY + paddingY

    val minTime = points.minOfOrNull { it.timestamp } ?: System.currentTimeMillis()
    val maxTime = points.maxOfOrNull { it.timestamp } ?: minTime
    val timeSpan = (maxTime - minTime).coerceAtLeast(86_400_000L * 30L)

    var lastRenderedCoords by remember { mutableStateOf<List<Pair<String, Offset>>>(emptyList()) }

    Column(
        modifier = modifier.semantics { contentDescription = talkBackSummary }
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            // Left Y-axis numeric labels
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .height(220.dp)
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                val midY = (minY + maxY) / 2.0
                Text(
                    UnitConversionEngine.formatDecimal(maxY, 1),
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    UnitConversionEngine.formatDecimal(midY, 1),
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    UnitConversionEngine.formatDecimal(minY, 1),
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.width(6.dp))

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(220.dp)
                    .background(surfaceVariant.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .pointerInput(points) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newZoom = (zoomX * zoom).coerceIn(1f, 5f)
                            zoomX = newZoom
                            val maxPan = (size.width * (newZoom - 1f)).coerceAtLeast(0f)
                            panX = (panX + pan.x).coerceIn(-maxPan, 0f)
                        }
                    }
                    .pointerInput(points) {
                        detectTapGestures { tapOffset ->
                            val nearest = lastRenderedCoords.minByOrNull { (_, pos) ->
                                hypot((pos.x - tapOffset.x).toDouble(), (pos.y - tapOffset.y).toDouble())
                            }
                            if (nearest != null) {
                                val dist = hypot(
                                    (nearest.second.x - tapOffset.x).toDouble(),
                                    (nearest.second.y - tapOffset.y).toDouble()
                                )
                                if (dist <= 44.dp.toPx()) {
                                    onSelectPoint(nearest.first)
                                }
                            }
                        }
                    }
            ) {
                val padX = 18.dp.toPx()
                val padTop = 14.dp.toPx()
                val padBot = 14.dp.toPx()
                val plotW = (size.width - padX * 2f).coerceAtLeast(10f)
                val plotH = (size.height - padTop - padBot).coerceAtLeast(10f)
                val yRange = (maxY - minY).takeIf { it > 1e-6 } ?: 1.0

                fun xFor(ts: Long): Float {
                    val frac = if (points.size <= 1) 0.5f else ((ts - minTime).toFloat() / timeSpan.toFloat())
                    return padX + (frac * plotW * zoomX) + panX
                }

                fun yFor(v: Double): Float {
                    val norm = ((v - minY) / yRange).toFloat().coerceIn(0f, 1f)
                    return padTop + plotH * (1f - norm)
                }

                // Horizontal grid lines
                for (i in 0..2) {
                    val gy = padTop + (plotH * i / 2f)
                    drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.dp.toPx())
                }

                // 1. Stepped Lab Normal Reference Band
                if (showLabBand && points.isNotEmpty()) {
                    val labBandFill = primaryColor.copy(alpha = 0.11f)
                    val labEdgeColor = primaryColor.copy(alpha = 0.35f)
                    for (i in points.indices) {
                        val pt = points[i]
                        val low = pt.labRefLowDisplay
                        val high = pt.labRefHighDisplay
                        if (low != null || high != null) {
                            val leftX = if (i == 0) 0f else (xFor(points[i - 1].timestamp) + xFor(pt.timestamp)) / 2f
                            val rightX = if (i == points.lastIndex) size.width else (xFor(pt.timestamp) + xFor(points[i + 1].timestamp)) / 2f
                            val topY = yFor(high ?: maxY)
                            val botY = yFor(low ?: minY)
                            val clampedL = leftX.coerceIn(0f, size.width)
                            val clampedR = rightX.coerceIn(0f, size.width)
                            if (clampedR > clampedL) {
                                drawRect(
                                    color = labBandFill,
                                    topLeft = Offset(clampedL, topY),
                                    size = Size(clampedR - clampedL, (botY - topY).coerceAtLeast(2f))
                                )
                                if (high != null) drawLine(labEdgeColor, Offset(clampedL, topY), Offset(clampedR, topY), 1.dp.toPx())
                                if (low != null) drawLine(labEdgeColor, Offset(clampedL, botY), Offset(clampedR, botY), 1.dp.toPx())
                            }
                        }
                    }
                }

                // 2. Personal Optimal Band
                if (showOptimalBand && optimalLowDisplay != null && optimalHighDisplay != null) {
                    val topY = yFor(optimalHighDisplay)
                    val botY = yFor(optimalLowDisplay)
                    drawRect(
                        color = clinicalColors.optimal.copy(alpha = 0.15f),
                        topLeft = Offset(0f, topY),
                        size = Size(size.width, (botY - topY).coerceAtLeast(2f))
                    )
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    drawLine(clinicalColors.optimal.copy(alpha = 0.7f), Offset(0f, topY), Offset(size.width, topY), 1.2.dp.toPx(), pathEffect = dash)
                    drawLine(clinicalColors.optimal.copy(alpha = 0.7f), Offset(0f, botY), Offset(size.width, botY), 1.2.dp.toPx(), pathEffect = dash)
                }

                // 3. Medication / Clinical Event Vertical Overlays
                if (showEvents && points.isNotEmpty()) {
                    val eventDash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                    interventionEvents.forEach { ev ->
                        val ex = xFor(ev.timestamp)
                        if (ex in 4f..(size.width - 4f)) {
                            drawLine(
                                color = eventLineColor.copy(alpha = 0.78f),
                                start = Offset(ex, padTop),
                                end = Offset(ex, size.height - padBot),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = eventDash
                            )
                            drawCircle(
                                color = eventLineColor,
                                radius = 3.5.dp.toPx(),
                                center = Offset(ex, padTop + 4.dp.toPx())
                            )
                        }
                    }
                }

                // 4. Trend Path + Colorblind-Safe Markers
                if (points.isNotEmpty()) {
                    val coords = points.map { it.resultId to Offset(xFor(it.timestamp), yFor(it.displayValue)) }
                    lastRenderedCoords = coords

                    if (coords.size > 1) {
                        val linePath = Path()
                        coords.forEachIndexed { idx, (_, pos) ->
                            if (idx == 0) linePath.moveTo(pos.x, pos.y) else linePath.lineTo(pos.x, pos.y)
                        }
                        drawPath(
                            path = linePath,
                            color = primaryColor,
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }

                    points.forEachIndexed { idx, pt ->
                        val pos = coords[idx].second
                        if (pos.x in -10f..(size.width + 10f)) {
                            val ptColor = when (pt.flag) {
                                BiomarkerFlag.OPTIMAL -> clinicalColors.optimal
                                BiomarkerFlag.NORMAL, BiomarkerFlag.UNKNOWN -> primaryColor
                                BiomarkerFlag.HIGH, BiomarkerFlag.LOW -> clinicalColors.warning
                                BiomarkerFlag.CRITICAL_HIGH, BiomarkerFlag.CRITICAL_LOW -> clinicalColors.critical
                            }
                            val isSelected = pt.resultId == selectedResultId
                            if (isSelected) {
                                drawCircle(
                                    color = selectedRingColor.copy(alpha = 0.22f),
                                    radius = 12.dp.toPx(),
                                    center = pos
                                )
                            }
                            drawClinicalMarker(
                                center = pos,
                                color = ptColor,
                                flag = pt.flag,
                                qualifier = pt.qualifier,
                                radiusPx = if (isSelected) 6.5.dp.toPx() else 5.dp.toPx()
                            )
                        }
                    }
                }
            }
        }

        // X-axis date ticks & active event pills
        if (points.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    dateFmt.format(Date(points.first().timestamp)),
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (points.size > 2) {
                    val midTs = (points.first().timestamp + points.last().timestamp) / 2L
                    Text(
                        dateFmt.format(Date(midTs)),
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    dateFmt.format(Date(points.last().timestamp)),
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (showEvents && interventionEvents.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                interventionEvents.take(3).forEach { ev ->
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "┆ ${ev.label} (${dateFmt.format(Date(ev.timestamp))})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawClinicalMarker(
    center: Offset,
    color: Color,
    flag: BiomarkerFlag,
    qualifier: ValueQualifier,
    radiusPx: Float
) {
    when {
        qualifier == ValueQualifier.LESS_THAN || qualifier == ValueQualifier.GREATER_THAN -> {
            // Diamond for censored inequality values (< or >)
            val path = Path().apply {
                moveTo(center.x, center.y - radiusPx * 1.15f)
                lineTo(center.x + radiusPx * 1.15f, center.y)
                lineTo(center.x, center.y + radiusPx * 1.15f)
                lineTo(center.x - radiusPx * 1.15f, center.y)
                close()
            }
            drawPath(path, color = color)
        }
        flag == BiomarkerFlag.HIGH || flag == BiomarkerFlag.CRITICAL_HIGH -> {
            // Upward triangle ▲
            val path = Path().apply {
                moveTo(center.x, center.y - radiusPx * 1.2f)
                lineTo(center.x + radiusPx * 1.15f, center.y + radiusPx)
                lineTo(center.x - radiusPx * 1.15f, center.y + radiusPx)
                close()
            }
            drawPath(path, color = color)
        }
        flag == BiomarkerFlag.LOW || flag == BiomarkerFlag.CRITICAL_LOW -> {
            // Downward triangle ▼
            val path = Path().apply {
                moveTo(center.x, center.y + radiusPx * 1.2f)
                lineTo(center.x + radiusPx * 1.15f, center.y - radiusPx)
                lineTo(center.x - radiusPx * 1.15f, center.y - radiusPx)
                close()
            }
            drawPath(path, color = color)
        }
        else -> {
            drawCircle(color = color, radius = radiusPx, center = center)
            drawCircle(color = Color.White, radius = radiusPx * 0.35f, center = center)
        }
    }
}

data class CompareSeriesData(
    val biomarkerId: String,
    val name: String,
    val unit: String,
    val color: Color,
    val points: List<Pair<Long, Double>>
)

/**
 * Normalized 0–100% Multi-Biomarker Overlay Chart allowing side-by-side comparison of 2-3 analytes
 * (e.g., TSH vs Free T4 vs Ferritin) across a synchronized timeline.
 */
@Composable
fun MultiBiomarkerCompareChart(
    series: List<CompareSeriesData>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val dateFmt = remember { SimpleDateFormat("MMM yy", Locale.US) }

    val allTs = series.flatMap { s -> s.points.map { it.first } }
    val minTs = allTs.minOrNull() ?: System.currentTimeMillis()
    val maxTs = allTs.maxOrNull() ?: minTs
    val spanTs = (maxTs - minTs).coerceAtLeast(86_400_000L * 30L)

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(surfaceVariant.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
        ) {
            val padX = 18.dp.toPx()
            val padY = 18.dp.toPx()
            val plotW = (size.width - padX * 2f).coerceAtLeast(10f)
            val plotH = (size.height - padY * 2f).coerceAtLeast(10f)

            for (i in 0..3) {
                val gy = padY + plotH * (i / 3f)
                drawLine(gridColor, Offset(padX, gy), Offset(size.width - padX, gy), 1.dp.toPx())
            }

            series.forEach { s ->
                if (s.points.isEmpty()) return@forEach
                val sorted = s.points.sortedBy { it.first }
                val minV = sorted.minOf { it.second }
                val maxV = sorted.maxOf { it.second }
                val spanV = (maxV - minV).takeIf { it > 1e-6 } ?: 1.0

                val path = Path()
                sorted.forEachIndexed { idx, (ts, v) ->
                    val fx = if (allTs.distinct().size <= 1) 0.5f else (ts - minTs).toFloat() / spanTs.toFloat()
                    val fy = ((v - minV) / spanV).toFloat().coerceIn(0f, 1f)
                    val pt = Offset(padX + fx * plotW, padY + plotH * (1f - fy))
                    if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    drawCircle(s.color, radius = 4.5.dp.toPx(), center = pt)
                }
                if (sorted.size > 1) {
                    drawPath(
                        path = path,
                        color = s.color,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }
        if (allTs.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(dateFmt.format(Date(minTs)), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                Text("Normalized Relative Trend (0–100%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(dateFmt.format(Date(maxTs)), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
