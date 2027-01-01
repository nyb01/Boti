package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AgentCommandAction
import com.example.data.AgentDraft
import com.example.data.AgentExecutionEngine
import com.example.data.AgentLifecycleState
import com.example.data.AgentMemoryEntry
import com.example.data.AgentMessage
import com.example.data.AgentMessageType
import com.example.data.AgentTask
import com.example.data.AiBlueprintService
import com.example.data.AiFleetBlueprint
import com.example.data.AppLanguage
import com.example.data.AppThemeMode
import com.example.data.AuditLog
import com.example.data.AutonomousAgent
import com.example.data.BotCategory
import com.example.data.BotFactoryRepository
import com.example.data.BotFleet
import com.example.data.BotMessageValidator
import com.example.data.BotRegion
import com.example.data.BotStatus
import com.example.data.BotiRepository
import com.example.data.DecryptedMemoryState
import com.example.data.FleetDraft
import com.example.data.FleetLog
import com.example.data.MemoryNamespace
import com.example.data.PlatformRole
import com.example.data.PromptTemplate
import com.example.data.PromptTemplateDraft
import com.example.data.SubscriberProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiGenState {
    data object Idle : AiGenState
    data object Loading : AiGenState
    data class Ready(val blueprint: AiFleetBlueprint) : AiGenState
    data class Error(val message: String) : AiGenState
}

sealed interface AiBatchState {
    data object Idle : AiBatchState
    data object Loading : AiBatchState
    data class Ready(val bots: List<AiFleetBlueprint>, val autoDeployed: Boolean = false) : AiBatchState
    data class Error(val message: String) : AiBatchState
}

sealed interface BotReplyPreviewState {
    data object Idle : BotReplyPreviewState
    data object Loading : BotReplyPreviewState
    data class Streaming(val text: String) : BotReplyPreviewState
    data class Ready(val text: String) : BotReplyPreviewState
    data class Error(val message: String) : BotReplyPreviewState
}

sealed interface AgentTaskRunState {
    data object Idle : AgentTaskRunState
    data object Running : AgentTaskRunState
    data class Enqueued(val taskId: String, val awaitingWorker: Boolean) : AgentTaskRunState
    data class Error(val message: String) : AgentTaskRunState
}

enum class FleetFilter(val arabicLabel: String) {
    ALL("الكل"),
    ACTIVE("نشط"),
    PAUSED("متوقف"),
    ARCHIVED("مؤرشف")
}

data class DashboardMetrics(
    val totalBots: Long = 0L,
    val activeBots: Long = 0L,
    val pausedBots: Long = 0L,
    val archivedBots: Long = 0L,
    val fleetCount: Int = 0,
    val activeFleets: Int = 0,
    val pausedFleets: Int = 0,
    val avgSuccessRate: Double = 0.0,
    val avgLatencyMs: Long = 0L,
    val totalTasksCompleted: Long = 0L,
    val totalErrors: Long = 0L,
    val totalRatePerMin: Long = 0L
) {
    companion object {
        fun from(fleets: List<BotFleet>): DashboardMetrics {
            if (fleets.isEmpty()) return DashboardMetrics()
            val activeList = fleets.filter { it.parsedStatus == BotStatus.ACTIVE }
            val pausedList = fleets.filter { it.parsedStatus == BotStatus.PAUSED }
            val archivedList = fleets.filter { it.parsedStatus == BotStatus.ARCHIVED }
            val measuredFleets = fleets.filter { it.tasksCompleted > 0L }
            val avgSuccess = if (measuredFleets.isEmpty()) 0.0 else measuredFleets.map { it.successRate }.average()
            val avgLatency = if (measuredFleets.isEmpty()) 0L else measuredFleets.map { it.avgLatencyMs }.average().toLong()
            return DashboardMetrics(
                totalBots = fleets.sumOf { it.targetCount },
                activeBots = activeList.sumOf { it.targetCount },
                pausedBots = pausedList.sumOf { it.targetCount },
                archivedBots = archivedList.sumOf { it.targetCount },
                fleetCount = fleets.size,
                activeFleets = activeList.size,
                pausedFleets = pausedList.size,
                avgSuccessRate = avgSuccess,
                avgLatencyMs = avgLatency,
                totalTasksCompleted = fleets.sumOf { it.tasksCompleted },
                totalErrors = fleets.sumOf { it.errorCount },
                totalRatePerMin = activeList.sumOf { it.rateLimitPerMin }
            )
        }
    }
}

data class PlatformOverviewMetrics(
    val totalAgents: Int = 0,
    val runningAgents: Int = 0,
    val readyOrIdleAgents: Int = 0,
    val pausedOrStoppedAgents: Int = 0,
    val failedAgents: Int = 0,
    val totalMeasuredTasks: Long = 0L,
    val totalFailedTasks: Long = 0L,
    val totalEstimatedTokens: Long = 0L,
    val avgMeasuredLatencyMs: Long = 0L,
    val fleetBlueprintCount: Int = 0
) {
    companion object {
        fun from(agents: List<AutonomousAgent>, fleets: List<BotFleet>): PlatformOverviewMetrics {
            val running = agents.count { it.parsedLifecycle == AgentLifecycleState.RUNNING }
            val readyIdle = agents.count {
                it.parsedLifecycle in setOf(AgentLifecycleState.READY, AgentLifecycleState.IDLE)
            }
            val pausedStopped = agents.count {
                it.parsedLifecycle in setOf(AgentLifecycleState.PAUSED, AgentLifecycleState.STOPPED, AgentLifecycleState.TERMINATED)
            }
            val failed = agents.count { it.parsedLifecycle == AgentLifecycleState.FAILED }
            val withLatency = agents.filter { it.lastLatencyMs > 0L }
            return PlatformOverviewMetrics(
                totalAgents = agents.size,
                runningAgents = running,
                readyOrIdleAgents = readyIdle,
                pausedOrStoppedAgents = pausedStopped,
                failedAgents = failed,
                totalMeasuredTasks = agents.sumOf { it.tasksCompleted },
                totalFailedTasks = agents.sumOf { it.failedTasks },
                totalEstimatedTokens = agents.sumOf { it.tokensUsed },
                avgMeasuredLatencyMs = if (withLatency.isEmpty()) 0L else withLatency.map { it.lastLatencyMs }.average().toLong(),
                fleetBlueprintCount = fleets.size
            )
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BotDashboardViewModel(
    private val repository: BotFactoryRepository,
    private val botiRepository: BotiRepository,
    private val aiService: AiBlueprintService,
    private val executionEngine: AgentExecutionEngine,
    private val currentUserId: String,
    private val userEmail: String?,
    private val userDisplayName: String?
) : ViewModel() {

    // Core streams
    val profileState: StateFlow<UiState<SubscriberProfile?>> = repository.observeProfile(currentUserId)
        .map<SubscriberProfile?, UiState<SubscriberProfile?>> { UiState.Success(it) }
        .catch { error -> handleStreamError("profile", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val agentsState: StateFlow<UiState<List<AutonomousAgent>>> = botiRepository.observeAgents(currentUserId)
        .map<List<AutonomousAgent>, UiState<List<AutonomousAgent>>> { UiState.Success(it) }
        .catch { error -> handleStreamError("agents", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val fleetsState: StateFlow<UiState<List<BotFleet>>> = repository.observeFleets(currentUserId)
        .map<List<BotFleet>, UiState<List<BotFleet>>> { UiState.Success(it) }
        .catch { error -> handleStreamError("fleets", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val templatesState: StateFlow<UiState<List<PromptTemplate>>> = repository.observePromptTemplates(currentUserId)
        .map<List<PromptTemplate>, UiState<List<PromptTemplate>>> { UiState.Success(it) }
        .catch { error -> handleStreamError("templates", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val auditLogsState: StateFlow<UiState<List<AuditLog>>> = botiRepository.observeAuditLogs(currentUserId)
        .map<List<AuditLog>, UiState<List<AuditLog>>> { UiState.Success(it) }
        .catch { error -> handleStreamError("auditLogs", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val logsState: StateFlow<UiState<List<FleetLog>>> = repository.observeLogs(currentUserId)
        .map<List<FleetLog>, UiState<List<FleetLog>>> { UiState.Success(it) }
        .catch { error -> handleStreamError("logs", error) { emit(UiState.Error(it)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    // Selected autonomous agent scoped isolated streams
    private val _selectedAgentId = MutableStateFlow<String?>(null)
    val selectedAgentId: StateFlow<String?> = _selectedAgentId.asStateFlow()

    val selectedAgentMemory: StateFlow<UiState<List<AgentMemoryEntry>>> = _selectedAgentId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(UiState.Success(emptyList()))
            else botiRepository.observeAgentMemory(currentUserId, id)
                .map<List<AgentMemoryEntry>, UiState<List<AgentMemoryEntry>>> { UiState.Success(it) }
                .catch { error -> handleStreamError("memory", error) { emit(UiState.Error(it)) } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))

    val selectedAgentTasks: StateFlow<UiState<List<AgentTask>>> = _selectedAgentId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(UiState.Success(emptyList()))
            else botiRepository.observeAgentTasks(currentUserId, id)
                .map<List<AgentTask>, UiState<List<AgentTask>>> { UiState.Success(it) }
                .catch { error -> handleStreamError("tasks", error) { emit(UiState.Error(it)) } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))

    val selectedAgentMessages: StateFlow<UiState<List<AgentMessage>>> = _selectedAgentId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(UiState.Success(emptyList()))
            else botiRepository.observeAgentMessages(currentUserId, id)
                .map<List<AgentMessage>, UiState<List<AgentMessage>>> { UiState.Success(it) }
                .catch { error -> handleStreamError("messages", error) { emit(UiState.Error(it)) } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))

    // Verified backend RBAC role (Firebase Auth ID token custom claim only)
    private val _verifiedRole = MutableStateFlow(PlatformRole.USER)
    val verifiedRole: StateFlow<PlatformRole> = _verifiedRole.asStateFlow()

    // Local theme & language preferences synced safely to Firestore profile
    private val _themeMode = MutableStateFlow(AppThemeMode.DARK)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.AR)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _selectedFilter = MutableStateFlow(FleetFilter.ALL)
    val selectedFilter: StateFlow<FleetFilter> = _selectedFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _aiGenState = MutableStateFlow<AiGenState>(AiGenState.Idle)
    val aiGenState: StateFlow<AiGenState> = _aiGenState.asStateFlow()

    private val _aiBatchState = MutableStateFlow<AiBatchState>(AiBatchState.Idle)
    val aiBatchState: StateFlow<AiBatchState> = _aiBatchState.asStateFlow()

    private val _replyPreviewState = MutableStateFlow<BotReplyPreviewState>(BotReplyPreviewState.Idle)
    val replyPreviewState: StateFlow<BotReplyPreviewState> = _replyPreviewState.asStateFlow()

    private val _taskRunState = MutableStateFlow<AgentTaskRunState>(AgentTaskRunState.Idle)
    val taskRunState: StateFlow<AgentTaskRunState> = _taskRunState.asStateFlow()

    private val _busyFleetIds = MutableStateFlow<Set<String>>(emptySet())
    val busyFleetIds: StateFlow<Set<String>> = _busyFleetIds.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _exportedJsonPayload = MutableStateFlow<String?>(null)
    val exportedJsonPayload: StateFlow<String?> = _exportedJsonPayload.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureProfile(currentUserId, userDisplayName.orEmpty(), userEmail)
            _verifiedRole.value = botiRepository.resolveServerVerifiedRole()
        }
        viewModelScope.launch {
            profileState.collect { state ->
                val p = (state as? UiState.Success)?.data
                if (p != null) {
                    _themeMode.value = p.parsedTheme
                    _language.value = p.parsedLanguage
                }
            }
        }
    }

    private suspend fun handleStreamError(
        label: String,
        error: Throwable,
        emitError: suspend (String) -> Unit
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Stream error on $label", root)
        emitError(root.message ?: "Unable to load $label.")
    }

    fun selectAgent(agentId: String?) {
        _selectedAgentId.value = agentId
        _taskRunState.value = AgentTaskRunState.Idle
    }

    fun setFilter(filter: FleetFilter) { _selectedFilter.value = filter }
    fun setSearchQuery(query: String) { _searchQuery.value = query }
    fun clearSnackbar() { _snackbarMessage.value = null }
    fun clearAiState() { _aiGenState.value = AiGenState.Idle }
    fun clearBatchState() { _aiBatchState.value = AiBatchState.Idle }
    fun clearReplyPreview() { _replyPreviewState.value = BotReplyPreviewState.Idle }
    fun clearTaskRunState() { _taskRunState.value = AgentTaskRunState.Idle }
    fun clearExportedJson() { _exportedJsonPayload.value = null }

    fun updateThemeAndLanguage(theme: AppThemeMode, lang: AppLanguage) {
        _themeMode.value = theme
        _language.value = lang
        val currentRegion = (profileState.value as? UiState.Success)?.data?.parsedRegion ?: BotRegion.ME_CENTRAL
        viewModelScope.launch {
            botiRepository.updatePreferences(currentUserId, theme, lang, currentRegion).onFailure { e ->
                _snackbarMessage.value = e.message ?: "Failed to save preferences."
            }
        }
    }

    fun updateDefaultRegion(region: BotRegion) {
        viewModelScope.launch {
            _isSaving.value = true
            repository.updateDefaultRegion(currentUserId, region).fold(
                onSuccess = { _snackbarMessage.value = if (_language.value == AppLanguage.AR) "تم تحديث المنطقة الافتراضية" else "Default region updated" },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to update region." }
            )
            _isSaving.value = false
        }
    }

    // --- Autonomous Agents (Backend-Authoritative Commands & Durable Queue) ---
    fun createAgentFromWizard(draft: AgentDraft, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = botiRepository.createAgent(currentUserId, draft)
            _isSaving.value = false
            res.fold(
                onSuccess = { newId ->
                    _snackbarMessage.value = if (_language.value == AppLanguage.AR) {
                        "تم تسجيل البوت «${draft.name}» بحالة CONFIGURED بانتظار تحقق العامل الخلفي"
                    } else {
                        "Registered '${draft.name}' in CONFIGURED state (awaiting backend worker)"
                    }
                    onCreated(newId)
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to register agent." }
            )
        }
    }

    fun transitionAgentLifecycle(agent: AutonomousAgent, target: AgentLifecycleState) {
        val action = when (target) {
            AgentLifecycleState.STARTING, AgentLifecycleState.RUNNING -> AgentCommandAction.START
            AgentLifecycleState.PAUSED -> AgentCommandAction.PAUSE
            AgentLifecycleState.READY -> AgentCommandAction.RESUME
            AgentLifecycleState.STOPPING, AgentLifecycleState.STOPPED -> AgentCommandAction.STOP
            AgentLifecycleState.TERMINATED -> AgentCommandAction.DELETE
            else -> {
                _snackbarMessage.value = if (_language.value == AppLanguage.AR) {
                    "الانتقال إلى ${target.name} يُؤكَّد فقط من الخادم/العامل الموثوق."
                } else {
                    "Transition to ${target.name} requires trusted backend worker confirmation."
                }
                return
            }
        }
        viewModelScope.launch {
            botiRepository.submitAgentCommand(currentUserId, agent, action).fold(
                onSuccess = {
                    val suffix = if (botiRepository.isBackendConfigured) "sent to backend" else "queued (awaiting backend worker)"
                    _snackbarMessage.value = "${agent.name}: ${action.label(_language.value)} ($suffix)"
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "Command submission rejected."
                }
            )
        }
    }

    fun deleteAgent(agent: AutonomousAgent, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            botiRepository.submitAgentCommand(currentUserId, agent, AgentCommandAction.DELETE).fold(
                onSuccess = {
                    _snackbarMessage.value = if (_language.value == AppLanguage.AR) {
                        "تم إرسال طلب حذف البوت للخادم الموثوق (PENDING)"
                    } else {
                        "Submitted DELETE command for backend processing (PENDING)"
                    }
                    onDeleted()
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to submit delete command." }
            )
            _isSaving.value = false
        }
    }

    fun addAgentMemory(agent: AutonomousAgent, namespace: MemoryNamespace, key: String, content: String) {
        viewModelScope.launch {
            botiRepository.addMemoryEntry(
                currentUserId, agent.id, namespace, key, content, agent.memoryRetentionDays.toInt()
            ).fold(
                onSuccess = {
                    _snackbarMessage.value = if (_language.value == AppLanguage.AR) {
                        "تم تشفير وحفظ السجل (AES-256-GCM ENC:v1)"
                    } else {
                        "Encrypted (AES-256-GCM ENC:v1) and saved to isolated memory"
                    }
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to encrypt & save memory." }
            )
        }
    }

    fun decryptMemoryEntry(entry: AgentMemoryEntry): DecryptedMemoryState =
        botiRepository.decryptMemoryEntry(currentUserId, entry)

    fun migrateLegacyMemoryEntry(entry: AgentMemoryEntry) {
        viewModelScope.launch {
            botiRepository.migrateLegacyMemoryEntry(currentUserId, entry).fold(
                onSuccess = {
                    _snackbarMessage.value = if (_language.value == AppLanguage.AR) {
                        "تم ترقية السجل القديم إلى ENC:v1 مشفّر بنجاح"
                    } else {
                        "Migrated legacy entry to ENC:v1 encrypted envelope"
                    }
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Migration failed; legacy entry preserved." }
            )
        }
    }

    fun deleteAgentMemory(agentId: String, entryId: String) {
        viewModelScope.launch {
            botiRepository.deleteMemoryEntry(currentUserId, agentId, entryId)
        }
    }

    fun clearAgentMemory(agentId: String) {
        viewModelScope.launch {
            botiRepository.clearAgentMemory(currentUserId, agentId).fold(
                onSuccess = { _snackbarMessage.value = if (_language.value == AppLanguage.AR) "تم مسح ذاكرة هذا البوت بالكامل" else "Cleared agent isolated memory" },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to clear memory." }
            )
        }
    }

    fun runAutonomousTask(agent: AutonomousAgent, title: String, promptInput: String) {
        viewModelScope.launch {
            _taskRunState.value = AgentTaskRunState.Running
            botiRepository.enqueueTaskRequest(
                userId = currentUserId,
                agent = agent,
                title = title.ifBlank { promptInput.take(40) },
                promptInput = promptInput
            ).fold(
                onSuccess = { taskId ->
                    val awaiting = !botiRepository.isBackendConfigured
                    _taskRunState.value = AgentTaskRunState.Enqueued(taskId = taskId, awaitingWorker = awaiting)
                    _snackbarMessage.value = if (_language.value == AppLanguage.AR) {
                        "أُدرجت المهمة في الطابور (QUEUED) بانتظار عامل خادم موثوق"
                    } else {
                        "Task enqueued (QUEUED) awaiting trusted backend worker"
                    }
                },
                onFailure = { e ->
                    _taskRunState.value = AgentTaskRunState.Error(e.message ?: "Could not enqueue task.")
                }
            )
        }
    }

    fun sendAgentMessage(
        fromAgent: AutonomousAgent,
        toAgent: AutonomousAgent,
        type: AgentMessageType,
        payload: String,
        onSent: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            botiRepository.sendAgentMessage(currentUserId, fromAgent, toAgent, type, payload).fold(
                onSuccess = {
                    _snackbarMessage.value = if (_language.value == AppLanguage.AR) "تم إرسال رسالة مترابطة بنجاح" else "Correlated message delivered"
                    onSent()
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "Message rejected."
                }
            )
            _isSaving.value = false
        }
    }

    fun exportAllUserData() {
        viewModelScope.launch {
            _isSaving.value = true
            botiRepository.exportAllUserDataJson(currentUserId).fold(
                onSuccess = { json -> _exportedJsonPayload.value = json },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Export failed." }
            )
            _isSaving.value = false
        }
    }

    fun deleteAccountData(onDeleted: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            botiRepository.deleteAccountData(currentUserId).fold(
                onSuccess = {
                    _snackbarMessage.value = if (_language.value == AppLanguage.AR) "تم حذف بياناتك وقوالبك وبوتاتك" else "Your workspace data has been deleted"
                    onDeleted()
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to delete data." }
            )
            _isSaving.value = false
        }
    }

    // --- Existing Fleet Blueprints & Gemini Prompt Templates ---
    fun generateAiBlueprint(compiledPrompt: String) {
        viewModelScope.launch {
            _aiGenState.value = AiGenState.Loading
            aiService.generateBlueprint(compiledPrompt).fold(
                onSuccess = { bp ->
                    _aiGenState.value = AiGenState.Ready(bp)
                    _snackbarMessage.value = "Generated blueprint '${bp.name}'"
                },
                onFailure = { e -> _aiGenState.value = AiGenState.Error(e.message ?: "Generation failed.") }
            )
        }
    }

    fun generateAutoBatchFromTemplate(
        templateId: String?,
        compiledPrompt: String,
        batchSize: Int,
        category: BotCategory,
        autoDeploy: Boolean,
        activateOnDeploy: Boolean
    ) {
        viewModelScope.launch {
            _aiBatchState.value = AiBatchState.Loading
            val res = aiService.generateBotBatch(compiledPrompt, batchSize, category)
            res.fold(
                onSuccess = { bots ->
                    if (!templateId.isNullOrBlank()) {
                        repository.incrementTemplateUsage(currentUserId, templateId)
                    }
                    if (autoDeploy) {
                        var deployed = 0
                        val targetStatus = if (activateOnDeploy) BotStatus.ACTIVE else BotStatus.PAUSED
                        for (bot in bots) {
                            if (repository.createFleet(currentUserId, bot.toFleetDraft(targetStatus)).isSuccess) deployed++
                        }
                        _aiBatchState.value = AiBatchState.Ready(bots, autoDeployed = true)
                        _snackbarMessage.value = "Generated & saved $deployed fleet blueprints"
                    } else {
                        _aiBatchState.value = AiBatchState.Ready(bots, autoDeployed = false)
                        _snackbarMessage.value = "Prepared ${bots.size} blueprints for review"
                    }
                },
                onFailure = { e -> _aiBatchState.value = AiBatchState.Error(e.message ?: "Batch generation failed.") }
            )
        }
    }

    fun deploySelectedBatch(
        bots: List<AiFleetBlueprint>,
        activateOnDeploy: Boolean,
        onComplete: () -> Unit = {}
    ) {
        if (bots.isEmpty()) return
        viewModelScope.launch {
            _isSaving.value = true
            val status = if (activateOnDeploy) BotStatus.ACTIVE else BotStatus.PAUSED
            var created = 0
            for (bp in bots) {
                if (repository.createFleet(currentUserId, bp.toFleetDraft(status)).isSuccess) created++
            }
            _isSaving.value = false
            _aiBatchState.value = AiBatchState.Idle
            _snackbarMessage.value = "Saved $created fleet blueprints"
            onComplete()
        }
    }

    fun testBotReply(systemPrompt: String, sampleUserMessage: String) {
        viewModelScope.launch {
            _replyPreviewState.value = BotReplyPreviewState.Loading
            val res = aiService.previewBotReply(
                systemPrompt = systemPrompt,
                sampleUserMessage = sampleUserMessage,
                onChunk = { partial -> _replyPreviewState.value = BotReplyPreviewState.Streaming(partial) }
            )
            res.fold(
                onSuccess = { full -> _replyPreviewState.value = BotReplyPreviewState.Ready(full) },
                onFailure = { e -> _replyPreviewState.value = BotReplyPreviewState.Error(e.message ?: "Test reply failed.") }
            )
        }
    }

    fun savePromptTemplate(draft: PromptTemplateDraft, existingId: String? = null, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = if (existingId.isNullOrBlank()) {
                repository.createPromptTemplate(currentUserId, draft)
            } else {
                repository.updatePromptTemplate(currentUserId, existingId, draft).map { existingId }
            }
            _isSaving.value = false
            res.fold(
                onSuccess = {
                    _snackbarMessage.value = if (existingId == null) "Template saved" else "Template updated"
                    onDone()
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to save template." }
            )
        }
    }

    fun deletePromptTemplate(templateId: String) {
        viewModelScope.launch {
            repository.deletePromptTemplate(currentUserId, templateId).fold(
                onSuccess = { _snackbarMessage.value = "Template deleted" },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to delete template." }
            )
        }
    }

    fun seedStarterPromptTemplates() {
        viewModelScope.launch {
            _isSaving.value = true
            repository.seedStarterPromptTemplates(currentUserId).fold(
                onSuccess = { _snackbarMessage.value = "Loaded 4 starter prompt templates" },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to load templates." }
            )
            _isSaving.value = false
        }
    }

    fun createFleet(draft: FleetDraft, onSuccess: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.createFleet(currentUserId, draft)
            _isSaving.value = false
            result.fold(
                onSuccess = { newId ->
                    _snackbarMessage.value = "Fleet blueprint saved"
                    onSuccess(newId)
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to save fleet." }
            )
        }
    }

    fun toggleFleetStatus(fleet: BotFleet, targetStatus: BotStatus) {
        if (fleet.id.isBlank() || fleet.parsedStatus == targetStatus) return
        viewModelScope.launch {
            _busyFleetIds.value = _busyFleetIds.value + fleet.id
            val result = repository.toggleFleetStatus(currentUserId, fleet.id, fleet.name, targetStatus)
            _busyFleetIds.value = _busyFleetIds.value - fleet.id
            result.fold(
                onSuccess = { _snackbarMessage.value = "${fleet.name}: ${targetStatus.arabicLabel}" },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Status update failed." }
            )
        }
    }

    fun updateFleetSettings(fleetId: String, draft: FleetDraft, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.updateFleetSettings(currentUserId, fleetId, draft)
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _snackbarMessage.value = "Fleet settings updated"
                    onSuccess()
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Update failed." }
            )
        }
    }

    fun deleteFleet(fleet: BotFleet, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            _busyFleetIds.value = _busyFleetIds.value + fleet.id
            val result = repository.deleteFleet(currentUserId, fleet.id, fleet.name)
            _busyFleetIds.value = _busyFleetIds.value - fleet.id
            result.fold(
                onSuccess = {
                    _snackbarMessage.value = "Fleet deleted"
                    onDeleted()
                },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Delete failed." }
            )
        }
    }

    fun seedStarterTemplates() {
        viewModelScope.launch {
            _isSaving.value = true
            repository.seedStarterTemplates(currentUserId).fold(
                onSuccess = { _snackbarMessage.value = "Added 3 starter fleet blueprints" },
                onFailure = { e -> _snackbarMessage.value = e.message ?: "Failed to seed blueprints." }
            )
            _isSaving.value = false
        }
    }

    fun recordExport(fleet: BotFleet) {
        viewModelScope.launch { repository.recordExportLog(currentUserId, fleet) }
    }

    private companion object {
        const val TAG = "BotiDashboardVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
