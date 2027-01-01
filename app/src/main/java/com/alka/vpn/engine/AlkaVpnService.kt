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
 * Android VpnService host for the tunnel + the ongoing status notification.
 *
 * The TUN interface is established ONLY when an engine has a real tunnel to
 * attach (Tor after bootstrap, Xray core with its tun inbound). This service
 * never claims traffic is tunneled on its own.
 *
 * Notification: foreground-service notification showing the REAL state
 * (connecting / connected with server + exit IP/country when known) and a
 * «قطع اتصال» action that asks the ViewModel to disconnect. Removed on
 * disconnect/error. If POST_NOTIFICATIONS is denied on Android 13+ the
 * service still runs; the notification is simply not shown by the system.
 */
class AlkaVpnService : VpnService() {

    private var tunInterface: ParcelFileDescriptor? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopNow()
            ACTION_DISCONNECT -> {
                LogStore.log("service", "Disconnect requested from notification")
                // If no ViewModel is alive to tear the engine down (app was
                // closed while the VPN stayed up), stop the tunnel here:
                // a manual disconnect must always win.
                val handled = runCatching { onDisconnectRequest?.invoke() ?: false }
                    .getOrDefault(false)
                if (!handled) {
                    // No live ViewModel: tear the engine core down via the
                    // hook it registered on connect, then stop the service.
                    runCatching { engineTeardown?.invoke() }
                    stopNow()
                }
            }
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "ALKANG"
                val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
                val connected = intent.getBooleanExtra(EXTRA_CONNECTED, false)
                startForegroundWith(title, text, connected)
            }
            ACTION_START -> startForegroundWith("ALKANG", "در حال اتصال…", connected = false)
            // Null/unknown intent = system restart after process death.
            // Never resurrect a tunnel the user may have disconnected.
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Explicit manual stop: close TUN, drop notification, stop service. */
    fun stopNow() {
        closeTunnel()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    private fun startForegroundWith(title: String, text: String, connected: Boolean) {
        ensureChannel(this)
        val notification = buildNotification(this, title, text, connected)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { LogStore.log("service", "startForeground failed: ${it.message}") }
    }

    /**
     * Builds the TUN interface from user settings (DNS, MTU, split tunneling)
     * and returns it for the tunnel core. Called by an engine only once a
     * real tunnel is being established.
     */
    fun establishInterface(
        settings: AppSettings,
        dnsServers: List<String> = settings.tunnelDnsServers(),
        ipv4Address: String = "10.8.0.2",
        ipv6Address: String = "fd00:8::2"
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("ALKANG")
            .setMtu(settings.mtu)
            .addAddress(ipv4Address, 32)
            .addRoute("0.0.0.0", 0)
            .addAddress(ipv6Address, 128)
            .addRoute("::", 0)
            .setBlocking(false)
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
        // Never route our own traffic into the TUN — the cores' sockets must
        // reach the server directly or the tunnel loops. In INCLUDE mode we
        // are simply not added to the allowed list.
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

    /**
     * Closing/swiping the app from recents must NOT kill the VPN (user
     * request): the foreground service is sticky and keeps the tunnel; the
     * notification «قطع اتصال» action is how the user stops it. Only when
     * the user turned «ادامه اتصال بعد از بستن برنامه» off do we disconnect.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val keep = getSharedPreferences("alka_settings", MODE_PRIVATE)
            .getBoolean("keepVpnAfterClose", true)
        LogStore.log("service", "Task removed; keepVpnAfterClose=$keep")
        if (!keep) {
            val handled = runCatching { onDisconnectRequest?.invoke() ?: false }
                .getOrDefault(false)
            if (!handled) {
                runCatching { engineTeardown?.invoke() }
                stopNow()
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onRevoke() {
        LogStore.log("service", "VPN permission revoked by system")
        runCatching { onDisconnectRequest?.invoke() }
        stopNow()
        super.onRevoke()
    }

    override fun onDestroy() {
        closeTunnel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        /** Live service instance so engines can establish the TUN. */
        @Volatile
        var instance: AlkaVpnService? = null
            private set

        /**
         * Set by the ViewModel; invoked by the notification «قطع اتصال»
         * action. Returns true when it took over the teardown; false/null
         * makes the service stop the tunnel itself.
         */
        @Volatile
        var onDisconnectRequest: (() -> Boolean)? = null

        /**
         * Registered by whichever engine connected last; lets the service
         * stop the core/TUN from the notification even after the app (and
         * its ViewModel) was closed while the VPN stayed up.
         */
        @Volatile
        var engineTeardown: (() -> Unit)? = null

        private const val CHANNEL_ID = "alka_vpn"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.alka.vpn.START"
        const val ACTION_STOP = "com.alka.vpn.STOP"
        const val ACTION_UPDATE = "com.alka.vpn.UPDATE"
        const val ACTION_DISCONNECT = "com.alka.vpn.DISCONNECT"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_CONNECTED = "connected"

        fun start(context: Context) {
            val intent = Intent(context, AlkaVpnService::class.java).setAction(ACTION_START)
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
            }.onFailure { LogStore.log("service", "start failed: ${it.message}") }
        }

        fun stop(context: Context) {
            // Stop the live instance directly: startService() from the
            // background throws IllegalStateException on modern Android,
            // which silently swallowed ACTION_STOP and left the VPN up.
            val svc = instance
            if (svc != null) {
                svc.stopNow()
            } else {
                val intent = Intent(context, AlkaVpnService::class.java)
                    .setAction(ACTION_STOP)
                runCatching { context.startService(intent) }
            }
            runCatching {
                context.getSystemService(NotificationManager::class.java)
                    ?.cancel(NOTIFICATION_ID)
            }
        }

        /**
         * Update the ongoing notification with the real state. Safe to call
         * before the service instance exists (starts it as foreground).
         */
        fun updateNotification(
            context: Context,
            title: String,
            text: String,
            connected: Boolean
        ) {
            val appContext = context.applicationContext
            val svc = instance
            if (svc != null) {
                svc.startForegroundWith(title, text, connected)
            } else {
                val intent = Intent(appContext, AlkaVpnService::class.java)
                    .setAction(ACTION_UPDATE)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_TEXT, text)
                    .putExtra(EXTRA_CONNECTED, connected)
                runCatching {
                    if (Build.VERSION.SDK_INT >= 26) appContext.startForegroundService(intent)
                    else appContext.startService(intent)
                }.onFailure { LogStore.log("service", "notify failed: ${it.message}") }
            }
        }

        private fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID, "وضعیت اتصال ALKANG",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "وضعیت واقعی تونل VPN و دکمه قطع اتصال"
                        setShowBadge(false)
                    }
                )
            }
        }

        private fun buildNotification(
            context: Context,
            title: String,
            text: String,
            connected: Boolean
        ): Notification {
            val openIntent = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val disconnectIntent = PendingIntent.getService(
                context, 1,
                Intent(context, AlkaVpnService::class.java).setAction(ACTION_DISCONNECT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                // Always offer disconnect — also to cancel while connecting,
                // and after the app itself is closed (service keeps running).
                .addAction(0, if (connected) "قطع اتصال" else "لغو اتصال", disconnectIntent)
                .build()
        }
    }
}
