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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelterScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }

    val apps = if (showSystemApps)
        state.systemApps.filter { it.isFrozen && it.label.contains(query, ignoreCase = true) }
    else
        state.shelterApps.filter { it.label.contains(query, ignoreCase = true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text(
                    if (showSystemApps) "Frozen System Apps" else "Frozen Apps",
                    fontWeight = FontWeight.Bold
                )
            },
            actions = {
                IconButton(onClick = { vm.unshelterAll() }) {
                    Icon(Icons.Filled.WbSunny, "Thaw All", tint = LiveGreen)
                }
                IconButton(onClick = { showSystemApps = !showSystemApps }) {
                    Icon(
                        if (showSystemApps) Icons.Filled.Person else Icons.Filled.PhoneAndroid,
                        "Toggle view",
                        tint = if (showSystemApps) WarningAmber else MaterialTheme.colorScheme.onSurface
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

        if (apps.isEmpty()) {
            EmptyFrozenHint(showSystemApps)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(apps, key = { it.packageName }) { app ->
                    FrozenAppCard(
                        app = app,
                        onThaw = { vm.unshelterApp(app.packageName) },
                        onRevokePermission = { perm ->
                            vm.revokePermission(app.packageName, perm)
                        },
                        onRestorePermission = { perm ->
                            vm.restorePermission(app.packageName, perm)
                        }
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

// ── Frozen app card ───────────────────────────────────────────────────────────

@Composable
fun FrozenAppCard(
    app: AppInfo,
    onThaw: () -> Unit,
    onRevokePermission: (String) -> Unit,
    onRestorePermission: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = FrozenBlue.copy(0.07f)),
        elevation = CardDefaults.cardElevation(if (expanded) 4.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {

            // ── Summary row ───────────────────────────────────────────────────
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // App badge — frozen style (letter + ice tint)
                Surface(
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = FrozenBlue.copy(0.2f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = app.label.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = FrozenBlue
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        app.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    // Frozen badge
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = FrozenBlue.copy(0.18f)
                    ) {
                        Text(
                            "❄  FROZEN  —  No internet · No hardware · No background",
                            style = MaterialTheme.typography.labelSmall,
                            color = FrozenBlue,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                // Thaw button — prominent
                Button(
                    onClick = onThaw,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LiveGreen,
                        contentColor = Color(0xFF002200)
                    )
                ) {
                    Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Thaw", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ── Expanded detail panel ─────────────────────────────────────────
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider(color = FrozenBlue.copy(0.2f))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Active Blocks",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    // All privacy controls blocked permanently when frozen
                    listOf(
                        Icons.Filled.WifiOff       to "Internet access",
                        Icons.Filled.NoPhotography  to "Camera",
                        Icons.Filled.MicOff         to "Microphone",
                        Icons.Filled.LocationOff    to "Location",
                        Icons.Filled.PersonOff      to "Contacts",
                        Icons.Filled.Sms            to "SMS / Messages",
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
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = LiveGreen.copy(0.12f)
                            ) {
                                Text(
                                    "BLOCKED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LiveGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Thawing this app instantly restores it to normal — " +
                        "all data preserved, picks up exactly where it left off.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onThaw,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LiveGreen,
                            contentColor = Color(0xFF002200)
                        )
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Thaw & Make Active", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyFrozenHint(isSystemTab: Boolean) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Filled.AcUnit, null,
                modifier = Modifier.size(64.dp),
                tint = FrozenBlue.copy(0.4f)
            )
            Text(
                if (isSystemTab) "No frozen system apps" else "Nothing frozen yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.outline
            )
            Text(
                if (isSystemTab)
                    "Go to Apps → System tab and freeze bloatware"
                else
                    "Go to the Apps tab, tap ❄ next to any app to freeze it",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
