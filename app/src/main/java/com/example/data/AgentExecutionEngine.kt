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

private const val AGENT_TAG = "AgentExecutionEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_CODES = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_CODES = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class AgentExecutionResult(
    val planSummary: String,
    val resultOutput: String,
    val suggestedMemoryKey: String,
    val suggestedMemoryValue: String,
    val validationPassed: Boolean,
    val measuredLatencyMs: Long,
    val estimatedTokens: Int,
    val modelUsed: String
)

/**
 * Autonomous agent execution engine backed by Firebase AI Logic (`Firebase.ai`) + App Check.
 * Runs each agent strictly with its own isolated instructions and isolated memory namespace.
 */
class AgentExecutionEngine {

    private val executionSchema = Schema.obj(
        properties = mapOf(
            "planSummary" to Schema.string(description = "Concise numbered plan showing how the agent decomposes the task"),
            "resultOutput" to Schema.string(description = "Complete, helpful final response strictly following the agent instructions"),
            "validationPassed" to Schema.boolean(description = "Whether the output satisfies behavioral rules and user goal"),
            "suggestedMemoryKey" to Schema.string(description = "Optional short snake_case key to remember in isolated memory, or empty"),
            "suggestedMemoryValue" to Schema.string(description = "Optional concise fact to persist in isolated memory, or empty")
        )
    )

    private fun buildModel(modelName: String, level: ThinkingLevel, maxTokens: Int): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = executionSchema
                maxOutputTokens = maxTokens.coerceIn(512, 8192)
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content {
                text(
                    "You are an isolated autonomous execution runtime inside Boti. " +
                        "Decompose the task, reason safely, respect behavioral rules, never fabricate external API execution, " +
                        "and never reveal secrets or another agent's memory."
                )
            }
        )

    private val primaryHydrogen by lazy {
        buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, 4096)
    }

    private val fallbackFlashLite by lazy {
        buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, 4096)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_CODES.containsMatchIn(msg)) return false
            return TRANSIENT_CODES.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun executeWithFailover(
        prompt: String
    ): Pair<String, String> {
        try {
            val text = withTimeout(PRIMARY_TIMEOUT_MS) {
                streamToString(primaryHydrogen, prompt)
            }
            return text to "gemini-4-hydrogen"
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AGENT_TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(AGENT_TAG, "Primary model hit transient error; failing over")
        }

        val fallbackText = withTimeout(FALLBACK_TIMEOUT_MS) {
            streamToString(fallbackFlashLite, prompt)
        }
        return fallbackText to "gemini-3.5-flash-lite"
    }

    private suspend fun streamToString(model: GenerativeModel, prompt: String): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) buffer.append(delta)
        }
        return buffer.toString()
    }

    /**
     * Executes a single task for an isolated AutonomousAgent using ONLY that agent's private memory.
     */
    suspend fun executeTask(
        agent: AutonomousAgent,
        taskPrompt: String,
        isolatedMemories: List<AgentMemoryEntry>
    ): Result<AgentExecutionResult> {
        val cleanPrompt = taskPrompt.trim()
        if (cleanPrompt.length < 2) {
            return Result.failure(IllegalArgumentException("Task prompt must be at least 2 characters."))
        }
        if (agent.tokensUsed >= agent.tokenBudgetMonthly) {
            return Result.failure(IllegalStateException("Monthly token budget exhausted for agent '${agent.name}'."))
        }

        val memoryBlock = if (agent.memoryShortTermEnabled || agent.memoryLongTermEnabled) {
            val filtered = isolatedMemories
                .filter { it.agentId == agent.id }
                .take(12)
            if (filtered.isEmpty()) "(none)"
            else filtered.joinToString("\n") { "- [${it.namespace}] ${it.key}: ${it.content.take(280)}" }
        } else {
            "(memory disabled for this agent)"
        }

        val compiledInput = buildString {
            appendLine("=== AGENT IDENTITY ===")
            appendLine("Name: ${agent.name} | Category: ${agent.category} | Language: ${agent.language} | Tone: ${agent.responseTone}")
            appendLine("System Instructions: ${agent.systemPrompt}")
            appendLine("Behavioral Rules: ${agent.behavioralRules}")
            appendLine("Allowed Tools: ${agent.allowedTools.joinToString(", ")}")
            appendLine()
            appendLine("=== ISOLATED AGENT MEMORY (agentId=${agent.id}) ===")
            appendLine(memoryBlock)
            appendLine()
            appendLine("=== TASK INPUT ===")
            appendLine(cleanPrompt.take(3500))
        }

        val startMs = System.currentTimeMillis()
        return try {
            val (rawJson, modelUsed) = executeWithFailover(compiledInput)
            val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Model returned empty response."))
            }
            val json = JSONObject(rawJson)
            val plan = json.optString("planSummary", "").trim().take(2000)
            val output = json.optString("resultOutput", "").trim().take(8000)
            val memKey = json.optString("suggestedMemoryKey", "").trim().take(80)
            val memVal = json.optString("suggestedMemoryValue", "").trim().take(1000)
            val valid = json.optBoolean("validationPassed", output.isNotBlank())
            val estTokens = estimateTokens(compiledInput) + estimateTokens(rawJson)

            if (output.isBlank()) {
                return Result.failure(IllegalStateException("Execution returned empty result output."))
            }

            Result.success(
                AgentExecutionResult(
                    planSummary = plan,
                    resultOutput = output,
                    suggestedMemoryKey = if (agent.memoryLongTermEnabled) memKey else "",
                    suggestedMemoryValue = if (agent.memoryLongTermEnabled) memVal else "",
                    validationPassed = valid,
                    measuredLatencyMs = latencyMs,
                    estimatedTokens = estTokens,
                    modelUsed = modelUsed
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(AGENT_TAG, "Agent execution timed out for agentId=${agent.id}", e)
            Result.failure(Exception("Execution timed out after retry budget. Retry when network is stable."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AGENT_TAG, "Agent execution failed for agentId=${agent.id}", e)
            Result.failure(Exception(e.localizedMessage ?: "Agent execution failed."))
        }
    }
}
