package com.shelterpro.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.CrossProfileApps
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import com.shelterpro.IShelterHostService
import com.shelterpro.IShelterService
import com.shelterpro.ShelterApplication
import com.shelterpro.service.ShelterHostService
import com.shelterpro.setup.WorkStartupActivity

/**
 * Manages the connection from the main profile to the work-profile ShelterService.
 *
 * Flow:
 *  1. Main profile binds locally to ShelterHostService.
 *  2. Main profile starts WorkStartupActivity inside the work profile via CrossProfileApps.
 *  3. WorkStartupActivity starts ShelterService in the work profile.
 *  4. ShelterService (Profile Owner) calls bindDeviceAdminServiceAsUser back to the main
 *     profile's ShelterHostService and registers its binder via IShelterHostService.
 *  5. Main profile retrieves the IShelterService binder from ShelterHostService.
 */
class WorkProfileManager(private val context: Context) {

    private val dpm: DevicePolicyManager = ShelterApplication.dpm()
    private val um: UserManager = context.getSystemService(Context.USER_SERVICE) as UserManager

    // ── Profile discovery ──────────────────────────────────────────────────────

    /** Returns the UserHandle of the managed (work) profile, or null if none. */
    fun getWorkProfileHandle(): UserHandle? {
        val myHandle = Process.myUserHandle()
        return um.userProfiles.firstOrNull { it != myHandle }
    }

    fun isWorkProfileSetUp(): Boolean = getWorkProfileHandle() != null

    // ── Connecting to work profile ─────────────────────────────────────────────

    /**
     * Connects to the work-profile ShelterService.
     * [onConnected] is called with a non-null service when ready, or null on failure.
     */
    fun connectToWorkProfile(onConnected: (IShelterService?) -> Unit) {
        // Step 1: Bind locally to ShelterHostService in the main profile.
        val hostConn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val host = IShelterHostService.Stub.asInterface(binder) ?: run {
                    onConnected(null); return
                }
                // Step 2: Trigger the work profile service startup.
                triggerWorkProfileStartup()
                // Step 3: Poll until the work profile registers its binder (~3 s max).
                pollForWorkService(host, onConnected)
            }

            override fun onServiceDisconnected(name: ComponentName?) = onConnected(null)
        }

        val bound = context.bindService(
            Intent(context, ShelterHostService::class.java),
            hostConn,
            Context.BIND_AUTO_CREATE
        )
        if (!bound) onConnected(null)
    }

    /** Pings the IShelterHostService up to 30 times (100 ms apart) waiting for the work-profile binder. */
    private fun pollForWorkService(host: IShelterHostService, onConnected: (IShelterService?) -> Unit) {
        Thread {
            repeat(30) {
                Thread.sleep(100)
                if (host.isConnected) {
                    onConnected(host.workProfileService)
                    return@Thread
                }
            }
            Log.w(TAG, "Timed out waiting for work-profile service")
            onConnected(null)
        }.start()
    }

    /**
     * Launches an invisible trampoline Activity inside the work profile.
     * That activity starts ShelterService, which connects back to ShelterHostService.
     */
    private fun triggerWorkProfileStartup() {
        val workHandle = getWorkProfileHandle() ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val crossProfileApps =
                    context.getSystemService(Context.CROSS_PROFILE_APPS_SERVICE) as CrossProfileApps
                val component = ComponentName(context, WorkStartupActivity::class.java)
                if (crossProfileApps.canInteractAcrossProfiles()) {
                    crossProfileApps.startMainActivity(component, workHandle)
                    return
                }
            }
        }
        // Fallback: fire an intent directly (works if the system allows it)
        runCatching {
            val intent = Intent(context, WorkStartupActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
            context.startActivity(intent)
        }
    }

    // ── Provisioning ───────────────────────────────────────────────────────────

    /** Starts the Android Work Profile provisioning wizard. */
    fun startProvisioning() {
        val intent = Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).apply {
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                ShelterApplication.adminComponent
            )
            putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_ENCRYPTION, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    companion object {
        private const val TAG = "WorkProfileManager"
    }
}
