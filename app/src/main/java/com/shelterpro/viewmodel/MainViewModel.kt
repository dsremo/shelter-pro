package com.shelterpro.viewmodel

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shelterpro.admin.ShelterManager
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

// ── UI State ──────────────────────────────────────────────────────────────────

enum class Phase { LOADING, NEEDS_DEVICE_OWNER, READY }

data class UiState(
    val phase: Phase = Phase.LOADING,
    val activeApps: List<AppInfo> = emptyList(),        // live, usable apps
    val shelterApps: List<AppInfo> = emptyList(),       // frozen / dead apps
    val systemApps: List<AppInfo> = emptyList(),        // system apps eligible for sheltering
    val errorMessage: String? = null
)

// ─────────────────────────────────────────────────────────────────────────────

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val prefs = ShelterPrefs(application)
    val shelterManager = ShelterManager(application)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        initialize()
    }

    // ── Init ──────────────────────────────────────────────────────────────────

    fun initialize() {
        viewModelScope.launch {
            _state.update { it.copy(phase = Phase.LOADING) }
            if (!shelterManager.isDeviceOwner) {
                _state.update { it.copy(phase = Phase.NEEDS_DEVICE_OWNER) }
                // Still load app list so the user can see their apps
                loadApps()
                return@launch
            }
            loadApps()
            _state.update { it.copy(phase = Phase.READY) }
        }
    }

    // ── Load app lists ────────────────────────────────────────────────────────

    fun refreshAll() = viewModelScope.launch { loadApps() }

    private suspend fun loadApps() = withContext(Dispatchers.IO) {
        val pm = getApplication<Application>().packageManager
        val isOwner = shelterManager.isDeviceOwner

        // Active (live) apps — user-installed, not sheltered, visible in launcher
        val activeList = if (isOwner) {
            shelterManager.getActiveApps().mapNotNull { it.toAppInfo(pm, sheltered = false) }
        } else {
            // Without device owner, show all user apps
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .mapNotNull { it.packageName.toAppInfo(pm, sheltered = false) }
        }.sortedBy { it.label.lowercase() }

        // Sheltered (dead) apps
        val shelterList = if (isOwner) {
            shelterManager.getShelteredApps().mapNotNull { it.toAppInfo(pm, sheltered = true) }
                .sortedBy { it.label.lowercase() }
        } else emptyList()

        // System apps eligible for sheltering
        val systemList = if (isOwner) {
            shelterManager.getShelterableSystemApps()
                .mapNotNull { it.toAppInfo(pm, sheltered = shelterManager.isAppSheltered(it), isSystem = true) }
                .sortedBy { it.label.lowercase() }
        } else emptyList()

        _state.update {
            it.copy(
                phase = if (isOwner) Phase.READY else Phase.NEEDS_DEVICE_OWNER,
                activeApps = activeList,
                shelterApps = shelterList,
                systemApps = systemList
            )
        }
    }

    // ── Actions ───────────────────────────────────────────────────────────────

    /** Move a live app into the shelter (freeze it in-place, no copy). */
    fun shelterApp(packageName: String) = launchIo {
        shelterManager.shelterApp(packageName)
        loadApps()
    }

    /** Bring a sheltered app back to life instantly. */
    fun unshelterApp(packageName: String) = launchIo {
        shelterManager.unshelterApp(packageName)
        loadApps()
    }

    fun shelterAll() = launchIo { shelterManager.shelterAll(); loadApps() }
    fun unshelterAll() = launchIo { shelterManager.unshelterAll(); loadApps() }

    fun revokePermission(packageName: String, permission: String) = launchIo {
        shelterManager.revokePermission(packageName, permission)
    }

    fun restorePermission(packageName: String, permission: String) = launchIo {
        shelterManager.restorePermission(packageName, permission)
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

    private fun launchIo(block: suspend () -> Unit) =
        viewModelScope.launch(Dispatchers.IO) { runCatching { block() } }

    private fun String.toAppInfo(
        pm: PackageManager,
        sheltered: Boolean,
        isSystem: Boolean = false
    ): AppInfo? = runCatching {
        val info = pm.getApplicationInfo(this, PackageManager.GET_META_DATA)
        AppInfo(
            packageName = this,
            label = pm.getApplicationLabel(info).toString(),
            isFrozen = sheltered,
            isSystem = isSystem
        )
    }.getOrNull()
}
