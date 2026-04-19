package com.shelterpro

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.UserManager
import com.shelterpro.admin.ShelterDeviceAdminReceiver

class ShelterApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_AUTOFREEZE,
            getString(R.string.channel_autofreeze_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_autofreeze_desc)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_AUTOFREEZE = "autofreeze"

        lateinit var instance: ShelterApplication
            private set

        val adminComponent: ComponentName
            get() = ComponentName(instance, ShelterDeviceAdminReceiver::class.java)

        fun dpm(): DevicePolicyManager =
            instance.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

        /** True when this process is running inside the managed (work) profile. */
        fun isWorkProfile(): Boolean {
            val um = instance.getSystemService(Context.USER_SERVICE) as UserManager
            return um.isManagedProfile
        }

        /** True when this app is the Profile Owner of the work profile it's running in. */
        fun isProfileOwner(): Boolean =
            dpm().isProfileOwnerApp(instance.packageName)
    }
}
