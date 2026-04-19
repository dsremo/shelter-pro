package com.shelterpro.ui.screens

import android.content.Intent
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shelterpro.service.NetworkVpnService
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val context = LocalContext.current

    // Observe prefs from DataStore
    val autoFreeze by vm.prefs.autoFreezeOnLock.collectAsState(initial = true)
    val blockNet   by vm.prefs.blockInternet.collectAsState(initial = true)
    val blockCam   by vm.prefs.blockCamera.collectAsState(initial = true)
    val blockMic   by vm.prefs.blockMicrophone.collectAsState(initial = true)
    val blockLoc   by vm.prefs.blockLocation.collectAsState(initial = true)
    val blockCon   by vm.prefs.blockContacts.collectAsState(initial = true)

    var vpnActive by remember { mutableStateOf(false) }
    var showRemoveDialog by remember { mutableStateOf(false) }

    val vpnPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            NetworkVpnService.start(context)
            vpnActive = true
        }
    }

    if (showRemoveDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveDialog = false },
            icon = { Icon(Icons.Filled.WarningAmber, null, tint = DangerRed) },
            title = { Text("Remove Work Profile?") },
            text = {
                Text(
                    "This will permanently delete the work profile and ALL apps and data inside it. " +
                    "Your personal profile is not affected, but this action cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    onClick = { showRemoveDialog = false /* TODO: DPM.wipeData */ },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) { Text("DELETE PERMANENTLY") }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveDialog = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        TopAppBar(
            title = { Text("Settings", fontWeight = FontWeight.Bold) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            // ── Auto-behaviour ────────────────────────────────────────────────
            SettingsSection(title = "Automation", icon = Icons.Filled.AutoMode) {
                SettingRow(
                    icon = Icons.Filled.ScreenLockPortrait,
                    title = "Auto-freeze on screen lock",
                    subtitle = "All sheltered apps freeze the moment your screen locks",
                    checked = autoFreeze,
                    onChecked = { vm.setAutoFreeze(it) }
                )
            }

            // ── Network isolation ─────────────────────────────────────────────
            SettingsSection(title = "Network Isolation", icon = Icons.Filled.WifiOff) {
                SettingRow(
                    icon = Icons.Filled.WifiOff,
                    title = "Block internet (VPN)",
                    subtitle = "Run a local VPN to drop all traffic from the work profile",
                    checked = vpnActive,
                    onChecked = { enable ->
                        if (enable) {
                            val vpnIntent = VpnService.prepare(context)
                            if (vpnIntent != null) {
                                vpnPermLauncher.launch(vpnIntent)
                            } else {
                                NetworkVpnService.start(context)
                                vpnActive = true
                            }
                        } else {
                            NetworkVpnService.stop(context)
                            vpnActive = false
                        }
                    }
                )
            }

            // ── Permission policy ─────────────────────────────────────────────
            SettingsSection(title = "Default Permission Policy", icon = Icons.Filled.Policy) {
                Text(
                    "These permissions are auto-denied for ALL apps you add to the shelter:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                SettingRow(
                    icon = Icons.Filled.NoPhotography,
                    title = "Block Camera",
                    subtitle = "No sheltered app can access any camera",
                    checked = blockCam,
                    onChecked = { vm.setBlockCamera(it) }
                )
                SettingRow(
                    icon = Icons.Filled.MicOff,
                    title = "Block Microphone",
                    subtitle = "No audio recording from sheltered apps",
                    checked = blockMic,
                    onChecked = { vm.setBlockMicrophone(it) }
                )
                SettingRow(
                    icon = Icons.Filled.LocationOff,
                    title = "Block Location",
                    subtitle = "No GPS or network-based location access",
                    checked = blockLoc,
                    onChecked = { vm.setBlockLocation(it) }
                )
                SettingRow(
                    icon = Icons.Filled.PersonOff,
                    title = "Block Contacts",
                    subtitle = "Sheltered apps cannot read your contact list",
                    checked = blockCon,
                    onChecked = { vm.setBlockContacts(it) }
                )
            }

            // ── About ─────────────────────────────────────────────────────────
            SettingsSection(title = "About", icon = Icons.Filled.Info) {
                AboutRow("Version", "1.0.0")
                AboutRow("Isolation method", "Android Work Profile (Managed Profile)")
                AboutRow("Compatible Android", "8.0 (API 26) and above")
                AboutRow("Open source", "github.com/ashutosh/ShelterPro")
            }

            // ── Danger zone ───────────────────────────────────────────────────
            SettingsSection(title = "Danger Zone", icon = Icons.Filled.Warning) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = DangerRed.copy(0.08f)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DangerRed.copy(0.3f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Remove Work Profile", style = MaterialTheme.typography.titleMedium, color = DangerRed)
                        Text(
                            "Permanently deletes the work profile and all apps/data inside it. Cannot be undone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { showRemoveDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed),
                            border = androidx.compose.foundation.BorderStroke(1.dp, DangerRed)
                        ) {
                            Icon(Icons.Filled.DeleteForever, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remove Work Profile")
                        }
                    }
                }
            }

            Spacer(Modifier.height(80.dp))
        }
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────

@Composable
fun SettingsSection(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, null, tint = ShelterBlue, modifier = Modifier.size(18.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = ShelterBlue)
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) { content() }
        }
    }
}

@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = ShelterBlue, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ShelterBlue,
                checkedTrackColor = ShelterBlue.copy(0.3f)
            )
        )
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(0.2f),
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

@Composable
fun AboutRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

