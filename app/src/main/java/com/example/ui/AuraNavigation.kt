package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.model.UiState
import com.example.ui.screens.AgentConversationsScreen
import com.example.ui.screens.AgentNetworkScreen
import com.example.ui.screens.ApiKeyCenterScreen
import com.example.ui.screens.BudgetManagerScreen
import com.example.ui.screens.ChannelManagerScreen
import com.example.ui.screens.CommunityManagerScreen
import com.example.ui.screens.CompetitorResearchScreen
import com.example.ui.screens.DriveReelsFactoryScreen
import com.example.ui.screens.EnterpriseControlScreen
import com.example.ui.screens.ExecutionHistoryScreen
import com.example.ui.screens.GitHubDashboardScreen
import com.example.ui.screens.GrowthAnalyticsScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.PublishingCalendarScreen
import com.example.ui.screens.ScreenAutomationScreen
import com.example.ui.screens.ScriptStudioScreen
import com.example.ui.screens.SecurityAndPermissionsScreen
import com.example.ui.screens.SeoStudioScreen
import com.example.ui.screens.SkillOsDashboardScreen
import com.example.ui.screens.SystemDiagnosticsScreen
import com.example.ui.screens.ThumbnailStudioScreen
import com.example.ui.screens.ToolMarketplaceScreen
import com.example.ui.screens.TrendDiscoveryScreen
import com.example.ui.screens.VideoFactoryScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

object AuraRoutes {
    const val OVERVIEW = "overview"
    const val CHANNELS = "channels"
    const val TRENDS = "trends"
    const val COMPETITORS = "competitors"
    const val VIDEO_FACTORY = "video_factory"
    const val SCRIPTS = "scripts"
    const val THUMBNAILS = "thumbnails"
    const val SEO = "seo"
    const val PUBLISHING = "publishing"
    const val GROWTH = "growth"
    const val COMMUNITY = "community"
    const val AGENTS = "agents"
    const val CONVERSATIONS = "conversations"
    const val TOOLS = "tools"
    const val API_KEYS = "api_keys"
    const val SCREEN_AUTO = "screen_auto"
    const val BUDGET = "budget"
    const val HISTORY = "history"
    const val DIAGNOSTICS = "diagnostics"
    const val SECURITY = "security"
    const val GITHUB = "github"
    const val SKILL_OS = "skill_os"
    const val ENTERPRISE = "enterprise"
    const val DRIVE_REELS = "drive_reels"
}

data class AuraScreenSpec(
    val route: String,
    val title: String,
    val shortLabel: String,
    val department: String,
    val icon: ImageVector
)

val AURA_20_SCREENS: List<AuraScreenSpec> = listOf(
    AuraScreenSpec(AuraRoutes.OVERVIEW, "Command Overview", "Overview", "Command", Icons.Filled.Dashboard),
    AuraScreenSpec(AuraRoutes.CHANNELS, "Channel Creation & OAuth", "Channels", "Command", Icons.Filled.Tv),
    AuraScreenSpec(AuraRoutes.TRENDS, "Trend Discovery", "Trends", "Research", Icons.Filled.TrendingUp),
    AuraScreenSpec(AuraRoutes.COMPETITORS, "Competitor Intelligence", "Rivals", "Research", Icons.Filled.QueryStats),
    AuraScreenSpec(AuraRoutes.VIDEO_FACTORY, "AI Video Factory", "Factory", "Production", Icons.Filled.MovieCreation),
    AuraScreenSpec(AuraRoutes.DRIVE_REELS, "Drive to YouTube Reels", "Drive Reels", "Production", Icons.Filled.FolderOpen),
    AuraScreenSpec(AuraRoutes.SCRIPTS, "Script & Storyboard Studio", "Scripts", "Production", Icons.Filled.Description),
    AuraScreenSpec(AuraRoutes.THUMBNAILS, "Thumbnail Studio", "Thumbnails", "Production", Icons.Filled.Image),
    AuraScreenSpec(AuraRoutes.SEO, "SEO & Metadata Studio", "SEO", "Production", Icons.Filled.Tag),
    AuraScreenSpec(AuraRoutes.PUBLISHING, "Publishing Calendar", "Publish", "Growth", Icons.Filled.CalendarMonth),
    AuraScreenSpec(AuraRoutes.GROWTH, "Growth & Analytics", "Growth", "Growth", Icons.Filled.Analytics),
    AuraScreenSpec(AuraRoutes.COMMUNITY, "Community Manager", "Community", "Growth", Icons.Filled.Forum),
    AuraScreenSpec(AuraRoutes.AGENTS, "20-Agent AI Network", "Agents", "Company", Icons.Filled.AccountTree),
    AuraScreenSpec(AuraRoutes.CONVERSATIONS, "Agent Conversations", "Chat", "Company", Icons.Filled.Chat),
    AuraScreenSpec(AuraRoutes.TOOLS, "Open-Source Tool Lab", "Tools", "Infrastructure", Icons.Filled.Build),
    AuraScreenSpec(AuraRoutes.SKILL_OS, "Universal Skill OS", "Skill OS", "Infrastructure", Icons.Filled.Extension),
    AuraScreenSpec(AuraRoutes.ENTERPRISE, "Enterprise Control & Gate", "Enterprise", "Infrastructure", Icons.Filled.CloudDone),
    AuraScreenSpec(AuraRoutes.API_KEYS, "API Key & Model Vault", "API Keys", "Infrastructure", Icons.Filled.Key),
    AuraScreenSpec(AuraRoutes.GITHUB, "GitHub CI & APK Control", "GitHub CI", "Infrastructure", Icons.Filled.Code),
    AuraScreenSpec(AuraRoutes.SCREEN_AUTO, "Screen Control & Automation", "Screen Ctrl", "Control", Icons.Filled.TouchApp),
    AuraScreenSpec(AuraRoutes.BUDGET, "Budget & Quota Manager", "Budget", "Control", Icons.Filled.AttachMoney),
    AuraScreenSpec(AuraRoutes.HISTORY, "Execution & Audit History", "History", "Control", Icons.Filled.History),
    AuraScreenSpec(AuraRoutes.DIAGNOSTICS, "System Diagnostics", "Health", "Control", Icons.Filled.HealthAndSafety),
    AuraScreenSpec(AuraRoutes.SECURITY, "Security, Backup & Auth", "Security", "Control", Icons.Filled.Security)
)

private val BOTTOM_PILLARS = listOf(
    AuraRoutes.OVERVIEW,
    AuraRoutes.TRENDS,
    AuraRoutes.VIDEO_FACTORY,
    AuraRoutes.PUBLISHING,
    AuraRoutes.AGENTS
)

@Composable
fun AuraAppRoot(
    oauthUri: Uri?,
    onConsumeOAuthUri: () -> Unit
) {
    val context = LocalContext.current
    val firebaseAvailable = remember(context) {
        com.example.AuraApplication.isFirebaseConfigured(context)
    }
    var currentUser by remember {
        mutableStateOf<FirebaseUser?>(
            if (firebaseAvailable) runCatching { Firebase.auth.currentUser }.getOrNull() else null
        )
    }
    var skipSignIn by remember { mutableStateOf(false) }

    DisposableEffect(firebaseAvailable) {
        if (!firebaseAvailable) {
            onDispose { }
        } else {
            val authInstance = runCatching { Firebase.auth }.getOrNull()
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            runCatching { authInstance?.addAuthStateListener(listener) }
            onDispose {
                runCatching { authInstance?.removeAuthStateListener(listener) }
            }
        }
    }

    val activeUser = currentUser
    if (activeUser == null && !skipSignIn) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = if (com.example.AuraApplication.isFirebaseConfigured(context)) {
                    runCatching { Firebase.auth.currentUser }.getOrNull()
                } else null
            },
            onContinueWithoutSignIn = {
                skipSignIn = true
            }
        )
    } else {
        val activeUid = activeUser?.uid ?: "local_owner"
        val app = context.applicationContext as Application
        val viewModel: AuraViewModel = viewModel(
            key = activeUid,
            factory = AuraViewModel.provideFactory(app, activeUid)
        )

        LaunchedEffect(oauthUri, activeUid) {
            if (oauthUri != null) {
                viewModel.handleOAuthRedirect(oauthUri)
                onConsumeOAuthUri()
            }
        }

        AuraDashboardShell(
            viewModel = viewModel,
            isGuestMode = activeUser == null,
            onRequestSignInOrOut = {
                skipSignIn = false
                currentUser = if (com.example.AuraApplication.isFirebaseConfigured(context)) {
                    runCatching { Firebase.auth.currentUser }.getOrNull()
                } else null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuraDashboardShell(
    viewModel: AuraViewModel,
    isGuestMode: Boolean = false,
    onRequestSignInOrOut: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AuraRoutes.OVERVIEW
    val currentSpec = AURA_20_SCREENS.firstOrNull { it.route == currentRoute } ?: AURA_20_SCREENS.first()

    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val profileState by viewModel.companyProfileState.collectAsStateWithLifecycle()
    val workflowState by viewModel.workflowState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val profile = (profileState as? UiState.Success)?.data

    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val navigateTo: (String) -> Unit = { route ->
        if (route != currentRoute) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
        scope.launch {
            if (drawerState.isOpen) drawerState.close()
        }
    }

    if (currentRoute != AuraRoutes.OVERVIEW) {
        BackHandler {
            navigateTo(AuraRoutes.OVERVIEW)
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 760.dp

        val drawerBody: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("AURA AI STUDIO", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("20 Modules • Autonomous Co.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                val grouped = AURA_20_SCREENS.groupBy { it.department }
                grouped.forEach { (dept, items) ->
                    Text(
                        text = dept.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                    items.forEach { spec ->
                        NavigationDrawerItem(
                            selected = currentRoute == spec.route,
                            onClick = { navigateTo(spec.route) },
                            icon = { Icon(spec.icon, contentDescription = spec.title) },
                            label = { Text(spec.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("drawer_nav_${spec.route}")
                        )
                    }
                }
            }
        }

        val mainScaffold: @Composable () -> Unit = {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    Column {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            navigationIcon = {
                                if (!isWideLayout) {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("open_navigation_drawer_button")
                                    ) {
                                        Icon(Icons.Filled.Menu, contentDescription = "Open Studio Navigation")
                                    }
                                }
                            },
                            title = {
                                Column {
                                    Text(
                                        text = currentSpec.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${currentSpec.department} • AURA AI",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { navigateTo(AuraRoutes.CONVERSATIONS) },
                                    modifier = Modifier.testTag("topbar_chat_button")
                                ) {
                                    Icon(Icons.Filled.Chat, contentDescription = "AURA Assistant Chat")
                                }
                                IconButton(
                                    onClick = {
                                        val stopped = profile?.emergencyStopActive == true
                                        viewModel.triggerEmergencyStop(!stopped)
                                    },
                                    modifier = Modifier.testTag("topbar_estop_button")
                                ) {
                                    Icon(
                                        Icons.Filled.StopCircle,
                                        contentDescription = "Emergency Stop",
                                        tint = if (profile?.emergencyStopActive == true) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        )
                        if (isBusy || workflowState.running) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (isGuestMode) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Local Guest Mode — Cloud Firestore sync requires Google Sign-In.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = onRequestSignInOrOut,
                                        modifier = Modifier.testTag("guest_mode_sign_in_button")
                                    ) {
                                        Text("Sign In")
                                    }
                                }
                            }
                        }
                        if (profile?.emergencyStopActive == true) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "EMERGENCY STOP ACTIVE — All autonomous runs halted.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { viewModel.triggerEmergencyStop(false) }) {
                                        Text("Resume")
                                    }
                                }
                            }
                        }
                        // Quick horizontal screen strip for rapid 1-tap switching across all 20 screens
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AURA_20_SCREENS.forEach { spec ->
                                FilterChip(
                                    selected = currentRoute == spec.route,
                                    onClick = { navigateTo(spec.route) },
                                    label = { Text(spec.shortLabel) },
                                    modifier = Modifier.testTag("chip_nav_${spec.route}")
                                )
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!isWideLayout) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            BOTTOM_PILLARS.forEach { route ->
                                val spec = AURA_20_SCREENS.first { it.route == route }
                                NavigationBarItem(
                                    selected = currentRoute == route,
                                    onClick = { navigateTo(route) },
                                    icon = { Icon(spec.icon, contentDescription = spec.title) },
                                    label = { Text(spec.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("bottom_nav_$route")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = AuraRoutes.OVERVIEW,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(AuraRoutes.OVERVIEW) {
                            OverviewScreen(viewModel = viewModel, onNavigate = navigateTo)
                        }
                        composable(AuraRoutes.CHANNELS) { ChannelManagerScreen(viewModel) }
                        composable(AuraRoutes.TRENDS) {
                            TrendDiscoveryScreen(viewModel = viewModel, onNavigateToFactory = { navigateTo(AuraRoutes.VIDEO_FACTORY) })
                        }
                        composable(AuraRoutes.COMPETITORS) { CompetitorResearchScreen(viewModel) }
                        composable(AuraRoutes.VIDEO_FACTORY) { VideoFactoryScreen(viewModel) }
                        composable(AuraRoutes.DRIVE_REELS) { DriveReelsFactoryScreen(viewModel) }
                        composable(AuraRoutes.SCRIPTS) { ScriptStudioScreen(viewModel) }
                        composable(AuraRoutes.THUMBNAILS) { ThumbnailStudioScreen(viewModel) }
                        composable(AuraRoutes.SEO) { SeoStudioScreen(viewModel) }
                        composable(AuraRoutes.PUBLISHING) { PublishingCalendarScreen(viewModel) }
                        composable(AuraRoutes.GROWTH) { GrowthAnalyticsScreen(viewModel) }
                        composable(AuraRoutes.COMMUNITY) { CommunityManagerScreen(viewModel) }
                        composable(AuraRoutes.AGENTS) { AgentNetworkScreen(viewModel) }
                        composable(AuraRoutes.CONVERSATIONS) { AgentConversationsScreen(viewModel) }
                        composable(AuraRoutes.TOOLS) { ToolMarketplaceScreen(viewModel) }
                        composable(AuraRoutes.SKILL_OS) { SkillOsDashboardScreen(viewModel) }
                        composable(AuraRoutes.ENTERPRISE) { EnterpriseControlScreen(viewModel) }
                        composable(AuraRoutes.API_KEYS) { ApiKeyCenterScreen(viewModel) }
                        composable(AuraRoutes.GITHUB) { GitHubDashboardScreen(viewModel) }
                        composable(AuraRoutes.SCREEN_AUTO) { ScreenAutomationScreen(viewModel) }
                        composable(AuraRoutes.BUDGET) { BudgetManagerScreen(viewModel) }
                        composable(AuraRoutes.HISTORY) { ExecutionHistoryScreen(viewModel) }
                        composable(AuraRoutes.DIAGNOSTICS) { SystemDiagnosticsScreen(viewModel) }
                        composable(AuraRoutes.SECURITY) {
                            SecurityAndPermissionsScreen(
                                viewModel = viewModel,
                                isGuestMode = isGuestMode,
                                onSignedOut = onRequestSignInOrOut
                            )
                        }
                    }
                }
            }
        }

        if (isWideLayout) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(modifier = Modifier.width(276.dp)) {
                        drawerBody()
                    }
                }
            ) {
                mainScaffold()
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(288.dp)) {
                        drawerBody()
                    }
                }
            ) {
                mainScaffold()
            }
        }
    }
}
