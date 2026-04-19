package com.shelterpro.setup

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle
import com.shelterpro.MainActivity

/**
 * Entry point called by the Android provisioning system after the work profile is created.
 * Runs INSIDE the work profile.
 */
class SetupActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Provisioning is fully handled by ShelterDeviceAdminReceiver.onProfileProvisioningComplete().
        // Here we just launch the main app and close.
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(launchIntent)
        finish()
    }
}
