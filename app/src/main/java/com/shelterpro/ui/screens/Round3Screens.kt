package com.shelterpro.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shelterpro.feature.FocusSession
import com.shelterpro.feature.PrivacyReport
import com.shelterpro.feature.Round3Prefs
import com.shelterpro.feature.SleepModeScheduler
import com.shelterpro.model.AppInfo
import com.shelterpro.ui.theme.ShelterBlue
import com.shelterpro.ui.theme.WarningAmber
import com.shelterpro.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FreezeOnFirstLaunchScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var featureEnabled by remember { mutableStateOf(false) }
    var targetPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var queryText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        featureEnabled = Round3Prefs.freezeOnFirstLaunchFlow(context).first()
        targetPackages = Round3Prefs.freezeOnFirstLaunchPackagesFlow(context).first()
        candidates = vm.loadExceptionCandidates()
    }
    val filteredCandidates = remember(candidates, queryText) {
        if (queryText.isBlank()) candidates
        else candidates.filter { it.label.contains(queryText, true) }
    }
    FeatureScaffold("Freeze on first launch", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Intercept new installs", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "When a new app is installed, freeze it immediately so the user must " +
                                    "explicitly thaw it before it can run.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = featureEnabled, onCheckedChange = { isChecked ->
                            featureEnabled = isChecked
                            coroutineScope.launch { Round3Prefs.setFreezeOnFirstLaunch(context, isChecked) }
                        })
                    }
                    Text(
                        "Leave the list empty to freeze EVERY new install. Pick specific packages " +
                            "below to only freeze installs that match.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            OutlinedTextField(
                value = queryText, onValueChange = { queryText = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filteredCandidates, key = { it.packageName }) { app ->
                    val isSelected = app.packageName in targetPackages
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                val updated = if (isSelected) targetPackages - app.packageName else targetPackages + app.packageName
                                targetPackages = updated
                                coroutineScope.launch { Round3Prefs.setFreezeOnFirstLaunchPackages(context, updated) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isSelected, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun SleepModeScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var featureEnabled by remember { mutableStateOf(false) }
    var startHour by remember { mutableStateOf(23) }
    var endHour by remember { mutableStateOf(6) }
    var targetPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var queryText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        featureEnabled = Round3Prefs.sleepModeEnabledFlow(context).first()
        startHour = Round3Prefs.sleepModeStartHourFlow(context).first()
        endHour = Round3Prefs.sleepModeEndHourFlow(context).first()
        targetPackages = Round3Prefs.sleepModePackagesFlow(context).first()
        candidates = vm.loadExceptionCandidates()
    }
    val filteredCandidates = remember(candidates, queryText) {
        if (queryText.isBlank()) candidates
        else candidates.filter { it.label.contains(queryText, true) }
    }
    FeatureScaffold("Sleep mode", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Sleep mode", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Freezes the selected apps every night between the configured hours.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = featureEnabled, onCheckedChange = { isChecked ->
                            featureEnabled = isChecked
                            coroutineScope.launch {
                                Round3Prefs.setSleepMode(context, isChecked, startHour, endHour)
                                SleepModeScheduler.reschedule(context, isChecked, startHour, endHour)
                            }
                        })
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("From", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.2f))
                        OutlinedTextField(
                            value = startHour.toString(),
                            onValueChange = { newValue ->
                                val parsed = newValue.toIntOrNull()?.coerceIn(0, 23) ?: startHour
                                startHour = parsed
                                coroutineScope.launch {
                                    Round3Prefs.setSleepMode(context, featureEnabled, parsed, endHour)
                                    SleepModeScheduler.reschedule(context, featureEnabled, parsed, endHour)
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.weight(0.3f),
                        )
                        Text(":00 to", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
                        OutlinedTextField(
                            value = endHour.toString(),
                            onValueChange = { newValue ->
                                val parsed = newValue.toIntOrNull()?.coerceIn(0, 23) ?: endHour
                                endHour = parsed
                                coroutineScope.launch {
                                    Round3Prefs.setSleepMode(context, featureEnabled, startHour, parsed)
                                    SleepModeScheduler.reschedule(context, featureEnabled, startHour, parsed)
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.weight(0.3f),
                        )
                        Text(":00", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            OutlinedTextField(
                value = queryText, onValueChange = { queryText = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filteredCandidates, key = { it.packageName }) { app ->
                    val isSelected = app.packageName in targetPackages
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                val updated = if (isSelected) targetPackages - app.packageName else targetPackages + app.packageName
                                targetPackages = updated
                                coroutineScope.launch { Round3Prefs.setSleepModePackages(context, updated) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isSelected, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun FocusSessionScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var durationMinutes by remember { mutableStateOf(25) }
    var sessionEndMs by remember { mutableStateOf(0L) }
    var sessionPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var queryText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        sessionEndMs = Round3Prefs.focusSessionEndFlow(context).first()
        sessionPackages = Round3Prefs.focusSessionPackagesFlow(context).first()
        candidates = vm.loadExceptionCandidates()
    }
    val isSessionActive = sessionEndMs > System.currentTimeMillis()
    val filteredCandidates = remember(candidates, queryText) {
        if (queryText.isBlank()) candidates
        else candidates.filter { it.label.contains(queryText, true) }
    }
    FeatureScaffold("Focus session", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSessionActive) WarningAmber.copy(alpha = 0.18f)
                    else MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        if (isSessionActive) "Focus session ACTIVE"
                        else "Start a focus session",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (isSessionActive) "Apps below stay frozen until the timer ends."
                        else "Picks the apps below, freezes them for the chosen duration, then auto-thaws.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (!isSessionActive) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Minutes:", modifier = Modifier.padding(end = 8.dp))
                            OutlinedTextField(
                                value = durationMinutes.toString(),
                                onValueChange = { newValue ->
                                    durationMinutes = newValue.toIntOrNull()?.coerceIn(1, 240) ?: durationMinutes
                                },
                                singleLine = true,
                                modifier = Modifier.width(96.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    val selected = candidates.map { it.packageName }
                                        .filter { it in sessionPackages }
                                        .toSet()
                                    if (selected.isEmpty()) return@launch
                                    withContext(Dispatchers.IO) {
                                        FocusSession.start(context, durationMinutes, selected)
                                    }
                                    sessionEndMs = Round3Prefs.focusSessionEndFlow(context).first()
                                    vm.refreshAll()
                                }
                            },
                        ) {
                            Icon(Icons.Filled.PlayArrow, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Start session")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    withContext(Dispatchers.IO) { FocusSession.cancel(context) }
                                    sessionEndMs = 0L
                                    sessionPackages = emptySet()
                                    vm.refreshAll()
                                }
                            },
                        ) {
                            Icon(Icons.Filled.Stop, null)
                            Spacer(Modifier.width(8.dp))
                            Text("End session early")
                        }
                    }
                }
            }
            OutlinedTextField(
                value = queryText, onValueChange = { queryText = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filteredCandidates, key = { it.packageName }) { app ->
                    val isSelected = app.packageName in sessionPackages
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !isSessionActive) {
                                val updated = if (isSelected) sessionPackages - app.packageName else sessionPackages + app.packageName
                                sessionPackages = updated
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isSelected, onCheckedChange = null, enabled = !isSessionActive)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun BedtimeIntegrationScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var featureEnabled by remember { mutableStateOf(false) }
    var targetPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var queryText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        featureEnabled = Round3Prefs.bedtimeIntegrationFlow(context).first()
        targetPackages = Round3Prefs.bedtimePackagesFlow(context).first()
        candidates = vm.loadExceptionCandidates()
    }
    val filteredCandidates = remember(candidates, queryText) {
        if (queryText.isBlank()) candidates
        else candidates.filter { it.label.contains(queryText, true) }
    }
    FeatureScaffold("Bedtime mode", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Bedtime broadcast listener", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Listens to the Android Bedtime / Digital Wellbeing wind-down broadcast. " +
                                    "When bedtime starts, the apps below are frozen; when bedtime ends, " +
                                    "they are thawed automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = featureEnabled, onCheckedChange = { isChecked ->
                            featureEnabled = isChecked
                            coroutineScope.launch { Round3Prefs.setBedtimeIntegration(context, isChecked) }
                        })
                    }
                }
            }
            OutlinedTextField(
                value = queryText, onValueChange = { queryText = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filteredCandidates, key = { it.packageName }) { app ->
                    val isSelected = app.packageName in targetPackages
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                val updated = if (isSelected) targetPackages - app.packageName else targetPackages + app.packageName
                                targetPackages = updated
                                coroutineScope.launch { Round3Prefs.setBedtimePackages(context, updated) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isSelected, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun PrivacyReportScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<PrivacyReport.PrivacyEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        loading = true
        entries = withContext(Dispatchers.IO) { PrivacyReport.build(context) }
        loading = false
    }
    val totalDangerousPermissions = entries.sumOf { it.dangerousPermissions.size }
    val overreachEntries = entries.filter { PrivacyReport.isOverreach(it) }
    FeatureScaffold("Privacy report", onBack) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ShelterBlue)
            }
            return@FeatureScaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("Privacy summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("$totalDangerousPermissions dangerous permissions across ${entries.size} apps",
                        style = MaterialTheme.typography.bodyMedium)
                    Text("${overreachEntries.size} apps flagged as overreach (>=6 dangerous permissions)",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber)
                }
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries, key = { it.packageName }) { entry ->
                    val isOverreach = PrivacyReport.isOverreach(entry)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isOverreach) WarningAmber.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "${entry.label}  (${entry.dangerousPermissions.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                entry.dangerousPermissions.joinToString(", ") {
                                    it.removePrefix("android.permission.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StartupGatewayScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var featureEnabled by remember { mutableStateOf(false) }
    var gatedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var queryText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        featureEnabled = Round3Prefs.startupGatewayEnabledFlow(context).first()
        gatedPackages = Round3Prefs.startupGatewayPackagesFlow(context).first()
        candidates = vm.loadExceptionCandidates()
    }
    val filteredCandidates = remember(candidates, queryText) {
        if (queryText.isBlank()) candidates
        else candidates.filter { it.label.contains(queryText, true) }
    }
    FeatureScaffold("Startup gateway", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Confirm before launch", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Adds a confirmation dialog when one of the chosen apps is launched. " +
                                    "Uses the App Lock overlay service.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = featureEnabled, onCheckedChange = { isChecked ->
                            featureEnabled = isChecked
                            coroutineScope.launch { Round3Prefs.setStartupGatewayEnabled(context, isChecked) }
                        })
                    }
                }
            }
            OutlinedTextField(
                value = queryText, onValueChange = { queryText = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filteredCandidates, key = { it.packageName }) { app ->
                    val isSelected = app.packageName in gatedPackages
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                val updated = if (isSelected) gatedPackages - app.packageName else gatedPackages + app.packageName
                                gatedPackages = updated
                                coroutineScope.launch { Round3Prefs.setStartupGatewayPackages(context, updated) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isSelected, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun AutoClearCacheScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var featureEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        featureEnabled = Round3Prefs.autoClearCacheOnFreezeFlow(context).first()
    }
    FeatureScaffold("Auto-clear cache on freeze", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Trim caches after freeze", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "When an app is frozen, also clear its cached files via pm trim-caches. " +
                                "Requires ADB. Frees up storage without losing user data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = featureEnabled, onCheckedChange = { isChecked ->
                        featureEnabled = isChecked
                        coroutineScope.launch { Round3Prefs.setAutoClearCacheOnFreeze(context, isChecked) }
                    })
                }
            }
        }
    }
}
