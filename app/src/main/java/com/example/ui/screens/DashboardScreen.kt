package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BotFleet
import com.example.data.BotGeneratorEngine
import com.example.data.BotStatus
import com.example.data.SubscriberProfile
import com.example.data.SubscriptionPlan
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusBadgePill
import com.example.ui.components.ThroughputLineChart
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.DashboardMetrics
import com.example.viewmodel.FleetFilter
import com.example.viewmodel.UiState

@Composable
fun DashboardScreen(
    profileState: UiState<SubscriberProfile?>,
    fleetsState: UiState<List<BotFleet>>,
    selectedFilter: FleetFilter,
    searchQuery: String,
    busyFleetIds: Set<String>,
    isSaving: Boolean,
    onFilterChange: (FleetFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleStatus: (BotFleet, BotStatus) -> Unit,
    onEditFleet: (BotFleet) -> Unit,
    onInspectFleet: (BotFleet) -> Unit,
    onNavigateToGenerator: () -> Unit,
    onSeedStarters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = (profileState as? UiState.Success)?.data
    val activePlan = profile?.parsedPlan ?: SubscriptionPlan.PRO
    val allFleets = (fleetsState as? UiState.Success)?.data.orEmpty()
    val metrics = remember(allFleets) { DashboardMetrics.from(allFleets) }
    val throughputSeries = remember(allFleets) { BotGeneratorEngine.buildPerformanceSeries(allFleets) }

    val filteredFleets = remember(allFleets, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allFleets.filter { fleet ->
            val statusMatches = when (selectedFilter) {
                FleetFilter.ALL -> true
                FleetFilter.ACTIVE -> fleet.parsedStatus == BotStatus.ACTIVE
                FleetFilter.PAUSED -> fleet.parsedStatus == BotStatus.PAUSED
                FleetFilter.ARCHIVED -> fleet.parsedStatus == BotStatus.ARCHIVED
            }
            val queryMatches = q.isEmpty() ||
                fleet.name.lowercase().contains(q) ||
                fleet.prefix.lowercase().contains(q) ||
                fleet.parsedCategory.arabicLabel.lowercase().contains(q) ||
                fleet.description.lowercase().contains(q)
            statusMatches && queryMatches
        }
    }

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
            // Top Greeting & Plan Header
            item {
                DashboardHeaderBar(
                    displayName = profile?.displayName ?: "المشترك",
                    plan = activePlan,
                    activeFleets = metrics.activeFleets,
                    onGenerateClick = onNavigateToGenerator
                )
            }

            // Hero Command Banner
            item {
                HeroCommandBanner(
                    metrics = metrics,
                    plan = activePlan,
                    quota = profile?.monthlyBotQuota ?: activePlan.quota
                )
            }

            // 2x2 KPI Performance Cards
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiMetricCard(
                            title = "البوتات النشطة",
                            value = BotGeneratorEngine.formatCompactCount(metrics.activeBots),
                            subtitle = "${metrics.activeFleets} أساطيل قيد التشغيل",
                            icon = Icons.Rounded.PlayArrow,
                            accent = EmeraldActive,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = "البوتات المتوقفة",
                            value = BotGeneratorEngine.formatCompactCount(metrics.pausedBots),
                            subtitle = "${metrics.pausedFleets} أساطيل متوقفة مؤقتاً",
                            icon = Icons.Rounded.PauseCircle,
                            accent = AmberPaused,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiMetricCard(
                            title = "معدل النجاح",
                            value = if (metrics.fleetCount == 0) "—" else "${metrics.avgSuccessRate}%",
                            subtitle = "استقرار العمليات السحابية",
                            icon = Icons.Rounded.CheckCircle,
                            accent = CyanPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = "متوسط الاستجابة",
                            value = if (metrics.fleetCount == 0) "—" else "${metrics.avgLatencyMs}ms",
                            subtitle = "${BotGeneratorEngine.formatCompactCount(metrics.totalTasksCompleted)} مهمة منجزة",
                            icon = Icons.Rounded.Timer,
                            accent = IndigoSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Live Throughput Sparkline Card
            if (allFleets.isNotEmpty()) {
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
                                Column {
                                    Text(
                                        text = "منحنى الإنتاجية اللحظي",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "معدل الطلبات المتزامنة عبر الأساطيل النشطة",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Surface(
                                    color = CyanContainer,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "${BotGeneratorEngine.formatCompactCount(metrics.totalRatePerMin)}/د",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        color = CyanPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            ThroughputLineChart(series = throughputSeries, accent = CyanPrimary)
                        }
                    }
                }
            }

            // Section Header + Search + Status Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "أساطيل البوتات (${allFleets.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        if (allFleets.isNotEmpty()) {
                            Text(
                                text = "تحكم فوري بالحالة والإعدادات",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "ابحث بالاسم، البادئة، أو التصنيف...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "بحث",
                                tint = CyanPrimary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "مسح البحث",
                                        tint = TextSecondary
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPrimary,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = SurfaceMidnight,
                            unfocusedContainerColor = SurfaceMidnight,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FleetFilter.entries.forEach { filter ->
                            val selected = selectedFilter == filter
                            val countLabel = when (filter) {
                                FleetFilter.ALL -> allFleets.size
                                FleetFilter.ACTIVE -> allFleets.count { it.parsedStatus == BotStatus.ACTIVE }
                                FleetFilter.PAUSED -> allFleets.count { it.parsedStatus == BotStatus.PAUSED }
                                FleetFilter.ARCHIVED -> allFleets.count { it.parsedStatus == BotStatus.ARCHIVED }
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { onFilterChange(filter) },
                                label = {
                                    Text(
                                        text = "${filter.arabicLabel} ($countLabel)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanContainer,
                                    selectedLabelColor = CyanPrimary,
                                    containerColor = SurfaceMidnight,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = BorderSubtle,
                                    selectedBorderColor = CyanPrimary.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // State Content
            when (fleetsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CyanPrimary)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = fleetsState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (allFleets.isEmpty()) {
                        item {
                            EmptyFleetsCard(
                                isSaving = isSaving,
                                onGenerateClick = onNavigateToGenerator,
                                onSeedStarters = onSeedStarters
                            )
                        }
                    } else if (filteredFleets.isEmpty()) {
                        item {
                            Surface(
                                color = SurfaceMidnight,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Text(
                                        text = "لا توجد أساطيل مطابقة للتصفية الحالية",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary
                                    )
                                    OutlinedButton(onClick = {
                                        onSearchChange("")
                                        onFilterChange(FleetFilter.ALL)
                                    }) {
                                        Text("إعادة ضبط البحث")
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredFleets, key = { it.id }) { fleet ->
                            BotFleetCard(
                                fleet = fleet,
                                isBusy = fleet.id in busyFleetIds,
                                onToggleStatus = { active ->
                                    onToggleStatus(
                                        fleet,
                                        if (active) BotStatus.ACTIVE else BotStatus.PAUSED
                                    )
                                },
                                onEdit = { onEditFleet(fleet) },
                                onInspect = { onInspectFleet(fleet) }
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(84.dp)) }
        }
    }
}

@Composable
private fun DashboardHeaderBar(
    displayName: String,
    plan: SubscriptionPlan,
    activeFleets: Int,
    onGenerateClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "لوحة التحكم",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Surface(
                    color = CyanContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = plan.badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = CyanPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = "أهلاً $displayName • $activeFleets أساطيل نشطة الآن",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Button(
            onClick = onGenerateClick,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CyanPrimary,
                contentColor = Color(0xFF04222D)
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("dashboard_generate_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "توليد",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun HeroCommandBanner(
    metrics: DashboardMetrics,
    plan: SubscriptionPlan,
    quota: Long
) {
    val safeQuota = quota.coerceAtLeast(plan.quota).coerceAtLeast(1L)
    val usageRatio = (metrics.totalBots.toFloat() / safeQuota.toFloat()).coerceIn(0f, 1f)
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_dashboard_hero_1798718456793)
    } else {
        null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(24.dp))
    ) {
        AsyncImage(
            model = R.drawable.img_dashboard_hero_1798718456793,
            contentDescription = "خلفية مركز قيادة مصنع البوتات",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xE60B1220),
                            Color(0xCC0B1220),
                            Color(0x880B1220)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(EmeraldActive)
                    )
                    Text(
                        text = "إجمالي البوتات المولّدة",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }
                Surface(
                    color = Color(0x990E3A4D),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${metrics.fleetCount} أساطيل",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = BotGeneratorEngine.formatFullNumber(metrics.totalBots),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White,
                    maxLines = 1
                )
                Text(
                    text = "بصمة توليد بارامترية فورية • سعة ${plan.arabicLabel}: ${BotGeneratorEngine.formatCompactCount(safeQuota)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCBD5E1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "استهلاك الحصة",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFCBD5E1)
                    )
                    Text(
                        text = "${(usageRatio * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = CyanPrimary
                    )
                }
                LinearProgressIndicator(
                    progress = { usageRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = CyanPrimary,
                    trackColor = Color(0x661F2F4B),
                    strokeCap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun BotFleetCard(
    fleet: BotFleet,
    isBusy: Boolean,
    onToggleStatus: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onInspect: () -> Unit
) {
    val isActive = fleet.parsedStatus == BotStatus.ACTIVE
    val borderColor = animateColorAsState(
        targetValue = if (isActive) EmeraldActive.copy(alpha = 0.35f) else BorderSubtle,
        label = "fleetBorder"
    )

    Surface(
        color = SurfaceMidnight,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor.value, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onInspect)
            .testTag("fleet_card_${fleet.prefix}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Row: Category Icon + Title + Active/Paused Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (isActive) EmeraldContainer else SurfaceElevated
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SmartToy,
                        contentDescription = null,
                        tint = if (isActive) EmeraldActive else TextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fleet.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = fleet.prefix,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = CyanPrimary
                        )
                        Text("•", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        Text(
                            text = fleet.parsedCategory.arabicLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                if (isBusy) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = CyanPrimary,
                            strokeWidth = 2.dp
                        )
                    }
                } else {
                    Switch(
                        checked = isActive,
                        onCheckedChange = onToggleStatus,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF04222D),
                            checkedTrackColor = EmeraldActive,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = SurfaceElevated,
                            uncheckedBorderColor = BorderSubtle
                        ),
                        modifier = Modifier.testTag("fleet_switch_${fleet.prefix}")
                    )
                }
            }

            if (fleet.description.isNotBlank()) {
                Text(
                    text = fleet.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Metrics strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceElevated.copy(alpha = 0.7f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniStat(
                    label = "العدد",
                    value = BotGeneratorEngine.formatCompactCount(fleet.targetCount),
                    accent = TextPrimary
                )
                MiniStat(
                    label = "النجاح",
                    value = "${fleet.successRate}%",
                    accent = EmeraldActive
                )
                MiniStat(
                    label = "الاستجابة",
                    value = "${fleet.avgLatencyMs}ms",
                    accent = CyanPrimary
                )
                MiniStat(
                    label = "السرعة/د",
                    value = BotGeneratorEngine.formatCompactCount(fleet.rateLimitPerMin),
                    accent = IndigoSecondary
                )
            }

            // Bottom Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadgePill(status = fleet.parsedStatus)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onEdit,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("edit_fleet_${fleet.prefix}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إعدادات", style = MaterialTheme.typography.labelMedium)
                    }

                    Button(
                        onClick = onInspect,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanContainer,
                            contentColor = CyanPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("inspect_fleet_${fleet.prefix}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("استكشاف", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = accent
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun EmptyFleetsCard(
    isSaving: Boolean,
    onGenerateClick: () -> Unit,
    onSeedStarters: () -> Unit
) {
    Surface(
        color = SurfaceMidnight,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CyanContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = "ابدأ ببناء أول أسطول بوتات",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Text(
                text = "يمكنك توليد أساطيل بارامترية بملايين البوتات يدوياً أو عبر مهندس الذكاء الاصطناعي، أو تحميل قوالب قياسية لتجربة لوحة التحكم فوراً.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onGenerateClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = Color(0xFF04222D)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("empty_generate_button")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("توليد أسطول جديد", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onSeedStarters,
                enabled = !isSaving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("seed_starters_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = CyanPrimary, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("إضافة 3 أساطيل قياسية (3.7M بوت)")
                }
            }
        }
    }
}
