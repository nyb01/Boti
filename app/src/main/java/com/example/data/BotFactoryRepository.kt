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
import kotlin.math.abs
import kotlin.random.Random

data class FleetDraft(
    val name: String,
    val description: String,
    val category: BotCategory,
    val prefix: String,
    val targetCount: Long,
    val status: BotStatus,
    val region: BotRegion,
    val responseTone: ResponseTone,
    val systemPrompt: String,
    val rateLimitPerMin: Long,
    val concurrency: Long,
    val timeoutSeconds: Long,
    val personaTags: List<String>,
    val fromAi: Boolean = false
)

class BotFactoryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google قبل تنفيذ العملية.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("تغيّر الحساب المسجّل؛ تم إلغاء العملية لحماية البيانات.")
        }
        return uid
    }

    fun observeProfile(userId: String): Flow<SubscriberProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            SubscriberProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeFleets(userId: String): Flow<List<BotFleet>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/botFleets"
        emitAll(
            db.collection("users").document(uid).collection("botFleets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BotFleet::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePromptTemplates(userId: String): Flow<List<PromptTemplate>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/promptTemplates"
        emitAll(
            db.collection("users").document(uid).collection("promptTemplates")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PromptTemplate::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeLogs(userId: String): Flow<List<FleetLog>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/fleetLogs"
        emitAll(
            db.collection("users").document(uid).collection("fleetLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FleetLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfile(userId: String, displayName: String, email: String?): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = displayName.trim().ifBlank { "Boti User" }.take(80)
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "plan" to SubscriptionPlan.FREE.name,
                    "monthlyBotQuota" to SubscriptionPlan.FREE.quota,
                    "totalBotsGenerated" to 0L,
                    "defaultRegion" to BotRegion.ME_CENTRAL.name,
                    "preferredTheme" to AppThemeMode.DARK.name,
                    "preferredLanguage" to AppLanguage.AR.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val safeEmail = email?.trim().orEmpty().take(160)
                if (safeEmail.isNotEmpty()) {
                    payload["email"] = safeEmail
                }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDefaultRegion(userId: String, defaultRegion: BotRegion): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).update(
                mapOf(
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

    suspend fun createPromptTemplate(userId: String, draft: PromptTemplateDraft): Result<String> {
        var docPath = "users/$userId/promptTemplates"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = draft.title.trim().take(80)
            require(cleanTitle.length >= 2) { "عنوان القالب يجب أن يكون حرفين على الأقل." }
            val cleanBody = draft.templateBody.trim().take(2000)
            require(cleanBody.length >= 10) { "نص القالب قصير جداً (10 أحرف على الأقل)." }
            val vars = PromptTemplateEngine.extractVariables(cleanBody).take(12)
            val batchSize = draft.defaultBatchSize.coerceIn(1, 5).toLong()

            val docRef = db.collection("users").document(uid).collection("promptTemplates").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "category" to draft.category.name,
                    "templateBody" to cleanBody,
                    "variables" to vars,
                    "defaultBatchSize" to batchSize,
                    "usageCount" to 0L,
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

    suspend fun updatePromptTemplate(userId: String, templateId: String, draft: PromptTemplateDraft): Result<Unit> {
        val path = "users/$userId/promptTemplates/$templateId"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = draft.title.trim().take(80)
            require(cleanTitle.length >= 2) { "عنوان القالب يجب أن يكون حرفين على الأقل." }
            val cleanBody = draft.templateBody.trim().take(2000)
            require(cleanBody.length >= 10) { "نص القالب قصير جداً (10 أحرف على الأقل)." }
            val vars = PromptTemplateEngine.extractVariables(cleanBody).take(12)

            db.collection("users").document(uid).collection("promptTemplates").document(templateId)
                .update(
                    mapOf(
                        "title" to cleanTitle,
                        "category" to draft.category.name,
                        "templateBody" to cleanBody,
                        "variables" to vars,
                        "defaultBatchSize" to draft.defaultBatchSize.coerceIn(1, 5).toLong(),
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

    suspend fun incrementTemplateUsage(userId: String, templateId: String): Result<Unit> {
        val path = "users/$userId/promptTemplates/$templateId"
        return try {
            val uid = requireUserId(userId)
            if (templateId.isBlank()) return Result.success(Unit)
            db.collection("users").document(uid).collection("promptTemplates").document(templateId)
                .update(
                    mapOf(
                        "usageCount" to FieldValue.increment(1L),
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

    suspend fun deletePromptTemplate(userId: String, templateId: String): Result<Unit> {
        val path = "users/$userId/promptTemplates/$templateId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("promptTemplates").document(templateId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun seedStarterPromptTemplates(userId: String): Result<Unit> {
        for (draft in PromptTemplateEngine.starterTemplates) {
            val res = createPromptTemplate(userId, draft)
            if (res.isFailure) return Result.failure(res.exceptionOrNull() ?: Exception("تعذر حفظ القوالب."))
        }
        return Result.success(Unit)
    }

    suspend fun createFleet(userId: String, draft: FleetDraft): Result<String> {
        var docPath = "users/$userId/botFleets"
        return try {
            val uid = requireUserId(userId)
            val cleanName = draft.name.trim().take(80)
            require(cleanName.length >= 2) { "اسم الأسطول يجب أن يتكون من حرفين على الأقل." }
            val cleanPrefix = draft.prefix.trim().uppercase()
                .replace(Regex("[^A-Z0-9\\-]"), "")
                .ifBlank { "BOT" }
                .take(20)
                .let { if (it.length < 2) "${it}X" else it }
            val cleanCount = draft.targetCount.coerceIn(1L, 50_000_000L)
            val cleanRate = draft.rateLimitPerMin.coerceIn(1L, 100_000L)
            val cleanConcurrency = draft.concurrency.coerceIn(1L, 5_000L)
            val cleanTimeout = draft.timeoutSeconds.coerceIn(1L, 120L)
            val cleanTags = draft.personaTags.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(10)
            val seed = abs(Random.nextInt(10_000, 999_999)).toLong()

            val docRef = db.collection("users").document(uid).collection("botFleets").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "description" to draft.description.trim().take(400),
                    "category" to draft.category.name,
                    "prefix" to cleanPrefix,
                    "targetCount" to cleanCount,
                    "status" to draft.status.name,
                    "region" to draft.region.name,
                    "responseTone" to draft.responseTone.name,
                    "systemPrompt" to draft.systemPrompt.trim().take(1500),
                    "rateLimitPerMin" to cleanRate,
                    "concurrency" to cleanConcurrency,
                    "timeoutSeconds" to cleanTimeout,
                    "seed" to seed,
                    "successRate" to 0.0,
                    "avgLatencyMs" to 0L,
                    "tasksCompleted" to 0L,
                    "errorCount" to 0L,
                    "personaTags" to cleanTags,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val action = if (draft.fromAi) LogAction.AI_GENERATED else LogAction.CREATED
            logActivity(
                uid = uid,
                fleetId = docRef.id,
                fleetName = cleanName,
                action = action,
                summary = "تم توليد ${BotGeneratorEngine.formatFullNumber(cleanCount)} بوت ($cleanPrefix)"
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFleetStatus(userId: String, fleetId: String, fleetName: String, newStatus: BotStatus): Result<Unit> {
        val path = "users/$userId/botFleets/$fleetId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("botFleets").document(fleetId)
                .update(mapOf("status" to newStatus.name, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            val action = when (newStatus) {
                BotStatus.ACTIVE -> LogAction.ACTIVATED
                BotStatus.PAUSED -> LogAction.PAUSED
                BotStatus.ARCHIVED -> LogAction.ARCHIVED
            }
            logActivity(uid, fleetId, fleetName.take(80).ifBlank { "أسطول" }, action, "تم تغيير الحالة إلى ${newStatus.arabicLabel}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFleetSettings(userId: String, fleetId: String, draft: FleetDraft): Result<Unit> {
        val path = "users/$userId/botFleets/$fleetId"
        return try {
            val uid = requireUserId(userId)
            val cleanName = draft.name.trim().take(80)
            require(cleanName.length >= 2) { "اسم الأسطول يجب أن يتكون من حرفين على الأقل." }
            val cleanPrefix = draft.prefix.trim().uppercase()
                .replace(Regex("[^A-Z0-9\\-]"), "")
                .ifBlank { "BOT" }
                .take(20)
                .let { if (it.length < 2) "${it}X" else it }
            val cleanTags = draft.personaTags.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(10)

            db.collection("users").document(uid).collection("botFleets").document(fleetId)
                .update(
                    mapOf(
                        "name" to cleanName,
                        "description" to draft.description.trim().take(400),
                        "category" to draft.category.name,
                        "prefix" to cleanPrefix,
                        "targetCount" to draft.targetCount.coerceIn(1L, 50_000_000L),
                        "status" to draft.status.name,
                        "region" to draft.region.name,
                        "responseTone" to draft.responseTone.name,
                        "systemPrompt" to draft.systemPrompt.trim().take(1500),
                        "rateLimitPerMin" to draft.rateLimitPerMin.coerceIn(1L, 100_000L),
                        "concurrency" to draft.concurrency.coerceIn(1L, 5_000L),
                        "timeoutSeconds" to draft.timeoutSeconds.coerceIn(1L, 120L),
                        "personaTags" to cleanTags,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            logActivity(uid, fleetId, cleanName, LogAction.UPDATED, "تم تحديث إعدادات الأسطول (${BotGeneratorEngine.formatCompactCount(draft.targetCount)} بوت)")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFleet(userId: String, fleetId: String, fleetName: String): Result<Unit> {
        val path = "users/$userId/botFleets/$fleetId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("botFleets").document(fleetId).delete().await()
            logActivity(uid, fleetId, fleetName.take(80).ifBlank { "أسطول" }, LogAction.ARCHIVED, "تم حذف الأسطول من لوحة التحكم")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordExportLog(userId: String, fleet: BotFleet): Result<Unit> {
        return try {
            val uid = requireUserId(userId)
            logActivity(uid, fleet.id, fleet.name.take(80), LogAction.EXPORTED, "تم تصدير عينة إعدادات JSON للأسطول")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$userId/fleetLogs")
            Result.failure(e)
        }
    }

    suspend fun seedStarterTemplates(userId: String): Result<Unit> {
        val starters = listOf(
            FleetDraft(
                name = "أسطول خدمة العملاء العربي",
                description = "ردود فورية على استفسارات الطلبات، الشحن، والاستبدال على مدار الساعة.",
                category = BotCategory.SUPPORT,
                prefix = "CS-PRO",
                targetCount = 1_200_000L,
                status = BotStatus.ACTIVE,
                region = BotRegion.ME_CENTRAL,
                responseTone = ResponseTone.FRIENDLY,
                systemPrompt = "أنت بوت خدمة عملاء محترف يتحدث العربية الفصحى المبسطة ويساعد العملاء بسرعة ودقة في تتبع الطلبات وحل المشكلات.",
                rateLimitPerMin = 4_500L,
                concurrency = 420L,
                timeoutSeconds = 12L,
                personaTags = listOf("خدمة عملاء", "عربي", "شحن")
            ),
            FleetDraft(
                name = "أسطول اختبار الحمل لواجهة API",
                description = "محاكاة ضغط عالٍ وقياس زمن الاستجابة والاستقرار قبل الإطلاق الإنتاجي.",
                category = BotCategory.QA_LOAD,
                prefix = "QA-LOAD",
                targetCount = 2_000_000L,
                status = BotStatus.ACTIVE,
                region = BotRegion.EU_WEST,
                responseTone = ResponseTone.TECHNICAL,
                systemPrompt = "نفّذ سيناريوهات اختبار الأداء المصرح بها وسجّل أزمنة الاستجابة ومعدلات الأخطاء HTTP 5xx بدقة.",
                rateLimitPerMin = 12_000L,
                concurrency = 900L,
                timeoutSeconds = 8L,
                personaTags = listOf("جودة", "أداء", "API")
            ),
            FleetDraft(
                name = "مراقبة التوافر والتنبيهات",
                description = "فحص دوري لسلامة الخدمات السحابية وشهادات الأمان وإرسال تنبيهات فورية.",
                category = BotCategory.MONITORING,
                prefix = "MON-OPS",
                targetCount = 500_000L,
                status = BotStatus.PAUSED,
                region = BotRegion.US_EAST,
                responseTone = ResponseTone.CONCISE,
                systemPrompt = "راقب نقاط النهاية المحددة وأبلغ عن أي ارتفاع غير طبيعي في زمن الاستجابة أو انقطاع في الخدمة.",
                rateLimitPerMin = 2_200L,
                concurrency = 180L,
                timeoutSeconds = 10L,
                personaTags = listOf("مراقبة", "تنبيهات", "سحابة")
            )
        )
        for (draft in starters) {
            val res = createFleet(userId, draft)
            if (res.isFailure) return Result.failure(res.exceptionOrNull() ?: Exception("تعذر إنشاء القوالب"))
        }
        return Result.success(Unit)
    }

    private suspend fun logActivity(
        uid: String,
        fleetId: String,
        fleetName: String,
        action: LogAction,
        summary: String
    ) {
        try {
            val logRef = db.collection("users").document(uid).collection("fleetLogs").document()
            logRef.set(
                mapOf(
                    "userId" to uid,
                    "fleetId" to fleetId.take(128),
                    "fleetName" to fleetName.take(80),
                    "action" to action.name,
                    "summary" to summary.take(200),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/fleetLogs")
        }
    }
}
