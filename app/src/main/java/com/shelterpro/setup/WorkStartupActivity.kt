package com.shelterpro.setup

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.shelterpro.ShelterApplication
import com.shelterpro.service.ShelterService

/**
 * Invisible trampoline activity that runs INSIDE the work profile.
 *
 * The main-profile WorkProfileManager starts this via CrossProfileApps to
 * wake up the work profile's ShelterService without requiring the user to
 * manually open the app in the work profile.
 */
class WorkStartupActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ShelterApplication.isWorkProfile()) {
            Log.i(TAG, "WorkStartupActivity: starting ShelterService in work profile")
            startService(Intent(this, ShelterService::class.java))
        }
        finish()
    }

    companion object {
        private const val TAG = "WorkStartup"
    }
}
