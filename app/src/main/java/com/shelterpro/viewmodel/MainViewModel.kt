package com.shelterpro.viewmodel

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shelterpro.admin.ScheduledFreezeReceiver
import com.shelterpro.admin.ShelterCategoryHelper
import com.shelterpro.admin.ShelterManager
import com.shelterpro.model.AppCategory
import com.shelterpro.model.AppInfo
import com.shelterpro.model.DangerousPermissions
import com.shelterpro.model.DebloatEntry
import com.shelterpro.model.DebloatRegistry
import com.shelterpro.model.FreezePreset
import com.shelterpro.model.FreezeSchedule
import com.shelterpro.model.NetworkPolicy
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.service.AutoFreezeService
import com.shelterpro.util.ActivityLog
import com.shelterpro.util.ConfigIO
import com.shelterpro.util.NetworkStatsHelper
import com.shelterpro.util.SchedulesStore
import com.shelterpro.util.UsageStatsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── UI State ──────────────────────────────────────────────────────────────────

enum class Phase { LOADING, NEEDS_ADB_TCP, READY }

data class UiState(
    val phase: Phase = Phase.LOADING,
    val activeApps: List<AppInfo> = emptyList(),
    val shelterApps: List<AppInfo> = emptyList()
)

data class DebloatState(
    val entries: List<DebloatEntry> = emptyList(),
    val isLoading: Boolean = false
)

// ─────────────────────────────────────────────────────────────────────────────

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val prefs = ShelterPrefs(application)
    val shelterManager = ShelterManager(application)

    val dpmFailures = ShelterManager.dpmFailures

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _debloatState = MutableStateFlow(DebloatState())
    val debloatState: StateFlow<DebloatState> = _debloatState.asStateFlow()

    /**
     * Receiver for PACKAGE_* broadcasts. Whenever a package is installed, removed,
     * or changes its enabled-state (which happens every time auto-freeze runs in the
     * background), refresh the app lists so the UI shows current state without the
     * user having to pull-to-refresh.
     */
    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_PACKAGE_ADDED ||
                action == Intent.ACTION_PACKAGE_REMOVED ||
                action == Intent.ACTION_PACKAGE_CHANGED ||
                action == Intent.ACTION_PACKAGE_REPLACED
            ) {
                refreshAll()
            }
        }
    }

    init {
        registerPackageChangeReceiver()
        initialize()
        // On first launch (or any launch where DO is active), ensure the user's default
        // expectation holds: the app can be uninstalled via Play Store. If the user later
        // toggles it off in Settings, that later value wins because DPM persists it.
        launchIo {
            runCatching {
                if (shelterManager.isDeviceOwner && !prefs.playStoreUninstallInitialized.first()) {
                    shelterManager.setSelfUninstallable(true)
                    prefs.setPlayStoreUninstallInitialized(true)
                }
            }
            // Bootstrap the AutoFreezeService if either pref is on — covers the
            // reinstall/force-stop case where BOOT_COMPLETED never fired but the
            // prefs say the service should be alive.
            runCatching {
                val needed = prefs.autoFreezeOnLock.first() || prefs.thawOnScreenOn.first()
                if (needed) AutoFreezeService.start(getApplication())
            }
        }
    }

    private fun registerPackageChangeReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        runCatching {
            val ctx: Context = getApplication()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(packageChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                ctx.registerReceiver(packageChangeReceiver, filter)
            }
        }.onFailure { Log.w("MainViewModel", "registerPackageChangeReceiver failed: $it") }
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(packageChangeReceiver) }
        super.onCleared()
    }

    // ── Init ──────────────────────────────────────────────────────────────────

    fun initialize() {
        viewModelScope.launch {
            _state.update { it.copy(phase = Phase.LOADING) }
            loadApps()  // loadApps() sets the correct phase based on current ADB/DPM state
        }
    }

    // ── Load app lists ────────────────────────────────────────────────────────

    fun refreshAll() = viewModelScope.launch { loadApps() }

    private suspend fun loadApps() = withContext(Dispatchers.IO) {
        val pm      = getApplication<Application>().packageManager
        val isOwner = shelterManager.isDeviceOwner
        val isAdb   = shelterManager.isAdbReady
        val ready   = isOwner || isAdb

        val activeList = if (ready) {
            // User-installed apps
            val userApps = shelterManager.getActiveApps()
                .mapNotNull { it.toAppInfo(pm, sheltered = false, isSystem = false) }
            // Launchable system/firmware apps that aren't sheltered — opt-in via Settings
            val sysApps = if (prefs.showSystemAppsInList.first()) {
                shelterManager.getShelterableSystemApps()
                    .filter { !shelterManager.isAppSheltered(it, isOwner) }
                    .mapNotNull { it.toAppInfo(pm, sheltered = false, isSystem = true) }
            } else {
                emptyList()
            }
            (userApps + sysApps).sortedBy { it.label.lowercase() }
        } else {
            // Not ready: HomeScreen shows setup cards instead of lists; no need to enumerate.
            emptyList()
        }

        val shelterList = if (ready) {
            shelterManager.getShelteredApps().mapNotNull { pkg ->
                @Suppress("DEPRECATION")
                val info = runCatching {
                    pm.getApplicationInfo(pkg,
                        PackageManager.MATCH_ALL or PackageManager.MATCH_UNINSTALLED_PACKAGES)
                }.getOrNull() ?: return@mapNotNull null
                val sys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val adbFrozen = runCatching {
                    pm.getApplicationEnabledSetting(pkg) ==
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                }.getOrElse { false }
                AppInfo(
                    packageName = pkg,
                    label = pm.getApplicationLabel(info).toString(),
                    isFrozen = true,
                    isSystem = sys,
                    needsAdbToThaw = adbFrozen && !isAdb
                )
            }.sortedBy { it.label.lowercase() }
        } else emptyList()

        val frozenPackages = shelterList.map { it.packageName }.toSet()
        val activeListClean = activeList.filter { it.packageName !in frozenPackages }

        _state.update {
            it.copy(
                phase = if (ready) Phase.READY else Phase.NEEDS_ADB_TCP,
                activeApps = activeListClean,
                shelterApps = shelterList
            )
        }
    }

    // ── Actions ───────────────────────────────────────────────────────────────

    /** Move a live app into the shelter (freeze it in-place, no copy). */
    fun shelterApp(packageName: String) = launchIo {
        val success = shelterManager.shelterApp(packageName, effectivePermissionsToBlock())
        if (success) {
            ActivityLog.record(getApplication(), ActivityLog.Actions.FREEZE, packageName)
        }
        loadApps()
    }

    private suspend fun effectivePermissionsToBlock(): List<String> = buildList {
        if (prefs.blockCamera.first()) add(DangerousPermissions.CAMERA)
        if (prefs.blockMicrophone.first()) add(DangerousPermissions.MICROPHONE)
        if (prefs.blockLocation.first()) {
            add(DangerousPermissions.LOCATION_FINE)
            add(DangerousPermissions.LOCATION_COARSE)
        }
        if (prefs.blockContacts.first()) {
            add(DangerousPermissions.CONTACTS_READ)
            add(DangerousPermissions.CONTACTS_WRITE)
        }
    }

    /** Bring a sheltered app back to life instantly. */
    fun unshelterApp(packageName: String) = launchIo {
        val success = shelterManager.unshelterApp(packageName)
        if (success) {
            ActivityLog.record(getApplication(), ActivityLog.Actions.THAW, packageName)
        }
        com.shelterpro.admin.DsremoAutoFreezeReceiver.cancel(getApplication(), packageName)
        loadApps()
    }

    /** Thaw the app and schedule it to auto-freeze after the given minutes. */
    fun unshelterAppWithTimer(packageName: String, durationMinutes: Int) = launchIo {
        shelterManager.unshelterApp(packageName)
        com.shelterpro.admin.DsremoAutoFreezeReceiver.schedule(
            getApplication(), packageName, durationMinutes
        )
        loadApps()
    }

    /** Thaw + launch. If the app has no launcher intent, falls back to app-details screen. */
    fun unshelterAndOpen(packageName: String) = launchIo {
        val ok = shelterManager.unshelterApp(packageName)
        loadApps()
        if (!ok) return@launchIo
        val ctx = getApplication<Application>()
        val pm = ctx.packageManager
        val intent = pm.getLaunchIntentForPackage(packageName)
            ?: android.content.Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:$packageName")
            )
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
            .onFailure { Log.w("MainViewModel", "Could not launch $packageName: $it") }
    }

    /**
     * Effective exceptions = user-picked set ∪ (recommended-protected set, if toggle on).
     * Used by every manual bulk-freeze path so the UI buttons honour both lists.
     */
    private suspend fun effectiveExceptions(): Set<String> {
        val manual = prefs.autoFreezeExceptions.first()
        val protectRecommended = prefs.protectRecommendedApps.first()
        if (!protectRecommended) return manual
        val pm = getApplication<Application>().packageManager
        val recommended = runCatching {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(PackageManager.MATCH_ALL)
                .map { it.packageName }
                .filter { ShelterManager.isRecommendedException(it) }
                .toSet()
        }.getOrElse { emptySet() }
        return manual + recommended
    }

    fun shelterAll() = launchIo {
        shelterManager.shelterAll(effectivePermissionsToBlock(), effectiveExceptions())
        ActivityLog.record(getApplication(), ActivityLog.Actions.BULK_FREEZE, "", "all")
        loadApps()
    }
    fun shelterAllUserApps() = launchIo {
        shelterManager.shelterAllUserApps(effectivePermissionsToBlock(), effectiveExceptions())
        ActivityLog.record(getApplication(), ActivityLog.Actions.BULK_FREEZE, "", "user apps")
        loadApps()
    }
    fun shelterAllSystemApps() = launchIo {
        shelterManager.shelterAllSystemApps(effectivePermissionsToBlock(), effectiveExceptions())
        ActivityLog.record(getApplication(), ActivityLog.Actions.BULK_FREEZE, "", "system apps")
        loadApps()
    }
    fun unshelterAll() = launchIo {
        shelterManager.unshelterAll()
        ActivityLog.record(getApplication(), ActivityLog.Actions.BULK_THAW, "", "all")
        loadApps()
    }

    val isDeviceOwner: Boolean get() = shelterManager.isDeviceOwner

    /** Freeze a curated pre-installed-bloat list (Chrome, Maps, Google Search, Drive, YT, YT Music, Photos, Duo, Activity History). */
    fun shelterRecommendedBloat() = launchIo {
        val targets = listOf(
            "com.android.chrome",
            "com.google.android.apps.maps",
            "com.google.android.googlequicksearchbox",
            "com.google.android.youtube",
            "com.google.android.apps.youtube.music",
            "com.google.android.apps.docs",
            "com.google.android.apps.photos",
            "com.google.android.apps.tachyon",
            "com.google.android.gms.location.history"
        )
        val pm = getApplication<android.app.Application>().packageManager
        val installed = targets.filter { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }
        installed.forEach { pkg ->
            shelterManager.shelterApp(pkg, effectivePermissionsToBlock())
        }
        ActivityLog.record(getApplication(), ActivityLog.Actions.BULK_FREEZE, "", "recommended bloat (${installed.size})")
        loadApps()
    }

    fun uninstallUserApp(packageName: String) = launchIo {
        shelterManager.uninstallUserApp(packageName)
        loadApps()
    }

    fun setAutoFreeze(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoFreezeOnLock(enabled)
            syncAutoFreezeService()
        }
    }

    fun setThawOnScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setThawOnScreenOn(enabled)
            syncAutoFreezeService()
        }
    }

    /**
     * Start the AutoFreezeService if EITHER auto-freeze-on-lock OR auto-thaw-on-unlock
     * is on; stop it if both are off. Called after any pref change that affects the service.
     */
    private suspend fun syncAutoFreezeService() {
        val needed = prefs.autoFreezeOnLock.first() || prefs.thawOnScreenOn.first()
        val ctx = getApplication<Application>()
        if (needed) AutoFreezeService.start(ctx) else AutoFreezeService.stop(ctx)
    }

    fun setSelfUninstallable(allow: Boolean) = launchIo {
        shelterManager.setSelfUninstallable(allow)
    }

    sealed class UninstallPrepareState {
        object Idle : UninstallPrepareState()
        data class Thawing(val attempted: Int) : UninstallPrepareState()
        data class Ready(val attempted: Int, val remaining: Int, val ok: Boolean) : UninstallPrepareState()
        data class Error(val message: String) : UninstallPrepareState()
    }

    private val _uninstallPrepareState = MutableStateFlow<UninstallPrepareState>(UninstallPrepareState.Idle)
    val uninstallPrepareState: StateFlow<UninstallPrepareState> = _uninstallPrepareState.asStateFlow()

    fun resetUninstallPrepareState() {
        _uninstallPrepareState.value = UninstallPrepareState.Idle
    }

    fun prepareSelfUninstall() = launchIo {
        runCatching {
            val pending = shelterManager.getShelteredApps()
            _uninstallPrepareState.value = UninstallPrepareState.Thawing(pending.size)
            val result = shelterManager.prepareSelfUninstall()
            _uninstallPrepareState.value = UninstallPrepareState.Ready(
                attempted = result.attempted,
                remaining = result.remaining,
                ok = result.completedWithinTimeout,
            )
        }.onFailure { error ->
            Log.e("MainViewModel", "prepareSelfUninstall failed: $error")
            _uninstallPrepareState.value = UninstallPrepareState.Error(error.message ?: "unknown")
        }
    }

    /** Apps eligible to be added as auto-freeze exceptions — user-installed only. */
    suspend fun loadExceptionCandidates(): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = getApplication<Application>().packageManager
        val pkgs = (shelterManager.getActiveApps() + shelterManager.getShelteredApps()).distinct()
        pkgs.mapNotNull { pkg ->
            runCatching {
                val info = pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                AppInfo(
                    packageName = pkg,
                    label = pm.getApplicationLabel(info).toString(),
                    isFrozen = false,
                    isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }.getOrNull()
        }.sortedBy { it.label.lowercase() }
    }

    fun setAutoFreezeExceptions(v: Set<String>) = launchIo {
        prefs.setAutoFreezeExceptions(v)
    }

    fun setAutoFreezeDelaySec(v: Int) = launchIo { prefs.setAutoFreezeDelaySec(v) }
    fun setExemptCurrentAppOnLock(v: Boolean) = launchIo { prefs.setExemptCurrentAppOnLock(v) }
    fun setAppLockEnabled(v: Boolean) = launchIo { prefs.setAppLockEnabled(v) }
    fun setProtectRecommendedApps(v: Boolean) = launchIo { prefs.setProtectRecommendedApps(v) }
    fun setShowSystemAppsInList(v: Boolean) = launchIo {
        prefs.setShowSystemAppsInList(v)
        loadApps()
    }
    fun setTorRoutingEnabled(v: Boolean) = launchIo { prefs.setTorRoutingEnabled(v) }

    fun setBlockCamera(v: Boolean) = viewModelScope.launch { prefs.setBlockCamera(v) }
    fun setBlockMicrophone(v: Boolean) = viewModelScope.launch { prefs.setBlockMicrophone(v) }
    fun setBlockLocation(v: Boolean) = viewModelScope.launch { prefs.setBlockLocation(v) }
    fun setBlockContacts(v: Boolean) = viewModelScope.launch { prefs.setBlockContacts(v) }
    fun setBlockInternet(v: Boolean) = viewModelScope.launch { prefs.setBlockInternet(v) }

    // ── Debloat ───────────────────────────────────────────────────────────────

    fun loadDebloatList() = launchIo {
        _debloatState.update { it.copy(isLoading = true) }
        val withStatus = DebloatRegistry.all.map { entry ->
            entry.copy(status = shelterManager.getPackageStatus(entry.packageName))
        }
        _debloatState.update { DebloatState(entries = withStatus, isLoading = false) }
    }

    fun removeDebloatPackage(packageName: String) = launchIo {
        shelterManager.debloatPackage(packageName)
        refreshDebloatEntry(packageName)
        // Also refresh the main app list — debloated packages disappear from it
        loadApps()
    }

    fun reinstallDebloatPackage(packageName: String) = launchIo {
        shelterManager.reinstallPackage(packageName)
        refreshDebloatEntry(packageName)
        loadApps()
    }

    fun removeAllDebloat() = launchIo {
        _debloatState.update { it.copy(isLoading = true) }
        _debloatState.value.entries
            .filter { it.status == com.shelterpro.model.DebloatStatus.INSTALLED }
            .forEach { shelterManager.debloatPackage(it.packageName) }
        loadDebloatList()
        loadApps()
    }

    private fun refreshDebloatEntry(packageName: String) {
        val newStatus = shelterManager.getPackageStatus(packageName)
        _debloatState.update { s ->
            s.copy(entries = s.entries.map { e ->
                if (e.packageName == packageName) e.copy(status = newStatus) else e
            })
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun launchIo(block: suspend () -> Unit) =
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { block() }.onFailure { Log.e("MainViewModel", "launchIo failed", it) }
        }

    // ── Categories ────────────────────────────────────────────────────────────

    suspend fun loadCategorizedApps(): List<ShelterCategoryHelper.CategorizedApp> =
        withContext(Dispatchers.IO) {
            val packageNames = (shelterManager.getActiveApps() + shelterManager.getShelteredApps()).distinct()
            ShelterCategoryHelper.classifyAll(getApplication(), packageNames)
        }

    fun shelterCategory(category: AppCategory) = launchIo {
        val matching = ShelterCategoryHelper.classifyAll(
            getApplication(),
            shelterManager.getActiveApps()
        ).filter { it.category == category }.map { it.appInfo.packageName }
        for (packageName in matching) {
            val ok = shelterManager.shelterApp(packageName, effectivePermissionsToBlock())
            if (ok) ActivityLog.record(getApplication(), ActivityLog.Actions.FREEZE,
                packageName, "category=${category.label}")
        }
        loadApps()
    }

    fun unshelterCategory(category: AppCategory) = launchIo {
        val matching = ShelterCategoryHelper.classifyAll(
            getApplication(),
            shelterManager.getShelteredApps()
        ).filter { it.category == category }.map { it.appInfo.packageName }
        shelterManager.unshelterBatch(matching)
        for (packageName in matching) {
            ActivityLog.record(getApplication(), ActivityLog.Actions.THAW,
                packageName, "category=${category.label}")
        }
        loadApps()
    }

    // ── Usage stats ───────────────────────────────────────────────────────────

    suspend fun loadUsageToday(): Map<String, UsageStatsHelper.UsageInfo> =
        withContext(Dispatchers.IO) { UsageStatsHelper.queryTodayUsage(getApplication()) }

    suspend fun loadUsageWindow(days: Int): Map<String, UsageStatsHelper.UsageInfo> =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis() - days.toLong() * 24L * 60L * 60L * 1000L
            UsageStatsHelper.queryUsageSince(getApplication(), startMs)
        }

    suspend fun loadLastUsedMap(): Map<String, Long> =
        withContext(Dispatchers.IO) { UsageStatsHelper.queryLastUsedMap(getApplication()) }

    suspend fun loadDataUsageWindow(days: Int): Map<String, NetworkStatsHelper.TrafficInfo> =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis() - days.toLong() * 24L * 60L * 60L * 1000L
            NetworkStatsHelper.queryUsageSince(getApplication(), startMs)
        }

    // ── Schedules ─────────────────────────────────────────────────────────────

    suspend fun loadSchedules(): List<FreezeSchedule> =
        withContext(Dispatchers.IO) { SchedulesStore.loadSchedules(getApplication()) }

    fun saveSchedule(schedule: FreezeSchedule) = launchIo {
        val existing = SchedulesStore.loadSchedules(getApplication())
            .filter { it.packageName != schedule.packageName }
        val updated = existing + schedule
        SchedulesStore.saveSchedules(getApplication(), updated)
        ScheduledFreezeReceiver.cancelAll(getApplication(), schedule.packageName)
        if (schedule.enabled) ScheduledFreezeReceiver.scheduleNext(getApplication(), schedule)
    }

    fun deleteSchedule(packageName: String) = launchIo {
        val updated = SchedulesStore.loadSchedules(getApplication())
            .filter { it.packageName != packageName }
        SchedulesStore.saveSchedules(getApplication(), updated)
        ScheduledFreezeReceiver.cancelAll(getApplication(), packageName)
    }

    // ── Presets ───────────────────────────────────────────────────────────────

    suspend fun loadPresets(): List<FreezePreset> =
        withContext(Dispatchers.IO) { SchedulesStore.loadPresets(getApplication()) }

    fun savePreset(preset: FreezePreset) = launchIo {
        val existing = SchedulesStore.loadPresets(getApplication())
            .filter { it.id != preset.id }
        SchedulesStore.savePresets(getApplication(), existing + preset)
    }

    fun deletePreset(presetId: String) = launchIo {
        val updated = SchedulesStore.loadPresets(getApplication())
            .filter { it.id != presetId }
        SchedulesStore.savePresets(getApplication(), updated)
    }

    fun applyPreset(presetId: String) = launchIo {
        val preset = SchedulesStore.loadPresets(getApplication()).firstOrNull { it.id == presetId }
            ?: return@launchIo
        for (packageName in preset.packages) {
            shelterManager.shelterApp(packageName, effectivePermissionsToBlock())
        }
        ActivityLog.record(getApplication(), ActivityLog.Actions.PRESET_APPLY, "",
            "${preset.name} (${preset.packages.size} apps)")
        loadApps()
    }

    suspend fun cyclePresetAndApply(): FreezePreset? = withContext(Dispatchers.IO) {
        val presets = SchedulesStore.loadPresets(getApplication())
        if (presets.isEmpty()) return@withContext null
        val sharedPrefs = getApplication<Application>().getSharedPreferences("tile_state", Context.MODE_PRIVATE)
        val lastIndex = sharedPrefs.getInt("last_preset_index", -1)
        val nextIndex = (lastIndex + 1) % presets.size
        sharedPrefs.edit().putInt("last_preset_index", nextIndex).apply()
        val next = presets[nextIndex]
        for (packageName in next.packages) {
            shelterManager.shelterApp(packageName, effectivePermissionsToBlock())
        }
        ActivityLog.record(getApplication(), ActivityLog.Actions.PRESET_APPLY, "",
            "${next.name} (cycle)")
        loadApps()
        next
    }

    // ── Network policy ────────────────────────────────────────────────────────

    suspend fun loadNetworkPolicies(): Map<String, NetworkPolicy> =
        withContext(Dispatchers.IO) { SchedulesStore.loadNetworkPolicies(getApplication()) }

    fun setNetworkPolicy(packageName: String, networkPolicy: NetworkPolicy) = launchIo {
        val updated = SchedulesStore.loadNetworkPolicies(getApplication()).toMutableMap()
        if (networkPolicy == NetworkPolicy.UNRESTRICTED) {
            updated.remove(packageName)
        } else {
            updated[packageName] = networkPolicy
        }
        SchedulesStore.saveNetworkPolicies(getApplication(), updated)
    }

    // ── Notification suppression ──────────────────────────────────────────────

    suspend fun loadNotificationSuppressed(): Set<String> =
        prefs.notificationSuppressPackages.first()

    fun setNotificationSuppressed(packageName: String, suppress: Boolean) = launchIo {
        val current = prefs.notificationSuppressPackages.first().toMutableSet()
        if (suppress) current.add(packageName) else current.remove(packageName)
        prefs.setNotificationSuppressPackages(current)
        ActivityLog.record(getApplication(), ActivityLog.Actions.NOTIFICATION_SUPPRESS,
            packageName, if (suppress) "on" else "off")
    }

    // ── VPN bypass ────────────────────────────────────────────────────────────

    suspend fun loadVpnBypass(): Set<String> = prefs.vpnBypassPackages.first()

    fun setVpnBypass(packageName: String, bypass: Boolean) = launchIo {
        val current = prefs.vpnBypassPackages.first().toMutableSet()
        if (bypass) current.add(packageName) else current.remove(packageName)
        prefs.setVpnBypassPackages(current)
    }

    // ── Suggestions ───────────────────────────────────────────────────────────

    data class FreezeSuggestion(
        val packageName: String,
        val label: String,
        val daysSinceUse: Long,
    )

    suspend fun loadFreezeSuggestions(): List<FreezeSuggestion> = withContext(Dispatchers.IO) {
        val thresholdDays = prefs.suggestFreezeThresholdDays.first()
        val dismissed = prefs.suggestFreezeDismissed.first()
        val cutoffMs = System.currentTimeMillis() - thresholdDays.toLong() * 24L * 60L * 60L * 1000L
        val lastUsedMap = UsageStatsHelper.queryLastUsedMap(getApplication(), lookbackDays = 180)
        val activePackages = shelterManager.getActiveApps()
        val packageManager = getApplication<Application>().packageManager
        val suggestions = mutableListOf<FreezeSuggestion>()
        for (packageName in activePackages) {
            if (packageName in dismissed) continue
            val lastUsed = lastUsedMap[packageName] ?: 0L
            if (lastUsed in 1 until cutoffMs) {
                val label = runCatching {
                    val applicationInfo = packageManager.getApplicationInfo(packageName, 0)
                    packageManager.getApplicationLabel(applicationInfo).toString()
                }.getOrElse { packageName }
                val daysSinceUse = (System.currentTimeMillis() - lastUsed) / (24L * 60L * 60L * 1000L)
                suggestions.add(FreezeSuggestion(packageName, label, daysSinceUse))
            }
        }
        suggestions.sortedByDescending { it.daysSinceUse }
    }

    fun dismissSuggestion(packageName: String) = launchIo {
        val current = prefs.suggestFreezeDismissed.first().toMutableSet()
        current.add(packageName)
        prefs.setSuggestFreezeDismissed(current)
    }

    fun setSuggestThresholdDays(days: Int) = launchIo {
        prefs.setSuggestFreezeThresholdDays(days)
    }

    // ── Activity log ──────────────────────────────────────────────────────────

    suspend fun loadActivityLog(): List<com.shelterpro.model.ActivityLogEntry> =
        ActivityLog.load(getApplication())

    fun clearActivityLog() = launchIo { ActivityLog.clear(getApplication()) }

    fun setActivityLogEnabled(enabled: Boolean) = launchIo {
        prefs.setActivityLogEnabled(enabled)
    }

    // ── Export / Import ───────────────────────────────────────────────────────

    suspend fun exportConfigJson(): String = withContext(Dispatchers.IO) {
        val json = ConfigIO.exportJson(getApplication())
        ActivityLog.record(getApplication(), ActivityLog.Actions.CONFIG_EXPORT, "",
            "${json.length} bytes")
        json
    }

    suspend fun importConfigJson(rawJson: String): Boolean = withContext(Dispatchers.IO) {
        val success = ConfigIO.importJson(getApplication(), rawJson)
        if (success) {
            ActivityLog.record(getApplication(), ActivityLog.Actions.CONFIG_IMPORT, "", "ok")
            ScheduledFreezeReceiver.rescheduleAllFromStore(getApplication())
        }
        success
    }

    fun setNotificationListenerEnabled(enabled: Boolean) = launchIo {
        prefs.setNotificationListenerEnabled(enabled)
    }

    private fun String.toAppInfo(
        pm: PackageManager,
        sheltered: Boolean,
        isSystem: Boolean = false,
        needsAdb: Boolean = false
    ): AppInfo? = runCatching {
        @Suppress("DEPRECATION")
        val info = pm.getApplicationInfo(this,
            PackageManager.MATCH_ALL or PackageManager.MATCH_UNINSTALLED_PACKAGES)
        AppInfo(
            packageName = this,
            label = pm.getApplicationLabel(info).toString(),
            isFrozen = sheltered,
            isSystem = isSystem,
            needsAdbToThaw = needsAdb
        )
    }.getOrNull()
}
