package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiBlueprintService
import com.example.data.AiFleetBlueprint
import com.example.data.BotFactoryRepository
import com.example.data.BotFleet
import com.example.data.BotRegion
import com.example.data.BotStatus
import com.example.data.FleetDraft
import com.example.data.FleetLog
import com.example.data.SubscriberProfile
import com.example.data.SubscriptionPlan
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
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
            val totalBots = fleets.sumOf { it.targetCount }
            val avgSuccess = fleets.map { it.successRate }.average().let {
                if (it.isNaN()) 0.0 else ((it * 10.0).toInt()) / 10.0
            }
            val avgLatency = fleets.map { it.avgLatencyMs }.average().toLong()
            return DashboardMetrics(
                totalBots = totalBots,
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

class BotDashboardViewModel(
    private val repository: BotFactoryRepository,
    private val aiService: AiBlueprintService,
    private val currentUserId: String,
    private val userEmail: String?,
    private val userDisplayName: String?
) : ViewModel() {

    val profileState: StateFlow<UiState<SubscriberProfile?>> = repository.observeProfile(currentUserId)
        .map<SubscriberProfile?, UiState<SubscriberProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Profile stream error", root)
            emit(UiState.Error(root.message ?: "تعذر تحميل بيانات الاشتراك."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val fleetsState: StateFlow<UiState<List<BotFleet>>> = repository.observeFleets(currentUserId)
        .map<List<BotFleet>, UiState<List<BotFleet>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Fleets stream error", root)
            emit(UiState.Error(root.message ?: "تعذر تحميل قائمة الأساطيل."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val logsState: StateFlow<UiState<List<FleetLog>>> = repository.observeLogs(currentUserId)
        .map<List<FleetLog>, UiState<List<FleetLog>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Logs stream error", root)
            emit(UiState.Error(root.message ?: "تعذر تحميل سجل النشاط."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _selectedFilter = MutableStateFlow(FleetFilter.ALL)
    val selectedFilter: StateFlow<FleetFilter> = _selectedFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _aiGenState = MutableStateFlow<AiGenState>(AiGenState.Idle)
    val aiGenState: StateFlow<AiGenState> = _aiGenState.asStateFlow()

    private val _busyFleetIds = MutableStateFlow<Set<String>>(emptySet())
    val busyFleetIds: StateFlow<Set<String>> = _busyFleetIds.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureProfile(
                userId = currentUserId,
                displayName = userDisplayName.orEmpty(),
                email = userEmail
            )
        }
    }

    fun setFilter(filter: FleetFilter) {
        _selectedFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun clearAiState() {
        _aiGenState.value = AiGenState.Idle
    }

    fun generateAiBlueprint(goalArabic: String) {
        viewModelScope.launch {
            _aiGenState.value = AiGenState.Loading
            val result = aiService.generateBlueprint(goalArabic)
            result.fold(
                onSuccess = { blueprint ->
                    _aiGenState.value = AiGenState.Ready(blueprint)
                    _snackbarMessage.value = "تم توليد مخطط «${blueprint.name}» بنجاح!"
                },
                onFailure = { error ->
                    _aiGenState.value = AiGenState.Error(error.message ?: "تعذر التوليد.")
                }
            )
        }
    }

    fun createFleet(draft: FleetDraft, onSuccess: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.createFleet(currentUserId, draft)
            _isSaving.value = false
            result.fold(
                onSuccess = { newId ->
                    syncQuotaTotal()
                    _snackbarMessage.value = "تم إطلاق الأسطول بنجاح!"
                    onSuccess(newId)
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "تعذر إنشاء الأسطول."
                }
            )
        }
    }

    fun toggleFleetStatus(fleet: BotFleet, targetStatus: BotStatus) {
        if (fleet.id.isBlank() || fleet.parsedStatus == targetStatus) return
        viewModelScope.launch {
            _busyFleetIds.value = _busyFleetIds.value + fleet.id
            val result = repository.toggleFleetStatus(
                userId = currentUserId,
                fleetId = fleet.id,
                fleetName = fleet.name,
                newStatus = targetStatus
            )
            _busyFleetIds.value = _busyFleetIds.value - fleet.id
            result.fold(
                onSuccess = {
                    val label = if (targetStatus == BotStatus.ACTIVE) "تم تفعيل" else "تم إيقاف"
                    _snackbarMessage.value = "$label «${fleet.name}»"
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "تعذر تغيير حالة الأسطول."
                }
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
                    syncQuotaTotal()
                    _snackbarMessage.value = "تم حفظ إعدادات الأسطول بنجاح"
                    onSuccess()
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "تعذر تحديث الإعدادات."
                }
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
                    syncQuotaTotal()
                    _snackbarMessage.value = "تم حذف الأسطول «${fleet.name}»"
                    onDeleted()
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "تعذر حذف الأسطول."
                }
            )
        }
    }

    fun updatePlan(plan: SubscriptionPlan, defaultRegion: BotRegion) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.updateSubscriptionPlan(currentUserId, plan, defaultRegion)
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _snackbarMessage.value = "تم تحديث إعدادات الاشتراك إلى ${plan.arabicLabel}"
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "تعذر تحديث الاشتراك."
                }
            )
        }
    }

    fun seedStarterTemplates() {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.seedStarterTemplates(currentUserId)
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    syncQuotaTotal()
                    _snackbarMessage.value = "تمت إضافة 3 أساطيل قياسية جاهزة للتجربة!"
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.message ?: "تعذر إضافة القوالب الجاهزة."
                }
            )
        }
    }

    fun recordExport(fleet: BotFleet) {
        viewModelScope.launch {
            repository.recordExportLog(currentUserId, fleet)
        }
    }

    private fun syncQuotaTotal() {
        val currentFleets = (fleetsState.value as? UiState.Success)?.data ?: return
        val total = currentFleets.sumOf { it.targetCount }
        viewModelScope.launch {
            repository.syncTotalBotsGenerated(currentUserId, total)
        }
    }

    private companion object {
        const val TAG = "BotDashboardVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
