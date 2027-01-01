package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AgentDraft
import com.example.data.AgentLanguage
import com.example.data.AgentPermissionCatalog
import com.example.data.AgentThinkingLevel
import com.example.data.AgentToolCatalog
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.BotCategory
import com.example.data.BotRegion
import com.example.data.NetworkPolicy
import com.example.data.ResponseTone
import com.example.ui.components.RiskBadge
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.MonoFontFamily

private data class WizardStepMeta(val index: Int, val ar: String, val en: String)

private val WIZARD_STEPS = listOf(
    WizardStepMeta(1, "الهوية", "Identity"),
    WizardStepMeta(2, "الذكاء", "Intelligence"),
    WizardStepMeta(3, "الشخصية", "Personality"),
    WizardStepMeta(4, "الذاكرة", "Memory"),
    WizardStepMeta(5, "الأدوات", "Tools"),
    WizardStepMeta(6, "الاستقلالية", "Autonomy"),
    WizardStepMeta(7, "الموارد", "Resources"),
    WizardStepMeta(8, "الأمان", "Security"),
    WizardStepMeta(9, "التحقق", "Validation"),
    WizardStepMeta(10, "النشر", "Deployment")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BotWizardScreen(
    language: AppLanguage,
    defaultRegion: BotRegion,
    isSaving: Boolean,
    onDeployAgent: (AgentDraft) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var step by remember { mutableIntStateOf(1) }
    var draft by remember(defaultRegion) { mutableStateOf(AgentDraft(region = defaultRegion)) }
    var tagsText by remember { mutableStateOf("") }
    val validation = remember(draft) { draft.validate() }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                val meta = WIZARD_STEPS[step - 1]
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            AppStrings.wizardTitle(language),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "$step / 10",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { step / 10f },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                        strokeCap = StrokeCap.Round
                    )
                    Text(
                        if (isAr) "الخطوة $step: ${meta.ar}" else "Step $step: ${meta.en}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (step) {
                            1 -> {
                                OutlinedTextField(
                                    value = draft.name,
                                    onValueChange = { draft = draft.copy(name = it.take(80)) },
                                    label = { Text(if (isAr) "اسم البوت المستقل *" else "Agent Name *") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("wizard_agent_name")
                                )
                                OutlinedTextField(
                                    value = draft.description,
                                    onValueChange = { draft = draft.copy(description = it.take(500)) },
                                    label = { Text(if (isAr) "الوصف" else "Description") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(if (isAr) "التصنيف" else "Category", style = MaterialTheme.typography.labelLarge)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BotCategory.entries.forEach { cat ->
                                        FilterChip(
                                            selected = draft.category == cat,
                                            onClick = { draft = draft.copy(category = cat) },
                                            label = { Text(if (isAr) cat.arabicLabel else cat.name) }
                                        )
                                    }
                                }
                                Text(if (isAr) "اللغة" else "Language", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AgentLanguage.entries.forEach { l ->
                                        FilterChip(
                                            selected = draft.language == l,
                                            onClick = { draft = draft.copy(language = l) },
                                            label = { Text(l.label(language)) }
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = tagsText,
                                    onValueChange = {
                                        tagsText = it.take(120)
                                        draft = draft.copy(tags = it.split(",", "،").map { t -> t.trim() }.filter { t -> t.isNotEmpty() }.take(10))
                                    },
                                    label = { Text(if (isAr) "الوسوم (مفصولة بفاصلة)" else "Tags (comma-separated)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            2 -> {
                                Text(
                                    if (isAr) "المزود النشط: Firebase AI Logic (Gemini عبر App Check بدون مفاتيح عميل)" else "Active Provider: Firebase AI Logic (Gemini via App Check — zero client keys)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(if (isAr) "النموذج الأساسي" else "Primary Model", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite").forEach { m ->
                                        FilterChip(
                                            selected = draft.primaryModel == m,
                                            onClick = {
                                                val safeThink = if (m != "gemini-3.5-flash-lite" && draft.thinkingLevel == AgentThinkingLevel.MINIMAL) AgentThinkingLevel.LOW else draft.thinkingLevel
                                                draft = draft.copy(primaryModel = m, thinkingLevel = safeThink)
                                            },
                                            label = { Text(m, fontFamily = MonoFontFamily) }
                                        )
                                    }
                                }
                                Text(if (isAr) "مستوى التفكير (Thinking Level)" else "Reasoning / Thinking Level", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AgentThinkingLevel.entries.forEach { lvl ->
                                        FilterChip(
                                            selected = draft.thinkingLevel == lvl,
                                            onClick = { draft = draft.copy(thinkingLevel = lvl) },
                                            label = { Text(lvl.label, fontFamily = MonoFontFamily) }
                                        )
                                    }
                                }
                                Text("Temperature: ${"%.1f".format(draft.temperature)}", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = draft.temperature.toFloat(),
                                    onValueChange = { draft = draft.copy(temperature = it.toDouble()) },
                                    valueRange = 0f..1.5f
                                )
                                Text("Max Output Tokens: ${draft.maxOutputTokens}", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = draft.maxOutputTokens.toFloat(),
                                    onValueChange = { draft = draft.copy(maxOutputTokens = it.toInt()) },
                                    valueRange = 512f..8192f
                                )
                            }

                            3 -> {
                                OutlinedTextField(
                                    value = draft.systemPrompt,
                                    onValueChange = { draft = draft.copy(systemPrompt = it.take(2500)) },
                                    label = { Text(if (isAr) "تعليمات النظام (System Instructions) *" else "System Instructions *") },
                                    placeholder = { Text(if (isAr) "مثال: أنت وكيل دعم عملاء محترف تجيب بدقة..." else "e.g. You are a concise customer support agent...") },
                                    minLines = 4,
                                    maxLines = 8,
                                    modifier = Modifier.fillMaxWidth().testTag("wizard_system_prompt")
                                )
                                OutlinedTextField(
                                    value = draft.behavioralRules,
                                    onValueChange = { draft = draft.copy(behavioralRules = it.take(1500)) },
                                    label = { Text(if (isAr) "القواعد السلوكية والحدود" else "Behavioral Rules & Guardrails") },
                                    minLines = 2,
                                    maxLines = 5,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(if (isAr) "نبرة الرد" else "Response Style", style = MaterialTheme.typography.labelLarge)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ResponseTone.entries.forEach { t ->
                                        FilterChip(
                                            selected = draft.responseTone == t,
                                            onClick = { draft = draft.copy(responseTone = t) },
                                            label = { Text(if (isAr) t.arabicLabel else t.name) }
                                        )
                                    }
                                }
                            }

                            4 -> {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(if (isAr) "الذاكرة قصيرة المدى" else "Short-Term Memory", style = MaterialTheme.typography.bodyMedium)
                                        Text(if (isAr) "معزولة تماماً داخل مساحة هذا البوت" else "Strictly isolated per agentId", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = draft.memoryShortTermEnabled, onCheckedChange = { draft = draft.copy(memoryShortTermEnabled = it) })
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(if (isAr) "الذاكرة طويلة المدى" else "Long-Term Knowledge Memory", style = MaterialTheme.typography.bodyMedium)
                                        Text(if (isAr) "يحفظ الحقائق المستخلصة تلقائياً" else "Auto-persists extracted facts per agent", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = draft.memoryLongTermEnabled, onCheckedChange = { draft = draft.copy(memoryLongTermEnabled = it) })
                                }
                                Text(if (isAr) "مدة الاحتفاظ بالذاكرة: ${draft.memoryRetentionDays} يوم" else "Memory Retention: ${draft.memoryRetentionDays} days", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = draft.memoryRetentionDays.toFloat(),
                                    onValueChange = { draft = draft.copy(memoryRetentionDays = it.toInt()) },
                                    valueRange = 1f..365f
                                )
                            }

                            5 -> {
                                Text(
                                    if (isAr) "اختر الأدوات المصرّح بها لهذا البوت:" else "Select authorized tools for this agent:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AgentToolCatalog.entries.forEach { tool ->
                                    val enabled = tool.id in draft.allowedTools
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(if (isAr) tool.ar else tool.en, style = MaterialTheme.typography.bodyMedium)
                                            RiskBadge(tool.risk, language)
                                        }
                                        Switch(
                                            checked = enabled,
                                            onCheckedChange = { checked ->
                                                val updated = if (checked) (draft.allowedTools + tool.id).distinct()
                                                else draft.allowedTools - tool.id
                                                draft = draft.copy(allowedTools = updated)
                                            }
                                        )
                                    }
                                }
                            }

                            6 -> {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(if (isAr) "اشتراط موافقة بشرية" else "Require Human Approval", style = MaterialTheme.typography.bodyMedium)
                                        Text(if (isAr) "تأكيد المستخدم قبل الإجراءات الحساسة" else "Confirm sensitive actions before executing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = draft.requireHumanApproval, onCheckedChange = { draft = draft.copy(requireHumanApproval = it) })
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(if (isAr) "السماح بمراسلة بوتات أخرى" else "Allow Bot-to-Bot Messaging", style = MaterialTheme.typography.bodyMedium)
                                        Text(if (isAr) "اختياري ومعزول بمعرفات تتبع" else "Optional correlated envelopes only", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = draft.allowBotToBotComms, onCheckedChange = { draft = draft.copy(allowBotToBotComms = it) })
                                }
                                Text(if (isAr) "مهلة التنفيذ القصوى: ${draft.maxExecutionSeconds} ثانية" else "Max Execution Timeout: ${draft.maxExecutionSeconds}s", style = MaterialTheme.typography.labelMedium)
                                Slider(draft.maxExecutionSeconds.toFloat(), { draft = draft.copy(maxExecutionSeconds = it.toInt()) }, valueRange = 5f..300f)
                                Text(if (isAr) "الحد الأقصى للمحاولات: ${draft.maxRetries}" else "Max Retries: ${draft.maxRetries}", style = MaterialTheme.typography.labelMedium)
                                Slider(draft.maxRetries.toFloat(), { draft = draft.copy(maxRetries = it.toInt()) }, valueRange = 0f..5f, steps = 4)
                                Text(if (isAr) "الصلاحيات الفردية" else "Individual Permissions", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AgentPermissionCatalog.entries.forEach { perm ->
                                        val selected = perm.id in draft.allowedPermissions
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                val updated = if (selected) draft.allowedPermissions - perm.id else (draft.allowedPermissions + perm.id).distinct()
                                                draft = draft.copy(allowedPermissions = updated)
                                            },
                                            label = { Text(if (isAr) perm.ar else perm.en) }
                                        )
                                    }
                                }
                            }

                            7 -> {
                                Text("CPU Units: ${draft.cpuLimitUnits}", style = MaterialTheme.typography.labelMedium)
                                Slider(draft.cpuLimitUnits.toFloat(), { draft = draft.copy(cpuLimitUnits = it.toInt()) }, valueRange = 1f..16f)
                                Text("Memory Limit: ${draft.memoryLimitMb} MB", style = MaterialTheme.typography.labelMedium)
                                Slider(draft.memoryLimitMb.toFloat(), { draft = draft.copy(memoryLimitMb = it.toInt()) }, valueRange = 128f..8192f)
                                Text("Monthly Token Budget: ${draft.tokenBudgetMonthly}", style = MaterialTheme.typography.labelMedium)
                                Slider(draft.tokenBudgetMonthly.toFloat(), { draft = draft.copy(tokenBudgetMonthly = it.toInt()) }, valueRange = 10_000f..2_000_000f)
                                Text("Max Concurrent Tasks: ${draft.maxConcurrentTasks}", style = MaterialTheme.typography.labelMedium)
                                Slider(draft.maxConcurrentTasks.toFloat(), { draft = draft.copy(maxConcurrentTasks = it.toInt()) }, valueRange = 1f..10f)
                                Text("Region", style = MaterialTheme.typography.labelLarge)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BotRegion.entries.forEach { r ->
                                        FilterChip(draft.region == r, { draft = draft.copy(region = r) }, { Text(r.arabicLabel) })
                                    }
                                }
                            }

                            8 -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(if (isAr) "تقييم المخاطر التلقائي:" else "Computed Risk Level:", style = MaterialTheme.typography.titleSmall)
                                    RiskBadge(draft.computedRiskLevel(), language)
                                }
                                Text(if (isAr) "سياسة الشبكة" else "Network Policy", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NetworkPolicy.entries.forEach { p ->
                                        FilterChip(draft.networkPolicy == p, { draft = draft.copy(networkPolicy = p) }, { Text(p.label(language)) })
                                    }
                                }
                                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        if (isAr) "يُمنع تضمين مفاتيح API داخل إعدادات البوت. يتم عزل الذاكرة لكل بوت عبر agentId والتحقق عبر Firestore Rules و App Check." else "API secrets are never embedded in bot configs. Memory is isolated per agentId and enforced via Firestore Rules + App Check.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            9 -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        if (validation.isValid) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (validation.isValid) EmeraldActive else CrimsonError
                                    )
                                    Text(
                                        "${validation.checksPassed}/${validation.totalChecks} checks passed",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (validation.isValid) EmeraldActive else CrimsonError
                                    )
                                }
                                if (validation.issues.isEmpty()) {
                                    Text(
                                        if (isAr) "الإعدادات متوافقة وجاهزة للنشر بحالة READY." else "Configuration passed all validation gates and is ready to provision.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    validation.issues.forEach { issue ->
                                        Text("• $issue", style = MaterialTheme.typography.bodySmall, color = CrimsonError)
                                    }
                                }
                            }

                            10 -> {
                                Text(if (isAr) "ملخص النشر المستقل" else "Independent Provisioning Summary", style = MaterialTheme.typography.titleMedium)
                                Text("Name: ${draft.name.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
                                Text("Model: ${draft.primaryModel} (${draft.thinkingLevel.label})", style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                                Text("Memory: short=${draft.memoryShortTermEnabled}, long=${draft.memoryLongTermEnabled}, retention=${draft.memoryRetentionDays}d", style = MaterialTheme.typography.bodySmall)
                                Text("Tools: ${draft.allowedTools.joinToString(", ").ifBlank { "none" }}", style = MaterialTheme.typography.bodySmall)
                                Text("Network: ${draft.networkPolicy.name} | Risk: ${validation.riskLevel.name}", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    if (isAr) "ملاحظة: سيُنشأ البوت فعلياً في Firestore بحالة READY مع سجل تدقيق غير قابل للتعديل. لن يظهر بحالة RUNNING حتى يبدأ تنفيذ مهمة فعلية." else "The agent is provisioned in Firestore in READY state with an immutable audit entry. It will never appear RUNNING until actual execution starts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step > 1) {
                        OutlinedButton(
                            onClick = { step-- },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(52.dp).testTag("wizard_prev_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(AppStrings.previousStep(language))
                        }
                    }
                    if (step < 10) {
                        Button(
                            onClick = { step++ },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(52.dp).testTag("wizard_next_button")
                        ) {
                            Text(AppStrings.nextStep(language), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Button(
                            onClick = { onDeployAgent(draft) },
                            enabled = validation.isValid && !isSaving,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(52.dp).testTag("wizard_deploy_button")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(AppStrings.deployAgent(language), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }
}
