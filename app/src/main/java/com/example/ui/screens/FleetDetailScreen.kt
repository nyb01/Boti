package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.BotFleet
import com.example.data.BotGeneratorEngine
import com.example.data.BotStatus
import com.example.data.GeneratedBotInstance
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusBadgePill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun FleetDetailScreen(
    fleet: BotFleet,
    onBack: () -> Unit,
    onToggleStatus: (BotStatus) -> Unit,
    onEditClick: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onExportRecorded: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val isActive = fleet.parsedStatus == BotStatus.ACTIVE
    var startIndex by remember(fleet.id) { mutableLongStateOf(1L) }
    var jumpInput by remember(fleet.id) { mutableStateOf("1") }
    var selectedInstance by remember(fleet.id) { mutableStateOf<GeneratedBotInstance?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val previewBots = remember(fleet.id, fleet.seed, fleet.status, fleet.targetCount, startIndex) {
        val safeStart = startIndex.coerceIn(1L, fleet.targetCount.coerceAtLeast(1L))
        val end = minOf(safeStart + 11L, fleet.targetCount.coerceAtLeast(1L))
        (safeStart..end).map { idx -> BotGeneratorEngine.generateInstance(fleet, idx) }
    }

    val shareSample: () -> Unit = {
        val json = BotGeneratorEngine.exportSampleJson(fleet, sampleCount = 5)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "إعدادات أسطول: ${fleet.name}")
            putExtra(Intent.EXTRA_TEXT, json)
        }
        context.startActivity(Intent.createChooser(shareIntent, "تصدير عينة JSON"))
        onExportRecorded()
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("fleet_detail_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "رجوع",
                                tint = TextPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fleet.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "${fleet.prefix} • ${fleet.parsedCategory.arabicLabel}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = CyanPrimary
                            )
                        }
                    }

                    Row {
                        IconButton(
                            onClick = shareSample,
                            modifier = Modifier.testTag("export_fleet_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "تصدير JSON", tint = CyanPrimary)
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("delete_fleet_button")
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = CrimsonError)
                        }
                    }
                }
            }

            // Status & Quick Control Card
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                StatusBadgePill(status = fleet.parsedStatus)
                                Text(
                                    text = "${BotGeneratorEngine.formatFullNumber(fleet.targetCount)} بوت مولّد",
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = TextPrimary
                                )
                            }
                            Switch(
                                checked = isActive,
                                onCheckedChange = { checked ->
                                    onToggleStatus(if (checked) BotStatus.ACTIVE else BotStatus.PAUSED)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF04222D),
                                    checkedTrackColor = EmeraldActive
                                ),
                                modifier = Modifier.testTag("detail_status_switch")
                            )
                        }

                        if (fleet.description.isNotBlank()) {
                            Text(fleet.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onEditClick,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanPrimary,
                                    contentColor = Color(0xFF04222D)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_edit_button")
                            ) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تعديل الإعدادات", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = shareSample,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تصدير JSON")
                            }
                        }
                    }
                }
            }

            // Fleet KPIs
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricCard(
                        title = "معدل النجاح",
                        value = "${fleet.successRate}%",
                        subtitle = "الأخطاء: ${fleet.errorCount}",
                        icon = Icons.Rounded.Speed,
                        accent = EmeraldActive,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = "الاستجابة / التزامن",
                        value = "${fleet.avgLatencyMs}ms",
                        subtitle = "${fleet.concurrency} خيط • ${fleet.region}",
                        icon = Icons.Rounded.Timer,
                        accent = IndigoSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // System Prompt Card
            if (fleet.systemPrompt.isNotBlank()) {
                item {
                    Surface(
                        color = SurfaceMidnight,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("موجه النظام (System Prompt)", style = MaterialTheme.typography.labelLarge, color = CyanPrimary)
                            Text(fleet.systemPrompt, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                    }
                }
            }

            // Deterministic Million-Bot Explorer Controls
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
                        Text(
                            text = "مستكشف البوتات الفردية (بصمة Seed: #${fleet.seed})",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "اقفز فورياً إلى أي بوت من رقم 1 حتى ${BotGeneratorEngine.formatFullNumber(fleet.targetCount)} دون استهلاك الذاكرة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = jumpInput,
                                onValueChange = { jumpInput = it.filter { ch -> ch.isDigit() }.take(9) },
                                label = { Text("رقم البوت") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CyanPrimary,
                                    unfocusedBorderColor = BorderSubtle,
                                    focusedContainerColor = SurfaceElevated,
                                    unfocusedContainerColor = SurfaceElevated,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bot_index_jump_input")
                            )
                            Button(
                                onClick = {
                                    val idx = (jumpInput.toLongOrNull() ?: 1L).coerceIn(1L, fleet.targetCount.coerceAtLeast(1L))
                                    startIndex = idx
                                    jumpInput = idx.toString()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanContainer,
                                    contentColor = CyanPrimary
                                ),
                                modifier = Modifier.height(54.dp)
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("انتقال")
                            }
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                1L to "#1",
                                (fleet.targetCount / 4L).coerceAtLeast(1L) to "25%",
                                (fleet.targetCount / 2L).coerceAtLeast(1L) to "50%",
                                (fleet.targetCount - 11L).coerceAtLeast(1L) to "النهاية"
                            ).distinctBy { it.first }.forEach { (idx, label) ->
                                FilterChip(
                                    selected = startIndex == idx,
                                    onClick = {
                                        startIndex = idx
                                        jumpInput = idx.toString()
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            // Deterministic Generated Bot Instances
            items(previewBots, key = { it.index }) { instance ->
                Surface(
                    color = SurfaceElevated.copy(alpha = 0.8f),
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
                                .background(CyanContainer, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = instance.botId,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                                color = TextPrimary
                            )
                            Text(
                                text = "${instance.roleVariant} • ${instance.nodeCluster}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${instance.latencyMs}ms",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = CyanPrimary
                            )
                            Text(
                                text = "${instance.successRate}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = EmeraldActive
                            )
                        }
                        IconButton(onClick = { selectedInstance = instance }) {
                            Icon(Icons.Rounded.Code, contentDescription = "عرض JSON", tint = CyanPrimary)
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(84.dp)) }
        }
    }

    if (selectedInstance != null) {
        val inst = selectedInstance!!
        AlertDialog(
            onDismissRequest = { selectedInstance = null },
            containerColor = SurfaceMidnight,
            title = {
                Text(
                    text = "إعدادات البوت ${inst.botId}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                    color = CyanPrimary
                )
            },
            text = {
                Surface(
                    color = ObsidianBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = inst.toJsonConfig(fleet),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = TextPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedInstance = null }) {
                    Text("إغلاق", color = CyanPrimary)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = SurfaceMidnight,
            title = { Text("حذف الأسطول؟", color = TextPrimary) },
            text = {
                Text(
                    "سيتم حذف «${fleet.name}» وإزالة إعداداته من لوحة التحكم نهائياً.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteConfirm()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError)
                ) {
                    Text("حذف نهائي", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("إلغاء", color = TextSecondary)
                }
            }
        )
    }
}
