package com.shelterpro.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.shelterpro.feature.NotificationSnoozeStore
import com.shelterpro.model.ShelterPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class ShelterNotificationListenerService : NotificationListenerService() {

    @Volatile
    private var suppressedPackages: Set<String> = emptySet()

    @Volatile
    private var snoozedPackagesUntilMs: Map<String, Long> = emptyMap()

    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        refreshSuppressedListAsync()
        refreshSnoozedMapAsync()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val packageNameForNotification = notification.packageName
        val isSnoozedInMemory = snoozedPackagesUntilMs[packageNameForNotification]?.let { it > System.currentTimeMillis() } == true
        if (packageNameForNotification in suppressedPackages || isSnoozedInMemory) {
            runCatching { cancelNotification(notification.key) }
                .onFailure { error -> Log.w(TAG, "cancelNotification failed: $error") }
        }
        refreshSnoozedMapAsync()
        if (suppressedPackages.isEmpty()) refreshSuppressedListAsync()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        refreshScope.cancel()
    }

    private fun refreshSuppressedListAsync() {
        refreshScope.launch {
            suppressedPackages = runCatching {
                ShelterPrefs(applicationContext).notificationSuppressPackages.first()
            }.getOrElse { emptySet() }
        }
    }

    private fun refreshSnoozedMapAsync() {
        refreshScope.launch {
            snoozedPackagesUntilMs = runCatching {
                NotificationSnoozeStore.load(applicationContext)
                    .mapValues { (_, snooze) -> snooze.snoozeUntilEpochMs }
            }.getOrElse { emptyMap() }
        }
    }

    companion object {
        private const val TAG = "ShelterNotifListener"
    }
}
