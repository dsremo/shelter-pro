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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }

    val apps = if (showSystem)
        state.systemApps.filter { it.label.contains(query, ignoreCase = true) }
    else
        state.activeApps.filter { it.label.contains(query, ignoreCase = true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text(
                    if (showSystem) "System Apps" else "Active Apps",
                    fontWeight = FontWeight.Bold
                )
            },
            actions = {
                IconButton(onClick = { vm.shelterAll() }) {
                    Icon(Icons.Filled.AcUnit, "Freeze All", tint = FrozenBlue)
                }
                IconButton(onClick = { showSystem = !showSystem }) {
                    Icon(
                        if (showSystem) Icons.Filled.Person else Icons.Filled.PhoneAndroid,
                        "Toggle system apps",
                        tint = if (showSystem) WarningAmber else MaterialTheme.colorScheme.onSurface
                    )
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
            placeholder = { Text(if (showSystem) "Search system apps…" else "Search active apps…") },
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

        // Banner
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
                Icon(Icons.Filled.Info, null, tint = FrozenBlue, modifier = Modifier.size(16.dp))
                Text(
                    if (showSystem)
                        "Tap ❄ to freeze system bloatware (YouTube, Gmail, etc.)"
                    else
                        "Tap ❄ to freeze any app — it disappears from launcher but data is safe",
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
                    Icon(Icons.Filled.CheckCircle, null,
                        modifier = Modifier.size(64.dp),
                        tint = LiveGreen.copy(0.4f))
                    Text(
                        "All apps are frozen!",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        "Check the Shelter tab to thaw any app",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
            icon = { Icon(Icons.Filled.AcUnit, null, tint = FrozenBlue) },
            title = { Text("Freeze \"${app.label}\"?") },
            text = {
                Text(
                    "The app will be removed from your launcher and all its processes will stop. " +
                    "Your data is completely safe — thaw it any time from the Shelter tab to use it again."
                )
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
