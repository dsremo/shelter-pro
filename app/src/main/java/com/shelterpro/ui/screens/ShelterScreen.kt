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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelterpro.model.AppInfo
import com.shelterpro.model.DangerousPermissions
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelterScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }

    val apps = (if (showSystemApps) state.systemApps else state.shelterApps)
        .filter { it.label.contains(query, ignoreCase = true) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {

        TopAppBar(
            title = {
                Text(
                    if (showSystemApps) "System Apps in Shelter" else "My Sheltered Apps",
                    fontWeight = FontWeight.Bold
                )
            },
            actions = {
                IconButton(onClick = { vm.freezeAll() }) {
                    Icon(Icons.Filled.AcUnit, "Freeze All", tint = FrozenBlue)
                }
                IconButton(onClick = { vm.unfreezeAll() }) {
                    Icon(Icons.Filled.WbSunny, "Thaw All", tint = LiveGreen)
                }
                IconButton(onClick = { showSystemApps = !showSystemApps }) {
                    Icon(
                        if (showSystemApps) Icons.Filled.Person else Icons.Filled.PhoneAndroid,
                        "Toggle System Apps",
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
            placeholder = { Text("Search sheltered apps…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, null)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ShelterBlue,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            )
        )

        Spacer(Modifier.height(4.dp))

        if (apps.isEmpty()) {
            EmptyShelterHint(showSystemApps)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(apps, key = { it.packageName }) { app ->
                    ShelterAppCard(
                        app = app,
                        onFreeze = { vm.freezeApp(app.packageName) },
                        onThaw = { vm.unfreezeApp(app.packageName) },
                        onRemove = { vm.removeFromShelter(app.packageName) },
                        onRevokePermission = { perm -> vm.revokePermission(app.packageName, perm) },
                        onRestorePermission = { perm -> vm.restorePermission(app.packageName, perm) }
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

// ── Individual app card ───────────────────────────────────────────────────────

@Composable
fun ShelterAppCard(
    app: AppInfo,
    onFreeze: () -> Unit,
    onThaw: () -> Unit,
    onRemove: () -> Unit,
    onRevokePermission: (String) -> Unit,
    onRestorePermission: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var showRemoveDialog by remember { mutableStateOf(false) }

    val cardColor = when {
        app.isFrozen -> FrozenBlue.copy(0.08f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    if (showRemoveDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveDialog = false },
            title = { Text("Remove from Shelter?") },
            text = { Text("This will uninstall \"${app.label}\" from the work profile. Your main-profile copy is not affected.") },
            confirmButton = {
                TextButton(onClick = { showRemoveDialog = false; onRemove() }) {
                    Text("Remove", color = DangerRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveDialog = false }) { Text("Cancel") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (expanded) 4.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {

            // ── Summary row ───────────────────────────────────────────────────
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // App icon placeholder with first letter
                AppIconBadge(label = app.label, isFrozen = app.isFrozen)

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
                    Spacer(Modifier.height(4.dp))
                    StatusBadge(app.isFrozen)
                }

                // Freeze / thaw button
                FilledTonalIconButton(
                    onClick = if (app.isFrozen) onThaw else onFreeze,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (app.isFrozen)
                            WarningAmber.copy(0.18f) else FrozenBlue.copy(0.18f),
                        contentColor = if (app.isFrozen) WarningAmber else FrozenBlue
                    )
                ) {
                    Icon(
                        if (app.isFrozen) Icons.Filled.WbSunny else Icons.Filled.AcUnit,
                        contentDescription = if (app.isFrozen) "Thaw" else "Freeze"
                    )
                }

                // Expand toggle
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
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
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(0.3f))
                    Spacer(Modifier.height(10.dp))

                    // ── Permission panel ──────────────────────────────────────
                    Text(
                        "Permissions & Isolation",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    // Fixed hardware blocks (always enforced when frozen)
                    listOf(
                        Icons.Filled.WifiOff to "Internet",
                        Icons.Filled.NoPhotography to "Camera",
                        Icons.Filled.MicOff to "Microphone",
                        Icons.Filled.LocationOff to "Location",
                        Icons.Filled.PersonOff to "Contacts"
                    ).forEach { (icon, label) ->
                        val isGranted = app.grantedDangerousPermissions
                            .any { it.lowercase().contains(label.lowercase().take(4)) }
                        PermissionRow(icon = icon, label = label, isBlocked = !isGranted || app.isFrozen)
                    }

                    Spacer(Modifier.height(12.dp))

                    // Remove button
                    OutlinedButton(
                        onClick = { showRemoveDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DangerRed.copy(0.5f))
                    ) {
                        Icon(Icons.Filled.DeleteForever, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Remove from Shelter")
                    }
                }
            }
        }
    }
}

// ── Reusable sub-composables ──────────────────────────────────────────────────

@Composable
fun AppIconBadge(label: String, isFrozen: Boolean) {
    val bg = if (isFrozen) FrozenBlue.copy(0.2f) else ShelterBlue.copy(0.2f)
    val fg = if (isFrozen) FrozenBlue else ShelterBlue
    Surface(
        modifier = Modifier.size(52.dp),
        shape = RoundedCornerShape(14.dp),
        color = bg
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = fg
            )
        }
    }
}

@Composable
fun StatusBadge(frozen: Boolean) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (frozen) FrozenBlue.copy(0.18f) else LiveGreen.copy(0.18f)
    ) {
        Text(
            text = if (frozen) "❄ FROZEN" else "▶ ACTIVE",
            style = MaterialTheme.typography.labelSmall,
            color = if (frozen) FrozenBlue else LiveGreen,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun PermissionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, isBlocked: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null,
            tint = if (isBlocked) LiveGreen else DangerRed,
            modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = if (isBlocked) LiveGreen.copy(0.12f) else DangerRed.copy(0.12f)
        ) {
            Text(
                if (isBlocked) "BLOCKED" else "ALLOWED",
                style = MaterialTheme.typography.labelSmall,
                color = if (isBlocked) LiveGreen else DangerRed,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
fun EmptyShelterHint(isSystemTab: Boolean) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                if (isSystemTab) Icons.Filled.PhoneAndroid else Icons.Filled.Lock,
                null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.outline
            )
            Text(
                if (isSystemTab) "No system apps enabled" else "No apps in shelter yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.outline
            )
            Text(
                if (isSystemTab) "Tap to enable system apps like YouTube or Maps in isolation"
                else "Go to Apps tab to clone apps into the shelter",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
