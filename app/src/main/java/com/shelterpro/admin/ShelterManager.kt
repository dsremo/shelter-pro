package com.shelterpro.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.shelterpro.adb.AdbClient
import com.shelterpro.model.DebloatStatus
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first

/**
 * Core shelter operations.
 *
 * Requires the app to be Device Owner (set once via ADB):
 *   adb shell dpm set-device-owner com.shelterpro/.admin.ShelterDeviceAdminReceiver
 *
 * When an app is "sheltered":
 *   1. setApplicationHidden(true)   → removed from launcher, invisible to other apps
 *   2. setPackagesSuspended(true)   → all processes killed, cannot restart, no background work
 *   3. Privacy permissions denied   → camera, mic, location, contacts force-denied
 *
 * When "unsheltered":
 *   1. setPackagesSuspended(false)  → processes can start again
 *   2. setApplicationHidden(false)  → reappears in launcher instantly
 *   (permissions restored to user-default if desired)
 */
class ShelterManager(private val context: Context) {

    private val dpm: DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private val admin: ComponentName =
        ComponentName(context, ShelterDeviceAdminReceiver::class.java)

    private val adbClient by lazy { AdbClient(context) }

    val isDeviceOwner: Boolean
        get() = dpm.isDeviceOwnerApp(context.packageName)

    /** True when the ADB TCP port is open. ADB is preferred even when Device Owner is set. */
    val isAdbReady: Boolean
        get() = adbClient.isPortOpen

    // ── Self-uninstall control ────────────────────────────────────────────────
    // Device Owner apps can set whether THEY themselves can be uninstalled from
    // Play Store / Settings. Exposed as a toggle so the user always has a clean
    // exit path without having to manually clear DO via ADB.

    /** True if the user can uninstall ShelterPro via Play Store / Settings. */
    val isSelfUninstallable: Boolean
        get() = runCatching { !dpm.isUninstallBlocked(admin, context.packageName) }
            .getOrElse { true }

    /** Toggle whether the user can uninstall ShelterPro via Play Store / Settings. */
    fun setSelfUninstallable(allow: Boolean) {
        runCatching {
            dpm.setUninstallBlocked(admin, context.packageName, !allow)
        }.onFailure { Log.e(TAG, "setUninstallBlocked failed: $it") }
    }

    /**
     * Make the OS uninstall path usable. The actual uninstall is driven by
     * ACTION_UNINSTALL_PACKAGE from the Activity, not from here — if the user
     * cancels the system dialog, nothing is changed. When the user confirms,
     * the OS clears DO as part of removing the package, which triggers
     * ShelterDeviceAdminReceiver.onDisabled → thaws all frozen apps.
     */
    fun prepareSelfUninstall(timeoutMs: Long = 60_000L): PrepareUninstallResult {
        runCatching { setSelfUninstallable(true) }
            .onFailure { Log.e(TAG, "prepareSelfUninstall: setSelfUninstallable failed: $it") }
        val frozen = runCatching { getShelteredApps() }.getOrElse {
            Log.e(TAG, "prepareSelfUninstall: getShelteredApps failed: $it")
            emptyList()
        }
        if (frozen.isEmpty()) return PrepareUninstallResult(0, 0, true)
        Log.i(TAG, "prepareSelfUninstall: synchronously thawing ${frozen.size} apps before uninstall (timeout ${timeoutMs}ms)")
        return kotlinx.coroutines.runBlocking {
            val completedInTime = kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { unshelterBatch(frozen) }
                        .onFailure { Log.e(TAG, "prepareSelfUninstall: unshelterBatch failed: $it") }
                }
                true
            } != null
            val stillFrozen = runCatching { getShelteredApps() }.getOrElse { emptyList() }
            val thawedCount = (frozen.size - stillFrozen.size).coerceAtLeast(0)
            PrepareUninstallResult(
                attempted = frozen.size,
                remaining = stillFrozen.size,
                completedWithinTimeout = completedInTime,
            ).also {
                Log.i(TAG, "prepareSelfUninstall: thawed ~$thawedCount of ${frozen.size}, remaining=${stillFrozen.size}, ok=$completedInTime")
            }
        }
    }

    data class PrepareUninstallResult(
        val attempted: Int,
        val remaining: Int,
        val completedWithinTimeout: Boolean,
    )

    // ── Shelter (freeze) an app ────────────────────────────────────────────────

    fun shelterApp(
        packageName: String,
        permissionsToBlock: List<String> = PRIVACY_PERMISSIONS
    ): Boolean {
        if (shutdownInProgress) {
            Log.w(TAG, "REFUSED to shelter $packageName: shutdown in progress")
            return false
        }
        // ── Safety gate ──────────────────────────────────────────────────────
        // Every shelter path funnels through this single chokepoint. See the
        // rejection reason in logcat whenever something refuses to freeze.
        val reason = rejectShelterReason(packageName)
        if (reason != null) {
            Log.w(TAG, "REFUSED to shelter $packageName: $reason")
            return false
        }
        if (isAdbReady) {
            return runCatching {
                // disable-user: hides from launcher + kills processes + invisible to other apps
                val result = adbClient.runShell("pm disable-user --user 0 $packageName")
                // pm disable-user success prints "Package X new state: disabled-user".
                // Match that pattern directly — plain "disabled" matches failures like
                // "Failure: ... already disabled".
                if (result.contains("new state: disabled-user")) {
                    Log.i(TAG, "ADB sheltered: $packageName")
                    onShelterSuccess(packageName)
                    true
                } else {
                    Log.e(TAG, "ADB shelter unexpected output: $result")
                    false
                }
            }.getOrElse {
                Log.e(TAG, "ADB shelter failed $packageName: $it")
                false
            }
        }
        if (!isDeviceOwner) return false
        val hidden = runCatching {
            dpm.setApplicationHidden(admin, packageName, true)
        }.getOrElse { error ->
            if (error is SecurityException) {
                Log.e(TAG, "setApplicationHidden SecurityException for $packageName (Android 14 user-control rule?): ${error.message}")
                reportDpmFailure(packageName, "Cannot freeze: protected by OS user-control rule (${error.message ?: "SecurityException"})")
            } else {
                Log.e(TAG, "setApplicationHidden failed for $packageName: $error")
            }
            false
        }
        if (!hidden) {
            Log.e(TAG, "Failed to hide $packageName — aborting shelter")
            return false
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                dpm.setPackagesSuspended(admin, arrayOf(packageName), true)
            }
        }.onFailure { error ->
            if (error is SecurityException) {
                Log.w(TAG, "setPackagesSuspended SecurityException for $packageName: ${error.message}")
                reportDpmFailure(packageName, "Could not suspend (hidden only): ${error.message ?: "SecurityException"}")
            } else {
                Log.w(TAG, "Suspend failed for $packageName (hidden but not suspended): $error")
            }
        }
        permissionsToBlock.forEach { perm ->
            runCatching {
                dpm.setPermissionGrantState(
                    admin, packageName, perm,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
                )
            }
        }
        Log.i(TAG, "Sheltered: $packageName")
        onShelterSuccess(packageName)
        return true
    }

    private fun onShelterSuccess(packageName: String) {
        runCatching {
            kotlinx.coroutines.runBlocking {
                com.shelterpro.feature.Round3Prefs.incrementFreezeCount(context)
                val shouldClearCache = com.shelterpro.feature.Round3Prefs
                    .autoClearCacheOnFreezeFlow(context).first()
                if (shouldClearCache) {
                    com.shelterpro.feature.CacheCleaner.clearCache(context, packageName)
                }
            }
        }.onFailure { Log.w(TAG, "onShelterSuccess side-effects failed for $packageName: $it") }
    }

    // ── Unshelter (thaw) an app — instantly usable ────────────────────────────

    fun unshelterApp(packageName: String): Boolean {
        if (packageName in PROTECTED_PACKAGES) {
            Log.w(TAG, "REFUSED to unshelter $packageName: in PROTECTED_PACKAGES")
            return false
        }
        if (packageName == context.packageName) {
            Log.w(TAG, "REFUSED to unshelter $packageName: cannot thaw ShelterPro itself")
            return false
        }
        var ok = false
        if (isAdbReady) {
            ok = runCatching {
                val result = adbClient.runShell("pm enable --user 0 $packageName")
                Log.i(TAG, "ADB enable $packageName: $result")
                result.contains("new state: enabled") || result.contains("new state: default")
            }.getOrElse { Log.e(TAG, "ADB enable failed $packageName: $it"); false }
        }
        // Always try DPM — handles apps frozen via Device Owner API (setApplicationHidden).
        // setApplicationHidden returns a Boolean indicating whether the state change actually took
        // effect; treat a false return as a failure for this path.
        if (isDeviceOwner) {
            val dpmOk = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    dpm.setPackagesSuspended(admin, arrayOf(packageName), false)
                }
                dpm.setApplicationHidden(admin, packageName, false)
            }.getOrElse {
                Log.e(TAG, "DPM unshelter failed $packageName: $it")
                false
            }
            if (dpmOk) ok = true
        }
        if (!ok) Log.e(TAG, "Cannot unshelter $packageName — neither ADB nor DPM available")
        return ok
    }

    /** True if this app was frozen via ADB (pm disable-user) and ADB is NOT currently available to reverse it. */
    fun needsAdbToUnfreeze(packageName: String): Boolean {
        val adbFrozen = runCatching {
            context.packageManager.getApplicationEnabledSetting(packageName) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
        }.getOrElse { false }
        return adbFrozen && !isAdbReady
    }

    /** Fully uninstalls a user-installed app (not a system/firmware app). */
    fun uninstallUserApp(packageName: String): Boolean {
        if (!isAdbReady) return false
        return runCatching {
            val result = adbClient.runShell("pm uninstall $packageName")
            Log.i(TAG, "Uninstall $packageName: $result")
            val trimmed = result.trim()
            // pm uninstall outputs "Success" on OK, "Failure [REASON]" on fail.
            // Match loosely to tolerate trailing info some Android versions add.
            trimmed.startsWith("Success") && !trimmed.contains("Failure")
        }.getOrElse {
            Log.e(TAG, "Uninstall failed $packageName: $it")
            false
        }
    }

    // selfDestruct() was intentionally removed.
    //
    // Clearing Device Owner status is a one-way door: once removed, re-provisioning DO
    // requires either a factory reset OR removing every Google account on the device, then
    // re-running `adb shell dpm set-device-owner com.shelterpro/.admin.ShelterDeviceAdminReceiver`.
    // Offering an in-app "Remove ShelterPro" button makes this mistake one tap away.
    //
    // Users who genuinely want to uninstall can run (manually, with full knowledge of the cost):
    //   adb shell dpm remove-active-admin com.shelterpro/.admin.ShelterDeviceAdminReceiver
    //   adb shell pm uninstall com.shelterpro
    //
    // The Settings "Danger Zone" UI is gone for the same reason.

    // ── Bulk operations ───────────────────────────────────────────────────────

    /** Freeze all user-installed apps, skipping essential daily apps + user-selected exceptions. */
    fun shelterAllUserApps(
        permissionsToBlock: List<String> = PRIVACY_PERMISSIONS,
        exceptions: Set<String> = emptySet(),
    ) {
        if (shutdownInProgress) {
            Log.w(TAG, "REFUSED shelterAllUserApps: shutdown in progress")
            return
        }
        val pkgs = getActiveApps()
            .filter { it !in EXCLUDED_FROM_AUTO_FREEZE }
            .filter { it !in exceptions }
        if (isAdbReady) {
            adbBatchDisable(pkgs)
            return
        }
        pkgs.forEach { shelterApp(it, permissionsToBlock) }
    }

    /** Freeze all non-essential system/firmware apps (skips PROTECTED + EXCLUDED_FROM_AUTO_FREEZE + user [exceptions]). */
    fun shelterAllSystemApps(
        permissionsToBlock: List<String> = PRIVACY_PERMISSIONS,
        exceptions: Set<String> = emptySet(),
    ) {
        if (shutdownInProgress) {
            Log.w(TAG, "REFUSED shelterAllSystemApps: shutdown in progress")
            return
        }
        val owner = isDeviceOwner
        val pkgs = getShelterableSystemApps()
            .filter { it !in exceptions }
            .filter { !isAppShelteredInternal(it, owner) }
        if (isAdbReady) {
            adbBatchDisable(pkgs)
            return
        }
        pkgs.forEach { shelterApp(it, permissionsToBlock) }
    }

    /** Runs pm disable-user in chunks to avoid shell command buffer overflow. */
    private fun adbBatchDisable(pkgs: List<String>, chunkSize: Int = 20) {
        // DEFENSE-IN-DEPTH: re-validate every package even though callers pre-filter.
        // The PROTECTED_PACKAGES check in shelterApp() is the shelterApp path's guard;
        // the ADB batch path must have its own guard so no refactor can slip through.
        val safePkgs = pkgs.filter { pkg ->
            val reason = rejectShelterReason(pkg)
            if (reason != null) {
                Log.w(TAG, "BATCH REFUSED $pkg: $reason")
                false
            } else true
        }
        safePkgs.chunked(chunkSize).forEach { chunk ->
            val cmd = chunk.joinToString("; ") { "pm disable-user --user 0 $it" }
            runCatching { adbClient.runShell(cmd) }
                .onFailure { Log.e(TAG, "ADB batch disable failed: $it") }
        }
    }

    /**
     * Batch-thaw via ADB — symmetric to [adbBatchDisable].
     * Opening a fresh ADB session per package is unreliable with large sets
     * (we saw "Connection closed during auth" dropping ~40% of thaws), so
     * batch `pm enable` calls into one shell invocation per chunk. Also calls
     * DPM unhide / unsuspend so every possible freeze layer is cleared.
     */
    fun unshelterBatch(pkgs: Collection<String>, chunkSize: Int = 20) {
        if (pkgs.isEmpty()) return
        val safePkgs = pkgs.filter { pkg ->
            if (pkg in PROTECTED_PACKAGES) {
                Log.w(TAG, "BATCH UNSHELTER REFUSED $pkg: in PROTECTED_PACKAGES")
                false
            } else if (pkg == context.packageName) {
                Log.w(TAG, "BATCH UNSHELTER REFUSED $pkg: cannot thaw ShelterPro itself")
                false
            } else true
        }
        if (safePkgs.isEmpty()) return
        if (isAdbReady) {
            safePkgs.chunked(chunkSize).forEach { chunk ->
                val cmd = chunk.joinToString("; ") { "pm enable --user 0 $it" }
                runCatching { adbClient.runShell(cmd) }
                    .onFailure { Log.e(TAG, "ADB batch enable failed: $it") }
            }
        }
        if (isDeviceOwner) {
            safePkgs.forEach { pkg ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        dpm.setPackagesSuspended(admin, arrayOf(pkg), false)
                    }
                    dpm.setApplicationHidden(admin, pkg, false)
                }.onFailure { error ->
                    if (error is SecurityException) {
                        Log.e(TAG, "DPM unshelter SecurityException $pkg (Android 14 user-control?): ${error.message}")
                    } else {
                        Log.e(TAG, "DPM unshelter failed $pkg: $error")
                    }
                }
            }
        }
    }

    fun selfHealProtectedPackages(): List<String> {
        val pm = context.packageManager
        val owner = isDeviceOwner
        val installed = PROTECTED_PACKAGES.filter { pkg ->
            runCatching { pm.getApplicationInfo(pkg, 0); true }.getOrElse { false }
        }
        val frozen = installed.filter { pkg ->
            val hiddenByDpm = owner && runCatching {
                dpm.isApplicationHidden(admin, pkg)
            }.getOrElse { false }
            val suspendedByDpm = owner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                runCatching { dpm.isPackageSuspended(admin, pkg) }.getOrElse { false }
            val disabledByAdb = runCatching {
                pm.getApplicationEnabledSetting(pkg) ==
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            }.getOrElse { false }
            hiddenByDpm || suspendedByDpm || disabledByAdb
        }
        if (frozen.isNotEmpty()) {
            Log.w(TAG, "Self-heal: thawing ${frozen.size} protected pkgs: $frozen")
            unshelterBatch(frozen)
        }
        return frozen
    }

    // ── Safety gate (single source of truth for "can I freeze this?") ─────────

    /**
     * Returns null if [packageName] is safe to freeze, or a short human-readable
     * rejection reason otherwise. Every shelter code path — individual and bulk,
     * DPM and ADB — runs through this gate.
     *
     * History: on 2026-04-20 a test accidentally ran `pm disable-user` on
     * `android`, `com.android.systemui`, `com.android.settings`, and
     * `com.android.vending` — the device boot-looped and required
     * `fastboot -w` (wiping all user data). The cost of a false negative here
     * is catastrophic; the cost of a false positive is "user can't freeze X".
     * Always err toward refusing.
     */
    fun rejectShelterReason(packageName: String): String? {
        // 1. Never freeze ourselves — would lock the user out of the UI immediately.
        if (packageName == context.packageName) return "cannot shelter ShelterPro itself"

        // 2. Hardcoded protected list (Android core, Play infrastructure,
        // launchers, IMEs, network stack, etc.)
        if (packageName in PROTECTED_PACKAGES) return "in PROTECTED_PACKAGES"

        // 3. Anything that contains ".overlay." in its name is a Runtime Resource
        // Overlay — freezing RROs can break system UI theming in uninstallable ways.
        if (".overlay." in packageName) return "appears to be a runtime resource overlay"

        // 4. Dynamic: apps sharing Android's system UID. These run as the same
        // process group as android, SystemUI, Settings, etc. Disabling them
        // cascades into the OS.
        runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getApplicationInfo(
                packageName,
                PackageManager.MATCH_ALL or PackageManager.MATCH_UNINSTALLED_PACKAGES
            )
            if (info.uid < 10000) return "runs as privileged UID ${info.uid}"
        }

        // 5. Dynamic: is this the current default launcher? Freezing the
        // current launcher leaves the user with no home screen.
        if (isCurrentDefaultLauncher(packageName)) return "is the current default launcher"

        // 6. Dynamic: current input method? Freezing removes the keyboard.
        if (isCurrentInputMethod(packageName)) return "is the current input method"

        // 7. Dynamic: current default dialer / SMS app. Disabling either
        // breaks calls or messaging even for other apps that delegate to them.
        if (isCurrentDialer(packageName)) return "is the current default dialer"
        if (isCurrentSmsApp(packageName)) return "is the current default SMS app"

        // 8. Persistent processes (e.g. com.android.phone, telephony daemons):
        // ApplicationInfo.FLAG_PERSISTENT bit is set on apps that must always run.
        runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getApplicationInfo(
                packageName,
                PackageManager.MATCH_ALL or PackageManager.MATCH_UNINSTALLED_PACKAGES
            )
            if ((info.flags and ApplicationInfo.FLAG_PERSISTENT) != 0)
                return "is marked FLAG_PERSISTENT by the system"
        }

        return null
    }

    private fun isCurrentDefaultLauncher(pkg: String): Boolean = runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME)
        val resolve = context.packageManager.resolveActivity(
            intent, PackageManager.MATCH_DEFAULT_ONLY
        )
        resolve?.activityInfo?.packageName == pkg
    }.getOrElse { false }

    private fun isCurrentInputMethod(pkg: String): Boolean = runCatching {
        val id = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: return@runCatching false
        // id format: "com.pkg/.ComponentClass"
        id.substringBefore('/') == pkg
    }.getOrElse { false }

    private fun isCurrentDialer(pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return@runCatching false
        val tm = context.getSystemService(Context.TELECOM_SERVICE)
            as? android.telecom.TelecomManager ?: return@runCatching false
        tm.defaultDialerPackage == pkg
    }.getOrElse { false }

    private fun isCurrentSmsApp(pkg: String): Boolean = runCatching {
        android.provider.Telephony.Sms.getDefaultSmsPackage(context) == pkg
    }.getOrElse { false }

    /** Freeze everything — user apps + system apps — skipping PROTECTED_PACKAGES + exceptions. */
    fun shelterAll(
        permissionsToBlock: List<String> = PRIVACY_PERMISSIONS,
        exceptions: Set<String> = emptySet(),
    ) {
        if (shutdownInProgress) {
            Log.w(TAG, "REFUSED shelterAll: shutdown in progress")
            return
        }
        shelterAllUserApps(permissionsToBlock, exceptions)
        shelterAllSystemApps(permissionsToBlock, exceptions)
    }

    fun unshelterAll() {
        // Batch ADB pm enable + per-package DPM unhide/unsuspend. Batching
        // ADB avoids the "Connection closed during auth" failure mode that
        // occurs when opening 150+ sequential sessions.
        unshelterBatch(getShelteredApps())
    }

    // ── Status queries ─────────────────────────────────────────────────────────

    fun isAppSheltered(packageName: String): Boolean =
        isAppShelteredInternal(packageName, isDeviceOwner)

    /** Bulk-safe variant: pass the owner snapshot to avoid re-fetching per package. */
    fun isAppSheltered(packageName: String, ownerSnapshot: Boolean): Boolean =
        isAppShelteredInternal(packageName, ownerSnapshot)

    private fun isAppShelteredInternal(packageName: String, ownerSnapshot: Boolean): Boolean {
        // Check ADB disabled-user state (covers apps frozen via pm disable-user, regardless of ADB availability)
        val adbDisabled = runCatching {
            context.packageManager.getApplicationEnabledSetting(packageName) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
        }.getOrElse { false }
        if (adbDisabled) return true
        // Check DPM hidden state (covers apps frozen via Device Owner API)
        if (ownerSnapshot) {
            return runCatching { dpm.isApplicationHidden(admin, packageName) }.getOrElse { false }
        }
        return false
    }

    /** All frozen apps (user + system), found by checking both ADB and DPM freeze state. */
    fun getShelteredApps(): List<String> {
        val pm = context.packageManager
        // MATCH_ALL | MATCH_UNINSTALLED_PACKAGES needed because DPM-hidden user apps have FLAG_INSTALLED=0
        // We rely solely on isAppSheltered() to identify genuinely frozen apps (not pm-uninstalled ones)
        @Suppress("DEPRECATION")
        val allPkgs = pm.getInstalledApplications(
            PackageManager.MATCH_ALL or PackageManager.MATCH_UNINSTALLED_PACKAGES
        )
        val owner = isDeviceOwner  // snapshot once — never changes mid-scan
        return allPkgs
            .filter { app ->
                app.packageName != context.packageName &&
                app.packageName !in PROTECTED_PACKAGES &&
                isAppShelteredInternal(app.packageName, owner)
            }
            .map { it.packageName }
            .distinct()
    }

    /** User-installed apps that are currently active (not sheltered). */
    fun getActiveApps(): List<String> {
        val pm = context.packageManager
        // MATCH_ALL | MATCH_UNINSTALLED_PACKAGES to enumerate all user-installed packages
        // including those that are DPM-hidden (FLAG_INSTALLED may be 0 for those)
        @Suppress("DEPRECATION")
        val allPkgs = pm.getInstalledApplications(
            PackageManager.MATCH_ALL or PackageManager.MATCH_UNINSTALLED_PACKAGES
        )
        val owner = isDeviceOwner
        return allPkgs
            .filter { app ->
                // Only user-installed apps (not firmware/system)
                (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 &&
                app.packageName != context.packageName &&
                app.packageName !in PROTECTED_PACKAGES &&
                !isAppShelteredInternal(app.packageName, owner) &&
                // Must actually be installed for this user (not pm-uninstalled/debloated)
                (app.flags and ApplicationInfo.FLAG_INSTALLED) != 0
            }
            .map { it.packageName }
            .distinct()
    }

    // ── Debloat (per-user uninstall / reinstall) ──────────────────────────────

    /**
     * Uninstalls [packageName] for user 0 only via ADB shell.
     * The APK stays on the system partition and can be restored with [reinstallPackage].
     */
    fun debloatPackage(packageName: String): Boolean {
        if (!isAdbReady) return false
        return runCatching {
            val result = adbClient.runShell("pm uninstall --user 0 $packageName")
            Log.i(TAG, "Debloat $packageName: $result")
            val trimmed = result.trim()
            trimmed.startsWith("Success") && !trimmed.contains("Failure")
        }.getOrElse {
            Log.e(TAG, "Debloat failed $packageName: $it")
            false
        }
    }

    /** Restores a per-user-uninstalled package for user 0 via ADB shell. */
    fun reinstallPackage(packageName: String): Boolean {
        if (!isAdbReady) return false
        return runCatching {
            val result = adbClient.runShell("pm install-existing --user 0 $packageName")
            Log.i(TAG, "Reinstall $packageName: $result")
            // "Package X installed for user: 0" = success.
            // "Package X not installed for user: 0" = failure — check that substring first.
            !result.contains("not installed") &&
                (result.contains("installed for user") || result.trim() == "Success")
        }.getOrElse {
            Log.e(TAG, "Reinstall failed $packageName: $it")
            false
        }
    }

    /** Returns whether [packageName] is installed, removed-for-user, or absent from firmware. */
    fun getPackageStatus(packageName: String): DebloatStatus {
        @Suppress("DEPRECATION")
        return try {
            val info = context.packageManager.getApplicationInfo(
                packageName,
                PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
            )
            if ((info.flags and ApplicationInfo.FLAG_INSTALLED) != 0) {
                DebloatStatus.INSTALLED
            } else {
                DebloatStatus.REMOVED
            }
        } catch (e: PackageManager.NameNotFoundException) {
            DebloatStatus.NOT_ON_DEVICE
        }
    }

    // ── System apps ───────────────────────────────────────────────────────────

    /**
     * System apps that ShelterPro can suspend (e.g. bloatware).
     * We only show ones that have a launcher intent so the list isn't overwhelming.
     */
    fun getShelterableSystemApps(): List<String> {
        if (!isDeviceOwner && !isAdbReady) return emptyList()
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        return pm.getInstalledApplications(
            PackageManager.MATCH_ALL or PackageManager.MATCH_UNINSTALLED_PACKAGES
        )
            .filter { app ->
                (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (app.flags and ApplicationInfo.FLAG_INSTALLED) != 0 &&
                app.packageName != context.packageName &&
                app.packageName !in PROTECTED_PACKAGES &&
                app.packageName !in EXCLUDED_FROM_AUTO_FREEZE
            }
            .map { it.packageName }
            .distinct()
    }

    companion object {
        private const val TAG = "ShelterManager"

        @Volatile
        var shutdownInProgress: Boolean = false

        data class DpmFailure(val packageName: String, val reason: String, val timestamp: Long = System.currentTimeMillis())

        private val _dpmFailures = MutableSharedFlow<DpmFailure>(
            replay = 0,
            extraBufferCapacity = 32,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
        val dpmFailures: SharedFlow<DpmFailure> = _dpmFailures.asSharedFlow()

        fun reportDpmFailure(packageName: String, reason: String) {
            _dpmFailures.tryEmit(DpmFailure(packageName, reason))
        }

        /** Permissions force-denied when an app is sheltered. */
        val PRIVACY_PERMISSIONS = listOf(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.READ_CONTACTS",
            "android.permission.WRITE_CONTACTS",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.BODY_SENSORS",
        )

        /**
         * Packages that must NEVER be disabled — doing so bricks the device.
         * shelterApp() hard-blocks these regardless of how it is called.
         */
        /**
         * Packages that must NEVER be disabled — doing so can brick the device.
         *
         * Reference incident: see ~/Music/NEVER_DISABLE_SYSTEM_PACKAGES.md.
         * On 2026-04-20 `pm disable-user` on `android`, `com.android.systemui`,
         * `com.android.settings`, and `com.android.vending` caused a boot loop
         * that required fastboot -w (total data wipe) to recover.
         *
         * Hard rule: only ADD to this list, never remove.
         */
        val PROTECTED_PACKAGES = setOf(
            // ── Android core ──────────────────────────────────────────────
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.settings.intelligence",
            "com.android.shell",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.incallui",
            "com.android.mtp",
            "com.android.externalstorage",
            "com.android.documentsui",
            "com.android.keychain",
            "com.android.certinstaller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",

            // ── Providers (content/storage/media) ─────────────────────────
            "com.android.providers.settings",
            "com.android.providers.contacts",
            "com.android.providers.media",
            "com.android.providers.media.module",
            "com.android.providers.downloads",
            "com.android.providers.downloads.ui",
            "com.android.providers.telephony",
            "com.android.providers.userdictionary",
            "com.android.providers.calendar",
            "com.android.providers.blockednumber",
            "com.android.providers.contactkeys",
            "com.android.providers.partnerbookmarks",

            // ── Google Mainline modules (Android 11+ on GMS devices) ──────
            // These provide MediaProvider, DocumentsUI, NetworkStack, etc.
            // on modern Pixel/Motorola/Samsung. Freezing
            // com.google.android.providers.media.module unmounts /sdcard.
            "com.google.android.providers.media.module",
            "com.google.android.providers.media",
            "com.google.android.providers.media.googleplay",
            "com.google.android.providers.downloads.module",
            "com.google.android.documentsui",
            "com.google.android.tethering",
            "com.google.android.connectivity.resources",
            "com.google.android.contactkeys",
            "com.google.android.healthconnect.controller",
            "com.google.android.adservices.api",
            "com.google.android.role.controller",
            "com.google.android.uwb.resources",
            "com.google.android.wifi.resources",
            "com.google.android.wifi.dialog",
            "com.google.android.appsearch.apk",
            "com.google.android.safetycore",
            "com.google.android.safetycenter.resources",
            "com.google.android.photopicker",
            "com.google.android.rkpdapp",
            "com.google.android.sdksandbox",

            // ── Play infrastructure — disabling breaks updates and auth ───
            "com.android.vending",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.gms.policy_sidecar_aps",
            "com.google.android.ext.services",
            "com.google.android.ext.shared",

            // ── Launchers (every variant) ─────────────────────────────────
            "com.android.launcher",
            "com.android.launcher2",
            "com.android.launcher3",
            "com.google.android.apps.nexuslauncher",
            "com.motorola.launcher3",
            "com.sec.android.app.launcher",

            // ── Input methods / accessibility ─────────────────────────────
            "com.android.inputmethod.latin",
            "com.google.android.inputmethod.latin",
            "com.android.inputmethod.pinyin",
            "com.google.android.marvin.talkback",

            // ── Network stack — disabling kills all internet ──────────────
            "com.android.networkstack",
            "com.android.networkstack.tethering",
            "com.google.android.networkstack",
            "com.google.android.networkstack.permissionconfig",
            "com.google.android.networkstack.tethering",
            "com.android.wifi",
            "com.android.wifi.resources",
            "com.android.wifi.dialog",
            "com.android.connectivity.resources",
            "com.google.android.captiveportallogin",

            // ── Telephony / IMS / VoLTE ──────────────────────────────────
            "com.android.ims",
            "com.android.carrierconfig",
            "com.android.carrierdefaultapp",
            "com.android.telephony",
            "com.android.telephony.resources",
            "com.android.bluetooth",

            // ── WebView (required by any app embedding a web component) ──
            "com.google.android.webview",
            "com.android.webview",
            "com.google.android.trichromelibrary",

            // ── Motorola system components on this device family ─────────
            "com.motorola.ccc.ota",                          // OTA updates
            "com.motorola.ccc.devicemanagement",
            "com.motorola.ccc.notification",
            "com.motorola.android.fmradio",
            "com.motorola.android.providers.settings",
            "com.motorola.systemui.ota",
            "com.motorola.android.buacontactadapter",        // contacts sync
            "com.motorola.motocit",                          // factory test
            "com.motorola.omadm.service",                    // OTA config
            "com.motorola.connectedtransitionservice",
            "com.motorola.android.bluetooth",                // BT stack
            "com.motorola.android.providers.chromeos",
            "com.motorola.entitlement",
            "com.motorola.ims",

            // ── System / vendor services common on AOSP devices ──────────
            "com.android.hotspot2",
            "com.android.hotspot2.osulogin",
            "com.android.companiondevicemanager",
            "com.android.location.fused",
            "com.android.dreams.basic",
            "com.android.dreams.phototable",
            "com.android.htmlviewer",
            "com.android.statementservice",
            "com.android.bips",                               // built-in print
            "com.android.emergency",                          // emergency info
            "com.android.emergencyinfo",
            "com.android.emergencyinfo.overlay",
            "com.android.stk",                                // SIM toolkit
            "com.android.cellbroadcastreceiver",              // emergency alerts
            "com.android.cellbroadcastservice",
            "com.google.android.cellbroadcastreceiver",
            "com.google.android.cellbroadcastservice",
            "com.android.nfc",
            "com.android.se",                                 // secure element
            "com.android.ons",                                // opportunistic network
            "com.android.simappdialog",
            "com.android.vpndialogs",
            "com.android.backupconfirm",
            "com.google.android.backuptransport",
            "com.google.android.configupdater",
            "com.google.android.euicc",
            "com.google.android.tag",
            "com.google.android.apps.work.oobconfig",
            "com.google.android.apps.pixelmigrate",
            "com.google.android.modulemetadata",
            "com.google.android.syncadapters.contacts",
            "com.google.android.syncadapters.calendar",
            "com.google.android.overlay.modules.ext.services",
            "com.google.android.overlay.permissioncontroller",

            // ── ShelterPro itself ────────────────────────────────────────
            "com.shelterpro",
        )

        /**
         * Packages the user is *likely* to want exempted from auto-freeze — TTS engines,
         * accessibility services, screen readers, and known reader apps that rely on TTS.
         *
         * These are NOT auto-added to the user's exception list. Instead:
         *   • The exceptions picker marks rows matching this set with a star.
         *   • A "Auto-protect recommended apps" toggle, when on, treats any installed
         *     package matching this set as an additional exception at freeze time.
         *
         * Match is by exact package name OR by prefix when the entry ends in "*".
         * Wildcards intentionally limited to "prefix*" — keep simple, audit easily.
         */
        val RECOMMENDED_EXCEPTIONS = setOf(
            // ── TTS engines ──────────────────────────────────────────────
            "com.google.android.tts",                  // Google TTS (most common)
            "com.svox.pico",                           // Pico TTS (AOSP default)
            "com.samsung.SMT",                         // Samsung TTS
            "com.samsung.android.bixby.agent",         // Bixby (Samsung TTS host)
            "com.huawei.hiai",                         // Huawei AI / TTS
            "com.iflytek.speechcloud",                 // iFlytek TTS
            "com.iflytek.vflynote",
            "com.cerence.cerencetts",                  // Cerence/Nuance TTS
            "com.googlecode.eyesfree.espeak",          // eSpeak
            "org.nobody.multitts",                     // MultiTTS
            "com.acapelagroup.android.tts",            // Acapela TTS
            "com.reecedunn.espeak",                    // eSpeak fork
            "com.ivona.tts.oem",                       // Amazon Polly / IVONA
            "es.codefactory.vocalizertts",             // Vocalizer
            "com.motorola.tts",                        // Motorola TTS

            // ── Accessibility services / screen readers ──────────────────
            "com.google.android.marvin.talkback",      // TalkBack (also in PROTECTED already)
            "net.tvkdevelopment.smartbutton",
            "com.fmod.android",
            "com.mediascape.elocance",                 // Elocance reader
            "com.kunkun.ebookreader",
            "io.github.gsantner.markor",               // Markor (TTS for markdown)

            // ── Common reader apps that use TTS ──────────────────────────
            "ua.acclorite.book_story",                 // Book Story (epub reader)
            "com.flyersoft.moonreader",                // Moon+ Reader
            "com.flyersoft.moonreaderp",
            "org.geometerplus.zlibrary.ui.android",    // FBReader
            "com.atech.android.bibleyounganalysis",
            "com.media365.reader",
            "com.foobnix.pdf.reader",                  // Librera Reader

            // ── WTR-LAB / Web Translation Reader Lab ─────────────────────
            "com.wtrlab.app",
            "com.wtrlab.reader",
            "com.wtr_lab.app",
            "com.wtr_lab.reader",
            "com.wtr.app",
            "com.wtr.reader",
            "wtr.lab.app",
            "wtrlab.app",
            "wtrlab.reader",

            // ── Browsers (often used to read on wtr-lab.com) ─────────────
            "org.mozilla.firefox",
            "com.brave.browser",
            "com.duckduckgo.mobile.android",
        )

        fun isRecommendedException(packageName: String): Boolean =
            packageName in RECOMMENDED_EXCEPTIONS

        /**
         * Apps excluded from bulk Freeze All / Freeze System operations.
         * These are the user's essential daily apps — freezing them in bulk would make the phone unusable.
         * Individual freeze via the Apps tab still works for each of these.
         */
        val EXCLUDED_FROM_AUTO_FREEZE = setOf(
            "com.google.android.gm",
            "com.google.android.deskclock",
            "com.google.android.calculator",
            "com.google.android.contacts",
            "com.google.android.dialer",
            "com.google.android.apps.messaging",
            "com.motorola.dialer",
            "com.motorola.messaging",
            "com.samsung.android.incallui",
            "com.samsung.android.messaging",
            "com.samsung.android.dialer",
            "com.android.stk",
            "com.google.android.calendar",
            "com.motorola.audiorecorder",
            "com.android.settings",
            "com.google.android.apps.wellbeing",
        )
    }
}
