package com.shelterpro.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.shelterpro.R
import com.shelterpro.ShelterApplication
import java.io.FileInputStream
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
    private var drainThread: Thread? = null

    @Volatile
    private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                START_NOT_STICKY
            }
            else -> {
                startForeground(NOTIF_ID, buildNotification())
                if (vpnInterface == null) startVpn()
                START_STICKY
            }
        }
    }

    private fun startVpn() {
        runCatching {
            vpnInterface = Builder()
                .setSession("ShelterPro Network Block")
                .addAddress("10.111.222.1", 32)       // fake local address
                .addRoute("0.0.0.0", 0)                // capture all IPv4
                .addRoute("::", 0)                     // capture all IPv6
                .setBlocking(false)
                .establish()
        }.onFailure {
            Log.e(TAG, "VPN establish failed: $it")
            stopSelf()
            return
        }

        running = true
        drainThread = Thread({
            val buf = ByteBuffer.allocate(32767)
            val inStream = FileInputStream(vpnInterface!!.fileDescriptor)
            Log.i(TAG, "Drain thread started — dropping all packets")
            while (running) {
                buf.clear()
                val len = runCatching { inStream.read(buf.array()) }.getOrElse { -1 }
                if (len < 0) break
                // Intentionally drop: do NOT write to an output stream.
                // This kills all network traffic routed through the VPN.
                Thread.sleep(2)
            }
            Log.i(TAG, "Drain thread exited")
        }, "vpn-drain").also { it.isDaemon = true; it.start() }
    }

    private fun stopVpn() {
        running = false
        drainThread?.interrupt()
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val channelId = "vpn_block"
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).let { nm ->
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Network Block", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(this, channelId)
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
            val intent = Intent(context, NetworkVpnService::class.java)
            context.startService(prepare(context)?.let { return } ?: intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, NetworkVpnService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
