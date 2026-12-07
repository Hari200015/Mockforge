package com.example.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Api
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.signOutUser
import com.example.model.MockEndpoint
import com.example.model.UiState
import com.example.ui.screens.EndpointEditorDialog
import com.example.ui.screens.EndpointsStudioScreen
import com.example.ui.screens.LiveRunnerScreen
import com.example.ui.screens.OpenApiImportScreen
import com.example.ui.screens.RequestLogsScreen
import com.example.ui.screens.WorkspaceSwitcherDialog
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.DimSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioInk
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

const val ROUTE_STUDIO = "studio"
const val ROUTE_OPENAPI = "openapi"
const val ROUTE_RUNNER = "runner"
const val ROUTE_LOGS = "logs"

private data class StudioNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val navItems = listOf(
    StudioNavItem(ROUTE_STUDIO, "Studio", Icons.Filled.Api, Icons.Outlined.Api),
    StudioNavItem(ROUTE_OPENAPI, "OpenAPI", Icons.Filled.Code, Icons.Outlined.Code),
    StudioNavItem(ROUTE_RUNNER, "Runner", Icons.Filled.PlayCircle, Icons.Outlined.PlayCircle),
    StudioNavItem(ROUTE_LOGS, "Logs", Icons.Filled.History, Icons.Outlined.History)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MockForgeApp(
    viewModel: MockForgeViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_STUDIO

    val workspacesState by viewModel.workspacesState.collectAsStateWithLifecycle()
    val activeWorkspace by viewModel.activeWorkspace.collectAsStateWithLifecycle()
    val endpointsState by viewModel.endpointsState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val serverStatus by viewModel.serverStatus.collectAsStateWithLifecycle()
    val runnerState by viewModel.runnerState.collectAsStateWithLifecycle()
    val openApiState by viewModel.openApiState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissSnackbar()
        }
    }

    var editingEndpoint by remember { mutableStateOf<MockEndpoint?>(null) }
    var showCreateEndpoint by remember { mutableStateOf(false) }
    var showWorkspaceDialog by remember { mutableStateOf(false) }

    val navigateToRoute: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    if (showWorkspaceDialog) {
        WorkspaceSwitcherDialog(
            workspaces = (workspacesState as? UiState.Success)?.data.orEmpty(),
            activeWorkspace = activeWorkspace,
            userEmail = Firebase.auth.currentUser?.email,
            onSelectWorkspace = { viewModel.selectWorkspace(it) },
            onCreateWorkspace = { name, base, desc, latency, port ->
                viewModel.createWorkspace(name, base, desc, latency, port)
            },
            onSignOut = {
                signOutUser(
                    credentialManager = credentialManager,
                    scope = scope,
                    beforeSignOut = { viewModel.shutdownForSignOut() }
                )
            },
            onDismiss = { showWorkspaceDialog = false }
        )
    }

    if (showCreateEndpoint || editingEndpoint != null) {
        val ws = activeWorkspace
        if (ws != null) {
            EndpointEditorDialog(
                initialEndpoint = editingEndpoint,
                workspaceId = ws.id,
                defaultLatencyMs = ws.defaultLatencyMs,
                onDismiss = {
                    showCreateEndpoint = false
                    editingEndpoint = null
                },
                onSave = { endpoint -> viewModel.saveEndpoint(endpoint) },
                onDelete = { epId -> viewModel.deleteEndpoint(epId) }
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.navigationBars,
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(
                                modifier = Modifier.padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "MockForge",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = StudioInk,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Surface(
                                    onClick = { showWorkspaceDialog = true },
                                    color = Color(0x12FFFFFF),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(999.dp))
                                        .testTag("workspace_switcher_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = activeWorkspace?.name ?: "Workspaces",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = StudioInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Filled.KeyboardArrowDown,
                                            contentDescription = "Switch workspace",
                                            tint = MutedSlate,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = ObsidianBg
                        )
                    )
                    HorizontalDivider(color = HairlineBorder)
                }
            },
            floatingActionButton = {
                if (currentRoute == ROUTE_STUDIO && activeWorkspace != null) {
                    FloatingActionButton(
                        onClick = { showCreateEndpoint = true },
                        containerColor = StudioInk,
                        contentColor = ObsidianBg,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("add_endpoint_fab")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Create mock endpoint")
                    }
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    Column {
                        HorizontalDivider(color = HairlineBorder)
                        NavigationBar(
                            containerColor = Color(0xFF0D1017),
                            tonalElevation = 0.dp
                        ) {
                            navItems.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToRoute(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = StudioInk,
                                        selectedTextColor = StudioInk,
                                        indicatorColor = Color(0x1CFFFFFF),
                                        unselectedIconColor = DimSlate,
                                        unselectedTextColor = DimSlate
                                    ),
                                    modifier = Modifier.testTag("nav_${item.route}")
                                )
                            }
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
                if (useNavRail) {
                    NavigationRail(
                        containerColor = Color(0xFF0D1017),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToRoute(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = StudioInk,
                                    selectedTextColor = StudioInk,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = DimSlate,
                                    unselectedTextColor = DimSlate
                                ),
                                modifier = Modifier.testTag("rail_${item.route}")
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_STUDIO,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 860.dp)
                    ) {
                        composable(ROUTE_STUDIO) {
                            EndpointsStudioScreen(
                                activeWorkspace = activeWorkspace,
                                endpointsState = endpointsState,
                                serverStatus = serverStatus,
                                isMutating = isMutating,
                                onToggleServer = { viewModel.toggleMockServer() },
                                onSeedStarterWorkspace = { viewModel.seedStarterWorkspace() },
                                onNavigateToOpenApi = { navigateToRoute(ROUTE_OPENAPI) },
                                onCreateEndpoint = { showCreateEndpoint = true },
                                onEditEndpoint = { editingEndpoint = it },
                                onToggleEndpointEnabled = { viewModel.toggleEndpointEnabled(it) },
                                onQuickUpdateEndpoint = { ep, status, latency, enabled ->
                                    viewModel.updateEndpointQuickConfig(ep, status, latency, enabled)
                                },
                                onTestEndpoint = { ep ->
                                    viewModel.prepareRunnerForEndpoint(ep)
                                    navigateToRoute(ROUTE_RUNNER)
                                }
                            )
                        }
                        composable(ROUTE_OPENAPI) {
                            OpenApiImportScreen(
                                state = openApiState,
                                onSpecChanged = { viewModel.updateOpenApiInput(it) },
                                onLoadPreset = { viewModel.loadOpenApiPreset(it) },
                                onProvisionAll = {
                                    viewModel.provisionParsedEndpoints()
                                    navigateToRoute(ROUTE_STUDIO)
                                }
                            )
                        }
                        composable(ROUTE_RUNNER) {
                            LiveRunnerScreen(
                                runnerState = runnerState,
                                serverStatus = serverStatus,
                                endpointsState = endpointsState,
                                onSelectEndpoint = { viewModel.prepareRunnerForEndpoint(it) },
                                onMethodChange = { viewModel.updateRunnerMethod(it) },
                                onPathChange = { viewModel.updateRunnerPath(it) },
                                onBodyChange = { viewModel.updateRunnerBody(it) },
                                onFillValidPayload = { viewModel.fillSamplePayload(valid = true) },
                                onFillInvalidPayload = { viewModel.fillSamplePayload(valid = false) },
                                onSendRequest = { viewModel.sendLiveRequest() }
                            )
                        }
                        composable(ROUTE_LOGS) {
                            RequestLogsScreen(
                                logsState = logsState,
                                onClearLogs = { viewModel.clearWorkspaceLogs() }
                            )
                        }
                    }
                }
            }
        }
    }
}
