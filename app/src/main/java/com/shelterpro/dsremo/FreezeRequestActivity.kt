package com.shelterpro.dsremo

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.shelterpro.admin.ShelterManager

/**
 * External callers (dsremo-shield, automation scripts via Activity start, etc.) launch
 * this activity with an Intent extra `package_name`. The user sees a confirmation
 * dialog ("Freeze com.foo.bar?") and either accepts or declines. On accept we
 * call ShelterManager.shelterApp via the standard DPM API.
 *
 * Why an Activity rather than a BroadcastReceiver: an Activity surfaces a
 * confirmation dialog so a malicious app calling this can't silently freeze
 * the user's WhatsApp / banking app etc. The user explicitly authorises each call.
 */
class FreezeRequestActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val targetPackage = intent.getStringExtra(EXTRA_PACKAGE_NAME)?.takeIf { it.isNotBlank() }
        if (targetPackage == null) {
            Log.w(TAG, "FreezeRequest with no package_name extra — ignoring")
            finish()
            return
        }
        val callerLabel = callingPackage ?: "an external app"
        showConfirmation(targetPackage, callerLabel)
    }

    private fun showConfirmation(targetPackage: String, callerLabel: String) {
        val message = StringBuilder()
            .append("$callerLabel is requesting to freeze the app:\n\n")
            .append(targetPackage)
            .append("\n\nFrozen apps can't run, post notifications, or appear in the launcher until you unfreeze them from ShelterPro.")
            .toString()
        val dialog = AlertDialog.Builder(this)
            .setTitle("Freeze this app?")
            .setMessage(message)
            .setPositiveButton("Freeze") { _: DialogInterface, _: Int ->
                executeFreeze(targetPackage)
                finish()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .create()
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.decorView?.filterTouchesWhenObscured = true
        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.filterTouchesWhenObscured = true
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.filterTouchesWhenObscured = true
    }

    private fun executeFreeze(targetPackage: String) {
        val shelter = ShelterManager(applicationContext)
        val result = runCatching { shelter.shelterApp(targetPackage) }.getOrDefault(false)
        Log.i(TAG, "external freeze request for $targetPackage → success=$result")
    }

    companion object {
        private const val TAG = "FreezeRequestActivity"
        const val EXTRA_PACKAGE_NAME = "package_name"
    }
}
