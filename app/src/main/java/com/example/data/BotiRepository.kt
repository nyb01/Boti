package com.example.data

import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

class BotiRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Google sign-in is required before accessing workspace data.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Authenticated session changed; operation aborted.")
        }
        return uid
    }

    /**
     * Reads RBAC role strictly from signed Firebase Auth ID token custom claims.
     * Never trusts client-writable Firestore documents for admin/developer elevation.
     */
    suspend fun resolveServerVerifiedRole(): PlatformRole {
        return try {
            val user = auth.currentUser ?: return PlatformRole.USER
            val token = user.getIdToken(false).await()
            val claim = token.claims["role"] as? String
            PlatformRole.fromClaim(claim)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PlatformRole.USER
        }
    }

    private fun <T> observeList(
        uid: String,
        path: String,
        query: Query,
        clazz: Class<T>,
        sort: (List<T>) -> List<T> = { it }
    ): Flow<List<T>> = flow {
        requireUserId(uid)
        emitAll(
            query.snapshots()
                .map { snap ->
                    sort(
                        snap.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAgents(userId: String): Flow<List<AutonomousAgent>> = observeList(
        uid = userId,
        path = "users/$userId/agents",
        query = db.collection("users").document(userId).collection("agents"),
        clazz = AutonomousAgent::class.java,
        sort = { list -> list.sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L } }
    )

    fun observeAgentMemory(userId: String, agentId: String): Flow<List<AgentMemoryEntry>> = observeList(
        uid = userId,
        path = "users/$userId/agents/$agentId/memory",
        query = db.collection("users").document(userId).collection("agents").document(agentId).collection("memory"),
        clazz = AgentMemoryEntry::class.java,
        sort = { list -> list.sortedByDescending { it.updatedAt?.seconds ?: 0L } }
    )

    fun observeAgentTasks(userId: String, agentId: String): Flow<List<AgentTask>> = observeList(
        uid = userId,
        path = "users/$userId/agents/$agentId/tasks",
        query = db.collection("users").document(userId).collection("agents").document(agentId).collection("tasks")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40),
        clazz = AgentTask::class.java
    )

    fun observeAgentMessages(userId: String, agentId: String): Flow<List<AgentMessage>> = observeList(
        uid = userId,
        path = "users/$userId/agents/$agentId/messages",
        query = db.collection("users").document(userId).collection("agents").document(agentId).collection("messages")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40),
        clazz = AgentMessage::class.java
    )

    fun observeAuditLogs(userId: String): Flow<List<AuditLog>> = observeList(
        uid = userId,
        path = "users/$userId/auditLogs",
        query = db.collection("users").document(userId).collection("auditLogs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(60),
        clazz = AuditLog::class.java
    )

    suspend fun updatePreferences(
        userId: String,
        themeMode: AppThemeMode,
        language: AppLanguage,
        defaultRegion: BotRegion
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).update(
                mapOf(
                    "preferredTheme" to themeMode.name,
                    "preferredLanguage" to language.name,
                    "defaultRegion" to defaultRegion.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(
                uid, "PREFERENCES_UPDATED", AuditTargetType.ACCOUNT, uid, AuditResult.SUCCESS,
                "Updated appearance=${themeMode.name}, language=${language.name}, region=${defaultRegion.name}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createAgent(userId: String, draft: AgentDraft): Result<String> {
        var docPath = "users/$userId/agents"
        return try {
            val uid = requireUserId(userId)
            val validation = draft.validate()
            require(validation.isValid) { validation.issues.joinToString(" ") }

            val docRef = db.collection("users").document(uid).collection("agents").document()
            docPath = docRef.path
            val cleanTags = draft.tags.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(10)

            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to draft.name.trim().take(80),
                    "description" to draft.description.trim().take(500),
                    "category" to draft.category.name,
                    "language" to draft.language.name,
                    "tags" to cleanTags,
                    "modelProvider" to AgentModelProvider.FIREBASE_GEMINI.name,
                    "primaryModel" to draft.primaryModel.trim().take(64),
                    "fallbackModel" to draft.fallbackModel.trim().take(64),
                    "thinkingLevel" to draft.thinkingLevel.name,
                    "temperature" to draft.temperature.coerceIn(0.0, 2.0),
                    "maxOutputTokens" to draft.maxOutputTokens.coerceIn(128, 8192).toLong(),
                    "contextWindowTokens" to draft.contextWindowTokens.coerceIn(1024, 1_048_576).toLong(),
                    "systemPrompt" to draft.systemPrompt.trim().take(2500),
                    "behavioralRules" to draft.behavioralRules.trim().take(1500),
                    "responseTone" to draft.responseTone.name,
                    "memoryShortTermEnabled" to draft.memoryShortTermEnabled,
                    "memoryLongTermEnabled" to draft.memoryLongTermEnabled,
                    "memoryRetentionDays" to draft.memoryRetentionDays.coerceIn(1, 365).toLong(),
                    "allowedTools" to draft.allowedTools.take(12),
                    "allowedPermissions" to draft.allowedPermissions.take(16),
                    "requireHumanApproval" to draft.requireHumanApproval,
                    "allowBotToBotComms" to draft.allowBotToBotComms,
                    "maxExecutionSeconds" to draft.maxExecutionSeconds.coerceIn(5, 300).toLong(),
                    "maxRetries" to draft.maxRetries.coerceIn(0, 5).toLong(),
                    "cpuLimitUnits" to draft.cpuLimitUnits.coerceIn(1, 16).toLong(),
                    "memoryLimitMb" to draft.memoryLimitMb.coerceIn(128, 8192).toLong(),
                    "tokenBudgetMonthly" to draft.tokenBudgetMonthly.coerceIn(1000, 10_000_000).toLong(),
                    "maxConcurrentTasks" to draft.maxConcurrentTasks.coerceIn(1, 10).toLong(),
                    "storageLimitMb" to draft.storageLimitMb.coerceIn(10, 1024).toLong(),
                    "networkPolicy" to draft.networkPolicy.name,
                    "riskLevel" to validation.riskLevel.name,
                    "lifecycleState" to AgentLifecycleState.READY.name,
                    "runtimeSource" to RuntimeSource.CLIENT_AI_LOGIC.name,
                    "runtimeVersion" to "2.0.0",
                    "region" to draft.region.name,
                    "tasksCompleted" to 0L,
                    "failedTasks" to 0L,
                    "tokensUsed" to 0L,
                    "lastLatencyMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            appendAuditLog(
                uid, "AGENT_PROVISIONED", AuditTargetType.AGENT, docRef.id, AuditResult.SUCCESS,
                "Provisioned independent agent '${draft.name.trim().take(48)}' in READY state (risk=${validation.riskLevel.name})"
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun transitionAgentLifecycle(
        userId: String,
        agent: AutonomousAgent,
        targetState: AgentLifecycleState
    ): Result<Unit> {
        val path = "users/$userId/agents/${agent.id}"
        return try {
            val uid = requireUserId(userId)
            val current = agent.parsedLifecycle
            if (!current.canTransitionTo(targetState)) {
                appendAuditLog(
                    uid, "LIFECYCLE_DENIED", AuditTargetType.AGENT, agent.id, AuditResult.DENIED,
                    "Blocked invalid lifecycle jump $current -> $targetState"
                )
                return Result.failure(IllegalStateException("Invalid lifecycle transition: ${current.name} -> ${targetState.name}"))
            }

            db.collection("users").document(uid).collection("agents").document(agent.id)
                .update(
                    mapOf(
                        "lifecycleState" to targetState.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            appendAuditLog(
                uid, "LIFECYCLE_CHANGED", AuditTargetType.AGENT, agent.id, AuditResult.SUCCESS,
                "Agent '${agent.name.take(40)}' moved $current -> $targetState"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAgent(userId: String, agent: AutonomousAgent): Result<Unit> {
        val path = "users/$userId/agents/${agent.id}"
        return try {
            val uid = requireUserId(userId)
            val agentRef = db.collection("users").document(uid).collection("agents").document(agent.id)
            listOf("memory", "tasks", "messages").forEach { sub ->
                val docs = agentRef.collection(sub).get().await()
                for (doc in docs.documents) doc.reference.delete().await()
            }
            agentRef.delete().await()
            appendAuditLog(
                uid, "AGENT_DELETED", AuditTargetType.AGENT, agent.id, AuditResult.SUCCESS,
                "Deleted agent '${agent.name.take(40)}' and its isolated subcollections"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addMemoryEntry(
        userId: String,
        agentId: String,
        namespace: MemoryNamespace,
        key: String,
        content: String,
        retentionDays: Int
    ): Result<String> {
        var path = "users/$userId/agents/$agentId/memory"
        return try {
            val uid = requireUserId(userId)
            val cleanKey = key.trim().take(100)
            val cleanContent = content.trim().take(4000)
            require(cleanKey.isNotEmpty() && cleanContent.isNotEmpty()) { "Memory key and content are required." }

            val ref = db.collection("users").document(uid).collection("agents").document(agentId)
                .collection("memory").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "agentId" to agentId,
                    "namespace" to namespace.name,
                    "key" to cleanKey,
                    "content" to cleanContent,
                    "version" to 1L,
                    "retentionDays" to retentionDays.coerceIn(1, 365).toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemoryEntry(userId: String, agentId: String, entryId: String): Result<Unit> {
        val path = "users/$userId/agents/$agentId/memory/$entryId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("agents").document(agentId)
                .collection("memory").document(entryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAgentMemory(userId: String, agentId: String): Result<Unit> {
        val path = "users/$userId/agents/$agentId/memory"
        return try {
            val uid = requireUserId(userId)
            val docs = db.collection("users").document(uid).collection("agents").document(agentId)
                .collection("memory").get().await()
            for (doc in docs.documents) doc.reference.delete().await()
            appendAuditLog(
                uid, "MEMORY_CLEARED", AuditTargetType.MEMORY, agentId, AuditResult.SUCCESS,
                "Cleared ${docs.size()} isolated memory entries for agent"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createTaskRecord(
        userId: String,
        agent: AutonomousAgent,
        title: String,
        promptInput: String,
        correlationId: String
    ): Result<String> {
        var path = "users/$userId/agents/${agent.id}/tasks"
        return try {
            val uid = requireUserId(userId)
            val ref = db.collection("users").document(uid).collection("agents").document(agent.id)
                .collection("tasks").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "agentId" to agent.id,
                    "title" to title.trim().take(120).ifBlank { "Task" },
                    "promptInput" to promptInput.trim().take(4000),
                    "status" to AgentTaskStatus.EXECUTING.name,
                    "planSummary" to "",
                    "resultOutput" to "",
                    "errorMessage" to "",
                    "retryCount" to 0L,
                    "maxRetries" to agent.maxRetries.coerceIn(0L, 5L),
                    "measuredLatencyMs" to 0L,
                    "estimatedTokens" to 0L,
                    "modelUsed" to agent.primaryModel.take(64),
                    "correlationId" to correlationId,
                    "measurementSource" to "MEASURED_CLIENT_AI",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordTaskSuccess(
        userId: String,
        agent: AutonomousAgent,
        taskId: String,
        result: AgentExecutionResult,
        correlationId: String
    ): Result<Unit> {
        val path = "users/$userId/agents/${agent.id}/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            val agentRef = db.collection("users").document(uid).collection("agents").document(agent.id)
            agentRef.collection("tasks").document(taskId).update(
                mapOf(
                    "status" to AgentTaskStatus.COMPLETED.name,
                    "planSummary" to result.planSummary.take(2000),
                    "resultOutput" to result.resultOutput.take(8000),
                    "errorMessage" to "",
                    "measuredLatencyMs" to result.measuredLatencyMs.coerceIn(0L, 300_000L),
                    "estimatedTokens" to result.estimatedTokens.coerceIn(0, 200_000).toLong(),
                    "modelUsed" to result.modelUsed.take(64),
                    "measurementSource" to "MEASURED_CLIENT_AI",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Safe bounded increment matching firestore.rules
            val nextLifecycle = when (agent.parsedLifecycle) {
                AgentLifecycleState.RUNNING -> AgentLifecycleState.IDLE
                AgentLifecycleState.READY -> AgentLifecycleState.READY
                else -> agent.parsedLifecycle
            }
            agentRef.update(
                mapOf(
                    "tasksCompleted" to FieldValue.increment(1L),
                    "failedTasks" to agent.failedTasks,
                    "tokensUsed" to FieldValue.increment(result.estimatedTokens.coerceIn(0, 20_000).toLong()),
                    "lastLatencyMs" to result.measuredLatencyMs.coerceIn(0L, 300_000L),
                    "lifecycleState" to nextLifecycle.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (result.suggestedMemoryKey.isNotBlank() && result.suggestedMemoryValue.isNotBlank()) {
                addMemoryEntry(
                    userId = uid,
                    agentId = agent.id,
                    namespace = MemoryNamespace.KNOWLEDGE,
                    key = result.suggestedMemoryKey,
                    content = result.suggestedMemoryValue,
                    retentionDays = agent.memoryRetentionDays.toInt()
                )
            }

            appendAuditLog(
                uid, "TASK_COMPLETED", AuditTargetType.TASK, taskId, AuditResult.SUCCESS,
                "Measured ${result.measuredLatencyMs}ms (~${result.estimatedTokens} est. tokens) via ${result.modelUsed}",
                correlationId
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordTaskFailure(
        userId: String,
        agent: AutonomousAgent,
        taskId: String,
        errorMessage: String,
        correlationId: String
    ): Result<Unit> {
        val path = "users/$userId/agents/${agent.id}/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            val agentRef = db.collection("users").document(uid).collection("agents").document(agent.id)
            agentRef.collection("tasks").document(taskId).update(
                mapOf(
                    "status" to AgentTaskStatus.FAILED.name,
                    "errorMessage" to errorMessage.take(1000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val nextLifecycle = if (agent.parsedLifecycle.canTransitionTo(AgentLifecycleState.FAILED)) {
                AgentLifecycleState.FAILED
            } else {
                agent.parsedLifecycle
            }
            agentRef.update(
                mapOf(
                    "tasksCompleted" to agent.tasksCompleted,
                    "failedTasks" to FieldValue.increment(1L),
                    "tokensUsed" to agent.tokensUsed,
                    "lastLatencyMs" to agent.lastLatencyMs,
                    "lifecycleState" to nextLifecycle.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            appendAuditLog(
                uid, "TASK_FAILED", AuditTargetType.TASK, taskId, AuditResult.FAILED,
                "Task failed for agent '${agent.name.take(36)}'",
                correlationId
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendAgentMessage(
        userId: String,
        fromAgent: AutonomousAgent,
        toAgent: AutonomousAgent,
        messageType: AgentMessageType,
        payload: String
    ): Result<String> {
        var path = "users/$userId/agents/${toAgent.id}/messages"
        return try {
            val uid = requireUserId(userId)
            val existingDocs = db.collection("users").document(uid).collection("agents")
                .document(toAgent.id).collection("messages").limit(50).get().await()
            val existingKeys = existingDocs.documents.mapNotNull { it.getString("idempotencyKey") }.toSet()

            val idemKey = BotMessageValidator.validate(fromAgent, toAgent, payload, existingKeys)
                .getOrElse { return Result.failure(it) }
            val corrId = BotMessageValidator.newCorrelationId()

            val ref = db.collection("users").document(uid).collection("agents")
                .document(toAgent.id).collection("messages").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "fromAgentId" to fromAgent.id,
                    "toAgentId" to toAgent.id,
                    "messageType" to messageType.name,
                    "correlationId" to corrId,
                    "idempotencyKey" to idemKey,
                    "payload" to payload.trim().take(BotMessageValidator.MAX_PAYLOAD_LENGTH),
                    "status" to AgentMessageStatus.SENT.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            appendAuditLog(
                uid, "AGENT_MESSAGE_SENT", AuditTargetType.MESSAGE, ref.id, AuditResult.SUCCESS,
                "${messageType.name} from '${fromAgent.name.take(24)}' to '${toAgent.name.take(24)}'",
                corrId
            )
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun exportAllUserDataJson(userId: String): Result<String> {
        return try {
            val uid = requireUserId(userId)
            val userRef = db.collection("users").document(uid)
            val profile = userRef.get().await().data.orEmpty()
            val agentsSnap = userRef.collection("agents").get().await()
            val fleetsSnap = userRef.collection("botFleets").get().await()
            val templatesSnap = userRef.collection("promptTemplates").get().await()

            val root = JSONObject().apply {
                put("exported_for_uid", uid)
                put("exported_at_ms", System.currentTimeMillis())
                put("profile", JSONObject(profile.filterKeys { it != "createdAt" && it != "updatedAt" }))
                put("agents_count", agentsSnap.size())
                put("agents", JSONArray(agentsSnap.documents.map { doc ->
                    JSONObject(doc.data.orEmpty().filterKeys { it != "createdAt" && it != "updatedAt" }).apply {
                        put("id", doc.id)
                    }
                }))
                put("fleets_count", fleetsSnap.size())
                put("fleets", JSONArray(fleetsSnap.documents.map { doc ->
                    JSONObject(doc.data.orEmpty().filterKeys { it != "createdAt" && it != "updatedAt" }).apply {
                        put("id", doc.id)
                    }
                }))
                put("prompt_templates_count", templatesSnap.size())
            }

            appendAuditLog(
                uid, "USER_DATA_EXPORTED", AuditTargetType.ACCOUNT, uid, AuditResult.SUCCESS,
                "Exported user profile, ${agentsSnap.size()} agents, ${fleetsSnap.size()} fleets"
            )
            Result.success(root.toString(2))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/$userId")
            Result.failure(e)
        }
    }

    /**
     * Deletes all user-writable account collections (agents + subcollections, fleets, templates, profile).
     * Immutable auditLogs remain protected by rules and require backend admin retention cleanup.
     */
    suspend fun deleteAccountData(userId: String): Result<Unit> {
        return try {
            val uid = requireUserId(userId)
            val userRef = db.collection("users").document(uid)

            val agents = userRef.collection("agents").get().await()
            for (agentDoc in agents.documents) {
                listOf("memory", "tasks", "messages").forEach { sub ->
                    val children = agentDoc.reference.collection(sub).get().await()
                    for (child in children.documents) child.reference.delete().await()
                }
                agentDoc.reference.delete().await()
            }
            val fleets = userRef.collection("botFleets").get().await()
            for (doc in fleets.documents) doc.reference.delete().await()

            val templates = userRef.collection("promptTemplates").get().await()
            for (doc in templates.documents) doc.reference.delete().await()

            userRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId")
            Result.failure(e)
        }
    }

    private suspend fun appendAuditLog(
        uid: String,
        action: String,
        targetType: AuditTargetType,
        targetId: String,
        result: AuditResult,
        summary: String,
        correlationId: String = BotMessageValidator.newCorrelationId()
    ) {
        try {
            val ref = db.collection("users").document(uid).collection("auditLogs").document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "actorUid" to uid,
                    "action" to action.take(64),
                    "targetType" to targetType.name,
                    "targetId" to targetId.take(128).ifBlank { "workspace" },
                    "result" to result.name,
                    "correlationId" to correlationId.take(64),
                    "summary" to summary.take(240),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/auditLogs")
        }
    }
}
