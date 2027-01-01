package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AiFleetBlueprint
import com.example.data.BotCategory
import com.example.data.BotGeneratorEngine
import com.example.data.BotRegion
import com.example.data.BotStatus
import com.example.data.FleetDraft
import com.example.data.PromptTemplate
import com.example.data.PromptTemplateEngine
import com.example.data.ResponseTone
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.IndigoContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.AiBatchState
import com.example.viewmodel.AiGenState
import com.example.viewmodel.UiState

private enum class GeneratorMode(val arabicLabel: String) {
    AUTO_GEMINI("توليد تلقائي بـ Gemini"),
    MANUAL("منشئ يدوي")
}

private val SCALE_PRESETS = listOf(
    10_000L to "10K",
    100_000L to "100K",
    500_000L to "500K",
    1_000_000L to "1M",
    5_000_000L to "5M",
    10_000_000L to "10M"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FleetGeneratorScreen(
    templatesState: UiState<List<PromptTemplate>>,
    aiGenState: AiGenState,
    aiBatchState: AiBatchState,
    isSaving: Boolean,
    defaultRegion: BotRegion,
    onSeedTemplates: () -> Unit,
    onCreateTemplateClick: () -> Unit,
    onEditTemplateClick: (PromptTemplate) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onGenerateAutoBatch: (
        templateId: String?,
        compiledPrompt: String,
        batchSize: Int,
        category: BotCategory,
        autoDeploy: Boolean,
        activateOnDeploy: Boolean
    ) -> Unit,
    onDeploySelectedBatch: (List<AiFleetBlueprint>, Boolean) -> Unit,
    onClearBatchState: () -> Unit,
    onGenerateSingleAiBlueprint: (String) -> Unit,
    onClearAiState: () -> Unit,
    onLaunchFleet: (FleetDraft) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf(GeneratorMode.AUTO_GEMINI) }
    var templateToDelete by remember { mutableStateOf<PromptTemplate?>(null) }

    val templates = (templatesState as? UiState.Success)?.data.orEmpty()
    var selectedTemplateId by remember { mutableStateOf<String?>(null) }
    val selectedTemplate = remember(templates, selectedTemplateId) {
        templates.firstOrNull { it.id == selectedTemplateId } ?: templates.firstOrNull()
    }

    LaunchedEffect(selectedTemplate?.id) {
        if (selectedTemplate != null && selectedTemplateId == null) {
            selectedTemplateId = selectedTemplate.id
        }
    }

    // Dynamic variable values for the selected custom prompt template
    val variableValues = remember { mutableStateMapOf<String, String>() }
    var customOneOffPrompt by remember { mutableStateOf("") }
    var batchSize by remember(selectedTemplate?.id) {
        mutableIntStateOf((selectedTemplate?.defaultBatchSize ?: 3L).toInt().coerceIn(1, 5))
    }
    var batchCategory by remember(selectedTemplate?.id) {
        mutableStateOf(selectedTemplate?.parsedCategory ?: BotCategory.SUPPORT)
    }
    var autoDeploy by remember { mutableStateOf(false) }
    var activateOnDeploy by remember { mutableStateOf(true) }

    // Selection state for generated batch review
    val selectedBatchIndices = remember { mutableStateMapOf<Int, Boolean>() }
    LaunchedEffect(aiBatchState) {
        if (aiBatchState is AiBatchState.Ready) {
            selectedBatchIndices.clear()
            aiBatchState.bots.indices.forEach { selectedBatchIndices[it] = true }
        }
    }

    val compiledPrompt = remember(selectedTemplate?.id, selectedTemplate?.templateBody, customOneOffPrompt, variableValues.toMap()) {
        if (selectedTemplate != null) {
            PromptTemplateEngine.interpolate(selectedTemplate.templateBody, variableValues)
        } else {
            customOneOffPrompt.trim()
        }
    }

    // Manual single-fleet builder state
    var manualAiPrompt by remember { mutableStateOf("") }
    var fleetName by remember { mutableStateOf("") }
    var fleetDescription by remember { mutableStateOf("") }
    var fleetPrefix by remember { mutableStateOf("BOT") }
    var targetCount by remember { mutableLongStateOf(250_000L) }
    var targetCountInput by remember { mutableStateOf("250000") }
    var manualCategory by remember { mutableStateOf(BotCategory.SUPPORT) }
    var manualRegion by remember(defaultRegion) { mutableStateOf(defaultRegion) }
    var manualTone by remember { mutableStateOf(ResponseTone.PROFESSIONAL) }
    var rateLimit by remember { mutableFloatStateOf(2_500f) }
    var concurrency by remember { mutableFloatStateOf(200f) }
    var systemPrompt by remember { mutableStateOf("") }
    var tagsInput by remember { mutableStateOf("دعم, أتمتة") }
    var activateImmediately by remember { mutableStateOf(true) }
    var appliedFromAi by remember { mutableStateOf(false) }

    LaunchedEffect(aiGenState) {
        if (aiGenState is AiGenState.Ready) {
            val bp = aiGenState.blueprint
            fleetName = bp.name
            fleetDescription = bp.description
            fleetPrefix = bp.prefix
            targetCount = bp.recommendedCount
            targetCountInput = bp.recommendedCount.toString()
            manualCategory = bp.category
            manualRegion = bp.region
            manualTone = bp.responseTone
            rateLimit = bp.rateLimitPerMin.toFloat().coerceIn(50f, 50_000f)
            concurrency = bp.concurrency.toFloat().coerceIn(1f, 5_000f)
            systemPrompt = bp.systemPrompt
            tagsInput = bp.personaTags.joinToString(", ")
            appliedFromAi = true
        }
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CyanPrimary,
        unfocusedBorderColor = BorderSubtle,
        focusedContainerColor = SurfaceElevated,
        unfocusedContainerColor = SurfaceElevated,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary
    )

    val indigoFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = IndigoSecondary,
        unfocusedBorderColor = BorderSubtle,
        focusedContainerColor = SurfaceElevated,
        unfocusedContainerColor = SurfaceElevated,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary
    )

    Box(modifier = modifier.fillMaxSize().background(ObsidianBg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("توليد البوتات بالذكاء الاصطناعي", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text("استخدم Gemini مع قوالب أوامر مخصّصة لتوليد وإطلاق دفعات من الأساطيل الذكية تلقائياً.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }

            // Mode selector tabs
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceMidnight)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GeneratorMode.entries.forEach { tab ->
                        val active = mode == tab
                        Surface(
                            color = if (active) IndigoContainer else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { mode = tab }
                                .testTag("gen_mode_${tab.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    if (tab == GeneratorMode.AUTO_GEMINI) Icons.Rounded.AutoAwesome else Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = if (active) IndigoSecondary else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    tab.arabicLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) IndigoSecondary else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (mode == GeneratorMode.AUTO_GEMINI) {
                // Custom Prompt Templates Library
                item {
                    Surface(
                        color = SurfaceMidnight,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("قوالب الأوامر المخصّصة", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                    Text("اختر قالباً محفوظاً أو أنشئ قالباً بمتغيراتك الخاصة", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                Button(
                                    onClick = onCreateTemplateClick,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = IndigoContainer, contentColor = IndigoSecondary),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier.height(48.dp).testTag("create_template_button")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("جديد", fontWeight = FontWeight.Bold)
                                }
                            }

                            when (templatesState) {
                                is UiState.Loading -> Box(
                                    Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) { CircularProgressIndicator(color = IndigoSecondary) }

                                is UiState.Error -> Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(templatesState.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                                }

                                is UiState.Success -> {
                                    if (templates.isEmpty()) {
                                        Surface(
                                            color = ObsidianBg,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(16.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text("لا توجد قوالب محفوظة بعد", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                                Text("حمّل 4 قوالب احترافية جاهزة أو أضف قالبك المخصّص.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                                OutlinedButton(
                                                    onClick = onSeedTemplates,
                                                    enabled = !isSaving,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("seed_prompt_templates_button")
                                                ) {
                                                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("تحميل 4 قوالب جاهزة")
                                                }
                                            }
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            templates.forEach { tpl ->
                                                val isSelected = selectedTemplate?.id == tpl.id
                                                PromptTemplateCard(
                                                    template = tpl,
                                                    selected = isSelected,
                                                    onSelect = { selectedTemplateId = tpl.id },
                                                    onEdit = { onEditTemplateClick(tpl) },
                                                    onDelete = { templateToDelete = tpl }
                                                )
                                            }
                                            TextButton(
                                                onClick = { selectedTemplateId = "" },
                                                modifier = Modifier.align(Alignment.Start)
                                            ) {
                                                Text("أو استخدم أمراً مباشراً بدون قالب", color = CyanPrimary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Dynamic Template Variable Inputs + Compiled Prompt Preview + Generation Controls
                item {
                    val activeTpl = if (selectedTemplateId == "") null else selectedTemplate
                    Surface(
                        color = SurfaceMidnight,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, IndigoSecondary.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(34.dp).background(IndigoContainer, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = IndigoSecondary, modifier = Modifier.size(18.dp))
                                }
                                Column {
                                    Text(
                                        activeTpl?.title ?: "توليد تلقائي بأمر مخصّص",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        if (activeTpl != null) "املأ المتغيرات ليُنشئ Gemini دفعة بوتات متكاملة" else "اكتب وصفاً واضحاً لما تريده من البوتات",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }

                            if (activeTpl != null) {
                                if (activeTpl.variables.isNotEmpty()) {
                                    activeTpl.variables.forEach { key ->
                                        OutlinedTextField(
                                            value = variableValues[key].orEmpty(),
                                            onValueChange = { variableValues[key] = it.take(160) },
                                            label = { Text(PromptTemplateEngine.defaultVariableLabel(key)) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = indigoFieldColors,
                                            modifier = Modifier.fillMaxWidth().testTag("tpl_var_$key")
                                        )
                                    }
                                }
                                val previewText = remember(activeTpl.templateBody, variableValues.toMap()) {
                                    PromptTemplateEngine.interpolate(activeTpl.templateBody, variableValues)
                                }
                                Surface(
                                    color = ObsidianBg,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("معاينة الأمر النهائي المرسل لـ Gemini:", style = MaterialTheme.typography.labelSmall, color = CyanPrimary)
                                        Text(previewText, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = customOneOffPrompt,
                                    onValueChange = { customOneOffPrompt = it.take(1000) },
                                    label = { Text("وصف البوتات المطلوبة") },
                                    placeholder = { Text("مثال: أنشئ بوتات خدمة عملاء لمتجر إلكتروني سعودي مع بوت متابعة شحنات وبوت فواتير") },
                                    minLines = 3,
                                    maxLines = 6,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = indigoFieldColors,
                                    modifier = Modifier.fillMaxWidth().testTag("one_off_prompt_input")
                                )
                            }

                            // Category selector
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("التصنيف الأساسي للدفعة", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    BotCategory.entries.forEach { cat ->
                                        FilterChip(
                                            selected = batchCategory == cat,
                                            onClick = { batchCategory = cat },
                                            label = { Text(cat.arabicLabel) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = CyanContainer,
                                                selectedLabelColor = CyanPrimary,
                                                containerColor = SurfaceElevated,
                                                labelColor = TextSecondary
                                            )
                                        )
                                    }
                                }
                            }

                            // Batch size selector (1..5)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("عدد أساطيل البوتات في الدفعة", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (1..5).forEach { count ->
                                        FilterChip(
                                            selected = batchSize == count,
                                            onClick = { batchSize = count },
                                            label = { Text("$count", fontFamily = MonoFontFamily) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = IndigoContainer,
                                                selectedLabelColor = IndigoSecondary,
                                                containerColor = SurfaceElevated,
                                                labelColor = TextSecondary
                                            ),
                                            modifier = Modifier.testTag("batch_size_chip_$count")
                                        )
                                    }
                                }
                            }

                            // Switches
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("إطلاق تلقائي في لوحة التحكم", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text("إضافة البوتات المولّدة مباشرة دون مراجعة يدوية", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                Switch(
                                    checked = autoDeploy,
                                    onCheckedChange = { autoDeploy = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF0E1340), checkedTrackColor = IndigoSecondary),
                                    modifier = Modifier.testTag("auto_deploy_switch")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("تفعيل فوري عند الإطلاق", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text("تظهر بحالة «نشط» فور حفظها", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                Switch(
                                    checked = activateOnDeploy,
                                    onCheckedChange = { activateOnDeploy = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04222D), checkedTrackColor = EmeraldActive),
                                    modifier = Modifier.testTag("activate_on_deploy_switch")
                                )
                            }

                            val finalPromptToSend = if (activeTpl != null) {
                                PromptTemplateEngine.interpolate(activeTpl.templateBody, variableValues)
                            } else {
                                customOneOffPrompt.trim()
                            }

                            Button(
                                onClick = {
                                    onGenerateAutoBatch(
                                        activeTpl?.id,
                                        finalPromptToSend,
                                        batchSize,
                                        batchCategory,
                                        autoDeploy,
                                        activateOnDeploy
                                    )
                                },
                                enabled = finalPromptToSend.length >= 6 && aiBatchState !is AiBatchState.Loading && !isSaving,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = IndigoSecondary, contentColor = Color(0xFF0E1340)),
                                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("auto_generate_batch_button")
                            ) {
                                if (aiBatchState is AiBatchState.Loading) {
                                    CircularProgressIndicator(Modifier.size(20.dp), Color(0xFF0E1340), strokeWidth = 2.5.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("جارٍ التوليد عبر Gemini...", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("توليد $batchSize أساطيل بوتات تلقائياً", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Batch generation result / review / auto-deployed banner
                when (aiBatchState) {
                    is AiBatchState.Error -> item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("تعذر التوليد عبر Gemini", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                Text(aiBatchState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                TextButton(onClick = onClearBatchState) {
                                    Text("إخفاء")
                                }
                            }
                        }
                    }

                    is AiBatchState.Ready -> {
                        item {
                            Surface(
                                color = if (aiBatchState.autoDeployed) EmeraldContainer.copy(alpha = 0.35f) else SurfaceMidnight,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, if (aiBatchState.autoDeployed) EmeraldActive.copy(alpha = 0.6f) else CyanPrimary.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(
                                                if (aiBatchState.autoDeployed) Icons.Rounded.CheckCircle else Icons.Rounded.SmartToy,
                                                contentDescription = null,
                                                tint = if (aiBatchState.autoDeployed) EmeraldActive else CyanPrimary
                                            )
                                            Text(
                                                if (aiBatchState.autoDeployed) "تم الإطلاق التلقائي في لوحة التحكم!" else "دفعة جاهزة للمراجعة (${aiBatchState.bots.size})",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TextPrimary
                                            )
                                        }
                                        TextButton(onClick = onClearBatchState) {
                                            Text("مسح", color = TextSecondary)
                                        }
                                    }

                                    aiBatchState.bots.forEachIndexed { idx, bot ->
                                        val checked = selectedBatchIndices[idx] ?: true
                                        GeneratedBotPreviewCard(
                                            bot = bot,
                                            showCheckbox = !aiBatchState.autoDeployed,
                                            checked = checked,
                                            onCheckedChange = { selectedBatchIndices[idx] = it }
                                        )
                                    }

                                    if (!aiBatchState.autoDeployed) {
                                        val chosen = aiBatchState.bots.filterIndexed { i, _ -> selectedBatchIndices[i] ?: true }
                                        Button(
                                            onClick = { onDeploySelectedBatch(chosen, activateOnDeploy) },
                                            enabled = chosen.isNotEmpty() && !isSaving,
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = Color(0xFF04222D)),
                                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("deploy_selected_batch_button")
                                        ) {
                                            if (isSaving) {
                                                CircularProgressIndicator(Modifier.size(20.dp), Color(0xFF04222D), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(20.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("إطلاق الأساطيل المحددة (${chosen.size})", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> Unit
                }
            } else {
                // MANUAL single-fleet builder + quick Gemini blueprint helper
                item {
                    Surface(
                        color = SurfaceMidnight,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, IndigoSecondary.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("مساعد Gemini السريع لمخطط واحد", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            OutlinedTextField(
                                value = manualAiPrompt,
                                onValueChange = { manualAiPrompt = it.take(500) },
                                label = { Text("صف الأسطول الذي تريده") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = indigoFieldColors,
                                modifier = Modifier.fillMaxWidth().testTag("manual_ai_prompt_input")
                            )
                            Button(
                                onClick = { onGenerateSingleAiBlueprint(manualAiPrompt) },
                                enabled = manualAiPrompt.trim().length >= 4 && aiGenState !is AiGenState.Loading,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = IndigoSecondary, contentColor = Color(0xFF0E1340)),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("manual_ai_generate_button")
                            ) {
                                if (aiGenState is AiGenState.Loading) {
                                    CircularProgressIndicator(Modifier.size(18.dp), Color(0xFF0E1340), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("جارٍ التوليد...", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("ملء الحقول تلقائياً بـ Gemini", fontWeight = FontWeight.Bold)
                                }
                            }
                            if (aiGenState is AiGenState.Error) {
                                Text(aiGenState.message, color = CrimsonError, style = MaterialTheme.typography.bodySmall)
                            } else if (aiGenState is AiGenState.Ready) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldActive, modifier = Modifier.size(16.dp))
                                    Text("تم ملء الإعدادات — راجعها واضغط إطلاق.", color = EmeraldActive, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                item {
                    Surface(
                        color = SurfaceMidnight,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("إعدادات الأسطول", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            OutlinedTextField(
                                value = fleetName,
                                onValueChange = { fleetName = it.take(80) },
                                label = { Text("اسم الأسطول") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth().testTag("manual_fleet_name_input")
                            )
                            OutlinedTextField(
                                value = fleetDescription,
                                onValueChange = { fleetDescription = it.take(240) },
                                label = { Text("الوصف") },
                                maxLines = 3,
                                shape = RoundedCornerShape(12.dp),
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = fleetPrefix,
                                    onValueChange = { fleetPrefix = it.uppercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(12) },
                                    label = { Text("البادئة") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = textFieldColors,
                                    modifier = Modifier.weight(0.42f)
                                )
                                OutlinedTextField(
                                    value = targetCountInput,
                                    onValueChange = {
                                        targetCountInput = it.filter { c -> c.isDigit() }.take(8)
                                        targetCount = (targetCountInput.toLongOrNull() ?: 1_000L).coerceIn(1L, 50_000_000L)
                                    },
                                    label = { Text("عدد البوتات") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = textFieldColors,
                                    modifier = Modifier.weight(0.58f)
                                )
                            }

                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SCALE_PRESETS.forEach { (value, label) ->
                                    FilterChip(
                                        selected = targetCount == value,
                                        onClick = { targetCount = value; targetCountInput = value.toString() },
                                        label = { Text(label, fontFamily = MonoFontFamily) }
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("التصنيف", style = MaterialTheme.typography.labelLarge, color = CyanPrimary)
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BotCategory.entries.forEach { c ->
                                        FilterChip(manualCategory == c, { manualCategory = c }, { Text(c.arabicLabel) })
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("المنطقة السحابية", style = MaterialTheme.typography.labelLarge, color = CyanPrimary)
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BotRegion.entries.forEach { r ->
                                        FilterChip(manualRegion == r, { manualRegion = r }, { Text(r.arabicLabel) })
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("نبرة الرد", style = MaterialTheme.typography.labelLarge, color = CyanPrimary)
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ResponseTone.entries.forEach { t ->
                                        FilterChip(manualTone == t, { manualTone = t }, { Text(t.arabicLabel) })
                                    }
                                }
                            }

                            Column {
                                Text("حد المعدل: ${BotGeneratorEngine.formatFullNumber(rateLimit.toLong())} طلب/دقيقة", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                Slider(
                                    value = rateLimit,
                                    onValueChange = { rateLimit = it },
                                    valueRange = 50f..50_000f,
                                    colors = SliderDefaults.colors(thumbColor = CyanPrimary, activeTrackColor = CyanPrimary)
                                )
                            }

                            Column {
                                Text("التزامن: ${concurrency.toInt()} خيط", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                Slider(
                                    value = concurrency,
                                    onValueChange = { concurrency = it },
                                    valueRange = 1f..5_000f,
                                    colors = SliderDefaults.colors(thumbColor = IndigoSecondary, activeTrackColor = IndigoSecondary)
                                )
                            }

                            OutlinedTextField(
                                value = systemPrompt,
                                onValueChange = { systemPrompt = it.take(1000) },
                                label = { Text("موجه النظام (System Prompt)") },
                                minLines = 3,
                                maxLines = 6,
                                shape = RoundedCornerShape(12.dp),
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = tagsInput,
                                onValueChange = { tagsInput = it.take(120) },
                                label = { Text("الوسوم (مفصولة بفاصلة)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("تفعيل الأسطول فوراً", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Switch(
                                    checked = activateImmediately,
                                    onCheckedChange = { activateImmediately = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04222D), checkedTrackColor = EmeraldActive)
                                )
                            }

                            Button(
                                onClick = {
                                    val tags = tagsInput.split(",", "،").map { it.trim() }.filter { it.isNotEmpty() }.take(8)
                                    onLaunchFleet(
                                        FleetDraft(
                                            name = fleetName.trim(),
                                            description = fleetDescription.trim(),
                                            category = manualCategory,
                                            prefix = fleetPrefix.ifBlank { "BOT" },
                                            targetCount = targetCount.coerceIn(1L, 50_000_000L),
                                            status = if (activateImmediately) BotStatus.ACTIVE else BotStatus.PAUSED,
                                            region = manualRegion,
                                            responseTone = manualTone,
                                            systemPrompt = systemPrompt.trim(),
                                            rateLimitPerMin = rateLimit.toLong(),
                                            concurrency = concurrency.toLong(),
                                            timeoutSeconds = 15L,
                                            personaTags = tags,
                                            fromAi = appliedFromAi
                                        )
                                    )
                                    onClearAiState()
                                    appliedFromAi = false
                                },
                                enabled = fleetName.trim().length >= 2 && !isSaving,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = Color(0xFF04222D)),
                                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("launch_manual_fleet_button")
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(Modifier.size(20.dp), Color(0xFF04222D), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("إطلاق الأسطول (${BotGeneratorEngine.formatCompactCount(targetCount)} بوت)", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }

    if (templateToDelete != null) {
        val target = templateToDelete!!
        AlertDialog(
            onDismissRequest = { templateToDelete = null },
            containerColor = SurfaceMidnight,
            title = { Text("حذف القالب؟", color = TextPrimary) },
            text = { Text("سيتم حذف «${target.title}» من مكتبة القوالب.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        templateToDelete = null
                        onDeleteTemplate(target.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError)
                ) { Text("حذف", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { templateToDelete = null }) { Text("إلغاء", color = TextSecondary) }
            }
        )
    }
}

@Composable
private fun PromptTemplateCard(
    template: PromptTemplate,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = if (selected) IndigoContainer.copy(alpha = 0.55f) else SurfaceElevated.copy(alpha = 0.7f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) IndigoSecondary else BorderSubtle,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect)
            .testTag("template_card_${template.id}")
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(template.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${template.parsedCategory.arabicLabel} • ${template.variables.size} متغيرات • دفعة ${template.defaultBatchSize} • استُخدم ${template.usageCount}×",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) IndigoSecondary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_template_${template.id}")) {
                Icon(Icons.Rounded.Edit, contentDescription = "تعديل القالب", tint = CyanPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_template_${template.id}")) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف القالب", tint = CrimsonError, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneratedBotPreviewCard(
    bot: AiFleetBlueprint,
    showCheckbox: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        color = ObsidianBg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (checked && showCheckbox) CyanPrimary.copy(alpha = 0.5f) else BorderSubtle, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showCheckbox) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    colors = CheckboxDefaults.colors(checkedColor = CyanPrimary, checkmarkColor = Color(0xFF04222D))
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(bot.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Surface(color = CyanContainer, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            BotGeneratorEngine.formatCompactCount(bot.recommendedCount),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = CyanPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    "${bot.prefix} • ${bot.category.arabicLabel} • ${bot.responseTone.arabicLabel} • ${bot.rateLimitPerMin}/د",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = IndigoSecondary
                )
                Text(bot.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (bot.personaTags.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        bot.personaTags.take(4).forEach { tag ->
                            Surface(color = SurfaceElevated, shape = RoundedCornerShape(6.dp)) {
                                Text(tag, style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
