package com.shelterpro.viewmodel

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shelterpro.admin.ShelterManager
import com.shelterpro.model.AppInfo
import com.shelterpro.model.DangerousPermissions
import com.shelterpro.model.DebloatEntry
import com.shelterpro.model.DebloatRegistry
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.service.AutoFreezeService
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

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _debloatState = MutableStateFlow(DebloatState())
    val debloatState: StateFlow<DebloatState> = _debloatState.asStateFlow()

    init {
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
            // Launchable system/firmware apps that aren't sheltered — pass owner snapshot
            // to avoid one DPM-owner IPC per system package
            val sysApps = shelterManager.getShelterableSystemApps()
                .filter { !shelterManager.isAppSheltered(it, isOwner) }
                .mapNotNull { it.toAppInfo(pm, sheltered = false, isSystem = true) }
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

        _state.update {
            it.copy(
                phase = if (ready) Phase.READY else Phase.NEEDS_ADB_TCP,
                activeApps = activeList,
                shelterApps = shelterList
            )
        }
    }

    // ── Actions ───────────────────────────────────────────────────────────────

    /** Move a live app into the shelter (freeze it in-place, no copy). */
    fun shelterApp(packageName: String) = launchIo {
        shelterManager.shelterApp(packageName, effectivePermissionsToBlock())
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
        shelterManager.unshelterApp(packageName)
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

    fun shelterAll() = launchIo {
        val exc = prefs.autoFreezeExceptions.first()
        shelterManager.shelterAll(effectivePermissionsToBlock(), exc)
        loadApps()
    }
    fun shelterAllUserApps() = launchIo {
        val exc = prefs.autoFreezeExceptions.first()
        shelterManager.shelterAllUserApps(effectivePermissionsToBlock(), exc)
        loadApps()
    }
    fun shelterAllSystemApps() = launchIo {
        shelterManager.shelterAllSystemApps(effectivePermissionsToBlock())
        loadApps()
    }
    fun unshelterAll() = launchIo { shelterManager.unshelterAll(); loadApps() }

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

    fun prepareSelfUninstall() = launchIo {
        shelterManager.prepareSelfUninstall()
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
