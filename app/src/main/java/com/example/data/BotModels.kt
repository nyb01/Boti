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
    val quota: Long,
    val maxConcurrency: Int,
    val monthlyLabel: String,
    val badgeLabel: String
) {
    STARTER("الباقة الأساسية", 250_000L, 100, "مجانية للتجربة", "Starter"),
    PRO("الباقة الاحترافية", 5_000_000L, 1_000, "حتى 5 ملايين بوت", "Pro"),
    ENTERPRISE("باقة المؤسسات", 50_000_000L, 5_000, "حتى 50 مليون بوت", "Enterprise");

    companion object {
        fun fromRaw(raw: String?): SubscriptionPlan =
            entries.firstOrNull { it.name == raw } ?: PRO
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
    val plan: String = SubscriptionPlan.PRO.name,
    val monthlyBotQuota: Long = SubscriptionPlan.PRO.quota,
    val totalBotsGenerated: Long = 0L,
    val defaultRegion: String = BotRegion.ME_CENTRAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedPlan: SubscriptionPlan get() = SubscriptionPlan.fromRaw(plan)
    val parsedRegion: BotRegion get() = BotRegion.fromRaw(defaultRegion)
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
    val status: String = BotStatus.ACTIVE.name,
    val region: String = BotRegion.ME_CENTRAL.name,
    val responseTone: String = ResponseTone.PROFESSIONAL.name,
    val systemPrompt: String = "",
    val rateLimitPerMin: Long = 1_200L,
    val concurrency: Long = 100L,
    val timeoutSeconds: Long = 15L,
    val seed: Long = 42_000L,
    val successRate: Double = 99.2,
    val avgLatencyMs: Long = 148L,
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

/**
 * Deterministic representation of a single generated bot inside a fleet of up to 50,000,000 bots.
 * Generated on demand in O(1) time without exhausting device RAM or storage.
 */
data class GeneratedBotInstance(
    val index: Long,
    val botId: String,
    val nodeCluster: String,
    val roleVariant: String,
    val regionCode: String,
    val toneLabel: String,
    val latencyMs: Int,
    val successRate: Double,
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
            put("latency_ms", latencyMs)
            put("success_rate", successRate)
            put("config_hash", configHash)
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
)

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
        val latencyJitter = ((h / 17L) % 65L).toInt() - 25
        val latency = (fleet.avgLatencyMs.toInt() + latencyJitter).coerceIn(18, 4500)
        val rateJitter = (((h / 31L) % 15L) - 7L) / 10.0
        val rate = ((fleet.successRate + rateJitter).coerceIn(85.0, 99.99) * 100).toInt() / 100.0
        val hexHash = java.lang.Long.toHexString(h).take(10).uppercase(Locale.US)

        return GeneratedBotInstance(
            index = safeIndex,
            botId = "${fleet.prefix}-$padded",
            nodeCluster = "${fleet.parsedRegion.code}-node-$shard",
            roleVariant = role,
            regionCode = fleet.parsedRegion.code,
            toneLabel = fleet.parsedTone.arabicLabel,
            latencyMs = latency,
            successRate = rate,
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

    fun buildPerformanceSeries(fleets: List<BotFleet>, points: Int = 12): List<Float> {
        val activeWeight = fleets
            .filter { it.parsedStatus == BotStatus.ACTIVE }
            .sumOf { (it.rateLimitPerMin.coerceAtLeast(10L)).toDouble() }
            .coerceAtLeast(120.0)
        val totalSeed = fleets.fold(1337L) { acc, f -> acc xor f.seed }
        return List(points) { i ->
            val phase = i.toDouble() / points.toDouble() * Math.PI * 2.0
            val wave = 0.65 + 0.22 * kotlin.math.sin(phase) + 0.13 * kotlin.math.cos(phase * 2.0)
            val noise = ((mixHash(totalSeed, i.toLong() + 1L) % 18L) - 9L) / 100.0
            ((activeWeight * (wave + noise)).coerceAtLeast(25.0)).toFloat()
        }
    }
}
