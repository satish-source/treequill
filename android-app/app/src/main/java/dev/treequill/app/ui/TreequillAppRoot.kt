package dev.treequill.app.ui

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Forest
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.unit.dp
import dev.treequill.app.AppContainer
import dev.treequill.app.core.AppThemeMode
import dev.treequill.app.core.ParsedOAuthRedirect
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.ui.components.TreequillLogoMark
import dev.treequill.app.ui.screens.AuthScreen
import dev.treequill.app.ui.screens.CareAndAnalyticsScreen
import dev.treequill.app.ui.screens.GrowthTimelineDialog
import dev.treequill.app.ui.screens.OverviewScreen
import dev.treequill.app.ui.screens.PlantingsScreen
import dev.treequill.app.ui.screens.ProfileAndSettingsScreen
import dev.treequill.app.ui.screens.RecordPlantingDialog
import dev.treequill.app.ui.theme.TreequillTheme
import kotlinx.coroutines.launch

private enum class BottomTab(val id: String, val label: String) {
    OVERVIEW("overview", "Overview"),
    PLANTINGS("plantings", "Plantings"),
    CARE("care", "Care & PDFs"),
    PROFILE("profile", "Settings")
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
    var activeTab by remember { mutableStateOf(BottomTab.OVERVIEW) }
    var authErrorBanner by remember { mutableStateOf<String?>(null) }
    var isExchangingOAuth by remember { mutableStateOf(false) }
    var lastHandledOAuth by remember { mutableStateOf<ParsedOAuthRedirect?>(null) }

    var showRecordDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<PlantingRecord?>(null) }
    var replantSource by remember { mutableStateOf<PlantingRecord?>(null) }
    var checkInTarget by remember { mutableStateOf<PlantingRecord?>(null) }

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

    // Initial cloud refresh + auto-sync when internet restores
    LaunchedEffect(state.session?.userId) {
        if (state.session != null) {
            container.repository.refreshFromCloud(syncFirst = true)
        }
    }

    DisposableEffect(state.session?.userId) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (state.session != null) {
                    scope.launch {
                        val synced = container.repository.syncPendingQueue()
                        if (synced > 0) {
                            container.repository.refreshFromCloud(syncFirst = false)
                            snackbarHostState.showSnackbar("Synced $synced offline record(s) to cloud.")
                        }
                    }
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
        if (state.session == null) {
            AuthScreen(
                supabaseClient = container.supabaseClient,
                initialError = authErrorBanner,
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

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TreequillLogoMark(size = 28.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Treequill", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = activeTab == BottomTab.OVERVIEW,
                        onClick = { activeTab = BottomTab.OVERVIEW },
                        icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                        label = { Text(BottomTab.OVERVIEW.label) }
                    )
                    NavigationBarItem(
                        selected = activeTab == BottomTab.PLANTINGS,
                        onClick = { activeTab = BottomTab.PLANTINGS },
                        icon = { Icon(Icons.Outlined.Forest, contentDescription = null) },
                        label = { Text(BottomTab.PLANTINGS.label) }
                    )
                    NavigationBarItem(
                        selected = activeTab == BottomTab.CARE,
                        onClick = { activeTab = BottomTab.CARE },
                        icon = { Icon(Icons.Outlined.Verified, contentDescription = null) },
                        label = { Text(BottomTab.CARE.label) }
                    )
                    NavigationBarItem(
                        selected = activeTab == BottomTab.PROFILE,
                        onClick = { activeTab = BottomTab.PROFILE },
                        icon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                        label = { Text(BottomTab.PROFILE.label) }
                    )
                }
            },
            floatingActionButton = {
                if (activeTab == BottomTab.OVERVIEW || activeTab == BottomTab.PLANTINGS) {
                    FloatingActionButton(
                        onClick = {
                            editingRecord = null
                            replantSource = null
                            showRecordDialog = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Record a planting")
                    }
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (activeTab) {
                    BottomTab.OVERVIEW -> OverviewScreen(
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
                            showRecordDialog = true
                        },
                        onOpenPlantingDetail = { rec -> checkInTarget = rec },
                        onOpenTab = { targetId ->
                            activeTab = BottomTab.entries.firstOrNull { it.id == targetId } ?: BottomTab.OVERVIEW
                        }
                    )

                    BottomTab.PLANTINGS -> PlantingsScreen(
                        state = state,
                        repository = container.repository,
                        onSyncNow = {
                            scope.launch {
                                val count = container.repository.syncPendingQueue()
                                container.repository.refreshFromCloud(syncFirst = false)
                                snackbarHostState.showSnackbar("Synced $count item(s).")
                            }
                        },
                        onEditPlanting = { rec ->
                            editingRecord = rec
                            replantSource = null
                            showRecordDialog = true
                        },
                        onReplantFrom = { rec ->
                            editingRecord = null
                            replantSource = rec
                            showRecordDialog = true
                        },
                        onOpenCheckIn = { rec -> checkInTarget = rec },
                        onFeedback = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    BottomTab.CARE -> CareAndAnalyticsScreen(
                        state = state,
                        repository = container.repository,
                        onFeedback = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    BottomTab.PROFILE -> ProfileAndSettingsScreen(
                        state = state,
                        repository = container.repository,
                        themeMode = themeMode,
                        onChangeTheme = { next ->
                            themeMode = next
                            container.sessionStore.setThemeMode(next)
                        },
                        onSignedOut = { activeTab = BottomTab.OVERVIEW },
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
                editingRecord = editingRecord,
                replantFromRecord = replantSource,
                onDismiss = {
                    showRecordDialog = false
                    editingRecord = null
                    replantSource = null
                },
                onSaved = { msg ->
                    showRecordDialog = false
                    editingRecord = null
                    replantSource = null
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
                    showRecordDialog = true
                },
                onUpdated = { msg ->
                    checkInTarget = null
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            )
        }
    }
}
