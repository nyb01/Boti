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
    private val singleBotSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Fleet name in Arabic (2-5 words)"),
            "description" to Schema.string(description = "Concise Arabic description of the bot's purpose"),
            "category" to Schema.enumeration(
                values = BotCategory.entries.map { it.name },
                description = "Automation category"
            ),
            "prefix" to Schema.string(description = "Short uppercase ASCII prefix like CS-BOT (2-10 chars)"),
            "recommendedCount" to Schema.integer(description = "Recommended number of parametric bots (1000 to 5000000)"),
            "region" to Schema.enumeration(
                values = BotRegion.entries.map { it.name },
                description = "Preferred cloud region"
            ),
            "responseTone" to Schema.enumeration(
                values = ResponseTone.entries.map { it.name },
                description = "Bot tone style"
            ),
            "systemPrompt" to Schema.string(description = "Detailed Arabic system prompt defining responsible behavior"),
            "rateLimitPerMin" to Schema.integer(description = "Safe rate limit per minute (100 to 20000)"),
            "concurrency" to Schema.integer(description = "Concurrent worker threads (20 to 2000)"),
            "timeoutSeconds" to Schema.integer(description = "Timeout in seconds (5 to 60)"),
            "personaTags" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 concise Arabic tags"
            )
        )
    )

    private val batchBotsSchema = Schema.obj(
        properties = mapOf(
            "bots" to Schema.array(
                items = singleBotSchema,
                description = "List of distinct, specialized legitimate AI automation bot fleet blueprints"
            )
        )
    )

    private val systemInstructionContent = content {
        text(
            "أنت مهندس معماري لمنصة أتمتة سحابية مشروعة (مصنع البوتات). " +
                "صمّم مخططات بوتات ذكاء اصطناعي مفيدة ومسؤولة فقط (خدمة عملاء، اختبار حمل مصرح به، تحليل بيانات، مراقبة خدمات، مساعد ذكي، أتمتة عمليات). " +
                "لا تصمّم أبداً أي بوتات رسائل مزعجة أو هجمات أو حسابات وهمية."
        )
    }

    private fun jsonConfig(schema: Schema, level: ThinkingLevel, tokens: Int) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = tokens
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primarySingleModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = jsonConfig(singleBotSchema, ThinkingLevel.LOW, 4096),
            systemInstruction = systemInstructionContent
        )
    }

    private val fallbackSingleModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = jsonConfig(singleBotSchema, ThinkingLevel.MINIMAL, 4096),
            systemInstruction = systemInstructionContent
        )
    }

    private val primaryBatchModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = jsonConfig(batchBotsSchema, ThinkingLevel.LOW, 8192),
            systemInstruction = systemInstructionContent
        )
    }

    private val fallbackBatchModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = jsonConfig(batchBotsSchema, ThinkingLevel.MINIMAL, 8192),
            systemInstruction = systemInstructionContent
        )
    }

    private val primaryTestModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackTestModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun parseBlueprint(obj: JSONObject): AiFleetBlueprint {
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

        return AiFleetBlueprint(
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
    }

    suspend fun generateBlueprint(compiledPrompt: String): Result<AiFleetBlueprint> {
        return try {
            val cleanPrompt = compiledPrompt.trim()
            require(cleanPrompt.length >= 6) { "اكتب وصفاً واضحاً لا يقل عن 6 أحرف للبوت المطلوب." }

            val rawJson = runWithFallback(primarySingleModel, fallbackSingleModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(
                    "صمّم مخطط أسطول بوتات احترافي وفق القالب والتعليمات التالية:\n$cleanPrompt"
                ).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("أعاد النموذج استجابة فارغة. حاول مرة أخرى."))
            }
            Result.success(parseBlueprint(JSONObject(rawJson)))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI blueprint generation timed out", e)
            Result.failure(Exception("انتهت مهلة التوليد عبر Gemini. حاول مجدداً."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI blueprint generation failed", e)
            Result.failure(Exception(e.localizedMessage ?: "تعذر توليد المخطط عبر Gemini."))
        }
    }

    /**
     * Automatically generates 1..5 distinct specialized AI bot fleets from a single compiled custom prompt template.
     */
    suspend fun generateBotBatch(
        compiledPrompt: String,
        batchSize: Int,
        preferredCategory: BotCategory
    ): Result<List<AiFleetBlueprint>> {
        return try {
            val cleanPrompt = compiledPrompt.trim()
            require(cleanPrompt.length >= 6) { "اكتب وصفاً واضحاً لا يقل عن 6 أحرف." }
            val safeCount = batchSize.coerceIn(1, 5)

            val requestPrompt = buildString {
                appendLine("ولّد تلقائياً عدد $safeCount من أساطيل البوتات الذكية المختلفة والمتكاملة (لكل أسطول اسم، بادئة ASCII فريدة، وموجّه نظام متخصص).")
                appendLine("التصنيف المفضّل عند التناسب: ${preferredCategory.name} (${preferredCategory.arabicLabel}).")
                appendLine("القالب المخصّص والتعليمات:")
                appendLine(cleanPrompt)
            }

            val rawJson = runWithFallback(primaryBatchModel, fallbackBatchModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(requestPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("أعاد Gemini استجابة فارغة."))
            }

            val botsArray = JSONObject(rawJson).optJSONArray("bots")
                ?: return Result.failure(IllegalStateException("لم يتم العثور على قائمة بوتات في الاستجابة."))

            val results = buildList {
                for (i in 0 until botsArray.length()) {
                    val item = botsArray.optJSONObject(i) ?: continue
                    add(parseBlueprint(item))
                }
            }.take(safeCount)

            if (results.isEmpty()) {
                return Result.failure(IllegalStateException("لم يتم توليد أي بوت. عدّل القالب وحاول مرة أخرى."))
            }
            Result.success(results)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI batch generation timed out", e)
            Result.failure(Exception("انتهت مهلة التوليد التلقائي للدفعة. جرّب عدداً أقل أو أعد المحاولة."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI batch generation failed", e)
            Result.failure(Exception(e.localizedMessage ?: "تعذر توليد دفعة البوتات عبر Gemini."))
        }
    }

    /**
     * Live test simulator: streams a sample response from Gemini using a bot's generated systemPrompt.
     */
    suspend fun previewBotReply(
        systemPrompt: String,
        sampleUserMessage: String,
        onChunk: (String) -> Unit
    ): Result<String> {
        return try {
            val cleanMsg = sampleUserMessage.trim().ifBlank { "مرحباً، كيف يمكنك مساعدتي اليوم؟" }
            val prompt = buildString {
                appendLine("التعليمات (System Prompt):")
                appendLine(systemPrompt.trim().take(1500))
                appendLine()
                appendLine("رسالة المستخدم التجريبية:")
                appendLine(cleanMsg)
                appendLine()
                appendLine("أجب كالبوت مباشرة بإيجاز ووضوح.")
            }

            val fullText = runWithFallback(primaryTestModel, fallbackTestModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onChunk(buffer.toString())
                    }
                }
                buffer.toString()
            }

            if (fullText.isBlank()) {
                Result.failure(IllegalStateException("لم يرد البوت بأي نص."))
            } else {
                Result.success(fullText)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("انتهت مهلة اختبار الرد."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Bot preview test failed", e)
            Result.failure(Exception(e.localizedMessage ?: "تعذر اختبار رد البوت."))
        }
    }
}
