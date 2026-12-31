package com.alka.vpn.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.alka.vpn.MainActivity
import com.alka.vpn.R
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.settings.SplitMode

/**
 * Android VpnService host for the tunnel.
 *
 * The TUN interface is established ONLY when the engine has a real tunnel to
 * attach (TorEngine after Tor bootstrap, or PsiphonEngine with credentials).
 * This service never claims
 * traffic is tunneled on its own: without the engine, no interface is created
 * and no routes/DNS are changed.
 */
class AlkaVpnService : VpnService() {

    private var tunInterface: ParcelFileDescriptor? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                closeTunnel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> startForegroundWithNotification()
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "ALKA VPN", NotificationManager.IMPORTANCE_LOW)
        )
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("ALKA VPN")
            .setContentText("تونل VPN فعال است")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /**
     * Builds the TUN interface from user settings (DNS, MTU, split tunneling)
     * and returns its fd for the tunnel core to use. Called by the engine only
     * once a real tunnel is being established.
     */
    fun establishInterface(
        settings: AppSettings,
        dnsServers: List<String> = settings.tunnelDnsServers(),
        ipv4Address: String = "10.8.0.2",
        ipv6Address: String = "fd00:8::2"
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("ALKA VPN")
            .setMtu(settings.mtu)
            .addAddress(ipv4Address, 32)
            .addRoute("0.0.0.0", 0)
            .addAddress(ipv6Address, 128)
            .addRoute("::", 0)
        dnsServers.forEach { dns ->
            runCatching { builder.addDnsServer(dns) }
                .onFailure { LogStore.log("service", "Invalid DNS server skipped") }
        }
        when (settings.splitMode) {
            SplitMode.INCLUDE -> settings.splitPackages.forEach { pkg ->
                try { builder.addAllowedApplication(pkg) }
                catch (_: PackageManager.NameNotFoundException) { /* app uninstalled */ }
            }
            SplitMode.EXCLUDE -> settings.splitPackages.forEach { pkg ->
                try { builder.addDisallowedApplication(pkg) }
                catch (_: PackageManager.NameNotFoundException) { /* app uninstalled */ }
            }
            SplitMode.OFF -> Unit
        }
        // Never route our own traffic (Arti SOCKS + connectivity check) into
        // the TUN — that would loop. In INCLUDE mode we are simply not added.
        if (settings.splitMode != SplitMode.INCLUDE) {
            runCatching { builder.addDisallowedApplication(packageName) }
        }
        tunInterface = builder.establish()
        LogStore.log("service", "TUN interface ${if (tunInterface != null) "established" else "failed"}")
        return tunInterface
    }

    /** Engine took ownership of the TUN fd (detachFd); don't close it here. */
    fun markTunDetached() {
        tunInterface = null
    }

    private fun closeTunnel() {
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    override fun onRevoke() {
        LogStore.log("service", "VPN permission revoked by system")
        closeTunnel()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTunnel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        /** Live service instance so the engine can establish the TUN. */
        @Volatile
        var instance: AlkaVpnService? = null
            private set

        private const val CHANNEL_ID = "alka_vpn"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.alka.vpn.START"
        const val ACTION_STOP = "com.alka.vpn.STOP"

        fun start(context: Context) {
            val intent = Intent(context, AlkaVpnService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AlkaVpnService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
