package com.shelterpro.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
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
fun HomeScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()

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

            Phase.NEEDS_DEVICE_OWNER -> DeviceOwnerSetupCard()

            Phase.READY -> {
                // ── Stats row ─────────────────────────────────────────────────
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatChip(
                        Modifier.weight(1f), Icons.Filled.Apps, ShelterBlue,
                        "${state.activeApps.size}", "Live"
                    )
                    StatChip(
                        Modifier.weight(1f), Icons.Filled.AcUnit, FrozenBlue,
                        "${state.shelterApps.size}", "Frozen"
                    )
                    StatChip(
                        Modifier.weight(1f), Icons.Filled.PhoneAndroid, WarningAmber,
                        "${state.systemApps.count { it.isFrozen }}", "Sys frozen"
                    )
                }

                // ── Master freeze card ────────────────────────────────────────
                MasterFreezeCard(
                    frozenCount = state.shelterApps.size,
                    totalCount = state.activeApps.size + state.shelterApps.size,
                    onFreezeAll = { vm.shelterAll() },
                    onThawAll = { vm.unshelterAll() },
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onFreezeAll,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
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

// ── Device Owner setup card ───────────────────────────────────────────────────

@Composable
fun DeviceOwnerSetupCard() {
    val clipboard = LocalClipboardManager.current
    val adbCommand = "adb shell dpm set-device-owner com.shelterpro/.admin.ShelterDeviceAdminReceiver"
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
                Icon(Icons.Filled.AdminPanelSettings, null,
                    tint = ShelterBlue, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(12.dp))
                Text("One-Time Setup Required", style = MaterialTheme.typography.titleLarge)
            }

            Text(
                "ShelterPro freezes apps using Android's Device Owner API — " +
                "the same mechanism used by enterprise MDM systems. " +
                "This requires a one-time ADB command (no root needed).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Steps:", fontWeight = FontWeight.SemiBold)
            listOf(
                "Enable USB debugging on your phone (Settings → Developer options)",
                "Connect to PC via USB or use wireless ADB",
                "Run the command below in a terminal",
                "Open ShelterPro — it will detect Device Owner automatically"
            ).forEachIndexed { i, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = ShelterBlue,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontSize = 11.sp, color = Color.White,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(step, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.align(Alignment.CenterVertically))
                }
            }

            // ADB command box
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = Surface900)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("ADB Command",
                        style = MaterialTheme.typography.labelSmall,
                        color = OnSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        adbCommand,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = FrozenBlue,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                }
            }

            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(adbCommand))
                    copied = true
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ShelterBlue)
            ) {
                Icon(
                    if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                    null, modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (copied) "Copied!" else "Copy Command")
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

@Composable
fun StatChip(
    modifier: Modifier,
    icon: ImageVector,
    color: Color,
    value: String,
    label: String
) {
    Card(
        modifier = modifier,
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
