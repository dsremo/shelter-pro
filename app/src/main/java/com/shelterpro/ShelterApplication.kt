package com.shelterpro

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

class ShelterApplication : Application() {

    override fun onCreate() {
        super.onCreate()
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
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_VPN, "Network Block", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ADB_SETUP, "ShelterPro Setup", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "ADB setup reminders" }
        )
    }

    companion object {
        const val CHANNEL_AUTOFREEZE = "autofreeze"
        const val CHANNEL_VPN = "vpn_block"
        const val CHANNEL_ADB_SETUP = "shelter_adb_setup"
    }
}
