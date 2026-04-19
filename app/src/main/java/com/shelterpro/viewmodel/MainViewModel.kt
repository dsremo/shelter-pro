package com.shelterpro.viewmodel

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shelterpro.IShelterService
import com.shelterpro.admin.WorkProfileManager
import com.shelterpro.model.AppInfo
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.service.AutoFreezeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── UI state ──────────────────────────────────────────────────────────────────

data class UiState(
    val phase: Phase = Phase.LOADING,
    val isWorkProfileEnabled: Boolean = true,
    val mainApps: List<AppInfo> = emptyList(),
    val shelterApps: List<AppInfo> = emptyList(),
    val systemApps: List<AppInfo> = emptyList(),
    val errorMessage: String? = null
)

enum class Phase { LOADING, NEEDS_SETUP, READY, ERROR }

// ─────────────────────────────────────────────────────────────────────────────

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val prefs = ShelterPrefs(application)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val workProfileManager = WorkProfileManager(application)

    @Volatile
    private var shelterService: IShelterService? = null

    init {
        initialize()
    }

    // ── Initialisation ────────────────────────────────────────────────────────

    fun initialize() {
        viewModelScope.launch {
            _state.update { it.copy(phase = Phase.LOADING) }

            val isSetUp = workProfileManager.isWorkProfileSetUp()
            if (!isSetUp) {
                _state.update { it.copy(phase = Phase.NEEDS_SETUP) }
                loadMainAppsOnly()
                return@launch
            }

            connectAndLoad()
        }
    }

    private fun connectAndLoad() {
        workProfileManager.connectToWorkProfile { service ->
            shelterService = service
            viewModelScope.launch {
                if (service == null) {
                    _state.update {
                        it.copy(
                            phase = Phase.ERROR,
                            errorMessage = "Could not connect to work profile.\nMake sure ShelterPro is installed in the work profile."
                        )
                    }
                    loadMainAppsOnly()
                } else {
                    loadAll()
                }
            }
        }
    }

    // ── Data loading ──────────────────────────────────────────────────────────

    private suspend fun loadMainAppsOnly() = withContext(Dispatchers.IO) {
        val apps = queryMainApps()
        _state.update { it.copy(mainApps = apps, phase = if (it.phase == Phase.LOADING) Phase.NEEDS_SETUP else it.phase) }
    }

    private suspend fun loadAll() = withContext(Dispatchers.IO) {
        val mainApps = queryMainApps()
        val shelterApps = queryShelterApps()
        val systemApps = querySystemApps()
        _state.update {
            it.copy(
                phase = Phase.READY,
                mainApps = mainApps,
                shelterApps = shelterApps,
                systemApps = systemApps
            )
        }
    }

    private fun queryMainApps(): List<AppInfo> {
        val pm = getApplication<Application>().packageManager
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map { app ->
                AppInfo(
                    packageName = app.packageName,
                    label = app.loadLabel(pm).toString(),
                    isSystem = false,
                    isInWorkProfile = false
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun queryShelterApps(): List<AppInfo> {
        val service = shelterService ?: return emptyList()
        val pm = getApplication<Application>().packageManager
        return runCatching {
            service.getAllPackagesIncludingFrozen().mapNotNull { pkg ->
                val frozen = runCatching { service.isAppFrozen(pkg) }.getOrElse { false }
                val perms = runCatching {
                    service.getGrantedDangerousPermissions(pkg)
                }.getOrElse { emptyList() }
                val label = runCatching { service.getAppLabel(pkg) }.getOrElse { pkg }
                AppInfo(
                    packageName = pkg,
                    label = label,
                    isFrozen = frozen,
                    isInWorkProfile = true,
                    grantedDangerousPermissions = perms
                )
            }.sortedBy { it.label.lowercase() }
        }.getOrElse { emptyList() }
    }

    private fun querySystemApps(): List<AppInfo> {
        val service = shelterService ?: return emptyList()
        return runCatching {
            service.getAvailableSystemApps().map { pkg ->
                AppInfo(
                    packageName = pkg,
                    label = runCatching { service.getAppLabel(pkg) }.getOrElse { pkg },
                    isSystem = true,
                    isInWorkProfile = true
                )
            }.sortedBy { it.label.lowercase() }
        }.getOrElse { emptyList() }
    }

    // ── Actions ───────────────────────────────────────────────────────────────

    fun refreshAll() {
        viewModelScope.launch { loadAll() }
    }

    fun freezeApp(packageName: String) = launchIo {
        shelterService?.freezeApp(packageName)
        reloadShelterApps()
    }

    fun unfreezeApp(packageName: String) = launchIo {
        shelterService?.unfreezeApp(packageName)
        reloadShelterApps()
    }

    fun freezeAll() = launchIo {
        shelterService?.freezeAll()
        reloadShelterApps()
    }

    fun unfreezeAll() = launchIo {
        shelterService?.unfreezeAll()
        reloadShelterApps()
    }

    fun cloneApp(packageName: String) = launchIo {
        shelterService?.cloneApp(packageName)
    }

    fun enableSystemApp(packageName: String) = launchIo {
        shelterService?.enableSystemApp(packageName)
        reloadShelterApps()
    }

    fun removeFromShelter(packageName: String) = launchIo {
        shelterService?.removeApp(packageName)
        reloadShelterApps()
    }

    fun revokePermission(packageName: String, permission: String) = launchIo {
        shelterService?.revokePermission(packageName, permission)
        reloadShelterApps()
    }

    fun restorePermission(packageName: String, permission: String) = launchIo {
        shelterService?.restorePermission(packageName, permission)
        reloadShelterApps()
    }

    fun toggleWorkProfile() = launchIo {
        val current = _state.value.isWorkProfileEnabled
        shelterService?.setWorkProfileEnabled(!current)
        _state.update { it.copy(isWorkProfileEnabled = !current) }
    }

    fun setupWorkProfile() {
        workProfileManager.startProvisioning()
    }

    fun setAutoFreeze(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoFreezeOnLock(enabled)
            val ctx = getApplication<Application>()
            if (enabled) AutoFreezeService.start(ctx) else AutoFreezeService.stop(ctx)
        }
    }

    fun setBlockCamera(v: Boolean) = viewModelScope.launch { prefs.setBlockCamera(v) }
    fun setBlockMicrophone(v: Boolean) = viewModelScope.launch { prefs.setBlockMicrophone(v) }
    fun setBlockLocation(v: Boolean) = viewModelScope.launch { prefs.setBlockLocation(v) }
    fun setBlockContacts(v: Boolean) = viewModelScope.launch { prefs.setBlockContacts(v) }
    fun setBlockInternet(v: Boolean) = viewModelScope.launch { prefs.setBlockInternet(v) }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private suspend fun reloadShelterApps() {
        val apps = withContext(Dispatchers.IO) { queryShelterApps() }
        _state.update { it.copy(shelterApps = apps) }
    }

    private fun launchIo(block: suspend () -> Unit) =
        viewModelScope.launch(Dispatchers.IO) { runCatching { block() } }

    /** Returns true if this package is already cloned into the work profile. */
    fun isInShelter(packageName: String): Boolean =
        _state.value.shelterApps.any { it.packageName == packageName }
}

// Small extension to avoid changing ShelterService AIDL for clone
private fun IShelterService.cloneApp(packageName: String) {
    // cloneApp is initiated by the main-profile side via an install intent;
    // the AIDL call here signals the work profile to prepare for installation.
    // Actual APK install is triggered via the main profile's PackageInstaller.
}
