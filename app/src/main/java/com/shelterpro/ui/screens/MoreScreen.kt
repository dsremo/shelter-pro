package com.shelterpro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.shelterpro.feature.Round3Prefs
import com.shelterpro.ui.theme.ShelterBlue

data class MoreEntry(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

val moreEntries: List<MoreEntry> = listOf(
    MoreEntry("categories", "App categories",
        "Freeze Social, Browsing, Games, Tools in bulk", Icons.Filled.Category),
    MoreEntry("usage", "Screen-time stats",
        "Per-app foreground time for today / 7d / 30d", Icons.Filled.Timer),
    MoreEntry("schedules", "Scheduled freeze",
        "Set hours an app stays frozen each day", Icons.Filled.Schedule),
    MoreEntry("presets", "Freeze profile presets",
        "Work / Focus / Sleep modes you apply with one tap", Icons.Filled.Bookmarks),
    MoreEntry("networkPolicy", "Per-app network policy",
        "Wi-Fi only / Cellular only / Blocked / Bypass VPN", Icons.Filled.NetworkCell),
    MoreEntry("permissions", "Permission auditor",
        "See and revoke runtime permissions per app", Icons.Filled.AdminPanelSettings),
    MoreEntry("listenerAccess", "Notification listener access",
        "Apps that read your notifications", Icons.Filled.Notifications),
    MoreEntry("accessibilityAccess", "Accessibility access",
        "Apps that have accessibility service access", Icons.Filled.Accessibility),
    MoreEntry("notifSuppress", "Suppress app notifications",
        "Silence chosen apps via notification listener", Icons.Filled.NotificationsOff),
    MoreEntry("dataUsage", "Background data monitor",
        "Per-app Wi-Fi + cellular usage", Icons.Filled.DataUsage),
    MoreEntry("suggestions", "Freeze suggestions",
        "Apps unused for N days — recommend freezing", Icons.Filled.Lightbulb),
    MoreEntry("log", "Activity log",
        "Every freeze / thaw / preset / schedule fired", Icons.Filled.History),
    MoreEntry("vpnBypass", "VPN exclusions",
        "Apps that bypass the Block-Internet VPN", Icons.Filled.VpnLock),
    MoreEntry("configIo", "Backup configuration",
        "Export / import your settings + schedules to JSON", Icons.Filled.ImportExport),
    MoreEntry("appLockOverlay", "App lock (overlay)",
        "Demand biometric unlock when chosen apps open", Icons.Filled.Lock),
    MoreEntry("hideLauncher", "Hide from launcher",
        "Hide app icon without freezing — Device Owner only", Icons.Filled.VisibilityOff),
    MoreEntry("runtimePerms", "Restrict runtime permissions",
        "Force-deny camera / mic / location per-app", Icons.Filled.NoEncryption),
    MoreEntry("geofence", "Geofence freeze",
        "Freeze chosen apps when entering a location", Icons.Filled.PinDrop),
    MoreEntry("wifiWhitelist", "Wi-Fi whitelist",
        "Allow apps only on specific Wi-Fi SSIDs", Icons.Filled.Wifi),
    MoreEntry("dataLimits", "Data usage limits",
        "Alert + freeze when daily MB exceeded", Icons.Filled.DataSaverOn),
    MoreEntry("lockdown", "Lockdown mode",
        "One-tap freeze everything but dialer/SMS", Icons.Filled.Security),
    MoreEntry("stealth", "Stealth mode",
        "Hide ShelterPro icon from launcher", Icons.Filled.RemoveRedEye),
    MoreEntry("countdown", "Countdown freeze",
        "Freeze an app in 5 seconds with undo", Icons.Filled.HourglassTop),
    MoreEntry("snooze", "Snooze notifications",
        "Silence one app's alerts for hours", Icons.Filled.NotificationsPaused),
    MoreEntry("freezeFirstLaunch", "Freeze on first launch",
        "Auto-freeze every newly installed app", Icons.Filled.NewReleases),
    MoreEntry("sleepMode", "Sleep mode",
        "Freeze entertainment apps overnight", Icons.Filled.Bedtime),
    MoreEntry("focusSession", "Focus session",
        "Timed freeze of chosen apps, auto-thaw at end", Icons.Filled.AvTimer),
    MoreEntry("bedtime", "Bedtime integration",
        "React to Android Bedtime / wind-down broadcast", Icons.Filled.NightsStay),
    MoreEntry("privacyReport", "Privacy report",
        "Sum of dangerous permissions across all apps", Icons.Filled.PrivacyTip),
    MoreEntry("startupGateway", "App startup intercept",
        "Confirmation dialog before launching chosen apps", Icons.Filled.DoorFront),
    MoreEntry("autoClearCache", "Auto-clear cache on freeze",
        "Trim caches when an app gets frozen", Icons.Filled.CleaningServices),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val freezeCountToday by Round3Prefs.freezeCountTodayFlow(context)
        .collectAsState(initial = 0)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        TopAppBar(
            title = { Text("More", fontWeight = FontWeight.Bold) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(Icons.Filled.AcUnit, null, tint = ShelterBlue, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Freezes today", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "$freezeCountToday app${if (freezeCountToday == 1) "" else "s"} frozen since midnight",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            for (entry in moreEntries) {
                MoreEntryRow(entry, onClick = { onOpen(entry.route) })
            }
            Spacer(Modifier.height(80.dp))
        }
    }
}

@Composable
private fun MoreEntryRow(entry: MoreEntry, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(entry.icon, null, tint = ShelterBlue, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Filled.ChevronRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
