package com.example.offlineobjectdetection.presentation.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.offlineobjectdetection.presentation.screens.CameraPermissionScreen
import com.example.offlineobjectdetection.presentation.screens.CaptureFlowScreen
import com.example.offlineobjectdetection.presentation.screens.HistoryScreen
import com.example.offlineobjectdetection.presentation.screens.HomeScreen
import com.example.offlineobjectdetection.presentation.screens.ImageDetectionScreen
import com.example.offlineobjectdetection.presentation.screens.ScanDetailScreen
import com.example.offlineobjectdetection.presentation.screens.SettingsScreen
import com.example.offlineobjectdetection.presentation.viewmodel.ScanHistoryViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.ui.theme.Navy900

/** Above this width, a navigation rail replaces the bottom bar (tablets, landscape). */
private val RailBreakpoint = 600.dp

/**
 * App navigation: Home, Scanner, History and Settings as top-level destinations, plus the
 * Image Detection flow.
 *
 * ViewModels are scoped to their destination, so leaving the Scanner for good releases the
 * camera and the detection model. Switching tabs keeps each tab's state.
 */
@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showNavigation = TopLevelDestination.entries.any { currentDestination.isOn(it.route) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useRail = maxWidth >= RailBreakpoint

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (showNavigation && !useRail) {
                    AppBottomBar(currentDestination) { navController.navigateToTopLevel(it.route) }
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (showNavigation && useRail) {
                    AppNavigationRail(currentDestination) { navController.navigateToTopLevel(it.route) }
                }
                NavHost(
                    navController = navController,
                    startDestination = AppRoutes.HOME,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    composable(AppRoutes.HOME) {
                        val historyViewModel: ScanHistoryViewModel = viewModel(factory = ScanHistoryViewModel.Factory)
                        val recentScans by historyViewModel.recentScans.collectAsStateWithLifecycle()
                        HomeScreen(
                            onOpenCamera = { navController.navigateToTopLevel(AppRoutes.SCANNER) },
                            onChooseImage = { navController.navigate(AppRoutes.imageDetection(pickOnOpen = true)) },
                            onOpenSettings = { navController.navigateToTopLevel(AppRoutes.SETTINGS) },
                            onOpenHistory = { navController.navigateToTopLevel(AppRoutes.HISTORY) },
                            recentScans = recentScans,
                            onOpenScan = { navController.navigate(AppRoutes.scanDetail(it)) },
                        )
                    }
                    composable(AppRoutes.SCANNER) {
                        // Existing camera flow, unchanged: permission → live detection camera →
                        // capture / gallery → image preview with ML Kit labeling.
                        CameraPermissionScreen {
                            CaptureFlowScreen()
                        }
                    }
                    composable(AppRoutes.HISTORY) {
                        HistoryScreen(
                            onStartScanning = { navController.navigateToTopLevel(AppRoutes.SCANNER) },
                            onOpenScan = { navController.navigate(AppRoutes.scanDetail(it)) },
                        )
                    }
                    composable(
                        route = AppRoutes.SCAN_DETAIL,
                        arguments = listOf(navArgument(AppRoutes.SCAN_ID_ARG) { type = NavType.LongType }),
                    ) {
                        // The scan id reaches ScanDetailViewModel through its SavedStateHandle.
                        ScanDetailScreen(onBack = { navController.popBackStack() })
                    }
                    composable(AppRoutes.SETTINGS) {
                        SettingsScreen()
                    }
                    composable(
                        route = AppRoutes.IMAGE_DETECTION,
                        arguments = listOf(
                            navArgument(AppRoutes.IMAGE_DETECTION_PICK_ARG) {
                                type = NavType.BoolType
                                defaultValue = false
                            },
                        ),
                    ) { entry ->
                        ImageDetectionScreen(
                            pickOnOpen = entry.arguments?.getBoolean(AppRoutes.IMAGE_DETECTION_PICK_ARG) ?: false,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppBottomBar(
    currentDestination: NavDestination?,
    onSelect: (TopLevelDestination) -> Unit,
) {
    NavigationBar(containerColor = Navy900) {
        TopLevelDestination.entries.forEach { destination ->
            val label = stringResource(destination.label)
            NavigationBarItem(
                selected = currentDestination.isOn(destination.route),
                onClick = { onSelect(destination) },
                icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun AppNavigationRail(
    currentDestination: NavDestination?,
    onSelect: (TopLevelDestination) -> Unit,
) {
    // The Scaffold already applies the system bar insets.
    NavigationRail(containerColor = Navy900, windowInsets = WindowInsets(0)) {
        TopLevelDestination.entries.forEach { destination ->
            val label = stringResource(destination.label)
            NavigationRailItem(
                selected = currentDestination.isOn(destination.route),
                onClick = { onSelect(destination) },
                icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                label = { Text(label) },
            )
        }
    }
}

private fun NavDestination?.isOn(route: String): Boolean =
    this?.hierarchy?.any { it.route == route } == true

/** Standard top-level navigation: one copy of each tab, state saved and restored. */
private fun NavHostController.navigateToTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
