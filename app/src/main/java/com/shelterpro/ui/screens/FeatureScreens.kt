package com.shelterpro.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shelterpro.admin.ShelterCategoryHelper
import com.shelterpro.model.ActivityLogEntry
import com.shelterpro.model.AppCategory
import com.shelterpro.model.AppInfo
import com.shelterpro.model.FreezePreset
import com.shelterpro.model.FreezeSchedule
import com.shelterpro.model.NetworkPolicy
import com.shelterpro.ui.theme.FrozenBlue
import com.shelterpro.ui.theme.ShelterBlue
import com.shelterpro.ui.theme.WarningAmber
import com.shelterpro.util.ActivityLog
import com.shelterpro.util.NetworkStatsHelper
import com.shelterpro.util.PermissionAuditor
import com.shelterpro.util.UsageStatsHelper
import com.shelterpro.viewmodel.MainViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeatureScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding -> content(innerPadding) }
}

@Composable
fun CategoriesScreen(vm: MainViewModel, onBack: () -> Unit) {
    var grouped by remember {
        mutableStateOf<Map<AppCategory, List<ShelterCategoryHelper.CategorizedApp>>>(emptyMap())
    }
    var loading by remember { mutableStateOf(true) }
    var refreshNonce by remember { mutableStateOf(0) }
    LaunchedEffect(refreshNonce) {
        loading = true
        val items = vm.loadCategorizedApps()
        grouped = ShelterCategoryHelper.groupByCategory(items)
        loading = false
    }
    FeatureScaffold("App categories", onBack) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ShelterBlue)
            }
            return@FeatureScaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(grouped.keys.toList(), key = { it.name }) { categoryKey ->
                val itemsInCategory = grouped[categoryKey].orEmpty()
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${categoryKey.label}  •  ${itemsInCategory.size}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                vm.shelterCategory(categoryKey); refreshNonce += 1
                            }) { Text("Freeze all", color = WarningAmber) }
                            TextButton(onClick = {
                                vm.unshelterCategory(categoryKey); refreshNonce += 1
                            }) { Text("Thaw all", color = FrozenBlue) }
                        }
                        for (categorized in itemsInCategory) {
                            Text(
                                "• ${categorized.appInfo.label}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UsageScreen(vm: MainViewModel, onBack: () -> Unit) {
    var rangeDays by remember { mutableStateOf(1) }
    var usageMap by remember { mutableStateOf<Map<String, UsageStatsHelper.UsageInfo>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val hasUsageAccess = remember { com.shelterpro.util.ForegroundApp.hasUsageAccess(context) }
    LaunchedEffect(rangeDays) {
        loading = true
        usageMap = if (rangeDays == 1) vm.loadUsageToday() else vm.loadUsageWindow(rangeDays)
        loading = false
    }
    FeatureScaffold("Screen-time stats", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!hasUsageAccess) {
                MissingPermissionCard(
                    text = "Usage access is required to read screen-time. Tap to grant.",
                    action = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                )
            }
            RangeSelector(rangeDays, onPick = { rangeDays = it })
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ShelterBlue)
                }
            } else {
                val sorted = usageMap.values.sortedByDescending { it.foregroundTimeMs }
                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                    items(sorted, key = { it.packageName }) { entry ->
                        UsageRow(entry, context)
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageRow(entry: UsageStatsHelper.UsageInfo, context: android.content.Context) {
    val label = remember(entry.packageName) {
        runCatching {
            val applicationInfo = context.packageManager.getApplicationInfo(entry.packageName, 0)
            context.packageManager.getApplicationLabel(applicationInfo).toString()
        }.getOrElse { entry.packageName }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(entry.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(UsageStatsHelper.formatDuration(entry.foregroundTimeMs),
            style = MaterialTheme.typography.bodyMedium, color = ShelterBlue)
    }
}

@Composable
private fun RangeSelector(current: Int, onPick: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (days in listOf(1, 7, 30)) {
            FilterChip(
                selected = days == current,
                onClick = { onPick(days) },
                label = { Text(if (days == 1) "Today" else "${days}d") },
            )
        }
    }
}

@Composable
fun SchedulesScreen(vm: MainViewModel, onBack: () -> Unit) {
    var schedules by remember { mutableStateOf<List<FreezeSchedule>>(emptyList()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    LaunchedEffect(refreshNonce) {
        schedules = vm.loadSchedules()
        candidates = vm.loadExceptionCandidates()
    }
    FeatureScaffold("Scheduled freeze", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showAdd = true }) { Text("Add schedule") }
            }
            if (schedules.isEmpty()) {
                Text(
                    "No schedules yet. Use the button above to add the first one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(schedules, key = { it.packageName }) { schedule ->
                    ScheduleRow(
                        schedule = schedule,
                        candidate = candidates.firstOrNull { it.packageName == schedule.packageName },
                        onToggle = { enabled ->
                            vm.saveSchedule(schedule.copy(enabled = enabled))
                            refreshNonce += 1
                        },
                        onDelete = {
                            vm.deleteSchedule(schedule.packageName)
                            refreshNonce += 1
                        }
                    )
                }
            }
        }
    }
    if (showAdd) {
        AddScheduleDialog(
            candidates = candidates,
            onDismiss = { showAdd = false },
            onSave = { schedule ->
                vm.saveSchedule(schedule)
                showAdd = false
                refreshNonce += 1
            }
        )
    }
}

@Composable
private fun ScheduleRow(
    schedule: FreezeSchedule,
    candidate: AppInfo?,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(candidate?.label ?: schedule.packageName,
                        style = MaterialTheme.typography.titleMedium)
                    Text("${formatMinute(schedule.startMinuteOfDay)} → ${formatMinute(schedule.endMinuteOfDay)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Days: ${dayLabel(schedule.days)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = schedule.enabled, onCheckedChange = onToggle)
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, null, tint = WarningAmber)
                }
            }
        }
    }
}

@Composable
private fun AddScheduleDialog(
    candidates: List<AppInfo>,
    onDismiss: () -> Unit,
    onSave: (FreezeSchedule) -> Unit,
) {
    var selectedPackage by remember { mutableStateOf("") }
    var startHourText by remember { mutableStateOf("23") }
    var startMinuteText by remember { mutableStateOf("00") }
    var endHourText by remember { mutableStateOf("07") }
    var endMinuteText by remember { mutableStateOf("00") }
    var query by remember { mutableStateOf("") }
    val filteredCandidates = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New schedule", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.heightIn(min = 360.dp, max = 560.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text("Search app") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("Pick package", style = MaterialTheme.typography.labelMedium)
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(filteredCandidates, key = { it.packageName }) { candidate ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable { selectedPackage = candidate.packageName }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = candidate.packageName == selectedPackage,
                                onClick = { selectedPackage = candidate.packageName }
                            )
                            Text(candidate.label, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Freeze window (24h)", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(value = startHourText, onValueChange = { startHourText = it },
                        label = { Text("Start h") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                    OutlinedTextField(value = startMinuteText, onValueChange = { startMinuteText = it },
                        label = { Text("Start m") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(value = endHourText, onValueChange = { endHourText = it },
                        label = { Text("End h") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                    OutlinedTextField(value = endMinuteText, onValueChange = { endMinuteText = it },
                        label = { Text("End m") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (selectedPackage.isBlank()) return@TextButton
                val startTotal = (startHourText.toIntOrNull() ?: 23).coerceIn(0, 23) * 60 +
                    (startMinuteText.toIntOrNull() ?: 0).coerceIn(0, 59)
                val endTotal = (endHourText.toIntOrNull() ?: 7).coerceIn(0, 23) * 60 +
                    (endMinuteText.toIntOrNull() ?: 0).coerceIn(0, 59)
                onSave(FreezeSchedule(
                    packageName = selectedPackage,
                    startMinuteOfDay = startTotal,
                    endMinuteOfDay = endTotal,
                    days = setOf(1, 2, 3, 4, 5, 6, 7),
                    enabled = true
                ))
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun formatMinute(minutes: Int): String =
    "%02d:%02d".format(minutes / 60, minutes % 60)

private fun dayLabel(days: Set<Int>): String {
    if (days.size == 7) return "Every day"
    val names = mapOf(1 to "Sun", 2 to "Mon", 3 to "Tue", 4 to "Wed",
        5 to "Thu", 6 to "Fri", 7 to "Sat")
    return days.sorted().joinToString(", ") { names[it].orEmpty() }
}

@Composable
fun PresetsScreen(vm: MainViewModel, onBack: () -> Unit) {
    var presets by remember { mutableStateOf<List<FreezePreset>>(emptyList()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<FreezePreset?>(null) }
    LaunchedEffect(refreshNonce) {
        presets = vm.loadPresets()
        candidates = vm.loadExceptionCandidates()
    }
    FeatureScaffold("Freeze profile presets", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    editing = FreezePreset(
                        id = "preset_${System.currentTimeMillis()}",
                        name = "New preset",
                        packages = emptySet()
                    )
                }) { Text("New preset") }
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presets, key = { it.id }) { preset ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(preset.name, style = MaterialTheme.typography.titleMedium)
                            Text("${preset.packages.size} apps",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { editing = preset }) { Text("Edit") }
                                Button(onClick = { vm.applyPreset(preset.id) }) { Text("Apply") }
                                IconButton(onClick = {
                                    vm.deletePreset(preset.id); refreshNonce += 1
                                }) { Icon(Icons.Filled.Delete, null, tint = WarningAmber) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (editing != null) {
        EditPresetDialog(
            preset = editing!!,
            candidates = candidates,
            onDismiss = { editing = null },
            onSave = { updated ->
                vm.savePreset(updated)
                editing = null
                refreshNonce += 1
            }
        )
    }
}

@Composable
private fun EditPresetDialog(
    preset: FreezePreset,
    candidates: List<AppInfo>,
    onDismiss: () -> Unit,
    onSave: (FreezePreset) -> Unit,
) {
    var nameText by remember { mutableStateOf(preset.name) }
    var selected by remember { mutableStateOf(preset.packages) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter {
            it.label.contains(query, true) ||
            it.packageName.contains(query, true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit preset", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.heightIn(min = 400.dp, max = 560.dp)) {
                OutlinedTextField(value = nameText, onValueChange = { nameText = it },
                    label = { Text("Preset name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = query, onValueChange = { query = it },
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("${selected.size} apps selected", style = MaterialTheme.typography.bodySmall)
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(filtered, key = { it.packageName }) { candidate ->
                        val isOn = candidate.packageName in selected
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable {
                                    selected = if (isOn) selected - candidate.packageName
                                    else selected + candidate.packageName
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = isOn, onCheckedChange = null)
                            Text(candidate.label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(preset.copy(name = nameText, packages = selected))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun NetworkPolicyScreen(vm: MainViewModel, onBack: () -> Unit) {
    var policies by remember { mutableStateOf<Map<String, NetworkPolicy>>(emptyMap()) }
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(refreshNonce) {
        policies = vm.loadNetworkPolicies()
        candidates = vm.loadExceptionCandidates()
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Per-app network policy", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp))
            Text(
                "Policy applies whenever Block Internet (VPN) is active. " +
                "Wi-Fi-only / Cellular-only routes apps through the VPN only on the other network. " +
                "Blocked = always drop. Bypass = never tunneled.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val current = policies[app.packageName] ?: NetworkPolicy.UNRESTRICTED
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(app.label, modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium)
                        var expanded by remember(app.packageName) { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { expanded = true }) { Text(current.label) }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                for (policyOption in NetworkPolicy.values()) {
                                    DropdownMenuItem(
                                        text = { Text(policyOption.label) },
                                        onClick = {
                                            vm.setNetworkPolicy(app.packageName, policyOption)
                                            expanded = false
                                            refreshNonce += 1
                                        }
                                    )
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
fun PermissionAuditorScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<PermissionAuditor.AppPermission>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshNonce by remember { mutableStateOf(0) }
    LaunchedEffect(refreshNonce) {
        loading = true
        apps = PermissionAuditor.loadAppsWithDangerousPermissions(context)
        loading = false
    }
    FeatureScaffold("Permission auditor", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ShelterBlue)
                }
                return@FeatureScaffold
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(apps, key = { it.packageName }) { appPermission ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(appPermission.label, style = MaterialTheme.typography.titleMedium)
                            Text(appPermission.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            for (permission in appPermission.grantedDangerousPermissions) {
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        PermissionAuditor.shortPermissionLabel(permission),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        val revoked = PermissionAuditor.tryRevoke(
                                            context, appPermission.packageName, permission)
                                        if (revoked) {
                                            ActivityLog.record(context,
                                                ActivityLog.Actions.PERMISSION_REVOKE,
                                                appPermission.packageName,
                                                PermissionAuditor.shortPermissionLabel(permission))
                                            refreshNonce += 1
                                        } else {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                                        .setData(Uri.parse("package:${appPermission.packageName}"))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        }
                                    }) { Text("Revoke") }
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
fun SpecialAccessScreen(
    title: String,
    onBack: () -> Unit,
    loader: (android.content.Context) -> List<PermissionAuditor.SpecialAccessApp>,
    settingsAction: String,
) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<PermissionAuditor.SpecialAccessApp>>(emptyList()) }
    var refreshNonce by remember { mutableStateOf(0) }
    LaunchedEffect(refreshNonce) {
        apps = loader(context)
    }
    FeatureScaffold(title, onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = {
                    runCatching {
                        context.startActivity(Intent(settingsAction)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text("Open system settings") }
                OutlinedButton(onClick = { refreshNonce += 1 }) { Text("Refresh") }
            }
            if (apps.isEmpty()) {
                Text("No apps currently hold this access.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(apps, key = { it.packageName }) { app ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall)
                                Text(app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotifSuppressScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var suppressed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var listenerEnabled by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        candidates = vm.loadExceptionCandidates()
        suppressed = vm.loadNotificationSuppressed()
        listenerEnabled = vm.prefs.notificationListenerEnabled.first()
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("Suppress app notifications", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!hasNotificationListenerPermission(context)) {
                MissingPermissionCard(
                    text = "Grant Notification Listener access to ShelterPro so it can silence selected apps.",
                    action = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                )
            }
            OutlinedTextField(value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp))
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val isOn = app.packageName in suppressed
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                vm.setNotificationSuppressed(app.packageName, !isOn)
                                suppressed = if (isOn) suppressed - app.packageName
                                             else suppressed + app.packageName
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = isOn, onCheckedChange = null)
                        Text(app.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

private fun hasNotificationListenerPermission(context: android.content.Context): Boolean {
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver, "enabled_notification_listeners"
    ) ?: return false
    return enabledListeners.split(":").any { entry -> entry.startsWith(context.packageName + "/") }
}

@Composable
fun DataUsageScreen(vm: MainViewModel, onBack: () -> Unit) {
    var rangeDays by remember { mutableStateOf(7) }
    var trafficMap by remember { mutableStateOf<Map<String, NetworkStatsHelper.TrafficInfo>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val hasUsageAccess = remember { com.shelterpro.util.ForegroundApp.hasUsageAccess(context) }
    LaunchedEffect(rangeDays) {
        loading = true
        trafficMap = vm.loadDataUsageWindow(rangeDays)
        loading = false
    }
    FeatureScaffold("Background data monitor", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!hasUsageAccess) {
                MissingPermissionCard(
                    text = "Usage access required to read per-app data totals.",
                    action = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                )
            }
            RangeSelector(rangeDays, onPick = { rangeDays = it })
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ShelterBlue)
                }
            } else {
                val sorted = trafficMap.values.sortedByDescending { it.totalBytes }
                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                    items(sorted, key = { it.packageName }) { traffic ->
                        val label = remember(traffic.packageName) {
                            runCatching {
                                val applicationInfo =
                                    context.packageManager.getApplicationInfo(traffic.packageName, 0)
                                context.packageManager.getApplicationLabel(applicationInfo).toString()
                            }.getOrElse { traffic.packageName }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "↓ ${NetworkStatsHelper.formatBytes(traffic.bytesReceived)}  " +
                                        "↑ ${NetworkStatsHelper.formatBytes(traffic.bytesSent)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(NetworkStatsHelper.formatBytes(traffic.totalBytes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ShelterBlue)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SuggestionsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var suggestions by remember { mutableStateOf<List<MainViewModel.FreezeSuggestion>>(emptyList()) }
    var thresholdDays by remember { mutableStateOf(14) }
    var refreshNonce by remember { mutableStateOf(0) }
    val hasUsageAccess = remember { com.shelterpro.util.ForegroundApp.hasUsageAccess(context) }
    LaunchedEffect(refreshNonce) {
        thresholdDays = vm.prefs.suggestFreezeThresholdDays.first()
        suggestions = vm.loadFreezeSuggestions()
    }
    FeatureScaffold("Freeze suggestions", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!hasUsageAccess) {
                MissingPermissionCard(
                    text = "Usage access required to find unused apps.",
                    action = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                )
            }
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Unused for at least", modifier = Modifier.weight(1f))
                OutlinedTextField(
                    value = thresholdDays.toString(),
                    onValueChange = { input ->
                        val parsedDays = input.toIntOrNull()
                        if (parsedDays != null && parsedDays > 0) {
                            thresholdDays = parsedDays
                            vm.setSuggestThresholdDays(parsedDays)
                        }
                    },
                    label = { Text("days") },
                    singleLine = true,
                    modifier = Modifier.width(96.dp)
                )
                OutlinedButton(onClick = { refreshNonce += 1 }) { Text("Refresh") }
            }
            if (suggestions.isEmpty()) {
                Text("No suggestions — every active app was used within the threshold.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(suggestions, key = { it.packageName }) { suggestion ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(suggestion.label, style = MaterialTheme.typography.titleSmall)
                                Text("Last used ${suggestion.daysSinceUse} days ago",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = {
                                vm.shelterApp(suggestion.packageName); refreshNonce += 1
                            }) { Text("Freeze") }
                            TextButton(onClick = {
                                vm.dismissSuggestion(suggestion.packageName); refreshNonce += 1
                            }) { Text("Dismiss") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityLogScreen(vm: MainViewModel, onBack: () -> Unit) {
    var entries by remember { mutableStateOf<List<ActivityLogEntry>>(emptyList()) }
    var enabled by remember { mutableStateOf(true) }
    var refreshNonce by remember { mutableStateOf(0) }
    LaunchedEffect(refreshNonce) {
        entries = vm.loadActivityLog()
        enabled = vm.prefs.activityLogEnabled.first()
    }
    val timeFormatter = remember { SimpleDateFormat("MMM dd HH:mm:ss", Locale.getDefault()) }
    FeatureScaffold("Activity log", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(checked = enabled, onCheckedChange = { newValue ->
                    enabled = newValue
                    vm.setActivityLogEnabled(newValue)
                })
                Text("Log enabled", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.clearActivityLog(); refreshNonce += 1 }) { Text("Clear") }
            }
            if (entries.isEmpty()) {
                Text("No activity recorded yet.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(entries, key = { it.timestamp.toString() + it.action + it.packageName }) { entry ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text("${entry.action}  ${entry.packageName}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold)
                            Text(timeFormatter.format(Date(entry.timestamp)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (entry.details.isNotBlank()) {
                                Text(entry.details, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VpnBypassScreen(vm: MainViewModel, onBack: () -> Unit) {
    var candidates by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var bypass by remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        candidates = vm.loadExceptionCandidates()
        bypass = vm.loadVpnBypass()
    }
    val filtered = remember(candidates, query) {
        if (query.isBlank()) candidates
        else candidates.filter { it.label.contains(query, true) }
    }
    FeatureScaffold("VPN exclusions", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Apps marked here bypass the Block-Internet VPN entirely. " +
                    "Useful for apps that need direct connectivity (e.g. cert-pinned banking).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
            OutlinedTextField(value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val isOn = app.packageName in bypass
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                vm.setVpnBypass(app.packageName, !isOn)
                                bypass = if (isOn) bypass - app.packageName
                                         else bypass + app.packageName
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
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
fun ConfigIoScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var exportedText by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null && exportedText.isNotBlank()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(exportedText.toByteArray())
                }
                status = "Exported."
            }.onFailure { error -> status = "Export failed: ${error.message}" }
        }
    }
    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    importText = stream.readBytes().toString(Charsets.UTF_8)
                }
            }.onFailure { error -> status = "Open failed: ${error.message}" }
        }
    }
    FeatureScaffold("Backup configuration", onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Export", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    // Launch coroutine via remember-coroutine-scope
                }) { Text("(use Generate)") }
            }
            val coroutineScope = rememberCoroutineScope()
            Button(onClick = {
                coroutineScope.launch {
                    exportedText = vm.exportConfigJson()
                    status = "${exportedText.length} bytes ready"
                }
            }) { Text("Generate JSON snapshot") }
            if (exportedText.isNotBlank()) {
                OutlinedTextField(
                    value = exportedText,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(exportedText))
                        status = "Copied to clipboard"
                    }) { Text("Copy") }
                    OutlinedButton(onClick = {
                        createDocument.launch("shelterpro-config.json")
                    }) { Text("Save to file…") }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Text("Import", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = {
                openDocument.launch(arrayOf("application/json", "text/plain", "*/*"))
            }) { Text("Open from file…") }
            OutlinedTextField(value = importText, onValueChange = { importText = it },
                label = { Text("Paste JSON") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp))
            Button(onClick = {
                coroutineScope.launch {
                    val success = vm.importConfigJson(importText)
                    status = if (success) "Import OK" else "Import failed (invalid JSON?)"
                }
            }, enabled = importText.isNotBlank()) { Text("Apply") }
            if (status.isNotBlank()) {
                Text(status, color = ShelterBlue,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MissingPermissionCard(text: String, action: () -> Unit) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = WarningAmber.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth().padding(16.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = action) { Text("Grant") }
        }
    }
}
