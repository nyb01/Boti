package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.PlatformPermission
import com.example.data.PlatformRole
import com.example.data.RbacPolicy
import com.example.ui.components.ProvenanceChip
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.MonoFontFamily

@Composable
fun SecurityDeveloperScreen(
    language: AppLanguage,
    verifiedRole: PlatformRole,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val granted = RbacPolicy.permissionsFor(verifiedRole)

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 900.dp).align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(AppStrings.securityTitle(language), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }

            // Server-verified RBAC Role
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldActive)
                            Text(if (isAr) "الدور الموثّق من الخادم (RBAC)" else "Server-Verified RBAC Role", style = MaterialTheme.typography.titleMedium)
                        }
                        ProvenanceChip("ROLE: ${verifiedRole.name}", MaterialTheme.colorScheme.primary)
                        Text(
                            if (isAr) "يُقرأ الدور حصراً من توقيع Firebase Auth custom claims ولا يمكن تعديله من التطبيق." else "Roles are read strictly from signed Firebase Auth custom claims and can never be self-elevated from client Firestore writes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PlatformPermission.entries.forEach { perm ->
                            val ok = perm in granted
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(perm.name, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
                                Text(if (ok) "GRANTED" else "DENIED", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = if (ok) EmeraldActive else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // Active Zero-Trust Safeguards
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(if (isAr) "الضوابط الأمنية النشطة" else "Active Security Controls", style = MaterialTheme.typography.titleMedium)
                        }
                        SecurityLine("TLS-Only Transport", "cleartextTrafficPermitted=false enforced in network_security_config.xml")
                        SecurityLine("App Check Attestation", "Debug token in debug builds, reCAPTCHA Enterprise in release")
                        SecurityLine("Android Keystore AES-256-GCM", "Hardware-backed CryptoKeystoreHelper (no hardcoded keys)")
                        SecurityLine("Firestore Zero-Trust Rules", "Immutable identity, protected plan/quota, 13-state lifecycle guard")
                        SecurityLine("Tamper-Resistant Audit Logs", "auditLogs & fleetLogs deny client update/delete")
                    }
                }
            }

            // Developer Sandbox Info
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Code, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(if (isAr) "بوابة المطورين والـ API" else "Developer Portal & API Contract", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            if (isAr) "لا يتم تخزين أو إصدار مفاتيح API إنتاجية داخل تطبيق أندرويد. لربط Webhooks أو بوابة REST مستقلة، يجب نشر خدمة خلفية موثّقة لإصدار المفاتيح وتدويرها بأمان." else "Production API credentials are never generated or stored inside the Android client. Deploy a trusted backend API gateway before issuing or rotating API keys and webhooks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }
}

@Composable
private fun SecurityLine(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("• $title", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
