package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AiBlueprintService
import com.example.data.BotFactoryRepository
import com.example.data.BotFleet
import com.example.data.BotRegion
import com.example.firebase.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.AnalyticsLogsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EditFleetSheet
import com.example.ui.screens.FleetDetailScreen
import com.example.ui.screens.FleetGeneratorScreen
import com.example.ui.screens.SubscriptionProfileScreen
import com.example.ui.theme.BotFactoryTheme
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceMidnight
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.BotDashboardViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppTab(
    val arabicLabel: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("اللوحة", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    GENERATOR("التوليد", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_generator"),
    ANALYTICS("التحليلات", Icons.Rounded.Analytics, Icons.Outlined.Analytics, "nav_analytics"),
    PROFILE("الحساب", Icons.Rounded.Person, Icons.Outlined.Person, "nav_profile")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        // STEP 2: Enable Edge-to-Edge and render Compose UI
        enableEdgeToEdge()
        setContent {
            BotFactoryTheme {
                BotFactoryAppRoot()
            }
        }
    }
}

@Composable
private fun BotFactoryAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedWorkspace(
                currentUserId = user.uid,
                userEmail = user.email,
                userDisplayName = user.displayName
            )
        }
    }
}

@Composable
private fun AuthenticatedWorkspace(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: BotDashboardViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                BotDashboardViewModel(
                    repository = BotFactoryRepository(db),
                    aiService = AiBlueprintService(),
                    currentUserId = currentUserId,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val fleetsState by viewModel.fleetsState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val aiGenState by viewModel.aiGenState.collectAsStateWithLifecycle()
    val busyFleetIds by viewModel.busyFleetIds.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var inspectedFleetId by remember { mutableStateOf<String?>(null) }
    var editingFleet by remember { mutableStateOf<BotFleet?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val allFleets = (fleetsState as? UiState.Success)?.data.orEmpty()
    val inspectedFleet = inspectedFleetId?.let { id -> allFleets.firstOrNull { it.id == id } }
    val defaultRegion = (profileState as? UiState.Success)?.data?.parsedRegion ?: BotRegion.ME_CENTRAL

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && inspectedFleet == null) {
                    NavigationBar(containerColor = SurfaceMidnight) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.arabicLabel
                                    )
                                },
                                label = { Text(tab.arabicLabel) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyanPrimary,
                                    selectedTextColor = CyanPrimary,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && inspectedFleet == null) {
                    NavigationRail(containerColor = SurfaceMidnight) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.arabicLabel
                                    )
                                },
                                label = { Text(tab.arabicLabel) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyanPrimary,
                                    selectedTextColor = CyanPrimary,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (inspectedFleet != null) {
                        FleetDetailScreen(
                            fleet = inspectedFleet,
                            onBack = { inspectedFleetId = null },
                            onToggleStatus = { newStatus -> viewModel.toggleFleetStatus(inspectedFleet, newStatus) },
                            onEditClick = { editingFleet = inspectedFleet },
                            onDeleteConfirm = {
                                viewModel.deleteFleet(inspectedFleet) {
                                    inspectedFleetId = null
                                }
                            },
                            onExportRecorded = { viewModel.recordExport(inspectedFleet) }
                        )
                    } else {
                        when (currentTab) {
                            AppTab.DASHBOARD -> DashboardScreen(
                                profileState = profileState,
                                fleetsState = fleetsState,
                                selectedFilter = selectedFilter,
                                searchQuery = searchQuery,
                                busyFleetIds = busyFleetIds,
                                isSaving = isSaving,
                                onFilterChange = viewModel::setFilter,
                                onSearchChange = viewModel::setSearchQuery,
                                onToggleStatus = viewModel::toggleFleetStatus,
                                onEditFleet = { editingFleet = it },
                                onInspectFleet = { inspectedFleetId = it.id },
                                onNavigateToGenerator = { currentTab = AppTab.GENERATOR },
                                onSeedStarters = viewModel::seedStarterTemplates
                            )

                            AppTab.GENERATOR -> FleetGeneratorScreen(
                                aiGenState = aiGenState,
                                isSaving = isSaving,
                                defaultRegion = defaultRegion,
                                onGenerateAiBlueprint = viewModel::generateAiBlueprint,
                                onClearAiState = viewModel::clearAiState,
                                onLaunchFleet = { draft ->
                                    viewModel.createFleet(draft) { newId ->
                                        currentTab = AppTab.DASHBOARD
                                        inspectedFleetId = newId
                                    }
                                }
                            )

                            AppTab.ANALYTICS -> AnalyticsLogsScreen(
                                fleetsState = fleetsState,
                                logsState = logsState
                            )

                            AppTab.PROFILE -> SubscriptionProfileScreen(
                                profileState = profileState,
                                fleetsState = fleetsState,
                                userEmail = userEmail,
                                onSelectPlanAndRegion = viewModel::updatePlan,
                                onSignOut = {
                                    signOutUser(credentialManager, scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val fleetToEdit = editingFleet
    if (fleetToEdit != null) {
        EditFleetSheet(
            fleet = fleetToEdit,
            isSaving = isSaving,
            onDismiss = { editingFleet = null },
            onSave = { updatedDraft ->
                viewModel.updateFleetSettings(fleetToEdit.id, updatedDraft) {
                    editingFleet = null
                }
            }
        )
    }
}
