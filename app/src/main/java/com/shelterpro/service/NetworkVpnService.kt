package com.shelterpro.service

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.shelterpro.R
import com.shelterpro.ShelterApplication
import java.nio.ByteBuffer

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
        if (intent?.action == ACTION_STOP) {
            // stopService() alone doesn't destroy a VpnService — the system holds a
            // binding as long as the TUN interface is open. Closing the interface
            // releases that binding and lets the service terminate.
            stopVpn()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, buildNotification())
        if (vpnInterface == null) startVpn()
        return START_STICKY
    }

    private fun startVpn() {
        val iface = runCatching {
            Builder()
                .setSession("ShelterPro Network Block")
                .addAddress("10.111.222.1", 32)       // fake local address
                .addRoute("0.0.0.0", 0)                // capture all IPv4
                .addRoute("::", 0)                     // capture all IPv6
                .setBlocking(true)
                .establish()
        }.getOrElse {
            Log.e(TAG, "VPN establish failed: $it")
            null
        }
        if (iface == null) {
            Log.e(TAG, "VPN establish returned null — likely missing VPN permission")
            stopSelf()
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

    companion object {
        const val ACTION_STOP = "com.shelterpro.VPN_STOP"
        private const val NOTIF_ID = 9002
        private const val TAG = "NetworkVpnService"

        fun start(context: Context) {
            if (VpnService.prepare(context) != null) return
            val intent = Intent(context, NetworkVpnService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(intent)
            else
                context.startService(intent)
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
