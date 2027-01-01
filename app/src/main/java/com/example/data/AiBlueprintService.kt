package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiBlueprintService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class AiBlueprintService {
    private val blueprintSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Arabic fleet name (2-5 words)"),
            "description" to Schema.string(description = "Short Arabic description of the legitimate automation goal"),
            "category" to Schema.enumeration(
                values = BotCategory.entries.map { it.name },
                description = "Automation category"
            ),
            "prefix" to Schema.string(description = "Short uppercase ASCII prefix like CS-BOT or QA-API (2-10 chars)"),
            "recommendedCount" to Schema.integer(description = "Recommended number of parametric bots between 1000 and 5000000"),
            "region" to Schema.enumeration(
                values = BotRegion.entries.map { it.name },
                description = "Preferred cloud region"
            ),
            "responseTone" to Schema.enumeration(
                values = ResponseTone.entries.map { it.name },
                description = "Bot tone style"
            ),
            "systemPrompt" to Schema.string(description = "Detailed Arabic system prompt defining responsible behavior and output quality"),
            "rateLimitPerMin" to Schema.integer(description = "Safe rate limit per minute between 100 and 20000"),
            "concurrency" to Schema.integer(description = "Concurrent worker threads between 20 and 2000"),
            "timeoutSeconds" to Schema.integer(description = "Request timeout in seconds between 5 and 60"),
            "personaTags" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 concise Arabic tags"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = blueprintSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val systemInstructionContent = content {
        text(
            "أنت مهندس معماري لمنصة أتمتة سحابية مشروعة (مصنع البوتات). " +
                "صمم مخططات بوتات مفيدة ومسؤولة فقط (خدمة عملاء، اختبار حمل مصرح به، تحليل بيانات، مراقبة خدمات، مساعد ذكي، أتمتة أعمال). " +
                "لا تصمم أبداً أي بوتات رسائل مزعجة أو هجمات أو حسابات وهمية. أجب دائماً بصيغة JSON المطابقة للمخطط فقط."
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemInstructionContent
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemInstructionContent
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateBlueprint(userGoalArabic: String): Result<AiFleetBlueprint> {
        return try {
            val cleanGoal = userGoalArabic.trim()
            require(cleanGoal.length >= 6) { "اكتب وصفاً واضحاً لا يقل عن 6 أحرف للبوت المطلوب." }

            val prompt = "صمم مخطط أسطول بوتات احترافي للهدف التالي:\n$cleanGoal"
            val rawJson = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("أعاد النموذج استجابة فارغة. حاول مرة أخرى."))
            }

            val obj = JSONObject(rawJson)
            val tagsArray = obj.optJSONArray("personaTags")
            val tags = buildList {
                if (tagsArray != null) {
                    for (i in 0 until minOf(tagsArray.length(), 6)) {
                        val t = tagsArray.optString(i).trim()
                        if (t.isNotEmpty()) add(t)
                    }
                }
            }.ifEmpty { listOf("أتمتة", "ذكي") }

            val cleanPrefix = obj.optString("prefix", "BOT-AI")
                .uppercase()
                .replace(Regex("[^A-Z0-9\\-]"), "")
                .take(12)
                .ifBlank { "BOT-AI" }

            Result.success(
                AiFleetBlueprint(
                    name = obj.optString("name", "أسطول بوتات ذكي").trim().take(80),
                    description = obj.optString("description", "").trim().take(400),
                    category = BotCategory.fromRaw(obj.optString("category")),
                    prefix = cleanPrefix,
                    recommendedCount = obj.optLong("recommendedCount", 500_000L).coerceIn(100L, 10_000_000L),
                    region = BotRegion.fromRaw(obj.optString("region")),
                    responseTone = ResponseTone.fromRaw(obj.optString("responseTone")),
                    systemPrompt = obj.optString("systemPrompt", "").trim().take(1500),
                    rateLimitPerMin = obj.optLong("rateLimitPerMin", 1_500L).coerceIn(50L, 50_000L),
                    concurrency = obj.optLong("concurrency", 150L).coerceIn(10L, 5_000L),
                    timeoutSeconds = obj.optLong("timeoutSeconds", 15L).coerceIn(3L, 120L),
                    personaTags = tags
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI blueprint generation timed out", e)
            Result.failure(Exception("انتهت مهلة التوليد بالذكاء الاصطناعي. حاول مجدداً."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI blueprint generation failed", e)
            Result.failure(Exception(e.localizedMessage ?: "تعذر توليد المخطط بالذكاء الاصطناعي."))
        }
    }
}
