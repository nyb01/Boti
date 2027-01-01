package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.BotCategory
import com.example.data.BotFleet
import com.example.data.BotGeneratorEngine
import com.example.data.BotRegion
import com.example.data.BotStatus
import com.example.data.FleetDraft
import com.example.data.ResponseTone
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditFleetSheet(
    fleet: BotFleet,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (FleetDraft) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(fleet.id) { mutableStateOf(fleet.name) }
    var description by remember(fleet.id) { mutableStateOf(fleet.description) }
    var prefix by remember(fleet.id) { mutableStateOf(fleet.prefix) }
    var targetCountText by remember(fleet.id) { mutableStateOf(fleet.targetCount.toString()) }
    var category by remember(fleet.id) { mutableStateOf(fleet.parsedCategory) }
    var status by remember(fleet.id) { mutableStateOf(fleet.parsedStatus) }
    var region by remember(fleet.id) { mutableStateOf(fleet.parsedRegion) }
    var tone by remember(fleet.id) { mutableStateOf(fleet.parsedTone) }
    var rateLimit by remember(fleet.id) { mutableFloatStateOf(fleet.rateLimitPerMin.toFloat().coerceIn(50f, 50_000f)) }
    var concurrency by remember(fleet.id) { mutableFloatStateOf(fleet.concurrency.toFloat().coerceIn(10f, 3_000f)) }
    var timeout by remember(fleet.id) { mutableFloatStateOf(fleet.timeoutSeconds.toFloat().coerceIn(2f, 90f)) }
    var systemPrompt by remember(fleet.id) { mutableStateOf(fleet.systemPrompt) }
    var tagsText by remember(fleet.id) { mutableStateOf(fleet.personaTags.joinToString(", ")) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CyanPrimary,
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
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = CyanPrimary)
                    Column {
                        Text("تعديل إعدادات الأسطول", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        Text(fleet.prefix, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = CyanPrimary)
                    }
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = TextSecondary) }
            }

            Text("حالة التشغيل", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotStatus.entries.forEach { s ->
                    val selected = status == s
                    FilterChip(
                        selected = selected,
                        onClick = { status = s },
                        label = { Text(s.arabicLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = if (s == BotStatus.ACTIVE) EmeraldActive.copy(alpha = 0.2f) else CyanContainer,
                            selectedLabelColor = if (s == BotStatus.ACTIVE) EmeraldActive else CyanPrimary
                        )
                    )
                }
            }

            OutlinedTextField(name, { name = it.take(80) }, label = { Text("اسم الأسطول") }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth().testTag("edit_fleet_name_input"))
            OutlinedTextField(description, { description = it.take(400) }, label = { Text("الوصف") }, minLines = 2, maxLines = 3, shape = RoundedCornerShape(14.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(prefix, { prefix = it.uppercase().take(20) }, label = { Text("البادئة") }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors, modifier = Modifier.weight(1f))
                OutlinedTextField(targetCountText, { targetCountText = it.filter { c -> c.isDigit() }.take(8) }, label = { Text("عدد البوتات") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(14.dp), colors = fieldColors, modifier = Modifier.weight(1f))
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(100_000L, 500_000L, 1_000_000L, 5_000_000L, 10_000_000L).forEach { preset ->
                    FilterChip(selected = targetCountText.toLongOrNull() == preset, onClick = { targetCountText = preset.toString() }, label = { Text(BotGeneratorEngine.formatCompactCount(preset), style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)) })
                }
            }

            Text("التصنيف", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotCategory.entries.forEach { cat -> FilterChip(category == cat, { category = cat }, { Text(cat.arabicLabel) }) }
            }
            Text("المنطقة السحابية", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotRegion.entries.forEach { r -> FilterChip(region == r, { region = r }, { Text(r.arabicLabel) }) }
            }
            Text("أسلوب الرد", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ResponseTone.entries.forEach { t -> FilterChip(tone == t, { tone = t }, { Text(t.arabicLabel) }) }
            }

            Column(modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SliderRow("معدل الطلبات/د", BotGeneratorEngine.formatFullNumber(rateLimit.toLong()), rateLimit, 50f..50_000f) { rateLimit = it }
                SliderRow("التزامن (Threads)", concurrency.toInt().toString(), concurrency, 10f..3_000f) { concurrency = it }
                SliderRow("المهلة (ثانية)", "${timeout.toInt()}s", timeout, 2f..90f) { timeout = it }
            }

            OutlinedTextField(systemPrompt, { systemPrompt = it.take(1500) }, label = { Text("موجه النظام (System Prompt)") }, minLines = 3, maxLines = 5, shape = RoundedCornerShape(14.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(tagsText, { tagsText = it }, label = { Text("الوسوم (مفصولة بفاصلة)") }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth())

            if (validationError != null) Text(validationError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

            Button(
                onClick = {
                    val count = targetCountText.toLongOrNull() ?: 0L
                    if (name.trim().length < 2) { validationError = "أدخل اسماً من حرفين على الأقل."; return@Button }
                    if (count < 1L || count > 50_000_000L) { validationError = "العدد يجب أن يكون بين 1 و 50,000,000."; return@Button }
                    validationError = null
                    onSave(
                        FleetDraft(
                            name = name.trim(), description = description.trim(), category = category,
                            prefix = prefix.trim().ifBlank { fleet.prefix }, targetCount = count, status = status,
                            region = region, responseTone = tone, systemPrompt = systemPrompt.trim(),
                            rateLimitPerMin = rateLimit.toLong(), concurrency = concurrency.toLong(),
                            timeoutSeconds = timeout.toLong(),
                            personaTags = tagsText.split(",", "،").map { it.trim() }.filter { it.isNotEmpty() }.take(10)
                        )
                    )
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = Color(0xFF04222D)),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_fleet_settings_button")
            ) {
                if (isSaving) CircularProgressIndicator(Modifier.size(20.dp), Color(0xFF04222D), strokeWidth = 2.dp)
                else {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("حفظ الإعدادات", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SliderRow(title: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(valueText, style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily), color = CyanPrimary)
        }
        Slider(value, onChange, valueRange = range, colors = SliderDefaults.colors(thumbColor = CyanPrimary, activeTrackColor = CyanPrimary, inactiveTrackColor = BorderSubtle))
    }
}
