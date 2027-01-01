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

    suspend fun ensureProfile(
        userId: String,
        displayName: String,
        email: String?
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = displayName.trim().ifBlank { "مشترك مصنع البوتات" }.take(80)
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "plan" to SubscriptionPlan.PRO.name,
                    "monthlyBotQuota" to SubscriptionPlan.PRO.quota,
                    "totalBotsGenerated" to 0L,
                    "defaultRegion" to BotRegion.ME_CENTRAL.name,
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

    suspend fun updateSubscriptionPlan(
        userId: String,
        plan: SubscriptionPlan,
        defaultRegion: BotRegion
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).update(
                mapOf(
                    "plan" to plan.name,
                    "monthlyBotQuota" to plan.quota,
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

    suspend fun syncTotalBotsGenerated(userId: String, totalBots: Long): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val clamped = totalBots.coerceIn(0L, 100_000_000L)
            db.collection("users").document(uid).update(
                mapOf(
                    "totalBotsGenerated" to clamped,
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

            val initialLatency = (95L + (cleanTimeout * 2L) + Random.nextLong(0L, 85L)).coerceIn(40L, 1200L)
            val initialSuccess = (98.4 + Random.nextDouble(0.0, 1.4)).let {
                ((it * 10.0).toInt()) / 10.0
            }.coerceIn(90.0, 99.9)
            val initialTasks = if (draft.status == BotStatus.ACTIVE) {
                (cleanCount.coerceAtMost(2_000_000L) / 12L).coerceAtLeast(120L)
            } else 0L
            val initialErrors = (initialTasks * ((100.0 - initialSuccess) / 100.0)).toLong().coerceAtLeast(0L)

            val docRef = db.collection("users").document(uid).collection("botFleets").document()
            docPath = docRef.path
            val payload = mapOf(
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
                "successRate" to initialSuccess,
                "avgLatencyMs" to initialLatency,
                "tasksCompleted" to initialTasks,
                "errorCount" to initialErrors,
                "personaTags" to cleanTags,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()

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

    suspend fun toggleFleetStatus(
        userId: String,
        fleetId: String,
        fleetName: String,
        newStatus: BotStatus
    ): Result<Unit> {
        val path = "users/$userId/botFleets/$fleetId"
        return try {
            val uid = requireUserId(userId)
            require(fleetId.isNotBlank()) { "معرّف الأسطول غير صالح." }
            db.collection("users").document(uid)
                .collection("botFleets").document(fleetId)
                .update(
                    mapOf(
                        "status" to newStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            val logAction = when (newStatus) {
                BotStatus.ACTIVE -> LogAction.ACTIVATED
                BotStatus.PAUSED -> LogAction.PAUSED
                BotStatus.ARCHIVED -> LogAction.ARCHIVED
            }
            logActivity(
                uid = uid,
                fleetId = fleetId,
                fleetName = fleetName.take(80).ifBlank { "أسطول" },
                action = logAction,
                summary = "تم تغيير الحالة إلى ${newStatus.arabicLabel}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFleetSettings(
        userId: String,
        fleetId: String,
        draft: FleetDraft
    ): Result<Unit> {
        val path = "users/$userId/botFleets/$fleetId"
        return try {
            val uid = requireUserId(userId)
            require(fleetId.isNotBlank()) { "معرّف الأسطول غير صالح." }
            val cleanName = draft.name.trim().take(80)
            require(cleanName.length >= 2) { "اسم الأسطول يجب أن يتكون من حرفين على الأقل." }
            val cleanPrefix = draft.prefix.trim().uppercase()
                .replace(Regex("[^A-Z0-9\\-]"), "")
                .ifBlank { "BOT" }
                .take(20)
                .let { if (it.length < 2) "${it}X" else it }
            val cleanTags = draft.personaTags.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(10)

            db.collection("users").document(uid)
                .collection("botFleets").document(fleetId)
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

            logActivity(
                uid = uid,
                fleetId = fleetId,
                fleetName = cleanName,
                action = LogAction.UPDATED,
                summary = "تم تحديث إعدادات الأسطول (${BotGeneratorEngine.formatCompactCount(draft.targetCount)} بوت)"
            )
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
            require(fleetId.isNotBlank()) { "معرّف الأسطول غير صالح." }
            db.collection("users").document(uid)
                .collection("botFleets").document(fleetId)
                .delete().await()
            logActivity(
                uid = uid,
                fleetId = fleetId,
                fleetName = fleetName.take(80).ifBlank { "أسطول" },
                action = LogAction.ARCHIVED,
                summary = "تم حذف الأسطول من لوحة التحكم"
            )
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
            logActivity(
                uid = uid,
                fleetId = fleet.id,
                fleetName = fleet.name.take(80),
                action = LogAction.EXPORTED,
                summary = "تم تصدير عينة إعدادات JSON للأسطول"
            )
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
