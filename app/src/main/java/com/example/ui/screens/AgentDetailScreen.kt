package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AgentLifecycleState
import com.example.data.AgentMemoryEntry
import com.example.data.AgentMessage
import com.example.data.AgentMessageType
import com.example.data.AgentTask
import com.example.data.AppLanguage
import com.example.data.AutonomousAgent
import com.example.data.DecryptedMemoryState
import com.example.data.MemoryNamespace
import com.example.ui.components.LifecycleStateChip
import com.example.ui.components.ProvenanceChip
import com.example.ui.components.RiskBadge
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.AgentTaskRunState
import com.example.viewmodel.UiState

private enum class AgentDetailTab(val ar: String, val en: String) {
    OVERVIEW("نظرة عامة", "Overview"),
    TASKS("المهام", "Tasks"),
    MEMORY("الذاكرة", "Memory"),
    COMMS("التواصل", "Comms"),
    CONFIG("الإعدادات", "Config")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentDetailScreen(
    language: AppLanguage,
    agent: AutonomousAgent,
    allAgents: List<AutonomousAgent>,
    memoryState: UiState<List<AgentMemoryEntry>>,
    tasksState: UiState<List<AgentTask>>,
    messagesState: UiState<List<AgentMessage>>,
    taskRunState: AgentTaskRunState,
    onBack: () -> Unit,
    onTransitionLifecycle: (AgentLifecycleState) -> Unit,
    onRunTask: (String, String) -> Unit,
    onAddMemory: (MemoryNamespace, String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onClearMemory: () -> Unit,
    onSendMessage: (AutonomousAgent, AgentMessageType, String) -> Unit,
    onDeleteAgent: () -> Unit,
    onDecryptMemory: (AgentMemoryEntry) -> DecryptedMemoryState = { DecryptedMemoryState.DecryptionFailed("Unavailable") },
    onMigrateMemory: (AgentMemoryEntry) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val isAr = language == AppLanguage.AR
    var tab by remember(agent.id) { mutableStateOf(AgentDetailTab.OVERVIEW) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // Task execution inputs
    var taskTitle by remember(agent.id) { mutableStateOf("") }
    var taskPrompt by remember(agent.id) { mutableStateOf("") }

    // Memory inputs
    var memNamespace by remember(agent.id) { mutableStateOf(MemoryNamespace.KNOWLEDGE) }
    var memKey by remember(agent.id) { mutableStateOf("") }
    var memValue by remember(agent.id) { mutableStateOf("") }

    // Bot-to-bot messaging inputs
    val otherAgents = remember(allAgents, agent.id) {
        allAgents.filter { it.id != agent.id && it.allowBotToBotComms }
    }
    var targetAgentId by remember(agent.id, otherAgents) { mutableStateOf(otherAgents.firstOrNull()?.id) }
    var msgType by remember(agent.id) { mutableStateOf(AgentMessageType.REQUEST) }
    var msgPayload by remember(agent.id) { mutableStateOf("") }

    val memories = (memoryState as? UiState.Success)?.data.orEmpty()
    val tasks = (tasksState as? UiState.Success)?.data.orEmpty()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 900.dp).align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("agent_detail_back")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(agent.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "id: ${agent.id.take(12)} • v${agent.runtimeVersion}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { showDeleteDialog = true }, modifier = Modifier.testTag("agent_delete_button")) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = CrimsonError)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AgentDetailTab.entries.forEach { t ->
                        FilterChip(
                            selected = tab == t,
                            onClick = { tab = t },
                            label = { Text(if (isAr) t.ar else t.en) },
                            modifier = Modifier.testTag("agent_tab_${t.name.lowercase()}")
                        )
                    }
                }
            }

            when (tab) {
                AgentDetailTab.OVERVIEW -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    LifecycleStateChip(agent.parsedLifecycle, language)
                                    RiskBadge(agent.parsedRisk, language)
                                    ProvenanceChip(agent.parsedRuntimeSource.label(language), MaterialTheme.colorScheme.primary)
                                }
                                if (agent.description.isNotBlank()) {
                                    Text(agent.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    "Authoritative: ${agent.lifecycleState} | Requested: ${agent.requestedState} | Worker: ${agent.workerHealth}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    "Assigned worker: ${agent.assignedWorkerId.ifBlank { "none" }} | Active task: ${agent.currentTaskId.ifBlank { "none" }} | Heartbeat: ${agent.lastHeartbeatAt?.seconds?.toString() ?: "none"}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Measured runs: ${agent.tasksCompleted} | Failed: ${agent.failedTasks} | Last latency: ${agent.lastLatencyMs}ms",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily)
                                )
                                Text(
                                    "Estimated token budget: ${agent.tokensUsed} / ${agent.tokenBudgetMonthly}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LinearProgressIndicator(
                                    progress = { agent.tokenBudgetRatio },
                                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                                    strokeCap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    if (isAr) "انتقالات دورة الحياة المعتمدة" else "Validated Lifecycle Transitions",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                val nextStates = agent.parsedLifecycle.allowedNextStates()
                                if (nextStates.isEmpty()) {
                                    Text(
                                        if (isAr) "هذا البوت في حالة نهائية (TERMINATED)." else "This agent is in terminal state (TERMINATED).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CrimsonError
                                    )
                                } else {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        nextStates.forEach { target ->
                                            OutlinedButton(
                                                onClick = { onTransitionLifecycle(target) },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.height(48.dp).testTag("lifecycle_btn_${target.name.lowercase()}")
                                            ) {
                                                Text(target.label(language))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AgentDetailTab.TASKS -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Text(
                                        if (isAr) "تنفيذ مهمة مستقلة بـ Gemini" else "Execute Autonomous Task (Gemini)",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                OutlinedTextField(
                                    value = taskTitle,
                                    onValueChange = { taskTitle = it.take(120) },
                                    label = { Text(if (isAr) "عنوان المهمة" else "Task Title") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = taskPrompt,
                                    onValueChange = { taskPrompt = it.take(4000) },
                                    label = { Text(if (isAr) "وصف المهمة *" else "Task Prompt *") },
                                    minLines = 3,
                                    maxLines = 6,
                                    modifier = Modifier.fillMaxWidth().testTag("agent_task_prompt")
                                )
                                Button(
                                    onClick = {
                                        onRunTask(taskTitle, taskPrompt)
                                        taskTitle = ""
                                        taskPrompt = ""
                                    },
                                    enabled = taskPrompt.trim().length >= 2 && taskRunState !is AgentTaskRunState.Running,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("agent_run_task_button")
                                ) {
                                    if (taskRunState is AgentTaskRunState.Running) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (isAr) "جارٍ الإدراج في الطابور..." else "Enqueueing Task...")
                                    } else {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isAr) "إدراج المهمة في الطابور (QUEUED)" else "Enqueue Durable Task", fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (taskRunState is AgentTaskRunState.Enqueued) {
                                    Text(
                                        if (isAr) "أُدرجت المهمة (${taskRunState.taskId.take(10)}) بانتظار عامل خادم موثوق — لا يُعرض RUNNING إلا بتأكيد الخادم."
                                        else "Enqueued (${taskRunState.taskId.take(10)}). Awaiting trusted backend worker confirmation.",
                                        color = AmberPaused,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (taskRunState is AgentTaskRunState.Error) {
                                    Text(taskRunState.message, color = CrimsonError, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    items(tasks, key = { it.id }) { task ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(task.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                                    ProvenanceChip(
                                        task.parsedStatus.label(language),
                                        when (task.parsedStatus.name) {
                                            "SUCCEEDED", "COMPLETED" -> EmeraldActive
                                            "QUEUED", "CLAIMED", "RETRY_WAIT" -> AmberPaused
                                            else -> CrimsonError
                                        }
                                    )
                                }
                                if (task.planSummary.isNotBlank()) {
                                    Text("Plan: ${task.planSummary}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                if (task.resultOutput.isNotBlank()) {
                                    Text(task.resultOutput, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                                if (task.errorMessage.isNotBlank()) {
                                    Text(task.errorMessage, style = MaterialTheme.typography.bodySmall, color = CrimsonError)
                                }
                                Text(
                                    "${task.measuredLatencyMs}ms measured • ~${task.estimatedTokens} est. tokens • ${task.modelUsed}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                AgentDetailTab.MEMORY -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text(if (isAr) "الذاكرة المعزولة" else "Isolated Memory", style = MaterialTheme.typography.titleMedium)
                                    }
                                    if (memories.isNotEmpty()) {
                                        TextButton(onClick = onClearMemory) {
                                            Text(if (isAr) "مسح الكل" else "Clear All", color = CrimsonError)
                                        }
                                    }
                                }
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MemoryNamespace.entries.forEach { ns ->
                                        FilterChip(memNamespace == ns, { memNamespace = ns }, { Text(ns.label(language)) })
                                    }
                                }
                                OutlinedTextField(memKey, { memKey = it.take(100) }, label = { Text(if (isAr) "المفتاح" else "Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(memValue, { memValue = it.take(4000) }, label = { Text(if (isAr) "المحتوى" else "Content") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                                Button(
                                    onClick = {
                                        onAddMemory(memNamespace, memKey, memValue)
                                        memKey = ""; memValue = ""
                                    },
                                    enabled = memKey.isNotBlank() && memValue.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text(if (isAr) "إضافة إلى الذاكرة الخاصة" else "Save to Private Memory")
                                }
                            }
                        }
                    }

                    items(memories, key = { it.id }) { entry ->
                        val decState = remember(entry.id, entry.content, entry.version) {
                            onDecryptMemory(entry)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("[${entry.namespace}] ${entry.key}", style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily), color = MaterialTheme.colorScheme.primary)
                                        ProvenanceChip(
                                            when (decState) {
                                                is DecryptedMemoryState.EncryptedOk -> "ENC:v1"
                                                is DecryptedMemoryState.LegacyPlaintext -> "LEGACY"
                                                is DecryptedMemoryState.DecryptionFailed -> "LOCKED"
                                            },
                                            when (decState) {
                                                is DecryptedMemoryState.EncryptedOk -> EmeraldActive
                                                is DecryptedMemoryState.LegacyPlaintext -> AmberPaused
                                                is DecryptedMemoryState.DecryptionFailed -> CrimsonError
                                            }
                                        )
                                    }
                                    when (decState) {
                                        is DecryptedMemoryState.EncryptedOk -> Text(decState.plaintext, style = MaterialTheme.typography.bodySmall)
                                        is DecryptedMemoryState.LegacyPlaintext -> {
                                            Text(decState.plaintext, style = MaterialTheme.typography.bodySmall)
                                            TextButton(onClick = { onMigrateMemory(entry) }, modifier = Modifier.testTag("migrate_memory_${entry.id}")) {
                                                Text(if (isAr) "تشفير الآن (ENC:v1)" else "Migrate to ENC:v1", color = AmberPaused)
                                            }
                                        }
                                        is DecryptedMemoryState.DecryptionFailed -> Text(decState.reason, style = MaterialTheme.typography.bodySmall, color = CrimsonError)
                                    }
                                }
                                IconButton(onClick = { onDeleteMemory(entry.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory", tint = CrimsonError, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                AgentDetailTab.COMMS -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(if (isAr) "مراسلة اختيارية بين البوتات" else "Optional Bot-to-Bot Messaging", style = MaterialTheme.typography.titleMedium)
                                if (!agent.allowBotToBotComms || otherAgents.isEmpty()) {
                                    Text(
                                        if (isAr) "فعّل خيار المراسلة في بوتين مختلفين على الأقل لإرسال رسائل مترابطة." else "Enable bot-to-bot messaging on at least two independent agents to exchange correlated envelopes.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        otherAgents.forEach { target ->
                                            FilterChip(targetAgentId == target.id, { targetAgentId = target.id }, { Text(target.name) })
                                        }
                                    }
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AgentMessageType.entries.forEach { type ->
                                            FilterChip(msgType == type, { msgType = type }, { Text(type.label(language)) })
                                        }
                                    }
                                    OutlinedTextField(msgPayload, { msgPayload = it.take(2000) }, label = { Text(if (isAr) "محتوى الرسالة" else "Message Payload") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                                    Button(
                                        onClick = {
                                            val dest = otherAgents.firstOrNull { it.id == targetAgentId } ?: return@Button
                                            onSendMessage(dest, msgType, msgPayload)
                                            msgPayload = ""
                                        },
                                        enabled = msgPayload.isNotBlank() && targetAgentId != null,
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isAr) "إرسال رسالة مترابطة" else "Send Envelope")
                                    }
                                }
                            }
                        }
                    }

                    items(messages, key = { it.id }) { msg ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${msg.messageType} • ${msg.correlationId}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = MaterialTheme.colorScheme.primary)
                                Text(msg.payload, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                AgentDetailTab.CONFIG -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (isAr) "المواصفات الكاملة للبوت" else "Agent Specification", style = MaterialTheme.typography.titleMedium)
                                Text("Provider: ${agent.modelProvider}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                                Text("Models: ${agent.primaryModel} -> ${agent.fallbackModel} (${agent.thinkingLevel})", style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                                Text("Limits: CPU=${agent.cpuLimitUnits}, RAM=${agent.memoryLimitMb}MB, Conc=${agent.maxConcurrentTasks}, Timeout=${agent.maxExecutionSeconds}s", style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                                Text("Network Policy: ${agent.networkPolicy}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                                Text("Tools: ${agent.allowedTools.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                                Text("Permissions: ${agent.allowedPermissions.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                                Text("System Prompt:\n${agent.systemPrompt}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(if (isAr) "حذف البوت المستقل؟" else "Delete Autonomous Agent?") },
            text = { Text(if (isAr) "سيتم حذف «${agent.name}» وذاكرته المعزولة ومهامه ورسائله نهائياً." else "This permanently deletes '${agent.name}' and its isolated memory, tasks, and inbox messages.") },
            confirmButton = {
                Button(
                    onClick = { showDeleteDialog = false; onDeleteAgent() },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError)
                ) { Text(if (isAr) "حذف نهائي" else "Delete", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(if (isAr) "إلغاء" else "Cancel") }
            }
        )
    }
}
