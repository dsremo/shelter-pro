package com.shelterpro.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.shelterpro.MainActivity
import com.shelterpro.R
import com.shelterpro.ShelterApplication
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.model.NetworkPolicy
import com.shelterpro.util.NetworkStatsHelper
import com.shelterpro.util.SchedulesStore
import com.shelterpro.util.TorRouting
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * A minimal VPN service that captures ALL outbound traffic from this profile
 * and silently drops it — effectively cutting internet access for every app
 * routed through this VPN while keeping device-owner traffic unaffected.
 *
 * Intended to be active ONLY when the work profile is "frozen" mode and the
 * user explicitly wants full network isolation (Settings > Block Internet).
 *
 * Usage:
 *   startService(Intent(ctx, NetworkVpnService::class.java))
 *   // to stop:
 *   startService(Intent(ctx, NetworkVpnService::class.java).setAction(ACTION_STOP))
 */
class NetworkVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var vpnStream: ParcelFileDescriptor.AutoCloseInputStream? = null
    private var drainThread: Thread? = null

    @Volatile
    private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopVpn()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (action != null && action != ACTION_START && action != "android.net.VpnService") {
            Log.w(TAG, "Refusing unknown intent action: $action")
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, buildNotification())
        if (vpnInterface == null) startVpn()
        return START_STICKY
    }

    private fun startVpn() {
        val torEnabled = runCatching {
            runBlocking { ShelterPrefs(applicationContext).torRoutingEnabled.first() }
        }.getOrElse { false }
        val orbotAvailable = TorRouting.isInstalled(applicationContext)
        val routeViaTor = torEnabled && orbotAvailable
        if (torEnabled && !orbotAvailable) {
            Log.w(TAG, "Tor routing requested but Orbot not installed — falling back to drop-all VPN")
            postOrbotMissingNotification()
        }
        val networkPolicyMap = runCatching {
            runBlocking { SchedulesStore.loadNetworkPolicies(applicationContext) }
        }.getOrElse { emptyMap() }
        val bypassPackages = runCatching {
            runBlocking { ShelterPrefs(applicationContext).vpnBypassPackages.first() }
        }.getOrElse { emptySet() }
        val onWifi = NetworkStatsHelper.isOnWifi(applicationContext)
        val disallowedPackages = mutableSetOf<String>()
        disallowedPackages.addAll(bypassPackages)
        for ((packageName, networkPolicy) in networkPolicyMap) {
            when (networkPolicy) {
                NetworkPolicy.BYPASS_VPN -> disallowedPackages.add(packageName)
                NetworkPolicy.UNRESTRICTED -> {}
                NetworkPolicy.WIFI_ONLY -> if (!onWifi) disallowedPackages.add(packageName)
                NetworkPolicy.CELLULAR_ONLY -> if (onWifi) disallowedPackages.add(packageName)
                NetworkPolicy.BLOCKED -> {}
            }
        }
        val iface = runCatching {
            val builder = Builder()
                .setSession("ShelterPro Network Block")
                .addAddress("10.111.222.1", 32)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
                .setBlocking(true)
            if (routeViaTor) {
                runCatching {
                    val proxyInfo = android.net.ProxyInfo.buildDirectProxy(TOR_SOCKS_HOST, TOR_SOCKS_PORT)
                    builder.setHttpProxy(proxyInfo)
                }.onFailure { Log.w(TAG, "setHttpProxy failed (Tor routing degraded): $it") }
                runCatching { builder.addDisallowedApplication(TorRouting.ORBOT_PACKAGE) }
                    .onFailure { Log.w(TAG, "addDisallowedApplication(Orbot) failed: $it") }
            }
            for (packageName in disallowedPackages) {
                runCatching { builder.addDisallowedApplication(packageName) }
                    .onFailure { Log.w(TAG, "addDisallowedApplication($packageName) failed: $it") }
            }
            builder.establish()
        }.getOrElse {
            Log.e(TAG, "VPN establish failed: $it")
            null
        }
        if (iface == null) {
            Log.e(TAG, "VPN establish returned null — likely missing VPN permission, surfacing alert")
            runCatching { startForeground(NOTIF_ID, buildFailureNotification()) }
            runCatching {
                runBlocking { ShelterPrefs(applicationContext).setBlockInternet(false) }
            }
            return
        }
        vpnInterface = iface

        // AutoCloseInputStream takes ownership of the PFD — closing the stream closes the fd.
        // stopVpn() closes the stream to unblock the read and tear the interface down atomically.
        val stream = ParcelFileDescriptor.AutoCloseInputStream(iface)
        vpnStream = stream

        running = true
        drainThread = Thread({
            val buf = ByteBuffer.allocate(32767)
            Log.i(TAG, "Drain thread started — dropping all packets")
            while (running) {
                buf.clear()
                val len = runCatching { stream.read(buf.array()) }.getOrElse { -1 }
                if (len < 0) break
                // Intentionally drop: do NOT write to an output stream.
                // This kills all network traffic routed through the VPN.
            }
            Log.i(TAG, "Drain thread exited")
        }, "vpn-drain").also { it.isDaemon = true; it.start() }
    }

    private fun stopVpn() {
        running = false
        drainThread?.interrupt()
        drainThread = null
        // Closing the stream closes the underlying PFD's fd — no need to double-close vpnInterface.
        runCatching { vpnStream?.close() }
        vpnStream = null
        vpnInterface = null
    }

    override fun onDestroy() {
        stopVpn()
        // Explicit stopForeground ensures the notification is cleared on older
        // API levels that don't auto-dismiss on service death.
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, ShelterApplication.CHANNEL_VPN)
            .setSmallIcon(R.drawable.ic_shelter_tile)
            .setContentTitle("ShelterPro")
            .setContentText("Network isolation active")
            .setOngoing(true)
            .build()
    }

    private fun buildFailureNotification(): Notification {
        val tapIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, ShelterApplication.CHANNEL_VPN)
            .setSmallIcon(R.drawable.ic_shelter_tile)
            .setContentTitle("VPN BLOCKED — tap to fix")
            .setContentText("Network isolation is OFF. Re-grant VPN permission to restore the block.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(tapIntent)
            .build()
    }

    private fun postOrbotMissingNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val tap = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, ShelterApplication.CHANNEL_VPN)
            .setSmallIcon(R.drawable.ic_shelter_tile)
            .setContentTitle("Tor routing requested — Orbot missing")
            .setContentText("Install Orbot to route traffic through Tor. Currently dropping all packets.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        runCatching { nm.notify(NOTIF_ID_ORBOT_MISSING, notif) }
    }

    override fun onRevoke() {
        Log.w(TAG, "VPN consent revoked by user/system — disabling block")
        runCatching {
            runBlocking { ShelterPrefs(applicationContext).setBlockInternet(false) }
        }
        stopVpn()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
        super.onRevoke()
    }

    sealed class StartResult {
        object Started : StartResult()
        data class NeedsConsent(val consentIntent: Intent) : StartResult()
        object Failed : StartResult()
    }

    companion object {
        const val ACTION_STOP = "com.shelterpro.VPN_STOP"
        const val ACTION_START = "com.shelterpro.VPN_START"
        private const val NOTIF_ID = 9002
        private const val NOTIF_ID_CONSENT_NEEDED = 9003
        private const val NOTIF_ID_ORBOT_MISSING = 9004
        private const val TAG = "NetworkVpnService"
        const val TOR_SOCKS_HOST = "127.0.0.1"
        const val TOR_SOCKS_PORT = 9050

        fun start(context: Context): StartResult {
            val consentIntent = VpnService.prepare(context)
            if (consentIntent != null) {
                postConsentNeededNotification(context, consentIntent)
                runCatching {
                    runBlocking { ShelterPrefs(context.applicationContext).setBlockInternet(false) }
                }
                return StartResult.NeedsConsent(consentIntent)
            }
            return runCatching {
                val intent = Intent(context, NetworkVpnService::class.java).setAction(ACTION_START)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    context.startForegroundService(intent)
                else
                    context.startService(intent)
                StartResult.Started
            }.getOrElse {
                Log.e(TAG, "VPN start failed: $it")
                StartResult.Failed
            }
        }

        private fun postConsentNeededNotification(context: Context, consentIntent: Intent) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val activityIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_REQUEST_VPN_CONSENT, true)
            }
            val tap = PendingIntent.getActivity(
                context, 0, activityIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, ShelterApplication.CHANNEL_VPN)
                .setSmallIcon(R.drawable.ic_shelter_tile)
                .setContentTitle("VPN consent needed")
                .setContentText("Tap to grant ShelterPro permission to filter network traffic.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build()
            runCatching { nm.notify(NOTIF_ID_CONSENT_NEEDED, notif) }
        }

        fun stop(context: Context) {
            // stopService() alone is a no-op while the VPN TUN binding is held by the system.
            // Sending ACTION_STOP reaches onStartCommand, which closes the interface and
            // tears the service down. The service is already foreground, so it accepts new
            // startForegroundService intents from background.
            runCatching {
                val intent = Intent(context, NetworkVpnService::class.java).setAction(ACTION_STOP)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    context.startForegroundService(intent)
                else
                    context.startService(intent)
            }
        }
    }
}
