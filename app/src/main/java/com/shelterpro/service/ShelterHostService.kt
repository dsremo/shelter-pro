package com.shelterpro.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.shelterpro.IShelterHostService
import com.shelterpro.IShelterService

/**
 * Runs in the MAIN profile.
 *
 * Receives the IShelterService binder from ShelterService (work profile) and holds it
 * so the main-profile ViewModel can retrieve it without needing cross-profile permissions.
 *
 * Binding permissions: same as device admin, so only our own app + work-profile service
 * can bind to it (android:permission="android.permission.BIND_DEVICE_ADMIN" in manifest).
 */
class ShelterHostService : Service() {

    @Volatile
    private var workProfileService: IShelterService? = null

    private val binder = object : IShelterHostService.Stub() {

        override fun registerWorkProfileService(service: IShelterService?) {
            workProfileService = service
            Log.i(TAG, "Work-profile service registered: ${service != null}")
        }

        override fun getWorkProfileService(): IShelterService? = workProfileService

        override fun isConnected(): Boolean = workProfileService?.let {
            runCatching { it.ping(); true }.getOrElse { false }
        } ?: false
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        workProfileService = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ShelterHostService"
    }
}
