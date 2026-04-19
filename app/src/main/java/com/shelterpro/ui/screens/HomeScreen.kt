package com.shelterpro.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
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
                text = "ShelterPro",
                style = MaterialTheme.typography.displayMedium,
                color = ShelterBlue,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "App Isolation  ·  Privacy Control",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when (state.phase) {
            Phase.LOADING -> {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ShelterBlue)
                }
            }

            Phase.NEEDS_SETUP -> SetupCard(onSetup = { vm.setupWorkProfile() })

            Phase.READY -> {
                // Big toggle button
                WorkProfileToggle(
                    isEnabled = state.isWorkProfileEnabled,
                    onToggle = { vm.toggleWorkProfile() }
                )

                // Stat row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatChip(Modifier.weight(1f), Icons.Filled.Lock, ShelterBlue,
                        "${state.shelterApps.size}", "Sheltered")
                    StatChip(Modifier.weight(1f), Icons.Filled.AcUnit, FrozenBlue,
                        "${state.shelterApps.count { it.isFrozen }}", "Frozen")
                    StatChip(Modifier.weight(1f), Icons.Filled.PlayCircle, LiveGreen,
                        "${state.shelterApps.count { !it.isFrozen }}", "Active")
                }

                // Quick actions
                QuickActionsCard(
                    onFreezeAll = { vm.freezeAll() },
                    onThawAll = { vm.unfreezeAll() },
                    onRefresh = { vm.refreshAll() }
                )

                // Privacy facts
                PrivacyInfoCard()
            }

            Phase.ERROR -> {
                ErrorCard(
                    message = state.errorMessage ?: "Unknown error",
                    onRetry = { vm.initialize() }
                )
            }
        }
    }
}

// ── Work profile toggle ───────────────────────────────────────────────────────

@Composable
fun WorkProfileToggle(isEnabled: Boolean, onToggle: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(
        initialValue = 1f, targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "scale"
    )

    val activeColor = if (isEnabled) LiveGreen else FrozenBlue
    val bgGradient = if (isEnabled)
        Brush.radialGradient(listOf(LiveGreen.copy(0.15f), Color.Transparent))
    else
        Brush.radialGradient(listOf(FrozenBlue.copy(0.15f), Color.Transparent))

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgGradient)
                .padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Pulsing icon circle
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .scale(if (isEnabled) scale else 1f)
                        .clip(CircleShape)
                        .background(activeColor.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isEnabled) Icons.Filled.LockOpen else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = activeColor,
                        modifier = Modifier.size(46.dp)
                    )
                }

                Text(
                    text = if (isEnabled) "SHELTER ACTIVE" else "SHELTER FROZEN",
                    style = MaterialTheme.typography.titleLarge,
                    color = activeColor,
                    letterSpacing = 2.sp
                )

                Text(
                    text = if (isEnabled)
                        "Work profile is running.\nSheltered apps can use internet & hardware."
                    else
                        "Work profile is paused.\nAll sheltered apps are completely isolated — no internet, no hardware, no background activity.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = onToggle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isEnabled) DangerRed else LiveGreen,
                        contentColor = Color.White
                    ),
                    elevation = ButtonDefaults.buttonElevation(6.dp)
                ) {
                    Icon(
                        imageVector = if (isEnabled) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (isEnabled) "Freeze Work Profile" else "Resume Work Profile",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

// ── Stat chip ─────────────────────────────────────────────────────────────────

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
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))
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

// ── Quick actions card ────────────────────────────────────────────────────────

@Composable
fun QuickActionsCard(onFreezeAll: () -> Unit, onThawAll: () -> Unit, onRefresh: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Quick Actions", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onFreezeAll,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = FrozenBlue)
                ) {
                    Icon(Icons.Filled.AcUnit, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Freeze All")
                }
                Button(
                    onClick = onThawAll,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LiveGreen, contentColor = Color(0xFF003300))
                ) {
                    Icon(Icons.Filled.WbSunny, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Thaw All")
                }
            }
            TextButton(
                onClick = onRefresh,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Refresh App List")
            }
        }
    }
}

// ── Setup card ────────────────────────────────────────────────────────────────

@Composable
fun SetupCard(onSetup: () -> Unit) {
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
                Icon(Icons.Filled.Security, null,
                    tint = ShelterBlue, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(12.dp))
                Text("Set Up Work Profile", style = MaterialTheme.typography.titleLarge)
            }

            Text(
                "ShelterPro uses Android's built-in Work Profile (the same technology as Samsung Secure Folder) to create a completely isolated space for apps.\n\n" +
                "Apps inside the shelter:\n" +
                "  • Cannot see your contacts, photos, or messages\n" +
                "  • Cannot access camera, mic, or location (when blocked)\n" +
                "  • Are fully paused when frozen — no internet, no background activity\n" +
                "  • Can be instantly resumed without reinstalling",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onSetup,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ShelterBlue)
            ) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Begin Setup", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

// ── Error card ────────────────────────────────────────────────────────────────

@Composable
fun ErrorCard(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DangerRed.copy(0.1f))
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Error, null, tint = DangerRed)
                Spacer(Modifier.width(8.dp))
                Text("Connection Error", style = MaterialTheme.typography.titleMedium, color = DangerRed)
            }
            Text(message, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = onRetry,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed)
            ) {
                Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Retry")
            }
        }
    }
}

// ── Privacy info ──────────────────────────────────────────────────────────────

@Composable
fun PrivacyInfoCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ShelterBlue.copy(0.07f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PrivacyTip, null,
                    tint = ShelterBlue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("How ShelterPro Protects You", style = MaterialTheme.typography.titleMedium)
            }
            listOf(
                Icons.Filled.WifiOff to "Network isolation via Android VPN when frozen",
                Icons.Filled.LockPerson to "App data is sandboxed from your personal profile",
                Icons.Filled.NoPhotography to "Camera, mic & location can be permanently blocked",
                Icons.Filled.PhoneAndroid to "Even system apps can be isolated in the work profile"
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
