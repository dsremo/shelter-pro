package com.shelterpro.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.shelterpro.service.AutoFreezeService

class ShelterDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        Log.i(TAG, "Device admin enabled")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Log.i(TAG, "Device admin disabled")
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.LOCKED_BOOT_COMPLETED"
        ) {
            AutoFreezeService.start(context)
        }
    }

    companion object {
        private const val TAG = "ShelterAdminReceiver"

        fun getComponentName(context: Context) =
            ComponentName(context, ShelterDeviceAdminReceiver::class.java)
    }
}
