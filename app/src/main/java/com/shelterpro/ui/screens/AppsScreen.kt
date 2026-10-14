package com.shelterpro.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelterpro.model.AppInfo
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.MainViewModel
import com.shelterpro.viewmodel.Phase

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var showFreezeAllConfirm by remember { mutableStateOf(false) }

    val apps = state.activeApps.filter { it.label.contains(query, ignoreCase = true) }
    val sysCount  = state.activeApps.count { it.isSystem }
    val userCount = state.activeApps.count { !it.isSystem }

    if (showFreezeAllConfirm) {
        var typed by remember { mutableStateOf("") }
        val match = typed.equals("FREEZE", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { showFreezeAllConfirm = false },
            icon = { Icon(Icons.Filled.AcUnit, null, tint = FrozenBlue) },
            title = { Text("Freeze all $userCount active apps?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Every active user app + shelterable system app will be frozen. " +
                        "Your essential apps (Gmail, Chrome, Phone, Settings, Maps, Contacts, Calendar, " +
                        "Calculator, Clock, Recorder) are skipped. You can thaw anything from the Frozen tab."
                    )
                    Text(
                        "Type FREEZE to confirm:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        placeholder = { Text("FREEZE") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showFreezeAllConfirm = false; vm.shelterAll() },
                    enabled = match,
                    colors = ButtonDefaults.buttonColors(containerColor = FrozenBlue,
                        contentColor = androidx.compose.ui.graphics.Color(0xFF001830))
                ) { Text("Freeze All") }
            },
            dismissButton = {
                TextButton(onClick = { showFreezeAllConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = { Text("Active Apps", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(
                    onClick = { showFreezeAllConfirm = true },
                    enabled = state.activeApps.isNotEmpty()
                ) {
                    Icon(
                        Icons.Filled.AcUnit,
                        "Freeze All",
                        tint = if (state.activeApps.isNotEmpty()) FrozenBlue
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
            placeholder = { Text("Search ${state.activeApps.size} apps…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, null) }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ShelterBlue,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            )
        )

        // Stats banner — hidden during initial load so it doesn't flash "0 · 0"
        if (state.activeApps.isNotEmpty()) Card(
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
                Icon(Icons.Filled.Info, null, tint = FrozenBlue, modifier = Modifier.size(16.dp))
                Text(
                    "$userCount user app${if (userCount != 1) "s" else ""} · $sysCount system app${if (sysCount != 1) "s" else ""} · tap ❄ to freeze",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (apps.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.phase == Phase.LOADING) {
                        CircularProgressIndicator(color = ShelterBlue)
                    } else {
                        Icon(Icons.Filled.CheckCircle, null,
                            modifier = Modifier.size(64.dp),
                            tint = LiveGreen.copy(0.4f))
                        Text(
                            if (query.isNotEmpty()) "No apps match \"$query\""
                            else "All apps are frozen",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                        if (query.isEmpty()) Text(
                            "Check the Shelter tab to thaw any app",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(apps, key = { it.packageName }) { app ->
                    LiveAppRow(
                        app = app,
                        onFreeze = { vm.shelterApp(app.packageName) }
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
fun LiveAppRow(app: AppInfo, onFreeze: () -> Unit) {
    var showConfirm by remember { mutableStateOf(false) }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            icon = {
                Icon(
                    if (app.isSystem) Icons.Filled.Warning else Icons.Filled.AcUnit,
                    null,
                    tint = if (app.isSystem) WarningAmber else FrozenBlue
                )
            },
            title = { Text("Freeze \"${app.label}\"?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (app.isSystem) Text(
                        "⚠ This is a system app. Freezing the wrong system component " +
                        "can break phone functionality or require a factory reset. Core OS " +
                        "packages are protected, but firmware apps vary by device — only " +
                        "freeze this if you're sure you know what it does.",
                        color = WarningAmber,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "The app will be removed from your launcher and all its processes will stop. " +
                        "Your data is completely safe — thaw it any time from the Frozen tab to use it again."
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showConfirm = false; onFreeze() },
                    colors = ButtonDefaults.buttonColors(containerColor = FrozenBlue,
                        contentColor = androidx.compose.ui.graphics.Color(0xFF001830))
                ) {
                    Icon(Icons.Filled.AcUnit, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Freeze")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // App badge
            Surface(
                modifier = Modifier.size(46.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (app.isSystem) WarningAmber.copy(0.15f)
                        else ShelterBlue.copy(0.15f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        app.label.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (app.isSystem) WarningAmber else ShelterBlue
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
                    DsremoFreezeCountdownBadge(packageName = app.packageName)
                    if (app.isSystem) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = WarningAmber.copy(0.15f)
                        ) {
                            Text(
                                "SYSTEM",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarningAmber,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Freeze button
            FilledTonalIconButton(
                onClick = { showConfirm = true },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = FrozenBlue.copy(0.15f),
                    contentColor = FrozenBlue
                )
            ) {
                Icon(Icons.Filled.AcUnit, contentDescription = "Freeze")
            }
        }
    }
}
