package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.BotCategory
import com.example.data.BotGeneratorEngine
import com.example.data.BotRegion
import com.example.data.BotStatus
import com.example.data.FleetDraft
import com.example.data.ResponseTone
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.IndigoContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.AiGenState

@Composable
fun FleetGeneratorScreen(
    aiGenState: AiGenState,
    isSaving: Boolean,
    defaultRegion: BotRegion,
    onGenerateAiBlueprint: (String) -> Unit,
    onClearAiState: () -> Unit,
    onLaunchFleet: (FleetDraft) -> Unit,
    modifier: Modifier = Modifier
) {
    var aiGoal by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var prefix by remember { mutableStateOf("BOT-AR") }
    var targetCountText by remember { mutableStateOf("1000000") }
    var category by remember { mutableStateOf(BotCategory.SUPPORT) }
    var region by remember(defaultRegion) { mutableStateOf(defaultRegion) }
    var tone by remember { mutableStateOf(ResponseTone.PROFESSIONAL) }
    var startImmediately by remember { mutableStateOf(true) }
    var rateLimit by remember { mutableFloatStateOf(2500f) }
    var concurrency by remember { mutableFloatStateOf(250f) }
    var timeout by remember { mutableFloatStateOf(15f) }
    var systemPrompt by remember { mutableStateOf("أنت بوت أتمتة محترف يعمل بدقة وسرعة وفق التعليمات المحددة.") }
    var tagsText by remember { mutableStateOf("عربي, سريع, سحابي") }
    var usedAi by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(aiGenState) {
        if (aiGenState is AiGenState.Ready) {
            val bp = aiGenState.blueprint
            name = bp.name
            description = bp.description
            prefix = bp.prefix
            targetCountText = bp.recommendedCount.toString()
            category = bp.category
            region = bp.region
            tone = bp.responseTone
            rateLimit = bp.rateLimitPerMin.toFloat().coerceIn(50f, 50_000f)
            concurrency = bp.concurrency.toFloat().coerceIn(10f, 3_000f)
            timeout = bp.timeoutSeconds.toFloat().coerceIn(2f, 90f)
            systemPrompt = bp.systemPrompt
            tagsText = bp.personaTags.joinToString(", ")
            usedAi = true
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CyanPrimary,
        unfocusedBorderColor = BorderSubtle,
        focusedContainerColor = SurfaceElevated,
        unfocusedContainerColor = SurfaceElevated,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary
    )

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
                    Text(
                        text = "استوديو توليد البوتات",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "ولّد ملايين البوتات البارامترية فوراً يدوياً أو بمساعدة الذكاء الاصطناعي",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // AI Blueprint Architect Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = SurfaceMidnight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            Brush.linearGradient(listOf(IndigoSecondary.copy(alpha = 0.7f), CyanPrimary.copy(alpha = 0.7f))),
                            RoundedCornerShape(22.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = IndigoContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = IndigoSecondary,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(22.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "مهندس المخططات الذكي",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "صف هدفك بالعربية ليُجهّز لك جميع الإعدادات والأوامر تلقائياً",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        // Quick prompt suggestions
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "خدمة عملاء متجر إلكتروني",
                                "اختبار حمل API عالي الضغط",
                                "مراقبة توافر السيرفرات 24/7"
                            ).forEach { suggestion ->
                                FilterChip(
                                    selected = false,
                                    onClick = { aiGoal = suggestion },
                                    label = { Text(suggestion, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = aiGoal,
                            onValueChange = { aiGoal = it.take(300) },
                            placeholder = {
                                Text(
                                    "مثال: بوتات دعم فني لمتجر أزياء ترد على استفسارات الشحن والمقاسات...",
                                    color = TextSecondary
                                )
                            },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_blueprint_prompt_input")
                        )

                        if (aiGenState is AiGenState.Error) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = aiGenState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (aiGenState is AiGenState.Ready) {
                            Surface(
                                color = EmeraldActive.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldActive,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "تمت تعبئة النموذج أدناه بنجاح. راجع الإعدادات ثم اضغط إطلاق.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EmeraldActive
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { onGenerateAiBlueprint(aiGoal) },
                            enabled = aiGenState !is AiGenState.Loading && aiGoal.trim().length >= 6,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IndigoSecondary,
                                contentColor = Color(0xFF0E1340)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("generate_ai_blueprint_button")
                        ) {
                            if (aiGenState is AiGenState.Loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color(0xFF0E1340),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("جارٍ التصميم بالذكاء الاصطناعي...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("توليد المخطط تلقائياً", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Manual / Editable Blueprint Form
            item {
                Surface(
                    color = SurfaceMidnight,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = CyanPrimary)
                            Text(
                                text = "إعدادات الأسطول والتوسيع",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }

                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(80) },
                            label = { Text("اسم الأسطول") },
                            placeholder = { Text("مثال: أسطول دعم العملاء العربي") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("generator_name_input")
                        )

                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it.take(400) },
                            label = { Text("وصف مختصر") },
                            minLines = 2,
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = prefix,
                                onValueChange = { prefix = it.uppercase().take(20) },
                                label = { Text("بادئة المعرّف") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = targetCountText,
                                onValueChange = { targetCountText = it.filter { ch -> ch.isDigit() }.take(8) },
                                label = { Text("عدد البوتات") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("generator_count_input")
                            )
                        }

                        // Scale presets up to 10M
                        Text("أحجام سريعة للتوليد:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                10_000L to "10K",
                                100_000L to "100K",
                                1_000_000L to "1M",
                                3_000_000L to "3M",
                                5_000_000L to "5M",
                                10_000_000L to "10M"
                            ).forEach { (value, label) ->
                                val selected = targetCountText.toLongOrNull() == value
                                FilterChip(
                                    selected = selected,
                                    onClick = { targetCountText = value.toString() },
                                    label = {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily)
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanContainer,
                                        selectedLabelColor = CyanPrimary
                                    )
                                )
                            }
                        }

                        // Category Chips
                        Text("تصنيف البوتات", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BotCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = category == cat,
                                    onClick = { category = cat },
                                    label = { Text(cat.arabicLabel) }
                                )
                            }
                        }

                        // Region Chips
                        Text("المنطقة السحابية", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BotRegion.entries.forEach { r ->
                                FilterChip(
                                    selected = region == r,
                                    onClick = { region = r },
                                    label = { Text(r.arabicLabel) }
                                )
                            }
                        }

                        // Tone Chips
                        Text("نبرة الاستجابة", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ResponseTone.entries.forEach { t ->
                                FilterChip(
                                    selected = tone == t,
                                    onClick = { tone = t },
                                    label = { Text(t.arabicLabel) }
                                )
                            }
                        }

                        // Performance Sliders
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("السرعة (طلب/دقيقة)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                Text(
                                    BotGeneratorEngine.formatFullNumber(rateLimit.toLong()),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                    color = CyanPrimary
                                )
                            }
                            Slider(
                                value = rateLimit,
                                onValueChange = { rateLimit = it },
                                valueRange = 50f..50_000f,
                                colors = SliderDefaults.colors(thumbColor = CyanPrimary, activeTrackColor = CyanPrimary)
                            )

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("خيوط التزامن", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                Text(
                                    concurrency.toInt().toString(),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                    color = CyanPrimary
                                )
                            }
                            Slider(
                                value = concurrency,
                                onValueChange = { concurrency = it },
                                valueRange = 10f..3_000f,
                                colors = SliderDefaults.colors(thumbColor = CyanPrimary, activeTrackColor = CyanPrimary)
                            )
                        }

                        OutlinedTextField(
                            value = systemPrompt,
                            onValueChange = { systemPrompt = it.take(1500) },
                            label = { Text("موجه النظام (System Prompt)") },
                            minLines = 3,
                            maxLines = 5,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = tagsText,
                            onValueChange = { tagsText = it },
                            label = { Text("الوسوم (مفصولة بفاصلة)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("تفعيل الأسطول فور التوليد", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text("يمكنك إيقافه أو تشغيله في أي وقت من لوحة التحكم", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Switch(
                                checked = startImmediately,
                                onCheckedChange = { startImmediately = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF04222D),
                                    checkedTrackColor = EmeraldActive
                                )
                            )
                        }

                        if (errorText != null) {
                            Text(
                                text = errorText.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        Button(
                            onClick = {
                                val count = targetCountText.toLongOrNull() ?: 0L
                                if (name.trim().length < 2) {
                                    errorText = "يرجى إدخال اسم للأسطول (حرفان على الأقل)."
                                    return@Button
                                }
                                if (count < 1L || count > 50_000_000L) {
                                    errorText = "العدد يجب أن يكون بين 1 و 50,000,000 بوت."
                                    return@Button
                                }
                                errorText = null
                                val tags = tagsText.split(",", "،")
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .take(10)
                                onLaunchFleet(
                                    FleetDraft(
                                        name = name.trim(),
                                        description = description.trim(),
                                        category = category,
                                        prefix = prefix.trim().ifBlank { "BOT" },
                                        targetCount = count,
                                        status = if (startImmediately) BotStatus.ACTIVE else BotStatus.PAUSED,
                                        region = region,
                                        responseTone = tone,
                                        systemPrompt = systemPrompt.trim(),
                                        rateLimitPerMin = rateLimit.toLong(),
                                        concurrency = concurrency.toLong(),
                                        timeoutSeconds = timeout.toLong(),
                                        personaTags = tags,
                                        fromAi = usedAi
                                    )
                                )
                                onClearAiState()
                                usedAi = false
                            },
                            enabled = !isSaving,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPrimary,
                                contentColor = Color(0xFF04222D)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("launch_fleet_button")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFF04222D), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "إطلاق الأسطول (${BotGeneratorEngine.formatCompactCount(targetCountText.toLongOrNull() ?: 0L)} بوت)",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(84.dp)) }
        }
    }
}
