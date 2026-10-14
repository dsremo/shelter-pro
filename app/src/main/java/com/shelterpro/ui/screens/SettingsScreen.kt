package com.shelterpro.ui.screens

import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.sp
import com.shelterpro.model.AppInfo
import com.shelterpro.service.NetworkVpnService
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val context = LocalContext.current

    // Observe prefs from DataStore
    val autoFreeze by vm.prefs.autoFreezeOnLock.collectAsState(initial = false)
    val blockNet   by vm.prefs.blockInternet.collectAsState(initial = false)
    val blockCam   by vm.prefs.blockCamera.collectAsState(initial = true)
    val blockMic   by vm.prefs.blockMicrophone.collectAsState(initial = true)
    val blockLoc   by vm.prefs.blockLocation.collectAsState(initial = true)
    val blockCon   by vm.prefs.blockContacts.collectAsState(initial = true)
    val exceptions by vm.prefs.autoFreezeExceptions.collectAsState(initial = emptySet())
    val thawOnUnlock by vm.prefs.thawOnScreenOn.collectAsState(initial = false)
    val freezeDelaySec by vm.prefs.autoFreezeDelaySec.collectAsState(initial = 30)
    val exemptCurrent by vm.prefs.exemptCurrentAppOnLock.collectAsState(initial = true)
    val appLockEnabled by vm.prefs.appLockEnabled.collectAsState(initial = false)
    val protectRecommended by vm.prefs.protectRecommendedApps.collectAsState(initial = false)
    val torEnabled by vm.prefs.torRoutingEnabled.collectAsState(initial = false)
    val showSystemApps by vm.prefs.showSystemAppsInList.collectAsState(initial = false)
    var showExceptionPicker by remember { mutableStateOf(false) }
    var showDelayPicker by remember { mutableStateOf(false) }

    if (showDelayPicker) {
        FreezeDelayDialog(
            current = freezeDelaySec,
            onDismiss = { showDelayPicker = false },
            onPick = { vm.setAutoFreezeDelaySec(it); showDelayPicker = false },
        )
    }

    if (showExceptionPicker) {
        AutoFreezeExceptionsDialog(
            vm = vm,
            current = exceptions,
            onDismiss = { showExceptionPicker = false },
            onSave = { vm.setAutoFreezeExceptions(it); showExceptionPicker = false },
        )
    }

    val vpnPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            NetworkVpnService.start(context)
            vm.setBlockInternet(true)
        } else {
            // User denied the VPN permission — keep the pref in sync so the toggle reflects reality
            vm.setBlockInternet(false)
        }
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

        var settingsSearch by remember { mutableStateOf("") }
        OutlinedTextField(
            value = settingsSearch,
            onValueChange = { settingsSearch = it },
            placeholder = { Text("Search settings…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )

        androidx.compose.runtime.CompositionLocalProvider(LocalSettingsSearchQuery provides settingsSearch) {

        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            // ── Auto-behaviour ────────────────────────────────────────────────
            SettingsSection(title = "Automation", icon = Icons.Filled.AutoMode, keywords = listOf("auto-freeze", "screen lock", "thaw", "exceptions", "delay")) {
                SettingRow(
                    icon = Icons.Filled.ScreenLockPortrait,
                    title = "Auto-freeze on screen lock",
                    subtitle = "When the screen locks, every non-essential app is frozen until you explicitly thaw it",
                    checked = autoFreeze,
                    onChecked = { vm.setAutoFreeze(it) }
                )
                SettingClickRow(
                    icon = Icons.Filled.Shield,
                    title = "Auto-freeze exceptions",
                    subtitle = if (exceptions.isEmpty())
                        "Pick apps that stay active even when the screen locks"
                    else
                        "${exceptions.size} app${if (exceptions.size > 1) "s" else ""} won't be auto-frozen",
                    onClick = { showExceptionPicker = true },
                    enabled = autoFreeze,
                )
                SettingRow(
                    icon = Icons.Filled.LockOpen,
                    title = "Auto-thaw on unlock",
                    subtitle = "When you unlock the phone, thaw only the apps that auto-freeze " +
                        "put in the shelter on the last screen-off. Apps you manually froze stay frozen.",
                    checked = thawOnUnlock,
                    onChecked = { vm.setThawOnScreenOn(it) }
                )
                SettingClickRow(
                    icon = Icons.Filled.Timer,
                    title = "Freeze delay",
                    subtitle = freezeDelayLabel(freezeDelaySec) +
                        " — quick screen wakes within this window cancel the freeze.",
                    onClick = { showDelayPicker = true },
                    enabled = autoFreeze,
                )
                ExemptCurrentAppRow(
                    context = context,
                    enabled = autoFreeze,
                    checked = exemptCurrent,
                    onChecked = { vm.setExemptCurrentAppOnLock(it) },
                )
                SettingRow(
                    icon = Icons.Filled.Star,
                    title = "Auto-protect recommended apps",
                    subtitle = "TTS engines, screen readers, and reader apps (starred in the " +
                        "exceptions list) stay active when the screen locks — handy when " +
                        "you're listening to a book via Text-to-Speech.",
                    checked = protectRecommended,
                    onChecked = { vm.setProtectRecommendedApps(it) }
                )
                SettingRow(
                    icon = Icons.Filled.Apps,
                    title = "Show system apps in list",
                    subtitle = "Off by default — the Apps list only shows apps you installed " +
                        "yourself. Turn on to also include safe-to-freeze system apps " +
                        "(Motorola UX add-ons, carrier overlays, etc). Apps that brick the " +
                        "device when frozen are never shown regardless of this toggle.",
                    checked = showSystemApps,
                    onChecked = { vm.setShowSystemAppsInList(it) }
                )
            }

            // ── Privacy ───────────────────────────────────────────────────────
            SettingsSection(title = "Privacy", icon = Icons.Filled.Fingerprint) {
                SettingRow(
                    icon = Icons.Filled.Fingerprint,
                    title = "Require unlock to open ShelterPro",
                    subtitle = "Fingerprint, face, or device PIN. If none are available on the " +
                        "device, this toggle auto-disables so you can't get locked out.",
                    checked = appLockEnabled,
                    onChecked = { vm.setAppLockEnabled(it) }
                )
            }

            // ── Network isolation ─────────────────────────────────────────────
            SettingsSection(title = "Network Isolation", icon = Icons.Filled.WifiOff) {
                SettingRow(
                    icon = Icons.Filled.WifiOff,
                    title = "Block internet (VPN)",
                    subtitle = "Drop-everything VPN — routes all outbound traffic to a black hole while active",
                    checked = blockNet,
                    onChecked = { enable ->
                        if (enable) {
                            val vpnIntent = VpnService.prepare(context)
                            if (vpnIntent != null) {
                                vpnPermLauncher.launch(vpnIntent)
                            } else {
                                NetworkVpnService.start(context)
                                vm.setBlockInternet(true)
                            }
                        } else {
                            NetworkVpnService.stop(context)
                            vm.setBlockInternet(false)
                        }
                    }
                )
                TorRoutingRow(
                    context = context,
                    checked = torEnabled,
                    onChecked = { vm.setTorRoutingEnabled(it) },
                )
            }

            // ── Permission policy ─────────────────────────────────────────────
            SettingsSection(title = "Default Permission Policy", icon = Icons.Filled.Policy) {
                Text(
                    "These permissions are auto-denied on apps you freeze from now on. Toggling these " +
                    "does not affect apps already in the shelter — re-freeze them to re-apply the policy.",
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

            // ── Uninstall / Exit ──────────────────────────────────────────────
            SettingsSection(title = "Uninstall ShelterPro", icon = Icons.Filled.Lock, keywords = listOf("dsremo", "cloud", "backup", "restore", "sign in", "uninstall")) {
                var allowUninstall by remember {
                    mutableStateOf(vm.shelterManager.isSelfUninstallable)
                }
                SettingRow(
                    icon = Icons.Filled.Shop,
                    title = "Allow normal uninstall",
                    subtitle = "Unblocks the DPM-level uninstall flag. Keep this ON unless " +
                        "someone else uses your phone and you want to hide uninstall entirely. " +
                        "Android still hides the Settings/Play Store/long-press Uninstall button " +
                        "for Device Owner apps by default regardless — the ADB command below is " +
                        "the only reliable exit path.",
                    checked = allowUninstall,
                    onChecked = { newVal ->
                        allowUninstall = newVal
                        vm.setSelfUninstallable(newVal)
                    }
                )
                Spacer(Modifier.height(8.dp))

                // ADB uninstall instructions — actually works for DO apps.
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                var copied by remember { mutableStateOf(false) }
                val adbCommand = "adb shell pm uninstall com.shelterpro"

                Text(
                    "When you uninstall — all frozen apps are automatically thawed first, " +
                    "so nothing is left stranded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                // ── dsremo cloud backup ──────────────────────────────────────
                val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
                var signinLabel by remember { mutableStateOf("Sign in with dsremo") }
                LaunchedEffect(Unit) {
                    val ctx = activity ?: return@LaunchedEffect
                    signinLabel = com.shelterpro.dsremo.DsremoCloudCommon.signedInSummary(ctx)
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text(
                    "dsremo cloud",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Back up your auto-freeze schedules + ShelterPro settings to dsremo so they restore after reinstall.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { activity?.let { com.shelterpro.dsremo.DsremoCloudCommon.signInClicked(it) } },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) { Text(signinLabel) }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { activity?.let { com.shelterpro.dsremo.DsremoCloudCommon.backupClicked(it) } },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) { Text("Backup") }
                    OutlinedButton(
                        onClick = { activity?.let { com.shelterpro.dsremo.DsremoCloudCommon.restoreClicked(it) } },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) { Text("Restore") }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Spacer(Modifier.height(6.dp))

                // ── In-app Uninstall button — fires the OS uninstall dialog ───
                var showUninstallConfirm by remember { mutableStateOf(false) }
                Button(
                    onClick = { showUninstallConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WarningAmber),
                ) {
                    Icon(Icons.Filled.DeleteForever, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Uninstall ShelterPro", fontWeight = FontWeight.Bold)
                }

                if (showUninstallConfirm) {
                    AlertDialog(
                        onDismissRequest = { showUninstallConfirm = false },
                        title = { Text("Uninstall ShelterPro?", fontWeight = FontWeight.Bold) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "We'll unblock the uninstall flag and hand you to Android's " +
                                    "uninstall dialog. If you confirm there:",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text("• All frozen apps are thawed automatically",
                                    style = MaterialTheme.typography.bodySmall)
                                Text("• Device Owner role is released",
                                    style = MaterialTheme.typography.bodySmall)
                                Text("• ShelterPro is removed from the device",
                                    style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Reinstalling later to re-enable Device Owner requires a " +
                                    "factory reset OR removing every Google account first — that's " +
                                    "an Android rule, not ours.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WarningAmber,
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showUninstallConfirm = false
                                    vm.prepareSelfUninstall()
                                }
                            ) { Text("Continue", color = WarningAmber, fontWeight = FontWeight.Bold) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showUninstallConfirm = false }) { Text("Cancel") }
                        },
                    )
                }

                val uninstallPrepareState by vm.uninstallPrepareState.collectAsState()
                when (val prepareState = uninstallPrepareState) {
                    is MainViewModel.UninstallPrepareState.Thawing -> {
                        AlertDialog(
                            onDismissRequest = {},
                            title = { Text("Thawing apps before uninstall") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Thawing ${prepareState.attempted} frozen apps so they're usable after ShelterPro is removed. This can take up to a minute.")
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            },
                            confirmButton = {},
                        )
                    }
                    is MainViewModel.UninstallPrepareState.Ready -> {
                        LaunchedEffect(prepareState) {
                            val pkg = context.packageName
                            @Suppress("DEPRECATION")
                            val uninstallIntent = android.content.Intent(
                                android.content.Intent.ACTION_UNINSTALL_PACKAGE,
                                android.net.Uri.parse("package:$pkg")
                            ).apply {
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                putExtra(android.content.Intent.EXTRA_RETURN_RESULT, false)
                            }
                            runCatching { context.startActivity(uninstallIntent) }
                                .onFailure {
                                    val details = android.content.Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.parse("package:$pkg")
                                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(details) }
                                }
                            vm.resetUninstallPrepareState()
                        }
                        if (!prepareState.ok || prepareState.remaining > 0) {
                            AlertDialog(
                                onDismissRequest = { vm.resetUninstallPrepareState() },
                                title = { Text("Some apps still frozen") },
                                text = {
                                    Text("${prepareState.remaining} of ${prepareState.attempted} apps did not thaw in time. They may stay frozen after uninstall and need ADB to recover.")
                                },
                                confirmButton = {
                                    TextButton(onClick = { vm.resetUninstallPrepareState() }) { Text("OK") }
                                },
                            )
                        }
                    }
                    is MainViewModel.UninstallPrepareState.Error -> {
                        AlertDialog(
                            onDismissRequest = { vm.resetUninstallPrepareState() },
                            title = { Text("Prepare uninstall failed") },
                            text = { Text(prepareState.message) },
                            confirmButton = {
                                TextButton(onClick = { vm.resetUninstallPrepareState() }) { Text("OK") }
                            },
                        )
                    }
                    MainViewModel.UninstallPrepareState.Idle -> Unit
                }

                Spacer(Modifier.height(16.dp))
                Text("Alternative: ADB from a PC", fontWeight = FontWeight.SemiBold)
                Text(
                    "Works even if the in-app button fails (e.g. some OEM ROMs hide the system uninstall dialog for DO apps):",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = Surface900)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("ADB command",
                            style = MaterialTheme.typography.labelSmall, color = OnSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            adbCommand,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            fontSize = 13.sp, color = FrozenBlue
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(adbCommand))
                        copied = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        null, modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (copied) "Copied!" else "Copy command")
                }
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = WarningAmber.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Warning, null, tint = WarningAmber,
                            modifier = Modifier.size(16.dp))
                        Text(
                            "Reinstalling ShelterPro later to re-enable Device Owner requires " +
                            "a factory reset OR removing every Google account on the device. " +
                            "That's an Android platform rule — nothing we can work around.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WarningAmber
                        )
                    }
                }
            }

            // ── Device Owner Setup ────────────────────────────────────────────
            SettingsSection(title = "Device Owner", icon = Icons.Filled.AdminPanelSettings, keywords = listOf("device owner", "dpm", "adb", "provision", "freeze")) {
                val isOwner = vm.isDeviceOwner
                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (isOwner) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                        null,
                        tint = if (isOwner) androidx.compose.ui.graphics.Color(0xFF2E7D32) else androidx.compose.ui.graphics.Color(0xFFE65100),
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            if (isOwner) "Device Owner: ACTIVE" else "Device Owner: NOT SET",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (isOwner) "All freeze/thaw works in-app." else "Some freeze/thaw operations need ADB until this is set.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!isOwner) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "To make ShelterPro the Device Owner you need ADB once. After that, no ADB ever again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    val dpmCmd = "adb shell dpm set-device-owner com.shelterpro/.admin.ShelterDeviceAdminReceiver"
                    Card(
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(dpmCmd, style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("dpm-command", dpmCmd))
                                }) { Text("Copy command") }
                                TextButton(onClick = {
                                    val intent = android.content.Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)
                                    runCatching { context.startActivity(intent) }
                                }) { Text("Open About phone") }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Steps:\n1. Sign out of all Google accounts.\n2. Remove other admin apps.\n3. Enable USB debugging (Developer options).\n4. Run the command above from your laptop.\nIf the device has any user account, the command fails — that's an Android restriction.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ── Quick bulk actions ────────────────────────────────────────────
            SettingsSection(title = "Quick bulk actions", icon = Icons.Filled.FlashOn, keywords = listOf("freeze", "thaw", "bloat", "chrome", "maps", "unfreeze")) {
                Text(
                    "One-tap freeze/thaw shortcuts. All confirm before running.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                var confirmBloat by remember { mutableStateOf(false) }
                var confirmThawAll by remember { mutableStateOf(false) }
                ListItem(
                    headlineContent = { Text("Freeze recommended bloat") },
                    supportingContent = { Text("Chrome, Maps, Google Search, YouTube, Drive, Photos, Duo. Skips any not installed.", style = MaterialTheme.typography.bodySmall) },
                    leadingContent = { Icon(Icons.Filled.AcUnit, null, tint = ShelterBlue) },
                    modifier = Modifier.clickable { confirmBloat = true }
                )
                ListItem(
                    headlineContent = { Text("Unfreeze ALL sheltered apps") },
                    supportingContent = { Text("Thaws every sheltered app on the device. Use this if you accidentally over-froze.", style = MaterialTheme.typography.bodySmall) },
                    leadingContent = { Icon(Icons.Filled.WbSunny, null, tint = androidx.compose.ui.graphics.Color(0xFFE65100)) },
                    modifier = Modifier.clickable { confirmThawAll = true }
                )
                if (confirmBloat) {
                    AlertDialog(
                        onDismissRequest = { confirmBloat = false },
                        title = { Text("Freeze recommended bloat?") },
                        text = { Text("Chrome, Maps, Google Search, YouTube, YT Music, Drive, Photos, Duo, Activity History will be sheltered (only installed ones).") },
                        confirmButton = { TextButton(onClick = { vm.shelterRecommendedBloat(); confirmBloat = false }) { Text("Freeze") } },
                        dismissButton = { TextButton(onClick = { confirmBloat = false }) { Text("Cancel") } }
                    )
                }
                if (confirmThawAll) {
                    AlertDialog(
                        onDismissRequest = { confirmThawAll = false },
                        title = { Text("Unfreeze EVERY app?") },
                        text = { Text("This thaws every currently-sheltered app. Long-running.") },
                        confirmButton = { TextButton(onClick = { vm.unshelterAll(); confirmThawAll = false }) { Text("Unfreeze all") } },
                        dismissButton = { TextButton(onClick = { confirmThawAll = false }) { Text("Cancel") } }
                    )
                }
            }

            // ── What still needs ADB ──────────────────────────────────────────
            SettingsSection(title = "What still needs ADB", icon = Icons.Filled.Terminal, keywords = listOf("adb", "limitations", "device owner")) {
                Text(
                    "ShelterPro tries to do everything in-app, but Android reserves a few operations to ADB for security. Once you set Device Owner (above), most of these go away.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                AdbNeedRow("Setting Device Owner", "Android only allows DPM ownership transfer via ADB or NFC provisioning on a fresh device. One-time setup.")
                AdbNeedRow("Hard-disable system apps without Device Owner", "Requires `pm disable-user`. With Device Owner, the app uses setApplicationHidden() instead — same effect, no ADB.")
                AdbNeedRow("Uninstall pre-installed system apps", "Some OEM apps return ENOTSUP for hide/disable; only `pm uninstall --user 0` removes them. ShelterPro never does this for you — too risky.")
                AdbNeedRow("Tor routing on Android 13+", "Requires WireGuard tunnel setup that needs system VPN slot. App tries the system VPN slot but Orbot's network policy can block it.")
            }

            // ── About ─────────────────────────────────────────────────────────
            SettingsSection(title = "About", icon = Icons.Filled.Info) {
                AboutRow("Version", "2.4.0")
                AboutRow("Isolation method", "Device Owner API (no root, no clone)")
                AboutRow("Compatible Android", "8.0 (API 26) and above")
                AboutRow("Data collection", "Zero — all operations are local")
            }

            Spacer(Modifier.height(80.dp))
        }
        }
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────

val LocalSettingsSearchQuery = androidx.compose.runtime.compositionLocalOf { "" }

@Composable
fun AdbNeedRow(title: String, explanation: String) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SettingsSection(
    title: String,
    icon: ImageVector,
    keywords: List<String> = emptyList(),
    content: @Composable ColumnScope.() -> Unit
) {
    val q = LocalSettingsSearchQuery.current.trim().lowercase()
    if (q.isNotEmpty()) {
        val haystacks = listOf(title.lowercase()) + keywords.map { it.lowercase() }
        if (haystacks.none { it.contains(q) }) return
    }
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
fun SettingClickRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            icon, null,
            tint = if (enabled) ShelterBlue else MaterialTheme.colorScheme.onSurfaceVariant.copy(0.4f),
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(0.4f)
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(if (enabled) 1f else 0.4f)
            )
        }
        Icon(Icons.Filled.ChevronRight, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(if (enabled) 0.7f else 0.3f))
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(0.2f),
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoFreezeExceptionsDialog(
    vm: MainViewModel,
    current: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf(current) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = vm.loadExceptionCandidates()
        loading = false
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
            it.packageName.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Auto-freeze exceptions", fontWeight = FontWeight.Bold)
                Text(
                    "These apps stay active when the screen locks — everything else is frozen. " +
                    "Apps marked ★ are recommended (TTS engines, readers); turn on \"Auto-protect " +
                    "recommended apps\" in Settings to keep all starred apps active automatically " +
                    "without picking them one by one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(min = 400.dp, max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "${selected.size} selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ShelterBlue)
                    }
                } else {
                    LazyColumn(Modifier.weight(1f)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val isOn = app.packageName in selected
                            val isRecommended = com.shelterpro.admin.ShelterManager
                                .isRecommendedException(app.packageName)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected = if (isOn) selected - app.packageName
                                                   else selected + app.packageName
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Checkbox(
                                    checked = isOn,
                                    onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(checkedColor = ShelterBlue),
                                )
                                Column(Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        if (isRecommended) {
                                            Icon(
                                                Icons.Filled.Star,
                                                contentDescription = "Recommended",
                                                tint = WarningAmber,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(selected) }) {
                Text("Save", color = ShelterBlue, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun freezeDelayLabel(sec: Int): String = when (sec) {
    0 -> "Instant"
    30 -> "30 seconds"
    120 -> "2 minutes"
    300 -> "5 minutes"
    600 -> "10 minutes"
    else -> if (sec < 60) "$sec seconds" else "${sec / 60} minutes"
}

@Composable
private fun FreezeDelayDialog(
    current: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    val options = listOf(0, 30, 120, 300, 600)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Freeze delay", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "When the screen locks, wait this long before freezing. " +
                    "If you wake the screen within the delay, the freeze is cancelled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                options.forEach { sec ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(sec) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = sec == current,
                            onClick = { onPick(sec) },
                            colors = RadioButtonDefaults.colors(selectedColor = ShelterBlue),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(freezeDelayLabel(sec), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun ExemptCurrentAppRow(
    context: android.content.Context,
    enabled: Boolean,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    // Re-check usage access when the app returns from the Settings intent
    // (lifecycle ON_RESUME) so the subtitle reflects the current grant state.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var hasUsage by remember {
        mutableStateOf(com.shelterpro.util.ForegroundApp.hasUsageAccess(context))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasUsage = com.shelterpro.util.ForegroundApp.hasUsageAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val subtitle = if (!hasUsage)
        "Keep the app you were just using alive through the lock. " +
        "Tap to grant Usage Access (required). Until granted, auto-freeze " +
        "skips ALL user apps as a safety net so unlocking lands you back in " +
        "your app instead of home."
    else
        "Keep the app you were just using alive through the lock. " +
        "One-time exemption — non-persistent."
    SettingRow(
        icon = Icons.Filled.Visibility,
        title = "Exempt current app on lock",
        subtitle = subtitle,
        checked = checked && hasUsage,
        onChecked = { wantOn ->
            if (wantOn && !hasUsage) {
                // Open Usage Access settings — user completes grant there, then
                // returns. The LaunchedEffect on resume refreshes the hasUsage flag.
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            onChecked(wantOn)
        }
    )
}

@Composable
private fun TorRoutingRow(
    context: android.content.Context,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var orbotInstalled by remember {
        mutableStateOf(com.shelterpro.util.TorRouting.isInstalled(context))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                orbotInstalled = com.shelterpro.util.TorRouting.isInstalled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val subtitle = when {
        !orbotInstalled ->
            "Route every device request through the Tor network via Orbot. " +
            "Orbot is NOT installed — tap to install it (F-Droid)."
        checked ->
            "Toggle is ON. Orbot is installed; tap Launch to start its VPN mode " +
            "if you haven't already. While Orbot's VPN is active, every app on the " +
            "phone (including this one) routes through Tor."
        else ->
            "Route every device request through the Tor network via Orbot. " +
            "Orbot installed. Toggle ON, then Launch Orbot and enable its VPN mode."
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            Icons.Filled.VpnLock,
            null,
            tint = ShelterBlue,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text("Route all traffic through Tor", style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked && orbotInstalled,
            onCheckedChange = { wantOn ->
                if (wantOn && !orbotInstalled) {
                    com.shelterpro.util.TorRouting.openInstallPage(context)
                    return@Switch
                }
                onChecked(wantOn)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = ShelterBlue,
                checkedTrackColor = ShelterBlue.copy(0.3f)
            )
        )
    }
    if (orbotInstalled) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { com.shelterpro.util.TorRouting.openOrLaunchOrbot(context) },
                shape = RoundedCornerShape(10.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Launch Orbot")
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { com.shelterpro.util.TorRouting.openInstallPage(context) },
                shape = RoundedCornerShape(10.dp),
            ) {
                Icon(Icons.Filled.Download, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Install Orbot")
            }
        }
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

