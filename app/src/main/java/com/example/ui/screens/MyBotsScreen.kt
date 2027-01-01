package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AgentLifecycleState
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.AutonomousAgent
import com.example.ui.components.BotiEmptyState
import com.example.ui.components.LifecycleStateChip
import com.example.ui.components.RiskBadge
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.UiState

@Composable
fun MyBotsScreen(
    language: AppLanguage,
    agentsState: UiState<List<AutonomousAgent>>,
    onOpenWizard: () -> Unit,
    onInspectAgent: (AutonomousAgent) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var query by remember { mutableStateOf("") }
    var stateFilter by remember { mutableStateOf<AgentLifecycleState?>(null) }

    val agents = (agentsState as? UiState.Success)?.data.orEmpty()
    val filtered = remember(agents, query, stateFilter) {
        val q = query.trim().lowercase()
        agents.filter { a ->
            val matchState = stateFilter == null || a.parsedLifecycle == stateFilter
            val matchQuery = q.isEmpty() ||
                a.name.lowercase().contains(q) ||
                a.description.lowercase().contains(q) ||
                a.primaryModel.lowercase().contains(q)
            matchState && matchQuery
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 900.dp).align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(AppStrings.navAgents(language), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                        Text(
                            if (isAr) "${agents.size} وحدة تنفيذ مستقلة بذاكرة معزولة" else "${agents.size} independent execution units with isolated memory",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onOpenWizard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp).testTag("my_bots_create_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isAr) "جديد" else "New", fontWeight = FontWeight.Bold)
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(if (isAr) "ابحث عن بوت أو نموذج..." else "Search agent or model...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("my_bots_search")
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = stateFilter == null,
                        onClick = { stateFilter = null },
                        label = { Text(if (isAr) "الكل (${agents.size})" else "All (${agents.size})") }
                    )
                    listOf(
                        AgentLifecycleState.READY,
                        AgentLifecycleState.RUNNING,
                        AgentLifecycleState.IDLE,
                        AgentLifecycleState.PAUSED,
                        AgentLifecycleState.FAILED,
                        AgentLifecycleState.STOPPED
                    ).forEach { st ->
                        val count = agents.count { it.parsedLifecycle == st }
                        FilterChip(
                            selected = stateFilter == st,
                            onClick = { stateFilter = st },
                            label = { Text("${st.label(language)} ($count)") }
                        )
                    }
                }
            }

            when (agentsState) {
                is UiState.Loading -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> item {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(agentsState.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
                    }
                }
                is UiState.Success -> {
                    if (filtered.isEmpty()) {
                        item {
                            BotiEmptyState(
                                icon = Icons.Rounded.SmartToy,
                                title = if (isAr) "لا توجد بوتات مطابقة" else "No matching agents",
                                subtitle = if (isAr) "أنشئ بوتاً مستقلاً جديداً عبر المعالج المكوّن من 10 خطوات." else "Provision an independent AI agent using the 10-step wizard.",
                                actionLabel = AppStrings.createAgentCta(language),
                                onAction = onOpenWizard
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { agent ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onInspectAgent(agent) }
                                    .testTag("agent_card_${agent.id}")
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(agent.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${agent.primaryModel} • ${agent.parsedRegion.code}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        LifecycleStateChip(agent.parsedLifecycle, language)
                                    }

                                    if (agent.description.isNotBlank()) {
                                        Text(agent.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }

                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${agent.tasksCompleted} runs • ${agent.failedTasks} failed • ${agent.lastLatencyMs}ms",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        RiskBadge(agent.parsedRisk, language)
                                    }

                                    LinearProgressIndicator(
                                        progress = { agent.tokenBudgetRatio },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                                        strokeCap = StrokeCap.Round
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }
}
