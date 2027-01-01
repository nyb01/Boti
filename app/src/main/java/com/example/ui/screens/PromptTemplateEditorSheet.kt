package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BotCategory
import com.example.data.PromptTemplate
import com.example.data.PromptTemplateDraft
import com.example.data.PromptTemplateEngine
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.IndigoContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val QUICK_VARIABLES = listOf(
    "role" to "الدور",
    "industry" to "المجال",
    "tone" to "النبرة",
    "language" to "اللغة",
    "goal" to "الهدف",
    "audience" to "الجمهور",
    "constraints" to "الضوابط",
    "sla" to "زمن الاستجابة"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PromptTemplateEditorSheet(
    existing: PromptTemplate?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (PromptTemplateDraft) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var category by remember(existing?.id) { mutableStateOf(existing?.parsedCategory ?: BotCategory.SUPPORT) }
    var templateBody by remember(existing?.id) {
        mutableStateOf(
            existing?.templateBody
                ?: "صمّم بوتات لقطاع {{industry}} تؤدي دور {{role}} لمساعدة {{audience}} بنبرة {{tone}} باللغة {{language}} مع الالتزام بـ {{constraints}}."
        )
    }
    var defaultBatchSize by remember(existing?.id) {
        mutableIntStateOf((existing?.defaultBatchSize ?: 3L).toInt().coerceIn(1, 5))
    }

    val detectedVariables = remember(templateBody) {
        PromptTemplateEngine.extractVariables(templateBody)
    }
    val isValid = title.trim().length >= 2 && templateBody.trim().length >= 10

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = IndigoSecondary,
        unfocusedBorderColor = BorderSubtle,
        focusedContainerColor = SurfaceElevated,
        unfocusedContainerColor = SurfaceElevated,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceMidnight,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = IndigoSecondary)
                    Text(
                        if (existing == null) "قالب أوامر Gemini جديد" else "تعديل قالب الأوامر",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("template_editor_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = TextSecondary)
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(80) },
                label = { Text("عنوان القالب") },
                placeholder = { Text("مثال: بوتات دعم متاجر التجزئة") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = textFieldColors,
                isError = title.isNotEmpty() && title.trim().length < 2,
                modifier = Modifier.fillMaxWidth().testTag("template_title_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("التصنيف الافتراضي", style = MaterialTheme.typography.labelLarge, color = CyanPrimary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BotCategory.entries.forEach { cat ->
                        val selected = cat == category
                        FilterChip(
                            selected = selected,
                            onClick = { category = cat },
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

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("إدراج متغير ديناميكي في النص", style = MaterialTheme.typography.labelLarge, color = IndigoSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QUICK_VARIABLES.forEach { (key, label) ->
                        AssistChip(
                            onClick = {
                                val token = "{{$key}}"
                                if (templateBody.length + token.length + 1 <= 1500) {
                                    templateBody = if (templateBody.isBlank() || templateBody.endsWith(" ")) {
                                        "$templateBody$token"
                                    } else {
                                        "$templateBody $token"
                                    }
                                }
                            },
                            label = {
                                Text(
                                    "$label ($key)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = IndigoContainer.copy(alpha = 0.65f),
                                labelColor = IndigoSecondary,
                                leadingIconContentColor = IndigoSecondary
                            ),
                            border = AssistChipDefaults.assistChipBorder(
                                enabled = true,
                                borderColor = IndigoSecondary.copy(alpha = 0.35f)
                            )
                        )
                    }
                }
            }

            OutlinedTextField(
                value = templateBody,
                onValueChange = { templateBody = it.take(1500) },
                label = { Text("نص القالب (استخدم {{variable}})") },
                placeholder = { Text("اكتب التعليمات الأساسية لتوليد البوتات...") },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(14.dp),
                colors = textFieldColors,
                isError = templateBody.isNotEmpty() && templateBody.trim().length < 10,
                supportingText = {
                    Text(
                        "${templateBody.length}/1500 حرف • حد أدنى 10 أحرف",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("template_body_input")
            )

            Surface(
                color = ObsidianBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "المتغيرات المكتشفة تلقائياً (${detectedVariables.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPrimary
                    )
                    if (detectedVariables.isEmpty()) {
                        Text(
                            "لا توجد متغيرات {{...}} — سيُرسل نص القالب كما هو إلى Gemini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            detectedVariables.forEach { key ->
                                Surface(color = CyanContainer, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        "{{$key}}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = CyanPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("عدد أساطيل البوتات الافتراضي في كل دفعة", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..5).forEach { count ->
                        val selected = defaultBatchSize == count
                        FilterChip(
                            selected = selected,
                            onClick = { defaultBatchSize = count },
                            label = {
                                Text(
                                    "$count",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = IndigoContainer,
                                selectedLabelColor = IndigoSecondary,
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary
                            ),
                            modifier = Modifier.testTag("template_batch_chip_$count")
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    onSave(
                        PromptTemplateDraft(
                            title = title.trim(),
                            category = category,
                            templateBody = templateBody.trim(),
                            defaultBatchSize = defaultBatchSize
                        )
                    )
                },
                enabled = isValid && !isSaving,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = IndigoSecondary,
                    contentColor = Color(0xFF0E1340)
                ),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_template_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(Modifier.size(20.dp), Color(0xFF0E1340), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("جارٍ الحفظ...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (existing == null) "حفظ القالب" else "تحديث القالب", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
