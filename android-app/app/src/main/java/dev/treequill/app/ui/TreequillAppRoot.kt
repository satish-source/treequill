package dev.treequill.app.ui

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Forest
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.treequill.app.AppContainer
import dev.treequill.app.core.ParsedOAuthRedirect
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.ui.components.InitialsAvatar
import dev.treequill.app.ui.components.NavBarItemSpec
import dev.treequill.app.ui.components.PlanTierBadge
import dev.treequill.app.ui.components.PlayStoreBottomNavBar
import dev.treequill.app.ui.components.TreequillLogoMark
import dev.treequill.app.ui.screens.AuthScreen
import dev.treequill.app.ui.screens.GrowthTimelineDialog
import dev.treequill.app.ui.screens.OnboardingScreen
import dev.treequill.app.ui.screens.OverviewScreen
import dev.treequill.app.ui.screens.PlansAndBillingDialog
import dev.treequill.app.ui.screens.PlantingsScreen
import dev.treequill.app.ui.screens.ProToolsScreen
import dev.treequill.app.ui.screens.ProToolsSection
import dev.treequill.app.ui.screens.ProfileScreen
import dev.treequill.app.ui.screens.RecordPlantingDialog
import dev.treequill.app.ui.theme.TreequillColors
import dev.treequill.app.ui.theme.TreequillTheme
import dev.treequill.app.work.SyncWorker
import kotlinx.coroutines.launch

private enum class BottomTab(val id: String, val navLabel: String, val headerTitle: String) {
    HOME("home", "Home", "Treequill"),
    TREES("trees", "Trees", "My Forest"),
    TOOLS("tools", "Explore", "Explore & Field Kit"),
    PROFILE("profile", "Profile", "Impact Profile")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreequillAppRoot(
    container: AppContainer,
    incomingOAuthRedirect: ParsedOAuthRedirect?,
    incomingAuthError: String? = null,
    onConsumedOAuth: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by container.repository.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var themeMode by remember { mutableStateOf(container.sessionStore.getThemeMode()) }
    var onboardingDone by remember { mutableStateOf(container.sessionStore.hasCompletedOnboarding()) }
    var activeTab by remember { mutableStateOf(BottomTab.HOME) }
    var proToolsSection by remember { mutableStateOf(ProToolsSection.TOOLKIT) }
    var treesMapMode by remember { mutableStateOf(false) }
    var authErrorBanner by remember {
        mutableStateOf(container.sessionStore.consumeSessionRecoveryNotice())
    }
    var isExchangingOAuth by remember { mutableStateOf(false) }
    var lastHandledOAuth by remember { mutableStateOf<ParsedOAuthRedirect?>(null) }

    var showRecordDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<PlantingRecord?>(null) }
    var replantSource by remember { mutableStateOf<PlantingRecord?>(null) }
    var prefillSpeciesId by remember { mutableStateOf<String?>(null) }
    var prefillCoord by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var checkInTarget by remember { mutableStateOf<PlantingRecord?>(null) }
    var showPlansDialog by remember { mutableStateOf(false) }

    // Exchange OAuth PKCE code or implicit tokens without cancelling mid-flight on key reset
    LaunchedEffect(incomingOAuthRedirect, incomingAuthError) {
        if (!incomingAuthError.isNullOrBlank()) {
            authErrorBanner = incomingAuthError
            isExchangingOAuth = false
            onConsumedOAuth()
            return@LaunchedEffect
        }
        val redirect = incomingOAuthRedirect ?: run {
            lastHandledOAuth = null
            return@LaunchedEffect
        }
        if (lastHandledOAuth == redirect) return@LaunchedEffect
        lastHandledOAuth = redirect
        isExchangingOAuth = true
        authErrorBanner = null
        scope.launch {
            try {
                when (redirect) {
                    is ParsedOAuthRedirect.AuthorizationCode -> {
                        container.supabaseClient.exchangeOAuthCode(redirect.code)
                    }
                    is ParsedOAuthRedirect.ImplicitTokens -> {
                        container.supabaseClient.completeImplicitOAuthSession(
                            accessToken = redirect.accessToken,
                            refreshToken = redirect.refreshToken,
                            expiresInSec = redirect.expiresInSec
                        )
                    }
                    else -> Unit
                }
                container.repository.refreshFromCloud(syncFirst = true)
            } catch (ex: Throwable) {
                authErrorBanner = SafeErrors.toAuthMessage(ex)
            } finally {
                isExchangingOAuth = false
                onConsumedOAuth()
            }
        }
    }

    // Initial cloud refresh + auto-sync when internet restores or after phone reboot
    LaunchedEffect(state.session?.userId) {
        if (state.session != null) {
            if (container.repository.pendingTotalCount() > 0) {
                SyncWorker.enqueue(context)
            }
            container.repository.refreshFromCloud(syncFirst = true)
        }
    }

    DisposableEffect(state.session?.userId) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        fun triggerOnlineSync() {
            if (state.session == null) return
            scope.launch {
                val synced = container.repository.syncPendingQueue(allowUnvalidatedInternet = true)
                if (synced > 0) {
                    container.repository.refreshFromCloud(syncFirst = false)
                    snackbarHostState.showSnackbar("Synced $synced offline record(s) to cloud.")
                }
            }
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                triggerOnlineSync()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    container.repository.pendingTotalCount() > 0
                ) {
                    triggerOnlineSync()
                }
            }
        }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm?.registerNetworkCallback(req, callback) }
        onDispose {
            runCatching { cm?.unregisterNetworkCallback(callback) }
        }
    }

    TreequillTheme(themeMode = themeMode) {
        if (state.session == null && !onboardingDone) {
            OnboardingScreen(
                onFinished = {
                    container.sessionStore.setOnboardingCompleted(true)
                    onboardingDone = true
                }
            )
            return@TreequillTheme
        }

        if (state.session == null) {
            AuthScreen(
                supabaseClient = container.supabaseClient,
                initialError = authErrorBanner ?: state.errorMessage,
                isCompletingExternalAuth = isExchangingOAuth,
                onAuthenticated = {
                    authErrorBanner = null
                    scope.launch {
                        container.repository.refreshFromCloud(syncFirst = true)
                    }
                }
            )
            return@TreequillTheme
        }

        val pendingCount = state.pendingPlantings.size + state.pendingCheckInsCount
        val profileDisplayName = state.profile?.displayName?.takeIf { it.isNotBlank() }
            ?: state.profile?.username
            ?: state.session?.email?.substringBefore("@")
            ?: "Treequill"
        val isProOrTeam = state.effectivePlan == PlanTier.PRO || state.effectivePlan == PlanTier.TEAM

        val leftNav = listOf(
            NavBarItemSpec(
                id = BottomTab.HOME.id,
                label = BottomTab.HOME.navLabel,
                selectedIcon = Icons.Filled.Home,
                unselectedIcon = Icons.Outlined.Home
            ),
            NavBarItemSpec(
                id = BottomTab.TREES.id,
                label = BottomTab.TREES.navLabel,
                selectedIcon = Icons.Filled.Forest,
                unselectedIcon = Icons.Outlined.Forest,
                badgeCount = pendingCount
            )
        )
        val rightNav = listOf(
            NavBarItemSpec(
                id = BottomTab.TOOLS.id,
                label = BottomTab.TOOLS.navLabel,
                selectedIcon = Icons.Filled.AutoAwesome,
                unselectedIcon = Icons.Outlined.AutoAwesome
            ),
            NavBarItemSpec(
                id = BottomTab.PROFILE.id,
                label = BottomTab.PROFILE.navLabel,
                selectedIcon = Icons.Filled.Person,
                unselectedIcon = Icons.Outlined.Person
            )
        )

        Scaffold(
            topBar = {
                Box {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TreequillLogoMark(size = 28.dp)
                                Text(
                                    text = activeTab.headerTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                PlanTierBadge(
                                    plan = state.effectivePlan,
                                    onClick = { showPlansDialog = true }
                                )
                            }
                        },
                        actions = {
                            if (state.isOffline) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudOff,
                                    contentDescription = "Offline mode",
                                    tint = TreequillColors.BarkAmber,
                                    modifier = Modifier.padding(end = 6.dp).size(20.dp)
                                )
                            } else {
                                IconButton(
                                    onClick = { scope.launch { container.repository.refreshFromCloud(syncFirst = true) } },
                                    enabled = !state.isLoading
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Sync & refresh")
                                }
                            }
                            InitialsAvatar(
                                displayName = profileDisplayName,
                                size = 34.dp,
                                isPro = isProOrTeam,
                                onClick = { activeTab = BottomTab.PROFILE }
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                    )
                    HorizontalDivider(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                }
            },
            bottomBar = {
                PlayStoreBottomNavBar(
                    leftItems = leftNav,
                    rightItems = rightNav,
                    selectedId = activeTab.id,
                    onSelect = { targetId ->
                        if (targetId == BottomTab.TREES.id) treesMapMode = false
                        activeTab = BottomTab.entries.firstOrNull { it.id == targetId } ?: BottomTab.HOME
                    },
                    onCenterPlantClick = {
                        editingRecord = null
                        replantSource = null
                        prefillSpeciesId = null
                        prefillCoord = null
                        showRecordDialog = true
                    }
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (activeTab) {
                    BottomTab.HOME -> OverviewScreen(
                        state = state,
                        onRefresh = {
                            scope.launch { container.repository.refreshFromCloud(syncFirst = true) }
                        },
                        onSyncNow = {
                            scope.launch {
                                val count = container.repository.syncPendingQueue()
                                container.repository.refreshFromCloud(syncFirst = false)
                                snackbarHostState.showSnackbar(
                                    if (count > 0) "Synced $count queued item(s)." else "Nothing pending or waiting for connection."
                                )
                            }
                        },
                        onOpenRecordPlanting = {
                            editingRecord = null
                            replantSource = null
                            prefillSpeciesId = null
                            prefillCoord = null
                            showRecordDialog = true
                        },
                        onOpenPlantingDetail = { rec -> checkInTarget = rec },
                        onOpenProSection = { targetSection ->
                            proToolsSection = targetSection
                            activeTab = BottomTab.TOOLS
                        },
                        onOpenTreesMap = {
                            treesMapMode = true
                            activeTab = BottomTab.TREES
                        },
                        onOpenTreesTab = {
                            treesMapMode = false
                            activeTab = BottomTab.TREES
                        }
                    )

                    BottomTab.TREES -> PlantingsScreen(
                        state = state,
                        repository = container.repository,
                        initialMapMode = treesMapMode,
                        onSyncNow = {
                            scope.launch {
                                val count = container.repository.syncPendingQueue()
                                container.repository.refreshFromCloud(syncFirst = false)
                                snackbarHostState.showSnackbar("Synced $count item(s).")
                            }
                        },
                        onOpenRecordPlanting = {
                            editingRecord = null
                            replantSource = null
                            prefillSpeciesId = null
                            prefillCoord = null
                            showRecordDialog = true
                        },
                        onEditPlanting = { rec ->
                            editingRecord = rec
                            replantSource = null
                            prefillSpeciesId = null
                            prefillCoord = null
                            showRecordDialog = true
                        },
                        onReplantFrom = { rec ->
                            editingRecord = null
                            replantSource = rec
                            prefillSpeciesId = null
                            prefillCoord = null
                            showRecordDialog = true
                        },
                        onOpenCheckIn = { rec -> checkInTarget = rec },
                        onFeedback = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    BottomTab.TOOLS -> ProToolsScreen(
                        state = state,
                        repository = container.repository,
                        initialSection = proToolsSection,
                        onPlantWithSpecies = { sp ->
                            editingRecord = null
                            replantSource = null
                            prefillSpeciesId = sp.id
                            prefillCoord = null
                            showRecordDialog = true
                        },
                        onPlantAtCoordinate = { lat, lng ->
                            editingRecord = null
                            replantSource = null
                            prefillSpeciesId = null
                            prefillCoord = lat to lng
                            showRecordDialog = true
                        },
                        onOpenPlans = { showPlansDialog = true },
                        onFeedback = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    BottomTab.PROFILE -> ProfileScreen(
                        state = state,
                        repository = container.repository,
                        themeMode = themeMode,
                        onChangeTheme = { next ->
                            themeMode = next
                            container.sessionStore.setThemeMode(next)
                        },
                        onSyncNow = {
                            scope.launch {
                                val count = container.repository.syncPendingQueue()
                                container.repository.refreshFromCloud(syncFirst = false)
                                snackbarHostState.showSnackbar(
                                    if (count > 0) "Synced $count queued item(s)." else "Workspace is up to date."
                                )
                            }
                        },
                        onOpenPlans = { showPlansDialog = true },
                        onSignedOut = { activeTab = BottomTab.HOME },
                        onFeedback = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )
                }
            }
        }

        if (showRecordDialog) {
            RecordPlantingDialog(
                repository = container.repository,
                plan = state.effectivePlan,
                speciesList = state.species,
                recentPlantings = state.allPlantings,
                editingRecord = editingRecord,
                replantFromRecord = replantSource,
                initialSpeciesId = prefillSpeciesId,
                initialCoordinate = prefillCoord,
                onDismiss = {
                    showRecordDialog = false
                    editingRecord = null
                    replantSource = null
                    prefillSpeciesId = null
                    prefillCoord = null
                },
                onSaved = { msg ->
                    showRecordDialog = false
                    editingRecord = null
                    replantSource = null
                    prefillSpeciesId = null
                    prefillCoord = null
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            )
        }

        checkInTarget?.let { target ->
            GrowthTimelineDialog(
                record = target,
                repository = container.repository,
                onDismiss = { checkInTarget = null },
                onReplantRequest = { source ->
                    checkInTarget = null
                    editingRecord = null
                    replantSource = source
                    prefillSpeciesId = null
                    prefillCoord = null
                    showRecordDialog = true
                },
                onUpdated = { msg ->
                    checkInTarget = null
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            )
        }

        if (showPlansDialog) {
            PlansAndBillingDialog(
                state = state,
                repository = container.repository,
                onDismiss = { showPlansDialog = false },
                onFeedback = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            )
        }
    }
}
