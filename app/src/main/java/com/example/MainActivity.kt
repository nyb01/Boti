package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AgentExecutionEngine
import com.example.data.AiBlueprintService
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.BotFactoryRepository
import com.example.data.BotFleet
import com.example.data.BotRegion
import com.example.data.BotiRepository
import com.example.data.PromptTemplate
import com.example.firebase.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.AgentDetailScreen
import com.example.ui.screens.AnalyticsLogsScreen
import com.example.ui.screens.BotWizardScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EditFleetSheet
import com.example.ui.screens.FleetDetailScreen
import com.example.ui.screens.FleetGeneratorScreen
import com.example.ui.screens.MyBotsScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.PromptTemplateEditorSheet
import com.example.ui.screens.SecurityDeveloperScreen
import com.example.ui.screens.SettingsPrivacyScreen
import com.example.ui.theme.BotFactoryTheme
import com.example.viewmodel.BotDashboardViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    OVERVIEW(Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_overview"),
    FACTORY(Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_factory"),
    MY_BOTS(Icons.Rounded.SmartToy, Icons.Outlined.SmartToy, "nav_my_bots"),
    FLEETS(Icons.Rounded.GridView, Icons.Outlined.GridView, "nav_fleets"),
    MORE(Icons.Rounded.MoreHoriz, Icons.Outlined.MoreHoriz, "nav_more");

    fun label(lang: AppLanguage): String = when (this) {
        OVERVIEW -> AppStrings.navOverview(lang)
        FACTORY -> AppStrings.navFactory(lang)
        MY_BOTS -> AppStrings.navAgents(lang)
        FLEETS -> AppStrings.navFleets(lang)
        MORE -> AppStrings.navMore(lang)
    }
}

private enum class FactoryMode { WIZARD, TEMPLATES }
private enum class MoreSection { SETTINGS, SECURITY, ANALYTICS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Initialize Firebase App Check BEFORE enableEdgeToEdge / setContent / any Firebase.ai call.
        configureAppCheck(this, intent)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BotiRoot()
        }
    }
}

@Composable
private fun BotiRoot() {
    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        BotFactoryTheme {
            AuthScreen(onAuthSuccess = { currentUser = auth.currentUser })
        }
    } else {
        // Key by UID so switching accounts destroys the previous ViewModel and listeners.
        key(user.uid) {
            AuthenticatedWorkspace(
                userId = user.uid,
                userEmail = user.email,
                userDisplayName = user.displayName
            )
        }
    }
}

@Composable
private fun AuthenticatedWorkspace(
    userId: String,
    userEmail: String?,
    userDisplayName: String?
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: BotDashboardViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            addInitializer(BotDashboardViewModel::class) {
                val db = FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
                val repository = BotFactoryRepository(db)
                val botiRepository = BotiRepository(db)
                val aiService = AiBlueprintService()
                val executionEngine = AgentExecutionEngine()
                BotDashboardViewModel(
                    repository = repository,
                    botiRepository = botiRepository,
                    aiService = aiService,
                    executionEngine = executionEngine,
                    currentUserId = userId,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val agentsState by viewModel.agentsState.collectAsStateWithLifecycle()
    val fleetsState by viewModel.fleetsState.collectAsStateWithLifecycle()
    val templatesState by viewModel.templatesState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val selectedAgentMemory by viewModel.selectedAgentMemory.collectAsStateWithLifecycle()
    val selectedAgentTasks by viewModel.selectedAgentTasks.collectAsStateWithLifecycle()
    val selectedAgentMessages by viewModel.selectedAgentMessages.collectAsStateWithLifecycle()
    val verifiedRole by viewModel.verifiedRole.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val aiGenState by viewModel.aiGenState.collectAsStateWithLifecycle()
    val aiBatchState by viewModel.aiBatchState.collectAsStateWithLifecycle()
    val replyPreviewState by viewModel.replyPreviewState.collectAsStateWithLifecycle()
    val taskRunState by viewModel.taskRunState.collectAsStateWithLifecycle()
    val busyFleetIds by viewModel.busyFleetIds.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val exportedJson by viewModel.exportedJsonPayload.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.OVERVIEW) }
    var factoryMode by remember { mutableStateOf(FactoryMode.WIZARD) }
    var moreSection by remember { mutableStateOf(MoreSection.SETTINGS) }
    var inspectedAgentId by remember { mutableStateOf<String?>(null) }
    var inspectedFleetId by remember { mutableStateOf<String?>(null) }
    var editingFleet by remember { mutableStateOf<BotFleet?>(null) }
    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<PromptTemplate?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(inspectedAgentId) {
        viewModel.selectAgent(inspectedAgentId)
    }

    val allAgents = (agentsState as? UiState.Success)?.data.orEmpty()
    val inspectedAgent = remember(allAgents, inspectedAgentId) {
        inspectedAgentId?.let { id -> allAgents.firstOrNull { it.id == id } }
    }
    val allFleets = (fleetsState as? UiState.Success)?.data.orEmpty()
    val inspectedFleet = remember(allFleets, inspectedFleetId) {
        inspectedFleetId?.let { id -> allFleets.firstOrNull { it.id == id } }
    }
    val defaultRegion = (profileState as? UiState.Success)?.data?.parsedRegion ?: BotRegion.ME_CENTRAL
    val showDetail = inspectedAgent != null || inspectedFleet != null
    val isAr = language == AppLanguage.AR

    BotFactoryTheme(themeMode = themeMode, language = language) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && !showDetail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label(language)
                                        )
                                    },
                                    label = {
                                        Text(
                                            tab.label(language),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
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
                    if (useRail && !showDetail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label(language)
                                        )
                                    },
                                    label = {
                                        Text(
                                            tab.label(language),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when {
                            inspectedAgent != null -> AgentDetailScreen(
                                language = language,
                                agent = inspectedAgent,
                                allAgents = allAgents,
                                memoryState = selectedAgentMemory,
                                tasksState = selectedAgentTasks,
                                messagesState = selectedAgentMessages,
                                taskRunState = taskRunState,
                                onBack = { inspectedAgentId = null },
                                onTransitionLifecycle = { target ->
                                    viewModel.transitionAgentLifecycle(inspectedAgent, target)
                                },
                                onRunTask = { title, prompt ->
                                    viewModel.runAutonomousTask(inspectedAgent, title, prompt)
                                },
                                onAddMemory = { ns, keyText, content ->
                                    viewModel.addAgentMemory(inspectedAgent, ns, keyText, content)
                                },
                                onDeleteMemory = { entryId ->
                                    viewModel.deleteAgentMemory(inspectedAgent.id, entryId)
                                },
                                onClearMemory = {
                                    viewModel.clearAgentMemory(inspectedAgent.id)
                                },
                                onSendMessage = { target, msgType, payload ->
                                    viewModel.sendAgentMessage(inspectedAgent, target, msgType, payload)
                                },
                                onDeleteAgent = {
                                    viewModel.deleteAgent(inspectedAgent) {
                                        inspectedAgentId = null
                                    }
                                },
                                onDecryptMemory = viewModel::decryptMemoryEntry,
                                onMigrateMemory = viewModel::migrateLegacyMemoryEntry
                            )

                            inspectedFleet != null -> FleetDetailScreen(
                                fleet = inspectedFleet,
                                replyPreviewState = replyPreviewState,
                                onBack = { inspectedFleetId = null },
                                onToggleStatus = { target ->
                                    viewModel.toggleFleetStatus(inspectedFleet, target)
                                },
                                onEditClick = { editingFleet = inspectedFleet },
                                onDeleteConfirm = {
                                    viewModel.deleteFleet(inspectedFleet) {
                                        inspectedFleetId = null
                                    }
                                },
                                onExportRecorded = { viewModel.recordExport(inspectedFleet) },
                                onTestBotReply = { sysPrompt, sampleMsg ->
                                    viewModel.testBotReply(sysPrompt, sampleMsg)
                                },
                                onClearReplyPreview = viewModel::clearReplyPreview
                            )

                            else -> when (currentTab) {
                                AppTab.OVERVIEW -> OverviewScreen(
                                    language = language,
                                    verifiedRole = verifiedRole,
                                    profileState = profileState,
                                    agentsState = agentsState,
                                    fleetsState = fleetsState,
                                    auditLogsState = auditLogsState,
                                    onOpenWizard = {
                                        factoryMode = FactoryMode.WIZARD
                                        currentTab = AppTab.FACTORY
                                    },
                                    onOpenAgents = { currentTab = AppTab.MY_BOTS },
                                    onOpenSecurity = {
                                        moreSection = MoreSection.SECURITY
                                        currentTab = AppTab.MORE
                                    },
                                    onInspectAgent = { inspectedAgentId = it.id }
                                )

                                AppTab.FACTORY -> Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilterChip(
                                            selected = factoryMode == FactoryMode.WIZARD,
                                            onClick = { factoryMode = FactoryMode.WIZARD },
                                            label = { Text(AppStrings.wizardTab(language)) },
                                            modifier = Modifier.testTag("factory_mode_wizard")
                                        )
                                        FilterChip(
                                            selected = factoryMode == FactoryMode.TEMPLATES,
                                            onClick = { factoryMode = FactoryMode.TEMPLATES },
                                            label = { Text(AppStrings.autoTemplatesTab(language)) },
                                            modifier = Modifier.testTag("factory_mode_templates")
                                        )
                                    }

                                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        when (factoryMode) {
                                            FactoryMode.WIZARD -> BotWizardScreen(
                                                language = language,
                                                defaultRegion = defaultRegion,
                                                isSaving = isSaving,
                                                onDeployAgent = { draft ->
                                                    viewModel.createAgentFromWizard(draft) { newId ->
                                                        currentTab = AppTab.MY_BOTS
                                                        inspectedAgentId = newId
                                                    }
                                                }
                                            )

                                            FactoryMode.TEMPLATES -> FleetGeneratorScreen(
                                                templatesState = templatesState,
                                                aiGenState = aiGenState,
                                                aiBatchState = aiBatchState,
                                                isSaving = isSaving,
                                                defaultRegion = defaultRegion,
                                                onSeedTemplates = viewModel::seedStarterPromptTemplates,
                                                onCreateTemplateClick = {
                                                    editingTemplate = null
                                                    showTemplateEditor = true
                                                },
                                                onEditTemplateClick = { tpl ->
                                                    editingTemplate = tpl
                                                    showTemplateEditor = true
                                                },
                                                onDeleteTemplate = viewModel::deletePromptTemplate,
                                                onGenerateAutoBatch = { templateId, compiledPrompt, batchSize, category, autoDeploy, activateOnDeploy ->
                                                    viewModel.generateAutoBatchFromTemplate(
                                                        templateId = templateId,
                                                        compiledPrompt = compiledPrompt,
                                                        batchSize = batchSize,
                                                        category = category,
                                                        autoDeploy = autoDeploy,
                                                        activateOnDeploy = activateOnDeploy
                                                    )
                                                },
                                                onDeploySelectedBatch = { selected, activate ->
                                                    viewModel.deploySelectedBatch(selected, activate) {
                                                        currentTab = AppTab.FLEETS
                                                    }
                                                },
                                                onClearBatchState = viewModel::clearBatchState,
                                                onGenerateSingleAiBlueprint = viewModel::generateAiBlueprint,
                                                onClearAiState = viewModel::clearAiState,
                                                onLaunchFleet = { draft ->
                                                    viewModel.createFleet(draft) { newId ->
                                                        currentTab = AppTab.FLEETS
                                                        inspectedFleetId = newId
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }

                                AppTab.MY_BOTS -> MyBotsScreen(
                                    language = language,
                                    agentsState = agentsState,
                                    onOpenWizard = {
                                        factoryMode = FactoryMode.WIZARD
                                        currentTab = AppTab.FACTORY
                                    },
                                    onInspectAgent = { inspectedAgentId = it.id }
                                )

                                AppTab.FLEETS -> DashboardScreen(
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
                                    onNavigateToGenerator = {
                                        factoryMode = FactoryMode.TEMPLATES
                                        currentTab = AppTab.FACTORY
                                    },
                                    onSeedStarters = viewModel::seedStarterTemplates
                                )

                                AppTab.MORE -> Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilterChip(
                                            selected = moreSection == MoreSection.SETTINGS,
                                            onClick = { moreSection = MoreSection.SETTINGS },
                                            label = { Text(if (isAr) "الإعدادات" else "Settings") },
                                            modifier = Modifier.testTag("more_settings")
                                        )
                                        FilterChip(
                                            selected = moreSection == MoreSection.SECURITY,
                                            onClick = { moreSection = MoreSection.SECURITY },
                                            label = { Text(if (isAr) "الأمان" else "Security") },
                                            modifier = Modifier.testTag("more_security")
                                        )
                                        FilterChip(
                                            selected = moreSection == MoreSection.ANALYTICS,
                                            onClick = { moreSection = MoreSection.ANALYTICS },
                                            label = { Text(if (isAr) "السجلات" else "Logs") },
                                            modifier = Modifier.testTag("more_analytics")
                                        )
                                    }

                                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        when (moreSection) {
                                            MoreSection.SETTINGS -> SettingsPrivacyScreen(
                                                language = language,
                                                themeMode = themeMode,
                                                profileState = profileState,
                                                userEmail = userEmail,
                                                isSaving = isSaving,
                                                exportedJson = exportedJson,
                                                onClearExportedJson = viewModel::clearExportedJson,
                                                onUpdateThemeAndLanguage = viewModel::updateThemeAndLanguage,
                                                onUpdateDefaultRegion = viewModel::updateDefaultRegion,
                                                onExportData = viewModel::exportAllUserData,
                                                onDeleteAccountData = {
                                                    viewModel.deleteAccountData {
                                                        signOutUser(credentialManager, scope)
                                                    }
                                                },
                                                onSignOut = {
                                                    signOutUser(credentialManager, scope)
                                                }
                                            )

                                            MoreSection.SECURITY -> SecurityDeveloperScreen(
                                                language = language,
                                                verifiedRole = verifiedRole
                                            )

                                            MoreSection.ANALYTICS -> AnalyticsLogsScreen(
                                                fleetsState = fleetsState,
                                                logsState = logsState
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (editingFleet != null) {
            val target = editingFleet!!
            EditFleetSheet(
                fleet = target,
                isSaving = isSaving,
                onDismiss = { editingFleet = null },
                onSave = { updatedDraft ->
                    viewModel.updateFleetSettings(target.id, updatedDraft) {
                        editingFleet = null
                    }
                }
            )
        }

        if (showTemplateEditor) {
            PromptTemplateEditorSheet(
                existing = editingTemplate,
                isSaving = isSaving,
                onDismiss = {
                    showTemplateEditor = false
                    editingTemplate = null
                },
                onSave = { draft ->
                    viewModel.savePromptTemplate(draft, editingTemplate?.id) {
                        showTemplateEditor = false
                        editingTemplate = null
                    }
                }
            )
        }
    }
}
