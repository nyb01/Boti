package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.BotFleet
import com.example.data.BotGeneratorEngine
import com.example.data.FleetLog
import com.example.data.LogAction
import com.example.ui.components.CategoryDistributionBars
import com.example.ui.components.StatusDonutBreakdown
import com.example.ui.components.ThroughputLineChart
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateArchived
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.DashboardMetrics
import com.example.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun AnalyticsLogsScreen(
    fleetsState: UiState<List<BotFleet>>,
    logsState: UiState<List<FleetLog>>,
    modifier: Modifier = Modifier
) {
    val fleets = (fleetsState as? UiState.Success)?.data.orEmpty()
    val metrics = remember(fleets) { DashboardMetrics.from(fleets) }
    val series = remember(fleets) { BotGeneratorEngine.buildPerformanceSeries(fleets, points = 16) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("التحليلات وسجل العمليات", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text("نظرة شاملة على توزيع البوتات وصحة الأداء وسجل التغييرات", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }

            // Status Donut Breakdown Card
            item {
                Surface(
                    color = SurfaceMidnight,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("توزيع حالات البوتات", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        StatusDonutBreakdown(
                            activeBots = metrics.activeBots,
                            pausedBots = metrics.pausedBots,
                            archivedBots = metrics.archivedBots
                        )
                    }
                }
            }

            // Throughput Card
            item {
                Surface(
                    color = SurfaceMidnight,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("أداء التدفق العام", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(
                                text = "${BotGeneratorEngine.formatCompactCount(metrics.totalRatePerMin)} طلب/د",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = EmeraldActive
                            )
                        }
                        ThroughputLineChart(series = series, accent = EmeraldActive)
                    }
                }
            }

            // Category Distribution Card
            if (fleets.isNotEmpty()) {
                item {
                    Surface(
                        color = SurfaceMidnight,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("التوزيع حسب التصنيف", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            CategoryDistributionBars(fleets = fleets)
                        }
                    }
                }
            }

            item {
                Text("سجل النشاط الفوري", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            }

            when (logsState) {
                is UiState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = CyanPrimary)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(logsState.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
                        }
                    }
                }
                is UiState.Success -> {
                    if (logsState.data.isEmpty()) {
                        item {
                            Surface(
                                color = SurfaceMidnight,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                            ) {
                                Text(
                                    text = "ستظهر هنا جميع عمليات إنشاء البوتات وتعديلها وإيقافها وتصديرها.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        items(logsState.data, key = { it.id }) { log ->
                            ActivityLogRow(log = log)
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(84.dp)) }
        }
    }
}

@Composable
private fun ActivityLogRow(log: FleetLog) {
    val formatter = remember { SimpleDateFormat("dd/MM HH:mm", Locale.US) }
    val timeText = log.createdAt?.toDate()?.let { formatter.format(it) } ?: "الآن"
    val (icon, tint) = when (log.parsedAction) {
        LogAction.ACTIVATED -> Icons.Rounded.PlayArrow to EmeraldActive
        LogAction.PAUSED -> Icons.Rounded.PauseCircle to AmberPaused
        LogAction.AI_GENERATED -> Icons.Rounded.AutoAwesome to IndigoSecondary
        LogAction.EXPORTED -> Icons.Rounded.Share to CyanPrimary
        LogAction.UPDATED -> Icons.Rounded.Tune to CyanPrimary
        LogAction.ARCHIVED -> Icons.Rounded.History to SlateArchived
        LogAction.CREATED -> Icons.Rounded.PlayArrow to CyanPrimary
    }

    Surface(
        color = SurfaceMidnight,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(tint.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(log.fleetName, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
                Text(log.summary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
