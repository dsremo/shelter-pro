package com.shelterpro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelterpro.model.DebloatCategory
import com.shelterpro.model.DebloatEntry
import com.shelterpro.model.DebloatStatus
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.DebloatState
import com.shelterpro.viewmodel.MainViewModel

private val TrackerRed   = Color(0xFFFF1744)
private val MotoAmber    = Color(0xFFFF6D00)
private val CarrierPurple = Color(0xFF9C27B0)
private val GoogleBlue   = Color(0xFF2979FF)

private fun DebloatCategory.color(): Color = when (this) {
    DebloatCategory.TRACKER  -> TrackerRed
    DebloatCategory.MOTOROLA -> MotoAmber
    DebloatCategory.CARRIER  -> CarrierPurple
    DebloatCategory.GOOGLE   -> GoogleBlue
}

private fun DebloatCategory.icon(): ImageVector = when (this) {
    DebloatCategory.TRACKER  -> Icons.Filled.TrackChanges
    DebloatCategory.MOTOROLA -> Icons.Filled.PhoneAndroid
    DebloatCategory.CARRIER  -> Icons.Filled.SignalCellularAlt
    DebloatCategory.GOOGLE   -> Icons.Filled.Search
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebloatScreen(vm: MainViewModel) {
    val state by vm.debloatState.collectAsState()
    var selectedCategory by remember { mutableStateOf<DebloatCategory?>(null) }
    var showConfirmRemoveAll by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.loadDebloatList() }

    var selectedStatus by remember { mutableStateOf<DebloatStatus?>(null) }

    val filtered = remember(state.entries, selectedCategory, selectedStatus) {
        state.entries.filter { entry ->
            (selectedCategory == null || entry.category == selectedCategory) &&
            (selectedStatus == null || entry.status == selectedStatus)
        }
    }
    val categoryInstalledCounts = remember(state.entries) {
        state.entries.groupBy { it.category }
            .mapValues { (_, entries) -> entries.count { it.status == DebloatStatus.INSTALLED } }
    }
    val installedCount = categoryInstalledCounts.values.sum()
    val removedCount = remember(state.entries) { state.entries.count { it.status == DebloatStatus.REMOVED } }
    val notPresentCount = remember(state.entries) { state.entries.count { it.status == DebloatStatus.NOT_ON_DEVICE } }

    if (showConfirmRemoveAll) {
        AlertDialog(
            onDismissRequest = { showConfirmRemoveAll = false },
            icon = { Icon(Icons.Filled.DeleteSweep, null, tint = TrackerRed) },
            title = { Text("Remove All Bloatware?") },
            text = {
                Text(
                    "This will remove all $installedCount installed packages from the list. " +
                    "APKs stay in firmware — you can restore any package individually if needed."
                )
            },
            confirmButton = {
                Button(
                    onClick = { showConfirmRemoveAll = false; vm.removeAllDebloat() },
                    colors = ButtonDefaults.buttonColors(containerColor = TrackerRed)
                ) { Text("Remove All") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmRemoveAll = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = { Text("Debloater", fontWeight = FontWeight.Bold) },
            actions = {
                if (installedCount > 0) {
                    IconButton(onClick = { showConfirmRemoveAll = true }) {
                        Icon(Icons.Filled.DeleteSweep, "Remove all", tint = TrackerRed)
                    }
                }
                IconButton(onClick = { vm.loadDebloatList() }) {
                    Icon(Icons.Filled.Refresh, "Refresh")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        // ── Stats row (tap to filter by status) ───────────────────────────────
        if (!state.isLoading && state.entries.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DebloatStatChip(
                    modifier = Modifier.weight(1f),
                    value = installedCount.toString(),
                    label = "Still installed",
                    color = TrackerRed,
                    selected = selectedStatus == DebloatStatus.INSTALLED,
                    onClick = {
                        selectedStatus = if (selectedStatus == DebloatStatus.INSTALLED) null
                                        else DebloatStatus.INSTALLED
                    }
                )
                DebloatStatChip(
                    modifier = Modifier.weight(1f),
                    value = removedCount.toString(),
                    label = "Removed",
                    color = LiveGreen,
                    selected = selectedStatus == DebloatStatus.REMOVED,
                    onClick = {
                        selectedStatus = if (selectedStatus == DebloatStatus.REMOVED) null
                                        else DebloatStatus.REMOVED
                    }
                )
                DebloatStatChip(
                    modifier = Modifier.weight(1f),
                    value = notPresentCount.toString(),
                    label = "Not in firmware",
                    color = MaterialTheme.colorScheme.outline,
                    selected = selectedStatus == DebloatStatus.NOT_ON_DEVICE,
                    onClick = {
                        selectedStatus = if (selectedStatus == DebloatStatus.NOT_ON_DEVICE) null
                                        else DebloatStatus.NOT_ON_DEVICE
                    }
                )
            }
        }

        // ── Category filter chips ─────────────────────────────────────────────
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All") },
                    leadingIcon = {
                        if (selectedCategory == null)
                            Icon(Icons.Filled.Check, null, modifier = Modifier.size(16.dp))
                    }
                )
            }
            items(DebloatCategory.entries) { cat ->
                val count = categoryInstalledCounts[cat] ?: 0
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                    label = {
                        Text(
                            if (count > 0) "${cat.displayName} ($count)" else cat.displayName,
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        if (selectedCategory == cat) {
                            Icon(Icons.Filled.Check, null, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(cat.icon(), null,
                                modifier = Modifier.size(16.dp),
                                tint = cat.color())
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = cat.color().copy(alpha = 0.15f),
                        selectedLabelColor = cat.color(),
                        selectedLeadingIconColor = cat.color()
                    )
                )
            }
        }

        // ── Body ──────────────────────────────────────────────────────────────
        when {
            state.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = ShelterBlue)
                        Text("Scanning packages…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            filtered.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircle, null,
                            modifier = Modifier.size(64.dp),
                            tint = LiveGreen.copy(alpha = 0.4f))
                        Text("Nothing to show", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.outline)
                    }
                }
            }

            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.packageName }) { entry ->
                        DebloatRow(
                            entry = entry,
                            onRemove   = { vm.removeDebloatPackage(entry.packageName) },
                            onRestore  = { vm.reinstallDebloatPackage(entry.packageName) }
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }
}

@Composable
private fun DebloatRow(
    entry: DebloatEntry,
    onRemove: () -> Unit,
    onRestore: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            icon = { Icon(Icons.Filled.Delete, null, tint = TrackerRed) },
            title = { Text("Remove \"${entry.displayName}\"?") },
            text = {
                Text(
                    "The APK stays in firmware. You can restore it later with the Restore button " +
                    "if you ever need it back."
                )
            },
            confirmButton = {
                Button(
                    onClick = { showConfirm = false; onRemove() },
                    colors = ButtonDefaults.buttonColors(containerColor = TrackerRed)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = when (entry.status) {
                DebloatStatus.INSTALLED     -> entry.category.color().copy(alpha = 0.06f)
                DebloatStatus.REMOVED       -> LiveGreen.copy(alpha = 0.05f)
                DebloatStatus.NOT_ON_DEVICE -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Category badge
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = entry.category.color().copy(alpha = if (entry.status == DebloatStatus.NOT_ON_DEVICE) 0.07f else 0.15f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            entry.category.icon(), null,
                            modifier = Modifier.size(20.dp),
                            tint = entry.category.color().let {
                                if (entry.status == DebloatStatus.NOT_ON_DEVICE) it.copy(alpha = 0.4f) else it
                            }
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            entry.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                            color = if (entry.status == DebloatStatus.NOT_ON_DEVICE)
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.onSurface
                        )
                        StatusChip(entry.status)
                    }
                    Text(
                        entry.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                            alpha = if (entry.status == DebloatStatus.NOT_ON_DEVICE) 0.4f else 0.7f
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 10.sp
                    )
                }

                // Action button
                when (entry.status) {
                    DebloatStatus.INSTALLED -> {
                        FilledTonalIconButton(
                            onClick = { showConfirm = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = TrackerRed.copy(alpha = 0.15f),
                                contentColor = TrackerRed
                            )
                        ) {
                            Icon(Icons.Filled.Delete, "Remove", modifier = Modifier.size(18.dp))
                        }
                    }
                    DebloatStatus.REMOVED -> {
                        OutlinedIconButton(
                            onClick = onRestore,
                            border = androidx.compose.foundation.BorderStroke(1.dp, LiveGreen.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Filled.Restore, "Restore",
                                modifier = Modifier.size(18.dp),
                                tint = LiveGreen)
                        }
                    }
                    DebloatStatus.NOT_ON_DEVICE -> {
                        Icon(Icons.Filled.CheckCircle, null,
                            modifier = Modifier.size(32.dp).padding(4.dp),
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    }
                }
            }

            // Expandable reason
            if (entry.status != DebloatStatus.NOT_ON_DEVICE) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.padding(start = 52.dp, top = 0.dp),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        if (expanded) "Hide details" else "Why remove?",
                        style = MaterialTheme.typography.labelSmall,
                        color = entry.category.color().copy(alpha = 0.8f)
                    )
                    Icon(
                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        null,
                        modifier = Modifier.size(14.dp),
                        tint = entry.category.color().copy(alpha = 0.8f)
                    )
                }

                if (expanded) {
                    Text(
                        entry.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 52.dp, end = 4.dp, bottom = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusChip(status: DebloatStatus) {
    val (label, color) = when (status) {
        DebloatStatus.INSTALLED     -> "Installed"   to TrackerRed
        DebloatStatus.REMOVED       -> "Removed"     to LiveGreen
        DebloatStatus.NOT_ON_DEVICE -> "Not present" to MaterialTheme.colorScheme.outline
    }
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.12f)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
            fontSize = 9.sp
        )
    }
}

@Composable
private fun DebloatStatChip(
    modifier: Modifier,
    value: String,
    label: String,
    color: Color,
    selected: Boolean = false,
    onClick: () -> Unit = {}
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) color.copy(alpha = 0.22f) else color.copy(alpha = 0.10f)
        ),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, color.copy(alpha = 0.6f)) else null,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge,
                color = color, fontWeight = FontWeight.ExtraBold)
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
