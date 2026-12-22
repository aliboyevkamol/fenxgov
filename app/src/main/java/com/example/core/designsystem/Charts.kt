package com.example.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

data class ChartBarEntry(
    val label: String,
    val primaryValue: Long,
    val secondaryValue: Long = 0L
)

data class DonutSlice(
    val label: String,
    val value: Long,
    val color: Color
)

@Composable
fun DualBarChart(
    entries: List<ChartBarEntry>,
    primaryColor: Color = PrimaryBlue,
    secondaryColor: Color = ErrorRed,
    primaryLabel: String = "Kirim",
    secondaryLabel: String = "Chiqim",
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) return
    val maxVal = entries.maxOfOrNull { maxOf(it.primaryValue, it.secondaryValue) }?.coerceAtLeast(1L) ?: 1L
    Column(modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendDot(color = primaryColor, label = primaryLabel)
            if (entries.any { it.secondaryValue > 0L }) {
                LegendDot(color = secondaryColor, label = secondaryLabel)
            }
        }
        Spacer(Modifier.height(12.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val groupWidth = size.width / entries.size
            val barWidth = (groupWidth * 0.28f).coerceIn(8f, 28f)
            val gap = barWidth * 0.35f
            val baseY = size.height - 4f

            // Subtle horizontal gridlines
            repeat(3) { idx ->
                val y = baseY * (idx / 3f)
                drawLine(
                    color = BorderBlue,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.5f
                )
            }

            entries.forEachIndexed { index, entry ->
                val centerX = groupWidth * index + groupWidth / 2f
                val h1 = (entry.primaryValue.toFloat() / maxVal.toFloat()) * (size.height - 16f)
                val hasSecond = entry.secondaryValue > 0L || entries.any { it.secondaryValue > 0L }
                val x1 = if (hasSecond) centerX - barWidth - gap / 2f else centerX - barWidth / 2f
                drawRoundRect(
                    color = primaryColor,
                    topLeft = Offset(x1, baseY - h1.coerceAtLeast(4f)),
                    size = Size(barWidth, h1.coerceAtLeast(4f)),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                if (hasSecond) {
                    val h2 = (entry.secondaryValue.toFloat() / maxVal.toFloat()) * (size.height - 16f)
                    drawRoundRect(
                        color = secondaryColor,
                        topLeft = Offset(centerX + gap / 2f, baseY - h2.coerceAtLeast(4f)),
                        size = Size(barWidth, h2.coerceAtLeast(4f)),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            entries.forEach { entry ->
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun TrendLineChart(
    values: List<Long>,
    labels: List<String>,
    lineColor: Color = PrimaryBlue,
    modifier: Modifier = Modifier
) {
    if (values.isEmpty()) return
    val maxVal = (values.maxOrNull() ?: 1L).coerceAtLeast(1L)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val stepX = if (values.size > 1) size.width / (values.size - 1) else size.width
            val topPad = 12f
            val chartH = size.height - topPad - 8f

            val points = values.mapIndexed { i, v ->
                val x = if (values.size > 1) i * stepX else size.width / 2f
                val y = topPad + chartH - (v.toFloat() / maxVal.toFloat()) * chartH
                Offset(x, y)
            }

            if (points.size >= 2) {
                val fillPath = Path().apply {
                    moveTo(points.first().x, size.height)
                    points.forEach { lineTo(it.x, it.y) }
                    lineTo(points.last().x, size.height)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        listOf(lineColor.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
                val linePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x, points[i].y)
                    }
                }
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 5f, cap = StrokeCap.Round)
                )
            }

            points.forEach { pt ->
                drawCircle(color = Color.White, radius = 9f, center = pt)
                drawCircle(color = lineColor, radius = 6f, center = pt)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryText,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun CategoryDonutChart(
    slices: List<DonutSlice>,
    centerLabel: String = "",
    modifier: Modifier = Modifier
) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1L)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.size(116.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = Stroke(width = 24f, cap = StrokeCap.Butt)
                val pad = 14f
                val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                var startAngle = -90f
                if (slices.isEmpty() || slices.all { it.value == 0L }) {
                    drawArc(
                        color = BorderBlue,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = stroke
                    )
                } else {
                    slices.forEach { slice ->
                        val sweep = (slice.value.toFloat() / total.toFloat()) * 360f
                        if (sweep > 0.5f) {
                            drawArc(
                                color = slice.color,
                                startAngle = startAngle,
                                sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                                useCenter = false,
                                topLeft = Offset(pad, pad),
                                size = arcSize,
                                style = stroke
                            )
                        }
                        startAngle += sweep
                    }
                }
            }
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            slices.take(5).forEach { slice ->
                val pct = ((slice.value * 100L) / total).toInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LegendDot(color = slice.color, label = slice.label, modifier = Modifier.weight(1f))
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SecondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

val ChartPalette = listOf(
    PrimaryBlue,
    SuccessGreen,
    WarningAmber,
    ErrorRed,
    Color(0xFF7A5AF8),
    DarkBlue,
    Color(0xFF06AED4)
)
