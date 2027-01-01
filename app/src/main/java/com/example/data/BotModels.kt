package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

enum class SubscriptionPlan(
    val arabicLabel: String,
    val englishLabel: String,
    val quota: Long,
    val maxConcurrency: Int,
    val monthlyLabel: String,
    val badgeLabel: String
) {
    FREE("المجانية", "Free", 50_000L, 10, "50K بوت • 5 وكلاء", "Free"),
    STARTER("الأساسية", "Starter", 250_000L, 100, "250K بوت • 25 وكيلاً", "Starter"),
    PRO("الاحترافية", "Pro", 5_000_000L, 1_000, "5M بوت • 100 وكيل", "Pro"),
    BUSINESS("الأعمال", "Business", 15_000_000L, 2_500, "15M بوت • 500 وكيل", "Business"),
    ENTERPRISE("المؤسسات", "Enterprise", 50_000_000L, 5_000, "50M بوت • مخصص", "Enterprise");

    companion object {
        fun fromRaw(raw: String?): SubscriptionPlan =
            entries.firstOrNull { it.name == raw } ?: FREE
    }
}

enum class BotStatus(val arabicLabel: String) {
    ACTIVE("نشط"),
    PAUSED("متوقف"),
    ARCHIVED("مؤرشف");

    companion object {
        fun fromRaw(raw: String?): BotStatus =
            entries.firstOrNull { it.name == raw } ?: PAUSED
    }
}

enum class BotCategory(val arabicLabel: String, val shortCode: String) {
    SUPPORT("خدمة العملاء", "CS"),
    QA_LOAD("اختبار الحمل والجودة", "QA"),
    ANALYTICS("تحليل البيانات", "AN"),
    MONITORING("المراقبة والتنبيهات", "MN"),
    ASSISTANT("مساعد ذكي", "AI"),
    WORKFLOW("أتمتة العمليات", "WF");

    companion object {
        fun fromRaw(raw: String?): BotCategory =
            entries.firstOrNull { it.name == raw } ?: SUPPORT
    }
}

enum class BotRegion(val arabicLabel: String, val code: String) {
    ME_CENTRAL("الشرق الأوسط (الدمام/دبي)", "me-central"),
    EU_WEST("أوروبا (لندن/فرانكفورت)", "eu-west"),
    US_EAST("أمريكا الشرقية", "us-east"),
    ASIA_SOUTH("آسيا الجنوبية", "asia-south");

    companion object {
        fun fromRaw(raw: String?): BotRegion =
            entries.firstOrNull { it.name == raw } ?: ME_CENTRAL
    }
}

enum class ResponseTone(val arabicLabel: String) {
    PROFESSIONAL("احترافي"),
    FRIENDLY("ودود"),
    CONCISE("مختصر"),
    TECHNICAL("تقني");

    companion object {
        fun fromRaw(raw: String?): ResponseTone =
            entries.firstOrNull { it.name == raw } ?: PROFESSIONAL
    }
}

enum class LogAction(val arabicLabel: String) {
    CREATED("إنشاء"),
    ACTIVATED("تفعيل"),
    PAUSED("إيقاف"),
    UPDATED("تعديل"),
    ARCHIVED("أرشفة"),
    EXPORTED("تصدير"),
    AI_GENERATED("توليد ذكي");

    companion object {
        fun fromRaw(raw: String?): LogAction =
            entries.firstOrNull { it.name == raw } ?: UPDATED
    }
}

@Keep
@IgnoreExtraProperties
data class SubscriberProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val plan: String = SubscriptionPlan.FREE.name,
    val monthlyBotQuota: Long = SubscriptionPlan.FREE.quota,
    val totalBotsGenerated: Long = 0L,
    val defaultRegion: String = BotRegion.ME_CENTRAL.name,
    val preferredTheme: String = AppThemeMode.DARK.name,
    val preferredLanguage: String = AppLanguage.AR.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedPlan: SubscriptionPlan get() = SubscriptionPlan.fromRaw(plan)
    val parsedRegion: BotRegion get() = BotRegion.fromRaw(defaultRegion)
    val parsedTheme: AppThemeMode get() = AppThemeMode.fromRaw(preferredTheme)
    val parsedLanguage: AppLanguage get() = AppLanguage.fromRaw(preferredLanguage)
}

@Keep
@IgnoreExtraProperties
data class BotFleet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = BotCategory.SUPPORT.name,
    val prefix: String = "BOT",
    val targetCount: Long = 100_000L,
    val status: String = BotStatus.PAUSED.name,
    val region: String = BotRegion.ME_CENTRAL.name,
    val responseTone: String = ResponseTone.PROFESSIONAL.name,
    val systemPrompt: String = "",
    val rateLimitPerMin: Long = 1_200L,
    val concurrency: Long = 100L,
    val timeoutSeconds: Long = 15L,
    val seed: Long = 42_000L,
    val successRate: Double = 0.0,
    val avgLatencyMs: Long = 0L,
    val tasksCompleted: Long = 0L,
    val errorCount: Long = 0L,
    val personaTags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: BotStatus get() = BotStatus.fromRaw(status)
    val parsedCategory: BotCategory get() = BotCategory.fromRaw(category)
    val parsedRegion: BotRegion get() = BotRegion.fromRaw(region)
    val parsedTone: ResponseTone get() = ResponseTone.fromRaw(responseTone)
}

@Keep
@IgnoreExtraProperties
data class PromptTemplate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = BotCategory.SUPPORT.name,
    val templateBody: String = "",
    val variables: List<String> = emptyList(),
    val defaultBatchSize: Long = 3L,
    val usageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCategory: BotCategory get() = BotCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class FleetLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fleetId: String = "",
    val fleetName: String = "",
    val action: String = LogAction.CREATED.name,
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedAction: LogAction get() = LogAction.fromRaw(action)
}

data class PromptTemplateDraft(
    val title: String,
    val category: BotCategory,
    val templateBody: String,
    val defaultBatchSize: Int = 3
) {
    val extractedVariables: List<String>
        get() = PromptTemplateEngine.extractVariables(templateBody)
}

object PromptTemplateEngine {
    private val VARIABLE_REGEX = Regex("\\{\\{\\s*([a-zA-Z0-9_\\u0600-\\u06FF]+)\\s*\\}\\}")

    fun extractVariables(templateBody: String): List<String> =
        VARIABLE_REGEX.findAll(templateBody)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)
            .toList()

    fun interpolate(templateBody: String, values: Map<String, String>): String {
        return VARIABLE_REGEX.replace(templateBody) { match ->
            val key = match.groupValues[1].trim()
            val replacement = values[key]?.trim()
            if (replacement.isNullOrEmpty()) match.value else replacement
        }
    }

    fun defaultVariableLabel(key: String): String = when (key.lowercase(Locale.US)) {
        "role" -> "الدور الوظيفي (role)"
        "industry" -> "المجال / القطاع (industry)"
        "tone" -> "الأسلوب والنبرة (tone)"
        "language" -> "اللغة (language)"
        "constraints" -> "الضوابط والقيود (constraints)"
        "goal" -> "الهدف الرئيسي (goal)"
        "audience" -> "الجمهور المستهدف (audience)"
        "sla" -> "زمن الاستجابة SLA (sla)"
        else -> key
    }

    val starterTemplates: List<PromptTemplateDraft> = listOf(
        PromptTemplateDraft(
            title = "منظومة دعم عملاء متكاملة",
            category = BotCategory.SUPPORT,
            templateBody = "صمّم بوتات خدمة عملاء لقطاع {{industry}} بدور {{role}} تخاطب {{audience}} بنبرة {{tone}} باللغة {{language}}. التزم بالضوابط: {{constraints}}.",
            defaultBatchSize = 3
        ),
        PromptTemplateDraft(
            title = "فريق اختبار حمل وجودة API",
            category = BotCategory.QA_LOAD,
            templateBody = "أنشئ أساطيل اختبار أداء وجودة مصرح بها لمنظومة {{industry}} تركز على {{goal}} مع زمن استجابة مستهدف {{sla}} ونبرة تقارير {{tone}}.",
            defaultBatchSize = 3
        ),
        PromptTemplateDraft(
            title = "مساعدو أتمتة وتحليل الأعمال",
            category = BotCategory.WORKFLOW,
            templateBody = "ولّد بوتات أتمتة وتحليل ذكية لفريق {{industry}} تؤدي دور {{role}} لتحقيق {{goal}} باللغة {{language}} مع الالتزام بـ {{constraints}}.",
            defaultBatchSize = 2
        ),
        PromptTemplateDraft(
            title = "حراس مراقبة التوافر السحابي",
            category = BotCategory.MONITORING,
            templateBody = "صمّم بوتات مراقبة وتنبيه استباقية لبيئة {{industry}} تتابع {{goal}} ضمن اتفاقية {{sla}} وترسل ملخصات بنبرة {{tone}}.",
            defaultBatchSize = 2
        )
    )
}

data class GeneratedBotInstance(
    val index: Long,
    val botId: String,
    val nodeCluster: String,
    val roleVariant: String,
    val regionCode: String,
    val toneLabel: String,
    val status: BotStatus,
    val configHash: String
) {
    fun toJsonConfig(fleet: BotFleet): String {
        return JSONObject().apply {
            put("bot_id", botId)
            put("fleet_name", fleet.name)
            put("index", index)
            put("of_total", fleet.targetCount)
            put("status", status.name)
            put("category", fleet.category)
            put("region", regionCode)
            put("cluster", nodeCluster)
            put("role_variant", roleVariant)
            put("tone", fleet.responseTone)
            put("rate_limit_per_min", fleet.rateLimitPerMin)
            put("timeout_seconds", fleet.timeoutSeconds)
            put("config_hash", configHash)
            put("blueprint_only", true)
            put("tags", JSONArray(fleet.personaTags))
            put("system_prompt", fleet.systemPrompt)
        }.toString(2)
    }
}

data class AiFleetBlueprint(
    val name: String,
    val description: String,
    val category: BotCategory,
    val prefix: String,
    val recommendedCount: Long,
    val region: BotRegion,
    val responseTone: ResponseTone,
    val systemPrompt: String,
    val rateLimitPerMin: Long,
    val concurrency: Long,
    val timeoutSeconds: Long,
    val personaTags: List<String>
) {
    fun toFleetDraft(status: BotStatus = BotStatus.PAUSED): FleetDraft = FleetDraft(
        name = name,
        description = description,
        category = category,
        prefix = prefix,
        targetCount = recommendedCount,
        status = status,
        region = region,
        responseTone = responseTone,
        systemPrompt = systemPrompt,
        rateLimitPerMin = rateLimitPerMin,
        concurrency = concurrency,
        timeoutSeconds = timeoutSeconds,
        personaTags = personaTags,
        fromAi = true
    )
}

object BotGeneratorEngine {
    private val roleVariantsByCategory = mapOf(
        BotCategory.SUPPORT to listOf("مستقبل تذاكر", "متابع شحنات", "حل مشكلات دفع", "دعم ما بعد البيع", "موجّه عملاء VIP"),
        BotCategory.QA_LOAD to listOf("محاكي ذروة API", "فاحص زمن استجابة", "مدقق تزامن", "اختبار تحمل قاعدة بيانات", "فاحص استرداد"),
        BotCategory.ANALYTICS to listOf("مصنّف تقارير", "مراقب مؤشرات KPI", "مستخرج أنماط", "مجمّع مقاييس يومية", "كاشف شذوذ"),
        BotCategory.MONITORING to listOf("حارس توافر الخدمة", "راصد أخطاء 5xx", "مراقب شهادات SSL", "متتبع طوابير", "منبّه أعطال"),
        BotCategory.ASSISTANT to listOf("ملخص مستندات", "مساعد جدولة", "مترجم سياقي", "باحث معرفة داخلية", "مساعد بريد"),
        BotCategory.WORKFLOW to listOf("مزامن طلبات", "منسّق إشعارات", "مدقق نماذج", "موزّع مهام", "مؤرشف سجلات")
    )

    private fun mixHash(seed: Long, index: Long): Long {
        var h = seed xor (index * -0x61C8864680B583EBL)
        h = (h xor (h ushr 30)) * -0x40A7B892E31B1A47L
        h = (h xor (h ushr 27)) * -0x6B2FB644ECCEEE15L
        return abs(h xor (h ushr 31))
    }

    fun generateInstance(fleet: BotFleet, oneBasedIndex: Long): GeneratedBotInstance {
        val safeIndex = oneBasedIndex.coerceIn(1L, fleet.targetCount.coerceAtLeast(1L))
        val h = mixHash(fleet.seed, safeIndex)
        val digits = fleet.targetCount.toString().length.coerceAtLeast(4)
        val padded = safeIndex.toString().padStart(digits, '0')
        val shard = ((h % 96L) + 1L).toString().padStart(2, '0')
        val variants = roleVariantsByCategory[fleet.parsedCategory].orEmpty().ifEmpty { listOf("عقدة معالجة قياسية") }
        val role = variants[(h % variants.size).toInt()]
        val hexHash = java.lang.Long.toHexString(h).take(10).uppercase(Locale.US)

        return GeneratedBotInstance(
            index = safeIndex,
            botId = "${fleet.prefix}-$padded",
            nodeCluster = "${fleet.parsedRegion.code}-node-$shard",
            roleVariant = role,
            regionCode = fleet.parsedRegion.code,
            toneLabel = fleet.parsedTone.arabicLabel,
            status = fleet.parsedStatus,
            configHash = hexHash
        )
    }

    fun exportSampleJson(fleet: BotFleet, sampleCount: Int = 5): String {
        val array = JSONArray()
        val count = minOf(sampleCount.toLong(), fleet.targetCount).toInt()
        for (i in 1..count) {
            array.put(JSONObject(generateInstance(fleet, i.toLong()).toJsonConfig(fleet)))
        }
        return JSONObject().apply {
            put("fleet_name", fleet.name)
            put("prefix", fleet.prefix)
            put("total_bots_represented", fleet.targetCount)
            put("seed", fleet.seed)
            put("region", fleet.region)
            put("status", fleet.status)
            put("blueprint_only", true)
            put("sample_exported", count)
            put("bots", array)
        }.toString(2)
    }

    fun formatCompactCount(count: Long): String {
        return when {
            count >= 1_000_000L -> {
                val m = count / 1_000_000.0
                if (m % 1.0 == 0.0) "${m.toLong()}M" else String.format(Locale.US, "%.1fM", m)
            }
            count >= 1_000L -> {
                val k = count / 1_000.0
                if (k % 1.0 == 0.0) "${k.toLong()}K" else String.format(Locale.US, "%.1fK", k)
            }
            else -> count.toString()
        }
    }

    fun formatFullNumber(count: Long): String =
        NumberFormat.getNumberInstance(Locale.US).format(count)

    /**
     * Builds telemetry series strictly from REAL measured agent task latencies.
     * Never synthesizes fake sine waves or random noise.
     */
    fun buildMeasuredLatencySeries(tasks: List<AgentTask>): List<Float> =
        tasks.filter { it.measuredLatencyMs > 0L && it.measurementSource == "MEASURED_CLIENT_AI" }
            .sortedBy { it.createdAt?.seconds ?: 0L }
            .takeLast(16)
            .map { it.measuredLatencyMs.toFloat() }
}
