package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Token
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.AuditLog
import com.example.data.AuditResult
import com.example.data.AutonomousAgent
import com.example.data.BotFleet
import com.example.data.BotGeneratorEngine
import com.example.data.PlatformRole
import com.example.data.SubscriberProfile
import com.example.ui.components.BotiEmptyState
import com.example.ui.components.BotiMetricTile
import com.example.ui.components.LifecycleStateChip
import com.example.ui.components.ProvenanceChip
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.PlatformOverviewMetrics
import com.example.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun OverviewScreen(
    language: AppLanguage,
    verifiedRole: PlatformRole,
    profileState: UiState<SubscriberProfile?>,
    agentsState: UiState<List<AutonomousAgent>>,
    fleetsState: UiState<List<BotFleet>>,
    auditLogsState: UiState<List<AuditLog>>,
    onOpenWizard: () -> Unit,
    onOpenAgents: () -> Unit,
    onOpenSecurity: () -> Unit,
    onInspectAgent: (AutonomousAgent) -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = (profileState as? UiState.Success)?.data
    val agents = (agentsState as? UiState.Success)?.data.orEmpty()
    val fleets = (fleetsState as? UiState.Success)?.data.orEmpty()
    val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()
    val metrics = remember(agents, fleets) { PlatformOverviewMetrics.from(agents, fleets) }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 900.dp).align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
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
                                AppStrings.overviewTitle(language),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            ProvenanceChip(
                                text = profile?.parsedPlan?.badgeLabel ?: "Free",
                                accent = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            "${profile?.displayName ?: "Operator"} • Role: ${verifiedRole.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onOpenWizard,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(48.dp).testTag("overview_create_agent_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(AppStrings.createAgentCta(language), fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Honest infrastructure health card
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                AppStrings.infraStatusLabel(language),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                AppStrings.infraHonestStatus(language),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Live measured metrics grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotiMetricTile(
                            label = AppStrings.activeAgents(language),
                            value = metrics.runningAgents.toString(),
                            subtitle = "${metrics.totalAgents} total agents",
                            icon = Icons.Rounded.PlayArrow,
                            accent = EmeraldActive,
                            modifier = Modifier.weight(1f)
                        )
                        BotiMetricTile(
                            label = AppStrings.idleOrReadyAgents(language),
                            value = metrics.readyOrIdleAgents.toString(),
                            subtitle = "${metrics.pausedOrStoppedAgents} paused/stopped",
                            icon = Icons.Rounded.Schedule,
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotiMetricTile(
                            label = AppStrings.tasksCompleted(language),
                            value = BotGeneratorEngine.formatCompactCount(metrics.totalMeasuredTasks),
                            subtitle = AppStrings.measuredBadge(language),
                            icon = Icons.Rounded.Speed,
                            accent = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f)
                        )
                        BotiMetricTile(
                            label = AppStrings.tokensEstimated(language),
                            value = BotGeneratorEngine.formatCompactCount(metrics.totalEstimatedTokens),
                            subtitle = AppStrings.estimatedBadge(language),
                            icon = Icons.Rounded.Token,
                            accent = AmberPaused,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotiMetricTile(
                            label = AppStrings.failedAgents(language),
                            value = metrics.failedAgents.toString(),
                            subtitle = "${metrics.totalFailedTasks} failed tasks",
                            icon = Icons.Rounded.ErrorOutline,
                            accent = CrimsonError,
                            modifier = Modifier.weight(1f)
                        )
                        BotiMetricTile(
                            label = AppStrings.fleetBlueprints(language),
                            value = metrics.fleetBlueprintCount.toString(),
                            subtitle = if (metrics.avgMeasuredLatencyMs > 0) "${metrics.avgMeasuredLatencyMs}ms avg" else "No runs yet",
                            icon = Icons.Rounded.Memory,
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Quick shortcuts
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onOpenAgents,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Rounded.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(AppStrings.navAgents(language), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenSecurity,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (language == AppLanguage.AR) "الأمان" else "Security", maxLines = 1)
                    }
                }
            }

            // Autonomous agents snapshot
            item {
                Text(
                    if (language == AppLanguage.AR) "أحدث البوتات المستقلة" else "Recent Autonomous Agents",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            when (agentsState) {
                is UiState.Loading -> item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> item {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(agentsState.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
                    }
                }
                is UiState.Success -> {
                    if (agents.isEmpty()) {
                        item {
                            BotiEmptyState(
                                icon = Icons.Rounded.AutoAwesome,
                                title = if (language == AppLanguage.AR) "لا توجد بوتات مستقلة بعد" else "No autonomous agents yet",
                                subtitle = if (language == AppLanguage.AR) {
                                    "أنشئ أول بوت مستقل بذاكرة معزولة وسياسات أمان وميزانية توكنات عبر المعالج المكوّن من 10 خطوات."
                                } else {
                                    "Use the 10-step Bot Factory wizard to provision your first isolated AI agent with memory, tools, and lifecycle controls."
                                },
                                actionLabel = AppStrings.createAgentCta(language),
                                onAction = onOpenWizard
                            )
                        }
                    } else {
                        items(agents.take(4), key = { it.id }) { agent ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onInspectAgent(agent) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(agent.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${agent.primaryModel} • ${agent.tasksCompleted} runs • ${agent.lastLatencyMs}ms",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    LifecycleStateChip(agent.parsedLifecycle, language)
                                }
                            }
                        }
                    }
                }
            }

            // Recent immutable audit events
            item {
                Text(
                    AppStrings.recentActivity(language),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            if (auditLogs.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    ) {
                        Text(
                            if (language == AppLanguage.AR) "ستُسجّل أحداث دورة الحياة والأمان غير القابلة للتعديل هنا." else "Tamper-resistant lifecycle and security audit events appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(auditLogs.take(6), key = { it.id }) { log ->
                    AuditLogRow(log)
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }
}

@Composable
fun AuditLogRow(log: AuditLog) {
    val formatter = remember { SimpleDateFormat("MM/dd HH:mm", Locale.US) }
    val time = log.createdAt?.toDate()?.let { formatter.format(it) } ?: "now"
    val dotColor = when (log.parsedResult) {
        AuditResult.SUCCESS -> EmeraldActive
        AuditResult.DENIED -> AmberPaused
        AuditResult.FAILED -> CrimsonError
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${log.action} • ${log.targetType}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    log.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                time,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
