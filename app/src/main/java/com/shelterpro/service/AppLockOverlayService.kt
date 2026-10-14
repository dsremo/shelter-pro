package com.shelterpro.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.shelterpro.MainActivity
import com.shelterpro.model.ShelterPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppLockOverlayService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var lockedPackages: Set<String> = emptySet()
    @Volatile private var overlayEnabled: Boolean = false
    @Volatile private var lastVerifiedPackage: String? = null
    @Volatile private var lastVerifiedAtMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                flags = AccessibilityServiceInfo.DEFAULT or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
        }
        serviceInfo = info
        refreshPrefs()
    }

    private fun refreshPrefs() {
        serviceScope.launch {
            val prefs = ShelterPrefs(applicationContext)
            lockedPackages = prefs.appLockLockedPackages.first()
            overlayEnabled = prefs.appLockOverlayEnabled.first()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        refreshPrefs()
        if (!overlayEnabled) return
        val foregroundPackage = event.packageName?.toString() ?: return
        if (foregroundPackage == packageName) return
        if (foregroundPackage !in lockedPackages) return
        val now = System.currentTimeMillis()
        if (foregroundPackage == lastVerifiedPackage && (now - lastVerifiedAtMs) < VERIFY_TTL_MS) return
        triggerBiometricGate(foregroundPackage)
    }

    private fun triggerBiometricGate(packageNameToGate: String) {
        runCatching {
            performGlobalAction(GLOBAL_ACTION_HOME)
            val gateIntent = Intent(applicationContext, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(EXTRA_GATE_PACKAGE, packageNameToGate)
            }
            applicationContext.startActivity(gateIntent)
            lastVerifiedPackage = packageNameToGate
            lastVerifiedAtMs = System.currentTimeMillis()
        }
    }

    fun markVerified(packageNameVerified: String) {
        lastVerifiedPackage = packageNameVerified
        lastVerifiedAtMs = System.currentTimeMillis()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        const val EXTRA_GATE_PACKAGE = "com.shelterpro.extra.GATE_PACKAGE"
        private const val VERIFY_TTL_MS: Long = 30_000L
    }
}
