package com.shelterpro.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import android.util.Log
import com.shelterpro.ShelterApplication
import com.shelterpro.service.ShelterService

class ShelterDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        // This fires IN the work profile after provisioning is done.
        // Set a friendly profile name and start our work-profile service.
        val dpm = getManager(context)
        val who = getWho(context)
        runCatching { dpm.setProfileName(who, "ShelterPro") }

        // Auto-start ShelterService inside the work profile so it can
        // connect back to the main profile via bindDeviceAdminServiceAsUser.
        context.startService(Intent(context, ShelterService::class.java))

        Log.i(TAG, "Work profile provisioning complete — ShelterService started")
    }

    override fun onEnabled(context: Context, intent: Intent) {
        Log.i(TAG, "Device admin enabled in profile: ${ShelterApplication.isWorkProfile()}")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Log.i(TAG, "Device admin disabled")
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // On boot, restart the service in the work profile
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.LOCKED_BOOT_COMPLETED"
        ) {
            if (ShelterApplication.isWorkProfile() && ShelterApplication.isProfileOwner()) {
                context.startService(Intent(context, ShelterService::class.java))
            }
        }
    }

    companion object {
        private const val TAG = "ShelterAdmin"

        fun getComponentName(context: Context): ComponentName =
            ComponentName(context, ShelterDeviceAdminReceiver::class.java)
    }
}
