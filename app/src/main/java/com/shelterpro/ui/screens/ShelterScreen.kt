package com.shelterpro.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelterpro.model.AppInfo
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.MainViewModel
import com.shelterpro.viewmodel.Phase

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelterScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var showThawAllConfirm by remember { mutableStateOf(false) }

    val apps = state.shelterApps.filter { it.label.contains(query, ignoreCase = true) }
    // Banner counts reflect the total shelter state, not the search-filtered subset
    val sysCount  = state.shelterApps.count { it.isSystem }
    val userCount = state.shelterApps.count { !it.isSystem }

    if (showThawAllConfirm) {
        var typed by remember { mutableStateOf("") }
        val match = typed.equals("THAW", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { showThawAllConfirm = false },
            icon = { Icon(Icons.Filled.WbSunny, null, tint = LiveGreen) },
            title = { Text("Thaw all ${state.shelterApps.size} frozen apps?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Every frozen app will be re-enabled and visible in your launcher. " +
                        "You'll need to re-freeze them manually from the Apps tab."
                    )
                    Text(
                        "Type THAW to confirm:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        placeholder = { Text("THAW") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showThawAllConfirm = false; vm.unshelterAll() },
                    enabled = match,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LiveGreen,
                        contentColor = Color(0xFF002200)
                    )
                ) { Text("Thaw All") }
            },
            dismissButton = {
                TextButton(onClick = { showThawAllConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text(
                    "Frozen (${state.shelterApps.size})",
                    fontWeight = FontWeight.Bold
                )
            },
            actions = {
                IconButton(
                    onClick = { showThawAllConfirm = true },
                    enabled = state.shelterApps.isNotEmpty()
                ) {
                    Icon(
                        Icons.Filled.WbSunny,
                        "Thaw All",
                        tint = if (state.shelterApps.isNotEmpty()) LiveGreen
                               else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                }
                IconButton(onClick = { vm.refreshAll() }) {
                    Icon(Icons.Filled.Refresh, "Refresh")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text("Search frozen apps…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, null) }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = FrozenBlue,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            )
        )

        if (state.shelterApps.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = FrozenBlue.copy(0.08f))
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.AcUnit, null, tint = FrozenBlue, modifier = Modifier.size(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "$userCount user app${if (userCount != 1) "s" else ""} · $sysCount system app${if (sysCount != 1) "s" else ""} frozen",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Shows only apps ShelterPro manages. OEM-disabled packages (carrier overlays, unused providers) aren't counted.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(0.7f)
                        )
                    }
                }
            }
        }

        if (apps.isEmpty()) {
            when {
                state.phase == Phase.LOADING -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ShelterBlue)
                    }
                }
                query.isNotEmpty() && state.shelterApps.isNotEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "No frozen apps match \"$query\"",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                else -> EmptyFrozenHint()
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(apps, key = { it.packageName }) { app ->
                    FrozenAppCard(
                        app = app,
                        needsAdb = app.needsAdbToThaw,
                        onThaw = { vm.unshelterApp(app.packageName) },
                        onThawAndOpen = { vm.unshelterAndOpen(app.packageName) },
                        onThawWithTimer = { minutes -> vm.unshelterAppWithTimer(app.packageName, minutes) },
                        onUninstall = if (!app.isSystem) ({ vm.uninstallUserApp(app.packageName) }) else null
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
fun FrozenAppCard(
    app: AppInfo,
    needsAdb: Boolean,
    onThaw: () -> Unit,
    onThawAndOpen: () -> Unit,
    onThawWithTimer: (Int) -> Unit,
    onUninstall: (() -> Unit)?
) {
    var expanded by remember { mutableStateOf(false) }
    var showUninstallConfirm by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }

    if (showDurationPicker) {
        AlertDialog(
            onDismissRequest = { showDurationPicker = false },
            title = { Text("Thaw for how long?") },
            text = {
                Column {
                    val options = listOf(
                        "15 minutes" to 15,
                        "1 hour" to 60,
                        "4 hours" to 240,
                        "8 hours" to 480,
                        "24 hours" to 1440,
                        "Forever (manual freeze)" to 0,
                    )
                    options.forEach { (label, minutes) ->
                        TextButton(
                            onClick = {
                                showDurationPicker = false
                                if (minutes == 0) onThaw() else onThawWithTimer(minutes)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showDurationPicker = false }) { Text("Cancel") }
            }
        )
    }

    if (showUninstallConfirm) {
        AlertDialog(
            onDismissRequest = { showUninstallConfirm = false },
            icon = { Icon(Icons.Filled.Delete, null, tint = DangerRed) },
            title = { Text("Uninstall \"${app.label}\"?") },
            text = { Text("This will permanently remove the app and all its data. You can reinstall from Play Store later.") },
            confirmButton = {
                Button(
                    onClick = { showUninstallConfirm = false; onUninstall?.invoke() },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) { Text("Uninstall") }
            },
            dismissButton = {
                TextButton(onClick = { showUninstallConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (needsAdb) WarningAmber.copy(0.06f) else FrozenBlue.copy(0.07f)
        ),
        elevation = CardDefaults.cardElevation(if (expanded) 4.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = if (needsAdb) WarningAmber.copy(0.2f) else FrozenBlue.copy(0.2f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = app.label.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (needsAdb) WarningAmber else FrozenBlue
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (app.isSystem) {
                            Surface(shape = RoundedCornerShape(4.dp), color = WarningAmber.copy(0.15f)) {
                                Text("SYS", style = MaterialTheme.typography.labelSmall,
                                    color = WarningAmber,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                            }
                        }
                    }
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    if (needsAdb) {
                        Surface(shape = RoundedCornerShape(4.dp), color = WarningAmber.copy(0.15f)) {
                            Text(
                                "⚠  Needs USB to thaw — run: adb tcpip 5555",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarningAmber,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    } else {
                        Surface(shape = RoundedCornerShape(4.dp), color = FrozenBlue.copy(0.18f)) {
                            Text(
                                "❄  FROZEN",
                                style = MaterialTheme.typography.labelSmall,
                                color = FrozenBlue,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // "Thaw & Open" — unfreeze and immediately launch. For one-shot use.
                    Button(
                        onClick = onThawAndOpen,
                        shape = RoundedCornerShape(10.dp),
                        enabled = !needsAdb,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LiveGreen,
                            contentColor = Color(0xFF002200),
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Open", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    // "Thaw only" — unfreeze but stay here. For bulk work / exceptions.
                    OutlinedButton(
                        onClick = { showDurationPicker = true },
                        shape = RoundedCornerShape(10.dp),
                        enabled = !needsAdb,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, if (needsAdb) MaterialTheme.colorScheme.outline.copy(0.3f) else LiveGreen
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (needsAdb) MaterialTheme.colorScheme.onSurfaceVariant else LiveGreen
                        )
                    ) {
                        Icon(Icons.Filled.WbSunny, null, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Thaw", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    }
                    if (onUninstall != null) {
                        TextButton(
                            onClick = { showUninstallConfirm = true },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Filled.Delete, null, modifier = Modifier.size(12.dp), tint = DangerRed.copy(0.7f))
                            Spacer(Modifier.width(2.dp))
                            Text("Uninstall", fontSize = 11.sp, color = DangerRed.copy(0.7f))
                        }
                    }
                }

                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider(color = FrozenBlue.copy(0.2f))
                    Spacer(Modifier.height(10.dp))

                    if (needsAdb) {
                        Surface(shape = RoundedCornerShape(8.dp), color = WarningAmber.copy(0.1f)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("ADB Required to Thaw", style = MaterialTheme.typography.titleSmall, color = WarningAmber)
                                Text(
                                    "This app was frozen via ADB shell. To thaw it, re-enable ADB over TCP:\n\n" +
                                    "1. Connect USB cable to PC\n" +
                                    "2. Run: adb tcpip 5555\n" +
                                    "3. Come back to the Home tab and tap Refresh",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (onUninstall != null) {
                                    OutlinedButton(
                                        onClick = { showUninstallConfirm = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, DangerRed.copy(0.5f))
                                    ) {
                                        Icon(Icons.Filled.Delete, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Uninstall instead (no ADB needed)", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    } else {
                        Text("Active Blocks", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        listOf(
                            Icons.Filled.WifiOff       to "Internet access",
                            Icons.Filled.NoPhotography  to "Camera",
                            Icons.Filled.MicOff         to "Microphone",
                            Icons.Filled.LocationOff    to "Location",
                            Icons.Filled.PersonOff      to "Contacts",
                            Icons.Filled.BatteryFull    to "Background processing"
                        ).forEach { (icon, label) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(icon, null, tint = LiveGreen, modifier = Modifier.size(14.dp))
                                Text(label, style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f))
                                Surface(shape = RoundedCornerShape(4.dp), color = LiveGreen.copy(0.12f)) {
                                    Text("BLOCKED", style = MaterialTheme.typography.labelSmall,
                                        color = LiveGreen,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onThawAndOpen,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LiveGreen, contentColor = Color(0xFF002200))
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Thaw & Open", fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { showDurationPicker = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, LiveGreen),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveGreen)
                        ) {
                            Icon(Icons.Filled.WbSunny, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Thaw only (stay here)", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyFrozenHint() {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Filled.AcUnit, null,
                modifier = Modifier.size(64.dp),
                tint = FrozenBlue.copy(0.4f))
            Text("Nothing frozen yet", style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.outline)
            Text(
                "Go to the Apps tab and tap ❄ next to any app to freeze it",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
