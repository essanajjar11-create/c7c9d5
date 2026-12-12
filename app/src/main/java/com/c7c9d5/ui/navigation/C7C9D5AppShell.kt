package com.c7c9d5.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.c7c9d5.R
import com.c7c9d5.di.AppContainer
import com.c7c9d5.ui.screens.DashboardScreen
import com.c7c9d5.ui.screens.PairingScreen
import com.c7c9d5.ui.screens.ProfilesScreen
import com.c7c9d5.ui.screens.ReportsScreen
import com.c7c9d5.ui.theme.ThemePreference
import com.c7c9d5.ui.viewmodel.C7C9D5ViewModelFactory
import com.c7c9d5.ui.viewmodel.DashboardViewModel
import com.c7c9d5.ui.viewmodel.PairingViewModel
import com.c7c9d5.ui.viewmodel.ProfilesViewModel
import com.c7c9d5.ui.viewmodel.ReportsViewModel

@Composable
fun C7C9D5AppShell(
    container: AppContainer,
    widthSizeClass: WindowWidthSizeClass,
    themePreference: ThemePreference,
    dynamicColorEnabled: Boolean,
    onThemePreferenceChange: (ThemePreference) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val factory = C7C9D5ViewModelFactory(container)
    val dashboardVm: DashboardViewModel = viewModel(factory = factory)
    val profilesVm: ProfilesViewModel = viewModel(factory = factory)
    val pairingVm: PairingViewModel = viewModel(factory = factory)
    val reportsVm: ReportsViewModel = viewModel(factory = factory)

    val dashboardState by dashboardVm.uiState.collectAsStateWithLifecycle()
    val profilesState by profilesVm.uiState.collectAsStateWithLifecycle()
    val pairingState by pairingVm.uiState.collectAsStateWithLifecycle()
    val reportsState by reportsVm.uiState.collectAsStateWithLifecycle()

    var currentDestination by rememberSaveable { mutableStateOf(TopLevelDestination.DASHBOARD) }
    val useNavigationRail = widthSizeClass != WindowWidthSizeClass.Compact
    val isExpanded = widthSizeClass == WindowWidthSizeClass.Expanded

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (!useNavigationRail) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    TopLevelDestination.entries.forEach { dest ->
                        NavigationBarItem(
                            selected = currentDestination == dest,
                            onClick = { currentDestination = dest },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (useNavigationRail) {
                NavigationRail(
                    modifier = Modifier.fillMaxHeight(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    header = {
                        Surface(
                            modifier = Modifier
                                .padding(top = 8.dp, bottom = 12.dp)
                                .size(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.c7c9d5_logo),
                                contentDescription = "c7c9d5 logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    },
                ) {
                    TopLevelDestination.entries.forEach { dest ->
                        NavigationRailItem(
                            selected = currentDestination == dest,
                            onClick = { currentDestination = dest },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                when (currentDestination) {
                    TopLevelDestination.DASHBOARD -> DashboardScreen(
                        uiState = dashboardState,
                        isExpanded = isExpanded,
                        onRefreshChecks = { dashboardVm.refreshSystemChecks() },
                        onStartSync = { dashboardVm.startSync(context) },
                        onPauseSync = { dashboardVm.pauseSync() },
                        onResumeSync = { dashboardVm.resumeSync() },
                        onCancelSync = { dashboardVm.cancelSync() },
                        onPollDrops = { dashboardVm.pollIncomingDrops() },
                        onNavigateToPairing = { currentDestination = TopLevelDestination.PAIRING },
                        onNavigateToProfiles = { currentDestination = TopLevelDestination.PROFILES },
                        onClearBanner = { dashboardVm.clearBanner() },
                    )
                    TopLevelDestination.PROFILES -> ProfilesScreen(
                        uiState = profilesState,
                        isExpanded = isExpanded,
                        onSaveProfile = { profilesVm.saveProfile(it) },
                        onRemoveProfile = { profilesVm.removeProfile(it) },
                        onRunDryRun = { profilesVm.runDryRun(it) },
                        onClearDryRun = { profilesVm.clearDryRun() },
                        onStartSync = { profileId -> profilesVm.startProfileSync(context, profileId) },
                        onPreviewSortedPath = { tpl -> profilesVm.previewSortedPath(tpl) },
                        onClearMessage = { profilesVm.clearMessage() },
                    )
                    TopLevelDestination.PAIRING -> PairingScreen(
                        uiState = pairingState,
                        onStartDiscovery = { pairingVm.startDiscovery() },
                        onStopDiscovery = { pairingVm.stopDiscovery() },
                        onParseUri = { pairingVm.parsePairingUri(it) },
                        onClaimPairing = { pairingVm.claimParsedPairing() },
                        onUnpairHub = { pairingVm.unpairHub(it) },
                        onClearMessages = { pairingVm.clearMessages() },
                    )
                    TopLevelDestination.REPORTS -> ReportsScreen(
                        uiState = reportsState,
                        themePreference = themePreference,
                        dynamicColorEnabled = dynamicColorEnabled,
                        onThemePreferenceChange = onThemePreferenceChange,
                        onDynamicColorChange = onDynamicColorChange,
                        onExportCsv = { onReady -> reportsVm.exportCsv(context, onReady) },
                        onExportJson = { onReady -> reportsVm.exportJson(context, onReady) },
                    )
                }
            }
        }
    }
}
