package com.shelterpro

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import com.shelterpro.admin.ShelterDeviceAdminReceiver

class ShelterApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AUTOFREEZE,
                getString(R.string.channel_autofreeze_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.channel_autofreeze_desc) }
        )
    }

    companion object {
        const val CHANNEL_AUTOFREEZE = "autofreeze"

        lateinit var instance: ShelterApplication
            private set

        val adminComponent: ComponentName
            get() = ComponentName(instance, ShelterDeviceAdminReceiver::class.java)

        fun dpm(): DevicePolicyManager =
            instance.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    }
}
