package com.alka.vpn.engine

import android.content.Context
import android.os.ParcelFileDescriptor
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import hev.htproxy.TProxyService
import kotlinx.coroutines.delay
import java.io.File

object SocksTun {
    const val TUN_IPV4 = "198.18.0.1"
    const val TUN_IPV6 = "fc00::1"
    const val MAPDNS_ADDRESS = "198.18.0.2"

    @Volatile private var running = false
    @Volatile private var tunFd: Int = -1
    @Volatile private var ownerToken = 0
    private var nextToken = 0

    suspend fun start(context: Context, settings: AppSettings, socksPort: Int): Int {
        stop(context)
        val token = synchronized(this) { ++nextToken }
        ownerToken = token
        val appContext = context.applicationContext
        AlkaVpnService.start(appContext)
        var service = AlkaVpnService.instance
        val deadline = System.currentTimeMillis() + 10_000
        while (service == null && System.currentTimeMillis() < deadline) {
            delay(200)
            service = AlkaVpnService.instance
        }
        val svc = service ?: throw IllegalStateException("سرویس VPN شروع نشد")
        val pfd = svc.establishInterface(
            settings = settings,
            dnsServers = listOf(MAPDNS_ADDRESS),
            ipv4Address = TUN_IPV4,
            ipv6Address = TUN_IPV6
        ) ?: throw IllegalStateException("ساخت رابط TUN ناموفق بود (مجوز VPN؟)")
        val fd = pfd.detachFd()
        svc.markTunDetached()
        tunFd = fd

        val configFile = File(appContext.filesDir, "hev-socks5-tunnel.yml")
        configFile.writeText(hevConfig(settings.mtu, socksPort))
        try {
            val started = TProxyService.TProxyStartService(configFile.absolutePath, fd)
            if (!started) throw IllegalStateException("tun2socks شروع نشد")
            val runDeadline = System.currentTimeMillis() + 5_000
            while (!TProxyService.TProxyIsRunning() && System.currentTimeMillis() < runDeadline) {
                delay(200)
            }
            if (!TProxyService.TProxyIsRunning()) {
                throw IllegalStateException("tun2socks در حال اجرا نیست")
            }
        } catch (e: Exception) {

            stop(appContext, token)
            throw e
        }
        running = true
        LogStore.log("tun", "TUN + tun2socks running (socks :$socksPort, MTU ${settings.mtu})")
        return token
    }

    fun stop(context: Context, token: Int? = null) {
        if (token != null && token != ownerToken) return
        ownerToken = 0
        runCatching { TProxyService.TProxyStopService() }
        running = false

        val fd = tunFd
        tunFd = -1
        if (fd >= 0) {
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
                .onFailure { LogStore.log("tun", "TUN fd close failed: ${it.message}") }
        }
        runCatching { AlkaVpnService.stop(context.applicationContext) }
    }

    private fun hevConfig(mtu: Int, socksPort: Int): String = """
        tunnel:
          name: tun0
          mtu: $mtu
          ipv4: $TUN_IPV4
          ipv6: '$TUN_IPV6'
          icmp: 'off'
        socks5:
          port: $socksPort
          address: 127.0.0.1
          udp: 'udp'
          domain-address-type: unspec
        mapdns:
          address: $MAPDNS_ADDRESS
          port: 53
          network: 100.64.0.0
          netmask: 255.192.0.0
          cache-size: 10000
        misc:
          log-level: warn
          connect-timeout: 10000
    """.trimIndent() + "\n"
}
