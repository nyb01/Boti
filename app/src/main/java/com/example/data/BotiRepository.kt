package com.example.data

import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.security.CryptoKeystoreHelper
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

sealed interface DecryptedMemoryState {
    data class EncryptedOk(val plaintext: String) : DecryptedMemoryState
    data class LegacyPlaintext(val plaintext: String) : DecryptedMemoryState
    data class DecryptionFailed(val reason: String) : DecryptedMemoryState
}

/**
 * Backend-aligned zero-trust repository.
 *
 * Trust boundary invariants:
 * - Authoritative agent lifecycle, task completion, worker health, metrics, and auditLogs
 *   are strictly backend/worker owned and NEVER fabricated or mutated directly by the client.
 * - All new agent memory entries are encrypted with Android Keystore AES-256-GCM (ENC:v1 + AAD)
 *   before Firestore persistence, with zero plaintext fallback.
 * - Legacy plaintext memory entries remain readable as LegacyPlaintext for safe migration.
 */
class BotiRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val backendClient: BotiBackendClient = BotiBackendClient()
) {
    val isBackendConfigured: Boolean
        get() = backendClient.isConfigured

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Google sign-in is required before accessing workspace data.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Authenticated session changed; operation aborted.")
        }
        return uid
    }

    private suspend fun fetchIdTokenOrNull(): String? {
        return try {
            auth.currentUser?.getIdToken(false)?.await()?.token
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Registers a new agent draft strictly in CONFIGURED state with BACKEND_WORKER_REQUIRED provenance.
     * Never self-promotes an agent to READY or RUNNING from the Android client.
     */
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
                    "lifecycleState" to AgentLifecycleState.CONFIGURED.name,
                    "requestedState" to "NONE",
                    "assignedWorkerId" to "",
                    "workerHealth" to "UNKNOWN",
                    "currentTaskId" to "",
                    "lastHeartbeatAt" to null,
                    "runtimeSource" to RuntimeSource.BACKEND_WORKER_REQUIRED.name,
                    "runtimeVersion" to "3.0.0",
                    "region" to draft.region.name,
                    "tasksCompleted" to 0L,
                    "failedTasks" to 0L,
                    "tokensUsed" to 0L,
                    "lastLatencyMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Submits a lifecycle command request to the backend (NEVER directly sets RUNNING or authoritative state).
     * Persists an immutable PENDING command record and forwards over HTTPS when backendClient is configured.
     */
    suspend fun submitAgentCommand(
        userId: String,
        agent: AutonomousAgent,
        action: AgentCommandAction,
        targetTaskId: String? = null
    ): Result<String> {
        val path = "users/$userId/agents/${agent.id}/commands"
        return try {
            val uid = requireUserId(userId)
            val corrId = BotMessageValidator.newCorrelationId()
            val idemKey = BotMessageValidator.newIdempotencyKey()
            val agentRef = db.collection("users").document(uid).collection("agents").document(agent.id)

            // Record immutable PENDING command intent
            val cmdRef = agentRef.collection("commands").document()
            cmdRef.set(
                buildMap {
                    put("userId", uid)
                    put("agentId", agent.id)
                    put("action", action.name)
                    put("status", "PENDING")
                    put("correlationId", corrId)
                    put("idempotencyKey", idemKey)
                    if (!targetTaskId.isNullOrBlank()) put("targetTaskId", targetTaskId.take(128))
                    put("createdAt", FieldValue.serverTimestamp())
                }
            ).await()

            // Update requestedState ONLY (authoritative lifecycleState remains locked to backend)
            if (action != AgentCommandAction.CANCEL_TASK) {
                agentRef.update(
                    mapOf(
                        "requestedState" to action.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Forward to backend control plane when configured
            if (backendClient.isConfigured) {
                val idToken = fetchIdTokenOrNull()
                    ?: return Result.failure(IllegalStateException("Missing auth token for backend command."))
                val payload = JSONObject().apply {
                    put("action", action.name)
                    if (!targetTaskId.isNullOrBlank()) put("targetTaskId", targetTaskId)
                }
                val apiRes = backendClient.postJson(
                    path = "/v1/agents/${agent.id}/commands",
                    idToken = idToken,
                    payload = payload,
                    idempotencyKey = idemKey
                )
                if (apiRes.isFailure) return apiRes.map { cmdRef.id }
            }

            Result.success(cmdRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Encrypts memory entry with Android Keystore AES-256-GCM (ENC:v1 + AAD) BEFORE Firestore persistence.
     * Fails loudly if encryption fails — never stores plaintext fallback.
     */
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

            val aad = CryptoKeystoreHelper.buildMemoryAad(uid, agentId, namespace.name, cleanKey)
            val encryptedEnvelope = CryptoKeystoreHelper.encryptWithAad(cleanContent, aad)
                .getOrElse { return Result.failure(SecurityException("Memory encryption failed; refusing plaintext write.")) }

            val ref = db.collection("users").document(uid).collection("agents").document(agentId)
                .collection("memory").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "agentId" to agentId,
                    "namespace" to namespace.name,
                    "key" to cleanKey,
                    "content" to encryptedEnvelope,
                    "encryptionVersion" to CryptoKeystoreHelper.ENCRYPTION_VERSION_V1,
                    "encryptionAad" to aad,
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

    /**
     * Safely decrypts a stored memory entry without logging plaintext or falling back silently.
     * Legacy records (encryptionVersion == 0) are surfaced distinctly as LegacyPlaintext for migration.
     */
    fun decryptMemoryEntry(userId: String, entry: AgentMemoryEntry): DecryptedMemoryState {
        if (!entry.isEncrypted && entry.encryptionVersion == CryptoKeystoreHelper.ENCRYPTION_VERSION_LEGACY) {
            return DecryptedMemoryState.LegacyPlaintext(entry.content)
        }
        val aad = entry.encryptionAad.ifBlank {
            CryptoKeystoreHelper.buildMemoryAad(userId, entry.agentId, entry.namespace, entry.key)
        }
        return CryptoKeystoreHelper.decryptWithAad(entry.content, aad).fold(
            onSuccess = { DecryptedMemoryState.EncryptedOk(it) },
            onFailure = { DecryptedMemoryState.DecryptionFailed("Unable to verify encryption key or AAD integrity.") }
        )
    }

    /**
     * Migrates an existing legacy plaintext memory record in-place to ENC:v1 ciphertext without deleting data.
     */
    suspend fun migrateLegacyMemoryEntry(userId: String, entry: AgentMemoryEntry): Result<Unit> {
        if (entry.isEncrypted) return Result.success(Unit)
        val path = "users/$userId/agents/${entry.agentId}/memory/${entry.id}"
        return try {
            val uid = requireUserId(userId)
            val aad = CryptoKeystoreHelper.buildMemoryAad(uid, entry.agentId, entry.namespace, entry.key)
            val encrypted = CryptoKeystoreHelper.encryptWithAad(entry.content, aad)
                .getOrElse { return Result.failure(SecurityException("Migration encryption failed; legacy record left untouched.")) }

            db.collection("users").document(uid).collection("agents").document(entry.agentId)
                .collection("memory").document(entry.id)
                .update(
                    mapOf(
                        "content" to encrypted,
                        "encryptionVersion" to CryptoKeystoreHelper.ENCRYPTION_VERSION_V1,
                        "encryptionAad" to aad,
                        "version" to (entry.version + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Enqueues a durable task request in QUEUED state with zeroed metrics (PENDING_WORKER).
     * Never writes EXECUTING, COMPLETED, FAILED, or fabricated latency/result output from Android.
     */
    suspend fun enqueueTaskRequest(
        userId: String,
        agent: AutonomousAgent,
        title: String,
        promptInput: String,
        priority: Int = 5,
        correlationId: String = BotMessageValidator.newCorrelationId(),
        idempotencyKey: String = BotMessageValidator.newIdempotencyKey()
    ): Result<String> {
        var path = "users/$userId/agents/${agent.id}/tasks"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim().take(120).ifBlank { "Task" }
            val cleanPrompt = promptInput.trim().take(4000)
            require(cleanPrompt.length >= 2) { "Task prompt must be at least 2 characters." }

            if (backendClient.isConfigured) {
                val idToken = fetchIdTokenOrNull()
                    ?: return Result.failure(IllegalStateException("Missing auth token for backend task enqueue."))
                val payload = JSONObject().apply {
                    put("title", cleanTitle)
                    put("promptInput", cleanPrompt)
                    put("priority", priority.coerceIn(1, 10))
                    put("idempotencyKey", idempotencyKey)
                }
                val res = backendClient.postJson(
                    path = "/v1/agents/${agent.id}/tasks",
                    idToken = idToken,
                    payload = payload,
                    idempotencyKey = idempotencyKey
                )
                return res.map { apiResp ->
                    val json = JSONObject(apiResp.body)
                    json.optJSONObject("task")?.optString("id").orEmpty().ifBlank { idempotencyKey }
                }
            }

            val ref = db.collection("users").document(uid).collection("agents").document(agent.id)
                .collection("tasks").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "agentId" to agent.id,
                    "title" to cleanTitle,
                    "promptInput" to cleanPrompt,
                    "status" to AgentTaskStatus.QUEUED.name,
                    "priority" to priority.coerceIn(1, 10).toLong(),
                    "planSummary" to "",
                    "resultOutput" to "",
                    "errorMessage" to "",
                    "retryCount" to 0L,
                    "maxRetries" to agent.maxRetries.coerceIn(0L, 5L),
                    "measuredLatencyMs" to 0L,
                    "estimatedTokens" to 0L,
                    "assignedWorkerId" to "",
                    "leaseExpiresAt" to null,
                    "correlationId" to correlationId,
                    "idempotencyKey" to idempotencyKey,
                    "measurementSource" to "PENDING_WORKER",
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
            Result.success(root.toString(2))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/$userId")
            Result.failure(e)
        }
    }

    /**
     * Deletes user-writable workspace collections and submits DELETE commands for backend-managed agents.
     * Immutable auditLogs and backend agent records require trusted backend retention processing.
     */
    suspend fun deleteAccountData(userId: String): Result<Unit> {
        return try {
            val uid = requireUserId(userId)
            val userRef = db.collection("users").document(uid)

            val agentsSnap = userRef.collection("agents").get().await()
            for (agentDoc in agentsSnap.documents) {
                val memDocs = agentDoc.reference.collection("memory").get().await()
                for (child in memDocs.documents) child.reference.delete().await()
                agentDoc.reference.collection("commands").document().set(
                    mapOf(
                        "userId" to uid,
                        "agentId" to agentDoc.id,
                        "action" to AgentCommandAction.DELETE.name,
                        "status" to "PENDING",
                        "correlationId" to BotMessageValidator.newCorrelationId(),
                        "idempotencyKey" to BotMessageValidator.newIdempotencyKey(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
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
}
