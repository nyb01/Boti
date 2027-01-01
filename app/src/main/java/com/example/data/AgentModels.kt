package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.UUID

enum class AppThemeMode {
    DARK, LIGHT, SYSTEM;
    companion object {
        fun fromRaw(raw: String?): AppThemeMode = entries.firstOrNull { it.name == raw } ?: DARK
    }
}

enum class AppLanguage(val label: String, val isRtl: Boolean) {
    AR("العربية", true),
    EN("English", false);
    companion object {
        fun fromRaw(raw: String?): AppLanguage = entries.firstOrNull { it.name == raw } ?: AR
    }
}

enum class AgentLanguage(val ar: String, val en: String) {
    AR("عربي", "Arabic"),
    EN("إنجليزي", "English"),
    BILINGUAL("ثنائي اللغة", "Bilingual");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): AgentLanguage = entries.firstOrNull { it.name == raw } ?: BILINGUAL
    }
}

enum class AgentLifecycleState(val ar: String, val en: String) {
    CREATED("مُنشأ", "Created"),
    CONFIGURED("مُهيّأ", "Configured"),
    VALIDATING("قيد التحقق", "Validating"),
    READY("جاهز", "Ready"),
    STARTING("قيد التشغيل", "Starting"),
    RUNNING("يعمل", "Running"),
    IDLE("خامل", "Idle"),
    PAUSED("متوقف مؤقتاً", "Paused"),
    STOPPING("قيد الإيقاف", "Stopping"),
    STOPPED("متوقف", "Stopped"),
    FAILED("فشل", "Failed"),
    RECOVERING("قيد التعافي", "Recovering"),
    TERMINATED("مُنهى", "Terminated");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en

    /**
     * Explicit lifecycle state machine matching firestore.rules `isValidLifecycleTransition`.
     */
    fun allowedNextStates(): Set<AgentLifecycleState> = when (this) {
        CREATED -> setOf(CONFIGURED, TERMINATED)
        CONFIGURED -> setOf(VALIDATING, PAUSED, TERMINATED)
        VALIDATING -> setOf(READY, FAILED, CONFIGURED, TERMINATED)
        READY -> setOf(STARTING, CONFIGURED, PAUSED, TERMINATED)
        STARTING -> setOf(RUNNING, FAILED, STOPPING)
        RUNNING -> setOf(IDLE, PAUSED, STOPPING, FAILED)
        IDLE -> setOf(RUNNING, PAUSED, STOPPING, TERMINATED)
        PAUSED -> setOf(READY, STARTING, STOPPING, CONFIGURED, TERMINATED)
        STOPPING -> setOf(STOPPED, FAILED)
        STOPPED -> setOf(READY, STARTING, CONFIGURED, TERMINATED)
        FAILED -> setOf(RECOVERING, STOPPED, CONFIGURED, TERMINATED)
        RECOVERING -> setOf(READY, RUNNING, FAILED, STOPPED)
        TERMINATED -> emptySet()
    }

    fun canTransitionTo(target: AgentLifecycleState): Boolean =
        this == target || target in allowedNextStates()

    companion object {
        val INITIAL_ALLOWED = setOf(CREATED, CONFIGURED, VALIDATING, READY)
        fun fromRaw(raw: String?): AgentLifecycleState =
            entries.firstOrNull { it.name == raw } ?: CREATED
    }
}

enum class AgentModelProvider(val displayName: String) {
    FIREBASE_GEMINI("Firebase AI Logic (Gemini)");
    companion object {
        fun fromRaw(raw: String?): AgentModelProvider =
            entries.firstOrNull { it.name == raw } ?: FIREBASE_GEMINI
    }
}

enum class AgentThinkingLevel(val label: String) {
    MINIMAL("MINIMAL"),
    LOW("LOW"),
    MEDIUM("MEDIUM"),
    HIGH("HIGH");
    companion object {
        fun fromRaw(raw: String?): AgentThinkingLevel =
            entries.firstOrNull { it.name == raw } ?: LOW
    }
}

enum class MemoryNamespace(val ar: String, val en: String) {
    CONVERSATION("المحادثة", "Conversation"),
    TASK("المهام", "Task"),
    KNOWLEDGE("المعرفة", "Knowledge"),
    STRUCTURED("منظمة", "Structured");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): MemoryNamespace =
            entries.firstOrNull { it.name == raw } ?: KNOWLEDGE
    }
}

enum class AgentTaskStatus(val ar: String, val en: String) {
    QUEUED("في الانتظار", "Queued"),
    CLAIMED("تم الاستلام", "Claimed"),
    RETRY_WAIT("انتظار إعادة المحاولة", "Retry Wait"),
    PLANNING("تخطيط", "Planning"),
    EXECUTING("تنفيذ", "Executing"),
    RUNNING("يعمل", "Running"),
    VALIDATING("تحقق", "Validating"),
    SUCCEEDED("ناجح", "Succeeded"),
    COMPLETED("مكتمل", "Completed"),
    FAILED("فشل", "Failed"),
    CANCELLED("ملغى", "Cancelled"),
    DEAD_LETTER("قائمة ميتة", "Dead Letter");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): AgentTaskStatus =
            entries.firstOrNull { it.name == raw } ?: QUEUED
    }
}

enum class AgentCommandAction(val ar: String, val en: String) {
    START("طلب تشغيل", "Start"),
    PAUSE("طلب إيقاف مؤقت", "Pause"),
    RESUME("طلب استئناف", "Resume"),
    STOP("طلب إيقاف", "Stop"),
    DELETE("طلب حذف", "Delete"),
    CANCEL_TASK("إلغاء مهمة", "Cancel Task");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): AgentCommandAction =
            entries.firstOrNull { it.name == raw } ?: START
    }
}

enum class AgentMessageType(val ar: String, val en: String) {
    TASK_DELEGATION("تفويض مهمة", "Task Delegation"),
    REQUEST("طلب", "Request"),
    RESPONSE("استجابة", "Response"),
    EVENT("حدث", "Event");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): AgentMessageType =
            entries.firstOrNull { it.name == raw } ?: REQUEST
    }
}

enum class AgentMessageStatus(val ar: String, val en: String) {
    SENT("مرسلة", "Sent"),
    ACKNOWLEDGED("مُستلمة", "Acknowledged"),
    PROCESSED("مُعالَجة", "Processed"),
    REJECTED("مرفوضة", "Rejected"),
    EXPIRED("منتهية", "Expired");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): AgentMessageStatus =
            entries.firstOrNull { it.name == raw } ?: SENT
    }
}

enum class NetworkPolicy(val ar: String, val en: String) {
    AI_GATEWAY_ONLY("بوابة AI فقط", "AI Gateway Only"),
    RESTRICTED_ALLOWLIST("قائمة سماح مقيدة", "Restricted Allowlist"),
    NONE("بدون شبكة خارجية", "Isolated / None");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): NetworkPolicy =
            entries.firstOrNull { it.name == raw } ?: AI_GATEWAY_ONLY
    }
}

enum class RiskLevel(val ar: String, val en: String) {
    LOW("منخفض", "Low"),
    MEDIUM("متوسط", "Medium"),
    HIGH("مرتفع", "High");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): RiskLevel =
            entries.firstOrNull { it.name == raw } ?: LOW
    }
}

enum class RuntimeSource(val ar: String, val en: String) {
    CLIENT_AI_LOGIC("تنفيذ حي عبر Firebase AI Logic", "Live Firebase AI Logic"),
    BACKEND_WORKER_REQUIRED("يتطلب عامل خادم مستقل", "Backend Worker Required");
    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) ar else en
    companion object {
        fun fromRaw(raw: String?): RuntimeSource =
            entries.firstOrNull { it.name == raw } ?: CLIENT_AI_LOGIC
    }
}

enum class AgentToolCatalog(val id: String, val ar: String, val en: String, val risk: RiskLevel) {
    MEMORY_READ("MEMORY_READ", "قراءة الذاكرة المعزولة", "Read Isolated Memory", RiskLevel.LOW),
    MEMORY_WRITE("MEMORY_WRITE", "كتابة الذاكرة المعزولة", "Write Isolated Memory", RiskLevel.LOW),
    TASK_DECOMPOSE("TASK_DECOMPOSE", "تفكيك وتخطيط المهام", "Task Decomposition", RiskLevel.LOW),
    STRUCTURED_JSON("STRUCTURED_JSON", "إخراج JSON منظّم", "Structured JSON Output", RiskLevel.LOW),
    BOT_MESSAGE_SEND("BOT_MESSAGE_SEND", "مراسلة بوتات أخرى", "Inter-Agent Messaging", RiskLevel.MEDIUM),
    EXTERNAL_WEBHOOK("EXTERNAL_WEBHOOK", "إرسال Webhook (يتطلب خادم)", "Webhook (Worker Required)", RiskLevel.HIGH)
}

enum class AgentPermissionCatalog(val id: String, val ar: String, val en: String) {
    TASK_EXECUTE("TASK_EXECUTE", "تنفيذ المهام المستقلة", "Execute Tasks"),
    MEMORY_MANAGE("MEMORY_MANAGE", "إدارة الذاكرة الخاصة", "Manage Private Memory"),
    INTER_BOT_MSG("INTER_BOT_MSG", "التواصل الاختياري مع بوتات", "Optional Bot Messaging"),
    EXPORT_DATA("EXPORT_DATA", "تصدير السجلات المصرّح بها", "Export Permitted Data")
}

enum class AuditTargetType {
    AGENT, FLEET, TEMPLATE, MEMORY, TASK, MESSAGE, ACCOUNT, SECURITY;
    companion object {
        fun fromRaw(raw: String?): AuditTargetType =
            entries.firstOrNull { it.name == raw } ?: SECURITY
    }
}

enum class AuditResult {
    SUCCESS, DENIED, FAILED;
    companion object {
        fun fromRaw(raw: String?): AuditResult =
            entries.firstOrNull { it.name == raw } ?: SUCCESS
    }
}

/**
 * Backend-verified RBAC roles. Roles are NEVER read from client-writable Firestore fields;
 * they come strictly from signed Firebase Auth ID token custom claims.
 */
enum class PlatformRole(val label: String) {
    USER("User"),
    DEVELOPER("Developer"),
    SUPPORT("Support"),
    ADMIN("Admin"),
    SUPER_ADMIN("Super Admin");

    companion object {
        fun fromClaim(raw: String?): PlatformRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: USER
    }
}

enum class PlatformPermission {
    MANAGE_OWN_AGENTS,
    MANAGE_OWN_FLEETS,
    EXPORT_OWN_DATA,
    VIEW_DEVELOPER_DOCS,
    MANAGE_SANDBOX_INTEGRATIONS,
    VIEW_SUPPORT_DIAGNOSTICS,
    MANAGE_USERS,
    MANAGE_PLATFORM_CONFIG
}

object RbacPolicy {
    fun permissionsFor(role: PlatformRole): Set<PlatformPermission> = when (role) {
        PlatformRole.USER -> setOf(
            PlatformPermission.MANAGE_OWN_AGENTS,
            PlatformPermission.MANAGE_OWN_FLEETS,
            PlatformPermission.EXPORT_OWN_DATA
        )
        PlatformRole.DEVELOPER -> permissionsFor(PlatformRole.USER) + setOf(
            PlatformPermission.VIEW_DEVELOPER_DOCS,
            PlatformPermission.MANAGE_SANDBOX_INTEGRATIONS
        )
        PlatformRole.SUPPORT -> permissionsFor(PlatformRole.USER) + setOf(
            PlatformPermission.VIEW_SUPPORT_DIAGNOSTICS
        )
        PlatformRole.ADMIN -> permissionsFor(PlatformRole.DEVELOPER) + setOf(
            PlatformPermission.VIEW_SUPPORT_DIAGNOSTICS,
            PlatformPermission.MANAGE_USERS
        )
        PlatformRole.SUPER_ADMIN -> PlatformPermission.entries.toSet()
    }

    fun hasPermission(role: PlatformRole, permission: PlatformPermission): Boolean =
        permission in permissionsFor(role)
}

@Keep
@IgnoreExtraProperties
data class AutonomousAgent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = BotCategory.ASSISTANT.name,
    val language: String = AgentLanguage.BILINGUAL.name,
    val tags: List<String> = emptyList(),
    val modelProvider: String = AgentModelProvider.FIREBASE_GEMINI.name,
    val primaryModel: String = "gemini-4-hydrogen",
    val fallbackModel: String = "gemini-3.5-flash-lite",
    val thinkingLevel: String = AgentThinkingLevel.LOW.name,
    val temperature: Double = 0.4,
    val maxOutputTokens: Long = 2048L,
    val contextWindowTokens: Long = 32_768L,
    val systemPrompt: String = "",
    val behavioralRules: String = "",
    val responseTone: String = ResponseTone.PROFESSIONAL.name,
    val memoryShortTermEnabled: Boolean = true,
    val memoryLongTermEnabled: Boolean = true,
    val memoryRetentionDays: Long = 30L,
    val allowedTools: List<String> = listOf("MEMORY_READ", "MEMORY_WRITE", "TASK_DECOMPOSE"),
    val allowedPermissions: List<String> = listOf("TASK_EXECUTE", "MEMORY_MANAGE"),
    val requireHumanApproval: Boolean = false,
    val allowBotToBotComms: Boolean = false,
    val maxExecutionSeconds: Long = 30L,
    val maxRetries: Long = 2L,
    val cpuLimitUnits: Long = 1L,
    val memoryLimitMb: Long = 512L,
    val tokenBudgetMonthly: Long = 200_000L,
    val maxConcurrentTasks: Long = 2L,
    val storageLimitMb: Long = 50L,
    val networkPolicy: String = NetworkPolicy.AI_GATEWAY_ONLY.name,
    val riskLevel: String = RiskLevel.LOW.name,
    val lifecycleState: String = AgentLifecycleState.CONFIGURED.name,
    val requestedState: String = "NONE",
    val assignedWorkerId: String = "",
    val workerHealth: String = "UNKNOWN",
    val currentTaskId: String = "",
    val lastHeartbeatAt: Timestamp? = null,
    val runtimeSource: String = RuntimeSource.BACKEND_WORKER_REQUIRED.name,
    val runtimeVersion: String = "3.0.0",
    val region: String = BotRegion.ME_CENTRAL.name,
    val tasksCompleted: Long = 0L,
    val failedTasks: Long = 0L,
    val tokensUsed: Long = 0L,
    val lastLatencyMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCategory: BotCategory get() = BotCategory.fromRaw(category)
    val parsedLanguage: AgentLanguage get() = AgentLanguage.fromRaw(language)
    val parsedTone: ResponseTone get() = ResponseTone.fromRaw(responseTone)
    val parsedRegion: BotRegion get() = BotRegion.fromRaw(region)
    val parsedLifecycle: AgentLifecycleState get() = AgentLifecycleState.fromRaw(lifecycleState)
    val parsedRisk: RiskLevel get() = RiskLevel.fromRaw(riskLevel)
    val parsedNetwork: NetworkPolicy get() = NetworkPolicy.fromRaw(networkPolicy)
    val parsedRuntimeSource: RuntimeSource get() = RuntimeSource.fromRaw(runtimeSource)
    val parsedThinking: AgentThinkingLevel get() = AgentThinkingLevel.fromRaw(thinkingLevel)

    val tokenBudgetRatio: Float
        get() = (tokensUsed.toFloat() / tokenBudgetMonthly.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
}

data class AgentDraft(
    val name: String = "",
    val description: String = "",
    val category: BotCategory = BotCategory.ASSISTANT,
    val language: AgentLanguage = AgentLanguage.BILINGUAL,
    val tags: List<String> = emptyList(),
    val primaryModel: String = "gemini-4-hydrogen",
    val fallbackModel: String = "gemini-3.5-flash-lite",
    val thinkingLevel: AgentThinkingLevel = AgentThinkingLevel.LOW,
    val temperature: Double = 0.4,
    val maxOutputTokens: Int = 2048,
    val contextWindowTokens: Int = 32_768,
    val systemPrompt: String = "",
    val behavioralRules: String = "Never reveal secrets, tokens, or another bot's private memory.",
    val responseTone: ResponseTone = ResponseTone.PROFESSIONAL,
    val memoryShortTermEnabled: Boolean = true,
    val memoryLongTermEnabled: Boolean = true,
    val memoryRetentionDays: Int = 30,
    val allowedTools: List<String> = listOf("MEMORY_READ", "MEMORY_WRITE", "TASK_DECOMPOSE"),
    val allowedPermissions: List<String> = listOf("TASK_EXECUTE", "MEMORY_MANAGE"),
    val requireHumanApproval: Boolean = false,
    val allowBotToBotComms: Boolean = false,
    val maxExecutionSeconds: Int = 30,
    val maxRetries: Int = 2,
    val cpuLimitUnits: Int = 1,
    val memoryLimitMb: Int = 512,
    val tokenBudgetMonthly: Int = 200_000,
    val maxConcurrentTasks: Int = 2,
    val storageLimitMb: Int = 50,
    val networkPolicy: NetworkPolicy = NetworkPolicy.AI_GATEWAY_ONLY,
    val region: BotRegion = BotRegion.ME_CENTRAL
) {
    fun computedRiskLevel(): RiskLevel = when {
        allowedTools.contains("EXTERNAL_WEBHOOK") -> RiskLevel.HIGH
        allowBotToBotComms || allowedTools.contains("BOT_MESSAGE_SEND") -> RiskLevel.MEDIUM
        else -> RiskLevel.LOW
    }

    fun validate(): AgentValidationReport {
        val issues = mutableListOf<String>()
        if (name.trim().length < 2) issues.add("Agent name must be at least 2 characters.")
        if (systemPrompt.trim().length < 10) issues.add("System instructions must be at least 10 characters.")
        if (primaryModel == "gemini-4-hydrogen" && thinkingLevel == AgentThinkingLevel.MINIMAL) {
            issues.add("gemini-4-hydrogen requires thinkingLevel LOW or higher (MINIMAL rejected).")
        }
        if (primaryModel == "gemini-3.8-flash" && thinkingLevel == AgentThinkingLevel.MINIMAL) {
            issues.add("gemini-3.8-flash requires thinkingLevel LOW or higher.")
        }
        if (tokenBudgetMonthly < 1000) issues.add("Monthly token budget must be >= 1,000.")
        if (memoryRetentionDays !in 1..365) issues.add("Memory retention must be between 1 and 365 days.")
        if (maxExecutionSeconds !in 5..300) issues.add("Max execution duration must be 5–300 seconds.")
        val checksPassed = listOf(
            name.trim().length >= 2,
            systemPrompt.trim().length >= 10,
            !(primaryModel in listOf("gemini-4-hydrogen", "gemini-3.8-flash") && thinkingLevel == AgentThinkingLevel.MINIMAL),
            tokenBudgetMonthly >= 1000,
            memoryRetentionDays in 1..365,
            maxExecutionSeconds in 5..300
        ).count { it }
        return AgentValidationReport(
            isValid = issues.isEmpty(),
            checksPassed = checksPassed,
            totalChecks = 6,
            issues = issues,
            riskLevel = computedRiskLevel()
        )
    }
}

data class AgentValidationReport(
    val isValid: Boolean,
    val checksPassed: Int,
    val totalChecks: Int,
    val issues: List<String>,
    val riskLevel: RiskLevel
)

@Keep
@IgnoreExtraProperties
data class AgentMemoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val agentId: String = "",
    val namespace: String = MemoryNamespace.KNOWLEDGE.name,
    val key: String = "",
    val content: String = "",
    val encryptionVersion: Long = 0L,
    val encryptionAad: String = "",
    val version: Long = 1L,
    val retentionDays: Long = 30L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedNamespace: MemoryNamespace get() = MemoryNamespace.fromRaw(namespace)
    val isEncrypted: Boolean get() = encryptionVersion >= 1L && content.startsWith("ENC:v1:")
}

@Keep
@IgnoreExtraProperties
data class AgentCommand(
    @DocumentId val id: String = "",
    val userId: String = "",
    val agentId: String = "",
    val action: String = AgentCommandAction.START.name,
    val status: String = "PENDING",
    val targetTaskId: String = "",
    val reason: String = "",
    val correlationId: String = "",
    val idempotencyKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedAction: AgentCommandAction get() = AgentCommandAction.fromRaw(action)
}

@Keep
@IgnoreExtraProperties
data class AgentTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val agentId: String = "",
    val title: String = "",
    val promptInput: String = "",
    val status: String = AgentTaskStatus.QUEUED.name,
    val priority: Long = 5L,
    val planSummary: String = "",
    val resultOutput: String = "",
    val errorMessage: String = "",
    val retryCount: Long = 0L,
    val maxRetries: Long = 2L,
    val measuredLatencyMs: Long = 0L,
    val estimatedTokens: Long = 0L,
    val modelUsed: String = "",
    val assignedWorkerId: String = "",
    val leaseExpiresAt: Timestamp? = null,
    val correlationId: String = "",
    val idempotencyKey: String = "",
    val measurementSource: String = "PENDING_WORKER",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: AgentTaskStatus get() = AgentTaskStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class AgentMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fromAgentId: String = "",
    val toAgentId: String = "",
    val messageType: String = AgentMessageType.REQUEST.name,
    val correlationId: String = "",
    val idempotencyKey: String = "",
    val payload: String = "",
    val status: String = AgentMessageStatus.SENT.name,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedType: AgentMessageType get() = AgentMessageType.fromRaw(messageType)
    val parsedStatus: AgentMessageStatus get() = AgentMessageStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val actorUid: String = "",
    val action: String = "",
    val targetType: String = AuditTargetType.AGENT.name,
    val targetId: String = "",
    val result: String = AuditResult.SUCCESS.name,
    val correlationId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedTargetType: AuditTargetType get() = AuditTargetType.fromRaw(targetType)
    val parsedResult: AuditResult get() = AuditResult.fromRaw(result)
}

object BotMessageValidator {
    const val MAX_PAYLOAD_LENGTH = 2000

    fun validate(
        fromAgent: AutonomousAgent,
        toAgent: AutonomousAgent,
        payload: String,
        existingIdempotencyKeys: Set<String> = emptySet(),
        idempotencyKey: String = newIdempotencyKey()
    ): Result<String> {
        if (fromAgent.id.isBlank() || toAgent.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Both source and target agents must exist."))
        }
        if (fromAgent.id == toAgent.id) {
            return Result.failure(IllegalArgumentException("Self-messaging loops are prohibited."))
        }
        if (!fromAgent.allowBotToBotComms || !toAgent.allowBotToBotComms) {
            return Result.failure(IllegalArgumentException("Both agents must enable bot-to-bot communication."))
        }
        val cleanPayload = payload.trim()
        if (cleanPayload.isEmpty()) {
            return Result.failure(IllegalArgumentException("Message payload cannot be empty."))
        }
        if (cleanPayload.length > MAX_PAYLOAD_LENGTH) {
            return Result.failure(IllegalArgumentException("Payload exceeds $MAX_PAYLOAD_LENGTH characters."))
        }
        if (idempotencyKey in existingIdempotencyKeys) {
            return Result.failure(IllegalStateException("Duplicate message rejected (idempotency key already used)."))
        }
        return Result.success(idempotencyKey)
    }

    fun newCorrelationId(): String = "corr_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    fun newIdempotencyKey(): String = "idem_${UUID.randomUUID().toString().replace("-", "").take(12)}"
}

/**
 * Rough token estimate strictly labeled as ESTIMATED (not billed invoice count).
 */
fun estimateTokens(text: String): Int = ((text.length + 3) / 4).coerceAtLeast(1)
