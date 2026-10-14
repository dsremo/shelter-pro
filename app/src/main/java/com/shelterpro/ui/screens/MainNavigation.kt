package com.shelterpro.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.shelterpro.viewmodel.MainViewModel

sealed class Screen(val route: String, val label: String, val icon: ImageVector) {
    object Home     : Screen("home",     "Home",     Icons.Filled.Home)
    object Shelter  : Screen("shelter",  "Frozen",   Icons.Filled.AcUnit)
    object Apps     : Screen("apps",     "Apps",     Icons.Filled.Apps)
    object More     : Screen("more",     "More",     Icons.Filled.GridView)
    object Settings : Screen("settings", "Settings", Icons.Filled.Settings)
}

private val bottomNavItems = listOf(
    Screen.Home, Screen.Shelter, Screen.Apps, Screen.More, Screen.Settings
)

@Composable
fun MainNavigation() {
    val navController = rememberNavController()
    val vm: MainViewModel = viewModel()

    // Auto-refresh on real backgrounding — not on in-app tab switches.
    // We track whether the app was stopped (left the foreground entirely);
    // only then does the next resume trigger a refresh. Tab navigation stays
    // within ON_RESUME→ON_PAUSE cycles without ON_STOP, so it's free.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var wasStopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> wasStopped = true
                Lifecycle.Event.ON_RESUME -> if (wasStopped) {
                    wasStopped = false
                    vm.refreshAll()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(modifier = Modifier.navigationBarsPadding()) {
                val backStack by navController.currentBackStackEntryAsState()
                val current = backStack?.destination
                bottomNavItems.forEach { screen ->
                    NavigationBarItem(
                        selected = current?.hierarchy?.any { it.route == screen.route } == true,
                        onClick = {
                            navController.navigate(screen.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(screen.icon, contentDescription = screen.label) },
                        label = { Text(screen.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn() + slideInHorizontally() },
            exitTransition = { fadeOut() }
        ) {
            composable(Screen.Home.route)     {
                HomeScreen(
                    vm = vm,
                    onNavigateToApps = {
                        navController.navigate(Screen.Apps.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onNavigateToFrozen = {
                        navController.navigate(Screen.Shelter.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable(Screen.Shelter.route)  { ShelterScreen(vm) }
            composable(Screen.Apps.route)     { AppsScreen(vm) }
            composable(Screen.More.route)     {
                MoreScreen(onOpen = { route -> navController.navigate(route) })
            }
            composable(Screen.Settings.route) { SettingsScreen(vm) }
            composable("debloat")            { DebloatScreen(vm) }
            composable("categories")         { CategoriesScreen(vm) { navController.popBackStack() } }
            composable("usage")              { UsageScreen(vm) { navController.popBackStack() } }
            composable("schedules")          { SchedulesScreen(vm) { navController.popBackStack() } }
            composable("presets")            { PresetsScreen(vm) { navController.popBackStack() } }
            composable("networkPolicy")      { NetworkPolicyScreen(vm) { navController.popBackStack() } }
            composable("permissions")        { PermissionAuditorScreen(vm) { navController.popBackStack() } }
            composable("listenerAccess")     {
                SpecialAccessScreen(
                    title = "Notification listener access",
                    onBack = { navController.popBackStack() },
                    loader = { ctx -> com.shelterpro.util.PermissionAuditor.loadNotificationListenerApps(ctx) },
                    settingsAction = android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
                )
            }
            composable("accessibilityAccess") {
                SpecialAccessScreen(
                    title = "Accessibility access",
                    onBack = { navController.popBackStack() },
                    loader = { ctx -> com.shelterpro.util.PermissionAuditor.loadAccessibilityApps(ctx) },
                    settingsAction = android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
                )
            }
            composable("notifSuppress")      { NotifSuppressScreen(vm) { navController.popBackStack() } }
            composable("dataUsage")          { DataUsageScreen(vm) { navController.popBackStack() } }
            composable("suggestions")        { SuggestionsScreen(vm) { navController.popBackStack() } }
            composable("log")                { ActivityLogScreen(vm) { navController.popBackStack() } }
            composable("vpnBypass")          { VpnBypassScreen(vm) { navController.popBackStack() } }
            composable("configIo")           { ConfigIoScreen(vm) { navController.popBackStack() } }
            composable("appLockOverlay")     { AppLockScreen(vm) { navController.popBackStack() } }
            composable("hideLauncher")       { HideFromLauncherScreen(vm) { navController.popBackStack() } }
            composable("runtimePerms")       { RuntimePermissionsScreen(vm) { navController.popBackStack() } }
            composable("geofence")           { GeofenceScreen(vm) { navController.popBackStack() } }
            composable("wifiWhitelist")      { WifiWhitelistScreen(vm) { navController.popBackStack() } }
            composable("dataLimits")         { DataUsageLimitScreen(vm) { navController.popBackStack() } }
            composable("lockdown")           { LockdownScreen(vm) { navController.popBackStack() } }
            composable("stealth")            { StealthModeScreen(vm) { navController.popBackStack() } }
            composable("countdown")          { CountdownFreezeScreen(vm) { navController.popBackStack() } }
            composable("snooze")             { NotificationSnoozeScreen(vm) { navController.popBackStack() } }
            composable("freezeFirstLaunch")  { FreezeOnFirstLaunchScreen(vm) { navController.popBackStack() } }
            composable("sleepMode")          { SleepModeScreen(vm) { navController.popBackStack() } }
            composable("focusSession")       { FocusSessionScreen(vm) { navController.popBackStack() } }
            composable("bedtime")            { BedtimeIntegrationScreen(vm) { navController.popBackStack() } }
            composable("privacyReport")      { PrivacyReportScreen(vm) { navController.popBackStack() } }
            composable("startupGateway")     { StartupGatewayScreen(vm) { navController.popBackStack() } }
            composable("autoClearCache")     { AutoClearCacheScreen(vm) { navController.popBackStack() } }
        }
    }
}
