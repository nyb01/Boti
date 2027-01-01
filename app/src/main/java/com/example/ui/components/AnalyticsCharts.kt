package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BotCategory
import com.example.data.BotFleet
import com.example.data.BotGeneratorEngine
import com.example.data.BotStatus
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateArchived
import com.example.ui.theme.SlateArchivedContainer
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun StatusBadgePill(
    status: BotStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg, dot) = when (status) {
        BotStatus.ACTIVE -> Triple(EmeraldContainer, EmeraldActive, EmeraldActive)
        BotStatus.PAUSED -> Triple(AmberContainer, AmberPaused, AmberPaused)
        BotStatus.ARCHIVED -> Triple(SlateArchivedContainer, SlateArchived, SlateArchived)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Text(
                text = status.arabicLabel,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun KpiMetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SurfaceMidnight,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = TextPrimary,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ThroughputLineChart(
    series: List<Float>,
    accent: Color = CyanPrimary,
    modifier: Modifier = Modifier
) {
    val safeSeries = if (series.size >= 2) series else listOf(10f, 18f, 14f, 24f, 21f, 30f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
    ) {
        val w = size.width
        val h = size.height
        val padTop = 12.dp.toPx()
        val padBottom = 16.dp.toPx()
        val usableH = (h - padTop - padBottom).coerceAtLeast(10f)
        val maxVal = safeSeries.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val minVal = (safeSeries.minOrNull() ?: 0f) * 0.7f
        val span = (maxVal - minVal).coerceAtLeast(1f)

        // Subtle horizontal grid lines
        for (g in 0..3) {
            val y = padTop + usableH * (g / 3f)
            drawLine(
                color = BorderSubtle.copy(alpha = 0.55f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val stepX = w / (safeSeries.size - 1).coerceAtLeast(1)
        val points = safeSeries.mapIndexed { idx, v ->
            val x = idx * stepX
            val normalized = ((v - minVal) / span).coerceIn(0f, 1f)
            val y = padTop + usableH * (1f - normalized)
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, h - padBottom)
            lineTo(points.first().x, h - padBottom)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.01f)),
                startY = padTop,
                endY = h - padBottom
            )
        )

        drawPath(
            path = linePath,
            color = accent,
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
        )

        val lastPt = points.last()
        drawCircle(color = accent.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = lastPt)
        drawCircle(color = accent, radius = 4.dp.toPx(), center = lastPt)
    }
}

@Composable
fun StatusDonutBreakdown(
    activeBots: Long,
    pausedBots: Long,
    archivedBots: Long,
    modifier: Modifier = Modifier
) {
    val total = (activeBots + pausedBots + archivedBots).coerceAtLeast(1L).toFloat()
    val activeSweep = (activeBots / total) * 360f
    val pausedSweep = (pausedBots / total) * 360f
    val archivedSweep = (archivedBots / total) * 360f

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Box(
            modifier = Modifier.size(116.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(116.dp)) {
                val strokeWidth = 14.dp.toPx()
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

                drawArc(
                    color = SurfaceElevated,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                var start = -90f
                if (activeSweep > 0f) {
                    drawArc(
                        color = EmeraldActive,
                        startAngle = start,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                    start += activeSweep
                }
                if (pausedSweep > 0f) {
                    drawArc(
                        color = AmberPaused,
                        startAngle = start,
                        sweepAngle = pausedSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                    start += pausedSweep
                }
                if (archivedSweep > 0f) {
                    drawArc(
                        color = SlateArchived,
                        startAngle = start,
                        sweepAngle = archivedSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = BotGeneratorEngine.formatCompactCount(activeBots + pausedBots + archivedBots),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextPrimary
                )
                Text(
                    text = "الإجمالي",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LegendItem("نشط", BotGeneratorEngine.formatCompactCount(activeBots), EmeraldActive)
            LegendItem("متوقف", BotGeneratorEngine.formatCompactCount(pausedBots), AmberPaused)
            LegendItem("مؤرشف", BotGeneratorEngine.formatCompactCount(archivedBots), SlateArchived)
        }
    }
}

@Composable
private fun LegendItem(label: String, count: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Text(
            text = count,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
            color = TextPrimary
        )
    }
}

@Composable
fun CategoryDistributionBars(
    fleets: List<BotFleet>,
    modifier: Modifier = Modifier
) {
    val grouped = BotCategory.entries
        .map { cat -> cat to fleets.filter { it.parsedCategory == cat }.sumOf { it.targetCount } }
        .filter { it.second > 0L }
        .sortedByDescending { it.second }

    val maxCount = grouped.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    val colors = listOf(CyanPrimary, IndigoSecondary, EmeraldActive, AmberPaused)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        grouped.forEachIndexed { idx, (cat, count) ->
            val ratio = (count.toFloat() / maxCount.toFloat()).coerceIn(0.05f, 1f)
            val color = colors[idx % colors.size]
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = cat.arabicLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    Text(
                        text = BotGeneratorEngine.formatCompactCount(count),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = color
                    )
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                ) {
                    drawRoundRect(
                        color = SurfaceElevated,
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        size = size
                    )
                    drawRoundRect(
                        color = color,
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        size = Size(size.width * ratio, size.height)
                    )
                }
            }
        }
    }
}
