package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.AppThemeMode
import com.example.data.BotRegion
import com.example.data.SubscriberProfile
import com.example.data.SubscriptionPlan
import com.example.ui.components.ProvenanceChip
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.UiState

@Composable
fun SettingsPrivacyScreen(
    language: AppLanguage,
    themeMode: AppThemeMode,
    profileState: UiState<SubscriberProfile?>,
    userEmail: String?,
    isSaving: Boolean,
    exportedJson: String?,
    onClearExportedJson: () -> Unit,
    onUpdateThemeAndLanguage: (AppThemeMode, AppLanguage) -> Unit,
    onUpdateDefaultRegion: (BotRegion) -> Unit,
    onExportData: () -> Unit,
    onDeleteAccountData: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val context = LocalContext.current
    val profile = (profileState as? UiState.Success)?.data
    val currentPlan = profile?.parsedPlan ?: SubscriptionPlan.FREE
    val currentRegion = profile?.parsedRegion ?: BotRegion.ME_CENTRAL
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(exportedJson) {
        if (!exportedJson.isNullOrBlank()) {
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_SUBJECT, "Boti Workspace Data Export")
                        putExtra(Intent.EXTRA_TEXT, exportedJson)
                    },
                    if (isAr) "تصدير بيانات Boti" else "Export Boti Data"
                )
            )
            onClearExportedJson()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 900.dp).align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(AppStrings.settingsTitle(language), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }

            // Account & Backend-Managed Subscription
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(profile?.displayName ?: "Boti User", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(userEmail ?: profile?.email.orEmpty(), style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ProvenanceChip("${currentPlan.englishLabel} • Quota: ${currentPlan.quota}", MaterialTheme.colorScheme.primary)
                        Text(
                            if (isAr) "تتم إدارة الخطط والترقيات والفوترة من الخادم فقط لمنع التعديل غير المصرّح به." else "Subscription plans and quotas are strictly backend-managed. Clients cannot self-upgrade or bypass billing verification.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Theme & Language (AR RTL / EN LTR)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(AppStrings.themeLabel(language), style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = themeMode == mode,
                                    onClick = { onUpdateThemeAndLanguage(mode, language) },
                                    label = { Text(mode.name) },
                                    modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                )
                            }
                        }
                        Text(AppStrings.languageLabel(language), style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = language == lang,
                                    onClick = { onUpdateThemeAndLanguage(themeMode, lang) },
                                    label = { Text(lang.label) },
                                    modifier = Modifier.testTag("lang_chip_${lang.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // Default Cloud Region
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(if (isAr) "المنطقة السحابية الافتراضية" else "Default Cloud Region", style = MaterialTheme.typography.titleSmall)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotRegion.entries.forEach { r ->
                                FilterChip(r == currentRegion, { onUpdateDefaultRegion(r) }, { Text(r.arabicLabel) })
                            }
                        }
                    }
                }
            }

            // Privacy & Third-Party AI Disclosure (Google Play Compliance)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(if (isAr) "الخصوصية وإفصاح البيانات" else "Privacy & AI Disclosure", style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            if (isAr) "تستخدم منصة Boti خدمات Google Firebase Auth و Cloud Firestore لحفظ بيانات حسابك وبوتاتك المعزولة، وتستخدم Firebase AI Logic (Gemini) لمعالجة الأوامر التي ترسلها صراحةً. لا يطلب التطبيق أذونات الموقع أو التخزين أو الكاميرا." else "Boti uses Google Firebase Auth and Cloud Firestore to isolate your account data and agents, and Firebase AI Logic (Gemini) to process prompts you explicitly submit. No location, camera, or broad storage permissions are requested.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Data Export, Deletion & Sign Out
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onExportData,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("export_user_data_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(AppStrings.exportData(language), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("delete_account_data_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(AppStrings.deleteAccountData(language), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(AppStrings.signOut(language), fontWeight = FontWeight.Bold)
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(if (isAr) "تأكيد حذف الحساب والبيانات" else "Confirm Data & Account Deletion") },
            text = {
                Text(
                    if (isAr) "سيتم حذف جميع بوتاتك المستقلة، الذاكرة المعزولة، المهام، الأساطيل، القوالب، وملفك الشخصي ثم تسجيل خروجك. تبقى سجلات التدقيق غير القابلة للتعديل خاضعة لسياسة الاحتفاظ على الخادم." else "This deletes all your autonomous agents, isolated memories, tasks, fleet blueprints, prompt templates, and profile record, then signs you out. Immutable audit records follow backend retention cleanup."
                )
            },
            confirmButton = {
                Button(
                    onClick = { showDeleteDialog = false; onDeleteAccountData() },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError)
                ) { Text(if (isAr) "حذف نهائي" else "Delete Permanently", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(if (isAr) "إلغاء" else "Cancel") }
            }
        )
    }
}
