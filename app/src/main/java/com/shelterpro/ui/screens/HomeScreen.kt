package com.shelterpro.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.MainViewModel
import com.shelterpro.viewmodel.Phase

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onNavigateToApps: () -> Unit = {},
    onNavigateToFrozen: () -> Unit = {},
) {
    val state by vm.state.collectAsState()
    var confirmAction by remember { mutableStateOf<BulkAction?>(null) }

    confirmAction?.let { action ->
        var typed by remember(action) { mutableStateOf("") }
        val match = typed.equals(action.typedConfirmation, ignoreCase = true)
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            icon = { Icon(action.icon, null, tint = action.color) },
            title = { Text(action.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(action.body)
                    Text(
                        "Type ${action.typedConfirmation} to confirm:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        placeholder = { Text(action.typedConfirmation) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { confirmAction = null; action.run(vm) },
                    enabled = match,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = action.color,
                        contentColor = Color(0xFF002000)
                    )
                ) { Text(action.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Header ────────────────────────────────────────────────────────────
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "ShelterPro",
                style = MaterialTheme.typography.displayMedium,
                color = ShelterBlue,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                "Freeze apps in-place  ·  Zero leaks",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when (state.phase) {
            Phase.LOADING -> {
                Box(
                    Modifier.fillMaxWidth().height(220.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator(color = ShelterBlue) }
            }

            Phase.NEEDS_ADB_TCP -> AdbSetupCard(onRefresh = { vm.initialize() })

            Phase.READY -> {
                // ── Stats row ─────────────────────────────────────────────────
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatChip(
                        Modifier.weight(1f), Icons.Filled.Apps, ShelterBlue,
                        "${state.activeApps.size}", "Active",
                        onClick = onNavigateToApps,
                    )
                    StatChip(
                        Modifier.weight(1f), Icons.Filled.AcUnit, FrozenBlue,
                        "${state.shelterApps.size}", "Frozen",
                        onClick = onNavigateToFrozen,
                    )
                    StatChip(
                        Modifier.weight(1f), Icons.Filled.PhoneAndroid, WarningAmber,
                        "${state.shelterApps.count { it.isSystem }}", "Sys frozen",
                        onClick = onNavigateToFrozen,
                    )
                }

                // ── Master freeze card ────────────────────────────────────────
                MasterFreezeCard(
                    frozenCount = state.shelterApps.size,
                    totalCount = state.activeApps.size + state.shelterApps.size,
                    onFreezeAll = { confirmAction = BulkAction.FreezeAll },
                    onFreezeUserApps = { confirmAction = BulkAction.FreezeUser },
                    onFreezeSystemApps = { confirmAction = BulkAction.FreezeSystem },
                    onThawAll = {
                        if (state.shelterApps.isNotEmpty()) confirmAction = BulkAction.ThawAll
                    },
                    onRefresh = { vm.refreshAll() }
                )

                // ── What happens when frozen ──────────────────────────────────
                HowItWorksCard()
            }
        }
    }
}

// ── Master freeze / thaw card ─────────────────────────────────────────────────

@Composable
fun MasterFreezeCard(
    frozenCount: Int,
    totalCount: Int,
    onFreezeAll: () -> Unit,
    onFreezeUserApps: () -> Unit,
    onFreezeSystemApps: () -> Unit,
    onThawAll: () -> Unit,
    onRefresh: () -> Unit
) {
    val allFrozen = frozenCount > 0 && frozenCount == totalCount
    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(
        initialValue = 1f, targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "s"
    )

    val iconColor = if (allFrozen) FrozenBlue else if (frozenCount > 0) WarningAmber else LiveGreen
    val icon = if (allFrozen) Icons.Filled.AcUnit
               else if (frozenCount > 0) Icons.Filled.Pause
               else Icons.Filled.PlayCircleFilled

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.radialGradient(listOf(iconColor.copy(0.12f), Color.Transparent))
                )
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .scale(if (frozenCount > 0) scale else 1f)
                    .clip(CircleShape)
                    .background(iconColor.copy(0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = iconColor, modifier = Modifier.size(44.dp))
            }

            Text(
                text = when {
                    frozenCount == 0 -> "All Apps Active"
                    frozenCount == totalCount -> "All Apps Frozen"
                    else -> "$frozenCount of $totalCount Apps Frozen"
                },
                style = MaterialTheme.typography.titleLarge,
                color = iconColor
            )

            Text(
                text = when {
                    frozenCount == 0 ->
                        "Tap below to freeze apps into the shelter.\nFrozen apps have zero internet, zero permissions, zero background activity."
                    frozenCount == totalCount ->
                        "All sheltered apps are dead.\nNo internet, no hardware, no background activity.\nTap Resume to instantly bring any app back."
                    else ->
                        "$frozenCount app${if (frozenCount > 1) "s are" else " is"} frozen in the shelter.\nTap an app in the Shelter tab to thaw it individually."
                },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // ── Two targeted freeze buttons ───────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onFreezeSystemApps,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningAmber),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, WarningAmber.copy(0.6f))
                ) {
                    Icon(Icons.Filled.PhoneAndroid, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Freeze System", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onFreezeUserApps,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ShelterBlue),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, ShelterBlue.copy(0.6f))
                ) {
                    Icon(Icons.Filled.Apps, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Freeze My Apps", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }

            // ── Combined Freeze All + Thaw All ────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onFreezeAll,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = frozenCount < totalCount,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FrozenBlue,
                        contentColor = Color(0xFF001830)
                    )
                ) {
                    Icon(Icons.Filled.AcUnit, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Freeze All", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onThawAll,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = frozenCount > 0,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveGreen),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, LiveGreen.copy(0.6f))
                ) {
                    Icon(Icons.Filled.WbSunny, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Thaw All", fontWeight = FontWeight.Bold)
                }
            }

            TextButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Refresh", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ── ADB TCP setup card ────────────────────────────────────────────────────────

@Composable
fun AdbSetupCard(onRefresh: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val adbCommand = "adb tcpip 5555"
    var copied by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(6.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Usb, null,
                    tint = ShelterBlue, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Enable ADB over TCP", style = MaterialTheme.typography.titleLarge)
                    Text("One-time per reboot", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Text(
                "ShelterPro uses ADB shell to freeze apps in-place on this device. " +
                "Connect via USB once, run the command below, then tap Refresh.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Steps:", fontWeight = FontWeight.SemiBold)
            listOf(
                "Connect phone to PC via USB",
                "Open terminal / Command Prompt on PC",
                "Run the command below in the terminal",
                "Come back here and tap Refresh"
            ).forEachIndexed { i, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = CircleShape, color = ShelterBlue, modifier = Modifier.size(22.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontSize = 11.sp, color = Color.White,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(step, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.align(Alignment.CenterVertically))
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = Surface900)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Terminal command",
                        style = MaterialTheme.typography.labelSmall, color = OnSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(adbCommand, fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp, color = FrozenBlue)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { clipboard.setText(AnnotatedString(adbCommand)); copied = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ShelterBlue)
                ) {
                    Icon(if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (copied) "Copied!" else "Copy")
                }
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh")
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = WarningAmber.copy(0.1f)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Info, null, tint = WarningAmber,
                        modifier = Modifier.size(16.dp))
                    Text(
                        "First time: phone shows \"Allow USB debugging?\" — check \"Always allow from this computer\" then tap Allow. Without that checkbox it will ask every time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber
                    )
                }
            }
        }
    }
}

// ── How it works card ─────────────────────────────────────────────────────────

@Composable
fun HowItWorksCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ShelterBlue.copy(0.07f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PrivacyTip, null,
                    tint = ShelterBlue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("When an app is Frozen", style = MaterialTheme.typography.titleMedium)
            }

            listOf(
                Icons.Filled.WifiOff to "Zero internet — no data sent or received",
                Icons.Filled.NoPhotography to "Camera, mic, location, contacts: force-denied",
                Icons.Filled.BatteryFull to "Zero battery drain — all processes killed",
                Icons.Filled.Apps to "Removed from launcher — invisible to other apps",
                Icons.Filled.PlayArrow to "Instant thaw — back to normal in under a second",
                Icons.Filled.Storage to "App data preserved — no reinstall ever needed"
            ).forEach { (icon, text) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(icon, null, tint = ShelterBlue, modifier = Modifier.size(14.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ── Shared composables ────────────────────────────────────────────────────────

// ── Bulk-action confirmation types ────────────────────────────────────────────

private sealed class BulkAction(
    val icon: ImageVector,
    val color: Color,
    val title: String,
    val body: String,
    val confirm: String,
    val typedConfirmation: String,
    val run: (MainViewModel) -> Unit
) {
    object FreezeAll : BulkAction(
        Icons.Filled.AcUnit, FrozenBlue,
        "Freeze everything?",
        "Every user app + shelterable system app will be frozen. Your essential apps (Phone, " +
            "Settings, Gmail, Chrome, Maps, Contacts, Calendar, Calculator, Clock, Recorder) are " +
            "skipped. Thaw anything from the Frozen tab.",
        "Freeze All", "FREEZE",
        { it.shelterAll() }
    )
    object FreezeUser : BulkAction(
        Icons.Filled.Apps, ShelterBlue,
        "Freeze all user apps?",
        "Every app you installed yourself will be frozen. Essential daily apps are skipped. " +
            "Thaw anything from the Frozen tab.",
        "Freeze User Apps", "FREEZE",
        { it.shelterAllUserApps() }
    )
    object FreezeSystem : BulkAction(
        Icons.Filled.PhoneAndroid, WarningAmber,
        "Freeze all system apps?",
        "Non-essential firmware apps will be frozen. Core OS components and your essentials " +
            "are always skipped. Thaw anything from the Frozen tab.",
        "Freeze System", "FREEZE",
        { it.shelterAllSystemApps() }
    )
    object ThawAll : BulkAction(
        Icons.Filled.WbSunny, LiveGreen,
        "Thaw everything?",
        "Every frozen app will be re-enabled and visible in your launcher. " +
            "You'll need to re-freeze them manually.",
        "Thaw All", "THAW",
        { it.unshelterAll() }
    )
}

@Composable
fun StatChip(
    modifier: Modifier,
    icon: ImageVector,
    color: Color,
    value: String,
    label: String,
    onClick: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        ),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(0.12f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Text(value, style = MaterialTheme.typography.headlineMedium,
                color = color, fontWeight = FontWeight.ExtraBold)
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
