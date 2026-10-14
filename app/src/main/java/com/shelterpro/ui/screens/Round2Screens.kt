package com.shelterpro.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shelterpro.feature.DataUsageLimit
import com.shelterpro.feature.DataUsageLimitStore
import com.shelterpro.feature.Geofence
import com.shelterpro.feature.GeofenceStore
import com.shelterpro.feature.LauncherHider
import com.shelterpro.feature.LockdownMode
import com.shelterpro.feature.NotificationSnooze
import com.shelterpro.feature.NotificationSnoozeStore
import com.shelterpro.feature.RuntimePermissionControl
import com.shelterpro.feature.StealthMode
import com.shelterpro.feature.WifiWhitelistStore
import com.shelterpro.model.AppInfo
import com.shelterpro.ui.theme.ShelterBlue
import com.shelterpro.ui.theme.WarningAmber
import com.shelterpro.viewmodel.MainViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AppLockScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var locked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var overlayEnabled by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        candidates = vm.loadExceptionCandidates()
        locked = vm.prefs.appLockLockedPackages.first()
        overlayEnabled = vm.prefs.appLockOverlayEnabled.first()
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("App lock", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Overlay app lock", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Demands biometric unlock when one of the locked apps is opened. " +
                                    "Requires Accessibility Service permission for ShelterPro App Lock.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = overlayEnabled, onCheckedChange = { newValue ->
                            overlayEnabled = newValue
                            coroutineScope.launch { vm.prefs.setAppLockOverlayEnabled(newValue) }
                        })
                    }
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text("Open Accessibility settings") }
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val isOn = app.packageName in locked
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                val updated = if (isOn) locked - app.packageName else locked + app.packageName
                                locked = updated
                                coroutineScope.launch { vm.prefs.setAppLockLockedPackages(updated) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isOn, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun HideFromLauncherScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var hidden by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(refreshNonce) {
        candidates = vm.loadExceptionCandidates()
        hidden = vm.prefs.launcherHiddenPackages.first()
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Hide from launcher", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Hides apps from the launcher without freezing them. " +
                    "They keep running in the background; the icon just disappears. " +
                    "Requires Device Owner.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val isHidden = app.packageName in hidden
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                coroutineScope.launch {
                                    LauncherHider.toggle(context, app.packageName)
                                    refreshNonce += 1
                                }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isHidden, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun RuntimePermissionsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var revokes by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var query by remember { mutableStateOf("") }
    var refreshNonce by remember { mutableStateOf(0) }
    LaunchedEffect(refreshNonce) {
        candidates = vm.loadExceptionCandidates()
        revokes = RuntimePermissionControl.loadRevokes(context)
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Restrict runtime permissions", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Force-deny runtime permissions per app. Uses Device Owner permission-grant-state, " +
                    "so the OS prevents the app from prompting or holding the permission. " +
                    "Toggle a row to deny; tap again to restore default.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val deniedForApp = revokes[app.packageName].orEmpty()
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall)
                            for ((permission, label) in RuntimePermissionControl.SUPPORTED_PERMISSIONS) {
                                val isDenied = permission in deniedForApp
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            coroutineScope.launch {
                                                RuntimePermissionControl.toggle(context, app.packageName, permission)
                                                refreshNonce += 1
                                            }
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = isDenied, onCheckedChange = null)
                                    Text(label, modifier = Modifier.padding(start = 8.dp),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GeofenceScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var geofences by remember { mutableStateOf<List<Geofence>>(emptyList()) }
    var showAdd by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableStateOf(0) }
    LaunchedEffect(refreshNonce) { geofences = GeofenceStore.load(context) }
    FeatureScaffold("Geofence freeze", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Freeze chosen apps when entering a defined location. ShelterPro polls location " +
                    "while the app is open or when foreground services run. Coordinates are stored " +
                    "locally only.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            Button(
                onClick = { showAdd = true },
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add geofence")
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(geofences, key = { it.id }) { fence ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(fence.name, style = MaterialTheme.typography.titleSmall)
                                Text("(${"%.4f".format(fence.latitude)}, ${"%.4f".format(fence.longitude)}) r=${fence.radiusMeters.toInt()}m",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${fence.packagesToFreeze.size} apps to freeze",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = {
                                coroutineScope.launch {
                                    GeofenceStore.save(context, geofences.filter { it.id != fence.id })
                                    refreshNonce += 1
                                }
                            }) {
                                Icon(Icons.Filled.Delete, null, tint = WarningAmber)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAdd) {
        AddGeofenceDialog(
            vm = vm,
            onDismiss = { showAdd = false },
            onSave = { fence ->
                coroutineScope.launch {
                    GeofenceStore.save(context, geofences + fence)
                    refreshNonce += 1
                }
                showAdd = false
            },
        )
    }
}

@Composable
private fun AddGeofenceDialog(
    vm: MainViewModel,
    onDismiss: () -> Unit,
    onSave: (Geofence) -> Unit,
) {
    var nameText by remember { mutableStateOf("Office") }
    var latText by remember { mutableStateOf("") }
    var lonText by remember { mutableStateOf("") }
    var radiusText by remember { mutableStateOf("200") }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    LaunchedEffect(Unit) { candidates = vm.loadExceptionCandidates() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add geofence", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.heightIn(min = 400.dp, max = 560.dp)) {
                OutlinedTextField(value = nameText, onValueChange = { nameText = it },
                    label = { Text("Name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = latText, onValueChange = { latText = it },
                        label = { Text("Latitude") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                    OutlinedTextField(value = lonText, onValueChange = { lonText = it },
                        label = { Text("Longitude") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = radiusText, onValueChange = { radiusText = it },
                    label = { Text("Radius meters") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Apps to freeze when entering:", style = MaterialTheme.typography.labelMedium)
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(candidates, key = { it.packageName }) { app ->
                        val isOn = app.packageName in selectedPackages
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    selectedPackages = if (isOn) selectedPackages - app.packageName
                                    else selectedPackages + app.packageName
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = isOn, onCheckedChange = null)
                            Text(app.label, modifier = Modifier.padding(start = 6.dp),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val latitude = latText.toDoubleOrNull() ?: return@TextButton
                val longitude = lonText.toDoubleOrNull() ?: return@TextButton
                val radiusMeters = radiusText.toDoubleOrNull() ?: 200.0
                onSave(Geofence(
                    id = "fence_${System.currentTimeMillis()}",
                    name = nameText.ifBlank { "Location" },
                    latitude = latitude,
                    longitude = longitude,
                    radiusMeters = radiusMeters,
                    packagesToFreeze = selectedPackages,
                ))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun WifiWhitelistScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var perAppSsids by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(refreshNonce) {
        candidates = vm.loadExceptionCandidates()
        perAppSsids = WifiWhitelistStore.load(context)
    }
    val currentSsid = remember { WifiWhitelistStore.currentSsid(context) }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Wi-Fi network whitelist", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Allow apps to run only on specific Wi-Fi networks. " +
                    "When the device is on another network (or cellular), the listed apps " +
                    "get auto-frozen. Current SSID: ${currentSsid ?: "(unknown — grant Location permission)"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val ssidsForApp = perAppSsids[app.packageName].orEmpty()
                    var newSsidText by remember(app.packageName) { mutableStateOf("") }
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall)
                            if (ssidsForApp.isEmpty()) {
                                Text("(no whitelist — runs everywhere)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                for (ssidValue in ssidsForApp) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(ssidValue, modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodySmall)
                                        IconButton(onClick = {
                                            coroutineScope.launch {
                                                val current = WifiWhitelistStore.load(context).toMutableMap()
                                                val updatedSsids = (current[app.packageName] ?: emptySet()) - ssidValue
                                                if (updatedSsids.isEmpty()) current.remove(app.packageName)
                                                else current[app.packageName] = updatedSsids
                                                WifiWhitelistStore.save(context, current)
                                                refreshNonce += 1
                                            }
                                        }) { Icon(Icons.Filled.Delete, null) }
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = newSsidText, onValueChange = { newSsidText = it },
                                    label = { Text("SSID") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    val ssidToAdd = newSsidText.trim()
                                    if (ssidToAdd.isBlank()) return@TextButton
                                    coroutineScope.launch {
                                        val current = WifiWhitelistStore.load(context).toMutableMap()
                                        val updatedSsids = (current[app.packageName] ?: emptySet()) + ssidToAdd
                                        current[app.packageName] = updatedSsids
                                        WifiWhitelistStore.save(context, current)
                                        newSsidText = ""
                                        refreshNonce += 1
                                    }
                                }) { Text("Add") }
                                if (currentSsid != null) {
                                    TextButton(onClick = { newSsidText = currentSsid }) { Text("Current") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DataUsageLimitScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var limits by remember { mutableStateOf<Map<String, DataUsageLimit>>(emptyMap()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(refreshNonce) {
        candidates = vm.loadExceptionCandidates()
        limits = DataUsageLimitStore.load(context)
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Data usage limits", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Set a daily MB ceiling per app. When exceeded, ShelterPro can alert you and " +
                    "optionally freeze the app. Polled hourly via the existing background data monitor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val existing = limits[app.packageName]
                    var limitText by remember(app.packageName) {
                        mutableStateOf((existing?.dailyLimitMb ?: 0).toString())
                    }
                    var freezeOnExceed by remember(app.packageName) {
                        mutableStateOf(existing?.freezeOnExceed ?: false)
                    }
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = limitText, onValueChange = { limitText = it },
                                    label = { Text("MB/day") }, singleLine = true,
                                    modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Checkbox(checked = freezeOnExceed, onCheckedChange = { freezeOnExceed = it })
                                Text("Freeze")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = {
                                    val limitMb = limitText.toIntOrNull() ?: return@TextButton
                                    coroutineScope.launch {
                                        val current = DataUsageLimitStore.load(context).toMutableMap()
                                        if (limitMb <= 0) current.remove(app.packageName)
                                        else current[app.packageName] = DataUsageLimit(
                                            packageName = app.packageName,
                                            dailyLimitMb = limitMb,
                                            freezeOnExceed = freezeOnExceed,
                                        )
                                        DataUsageLimitStore.save(context, current)
                                        refreshNonce += 1
                                    }
                                }) { Text("Save") }
                                if (existing != null) {
                                    TextButton(onClick = {
                                        coroutineScope.launch {
                                            val current = DataUsageLimitStore.load(context).toMutableMap()
                                            current.remove(app.packageName)
                                            DataUsageLimitStore.save(context, current)
                                            refreshNonce += 1
                                        }
                                    }) { Text("Remove") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LockdownScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var keepers by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var inLockdown by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        candidates = vm.loadExceptionCandidates()
        keepers = vm.prefs.lockdownKeepPackages.first()
        inLockdown = vm.prefs.lockdownPreSnapshotJson.first().let { it != "[]" && it.isNotBlank() }
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Lockdown mode", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (inLockdown) WarningAmber.copy(alpha = 0.18f)
                    else MaterialTheme.colorScheme.surfaceVariant
                ),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        if (inLockdown) "Lockdown is ACTIVE" else "Lockdown is off",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Freezes every non-essential app at once. Dialer, SMS, contacts and clock " +
                            "stay live by default, plus anything you add below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    LockdownMode.enterLockdown(context, vm.shelterManager)
                                    inLockdown = true
                                    vm.refreshAll()
                                }
                            },
                            enabled = !inLockdown,
                        ) { Text("Enter lockdown") }
                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    LockdownMode.exitLockdown(context, vm.shelterManager)
                                    inLockdown = false
                                    vm.refreshAll()
                                }
                            },
                            enabled = inLockdown,
                        ) { Text("Exit lockdown") }
                    }
                }
            }
            Text("Extra apps to keep live during lockdown:",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val isKeeper = app.packageName in keepers
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                val updated = if (isKeeper) keepers - app.packageName else keepers + app.packageName
                                keepers = updated
                                coroutineScope.launch { vm.prefs.setLockdownKeepPackages(updated) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isKeeper, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun StealthModeScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var stealthEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { stealthEnabled = vm.prefs.stealthModeEnabled.first() }
    FeatureScaffold("Stealth mode", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text(
                "Hide the ShelterPro icon itself from the launcher. " +
                    "You can still open it by typing the dial code " +
                    "tel:*#shelter# in the phone app, or by reinstalling.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (stealthEnabled) WarningAmber.copy(alpha = 0.18f)
                    else MaterialTheme.colorScheme.surfaceVariant
                ),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Hide launcher icon", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (stealthEnabled) "Stealth is ON. The ShelterPro icon is hidden."
                            else "When ON, the ShelterPro icon disappears from the launcher.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = stealthEnabled, onCheckedChange = { newValue ->
                        if (StealthMode.setSelfHidden(context, newValue)) {
                            stealthEnabled = newValue
                            coroutineScope.launch { vm.prefs.setStealthModeEnabled(newValue) }
                        }
                    })
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Note: Device Owner cannot fully hide itself via setApplicationHidden(self). " +
                    "This toggle disables the launcher activity component instead. After hiding, " +
                    "you can reopen ShelterPro via 'adb shell am start -n com.shelterpro/.MainActivity' " +
                    "or by reinstalling from the APK to restore the launcher icon.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun CountdownFreezeScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var countingForPackage by remember { mutableStateOf<String?>(null) }
    var countdownRemaining by remember { mutableStateOf(0) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { candidates = vm.loadExceptionCandidates() }
    LaunchedEffect(countingForPackage) {
        val activePackage = countingForPackage ?: return@LaunchedEffect
        countdownRemaining = com.shelterpro.feature.CountdownFreeze.DEFAULT_COUNTDOWN_SEC
        while (countdownRemaining > 0 && countingForPackage == activePackage) {
            kotlinx.coroutines.delay(1_000L)
            countdownRemaining -= 1
        }
        if (countingForPackage == activePackage) {
            vm.shelterApp(activePackage)
            countingForPackage = null
        }
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Countdown freeze", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Pick an app to freeze in 5 seconds. The countdown can be cancelled before it ends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            if (countingForPackage != null) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = WarningAmber.copy(alpha = 0.2f)),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Freezing ${countingForPackage} in ${countdownRemaining}s…",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { countingForPackage = null }) { Text("Undo") }
                    }
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { countingForPackage = app.packageName }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyMedium)
                            Text(app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { countingForPackage = app.packageName }) { Text("Freeze in 5s") }
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationSnoozeScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var snoozes by remember { mutableStateOf<Map<String, NotificationSnooze>>(emptyMap()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(refreshNonce) {
        candidates = vm.loadExceptionCandidates()
        NotificationSnoozeStore.pruneExpired(context)
        snoozes = NotificationSnoozeStore.load(context)
    }
    val timeFormatter = remember { SimpleDateFormat("MMM dd HH:mm", Locale.getDefault()) }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Snooze notifications", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Mute an app's notifications for a window of hours. " +
                    "ShelterPro's notification-listener service drops new alerts during the window. " +
                    "Requires Notification Listener access.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val current = snoozes[app.packageName]
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall)
                            if (current != null && current.snoozeUntilEpochMs > System.currentTimeMillis()) {
                                Text("Snoozed until ${timeFormatter.format(Date(current.snoozeUntilEpochMs))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ShelterBlue)
                                TextButton(onClick = {
                                    coroutineScope.launch {
                                        val updated = NotificationSnoozeStore.load(context).toMutableMap()
                                        updated.remove(app.packageName)
                                        NotificationSnoozeStore.save(context, updated)
                                        refreshNonce += 1
                                    }
                                }) { Text("Cancel snooze") }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    for (hours in listOf(1, 4, 8, 24)) {
                                        OutlinedButton(onClick = {
                                            coroutineScope.launch {
                                                val until = System.currentTimeMillis() + hours * 3_600_000L
                                                val updated = NotificationSnoozeStore.load(context).toMutableMap()
                                                updated[app.packageName] = NotificationSnooze(app.packageName, until)
                                                NotificationSnoozeStore.save(context, updated)
                                                refreshNonce += 1
                                            }
                                        }) { Text("${hours}h") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
