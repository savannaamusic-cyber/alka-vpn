package com.croco.vpn.monitor

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class IpStatus(val ipv4: String?, val ipv6: String?, val interfaceName: String?)

object NetworkMonitor {

    fun ipStatus(): IpStatus {
        var v4: String? = null
        var v6: String? = null
        var iface: String? = null
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val ni = interfaces.nextElement()
                if (!ni.isUp || ni.isLoopback) continue
                val addrs = ni.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                    when (addr) {
                        is Inet4Address -> if (v4 == null) { v4 = addr.hostAddress; iface = ni.name }
                        is Inet6Address -> if (v6 == null) { v6 = addr.hostAddress?.substringBefore('%'); if (iface == null) iface = ni.name }
                    }
                }
            }
        }
        return IpStatus(v4, v6, iface)
    }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun transportName(context: Context): String {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return "Unknown"
        val network = cm.activeNetwork ?: return "None"
        val caps = cm.getNetworkCapabilities(network) ?: return "Unknown"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }
    }

    suspend fun publicIp(): String = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("https://api.ipify.org").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 8000
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }.trim()
            conn.disconnect()
            text.ifBlank { "Unavailable" }
        }.getOrElse { "Unavailable (${it.message ?: "network error"})" }
    }

    data class DnsResolveResult(val ok: Boolean, val latencyMs: Long, val detail: String)

    suspend fun resolveHost(host: String): DnsResolveResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        runCatching {
            val addrs = InetAddress.getAllByName(host)
            val latency = System.currentTimeMillis() - started
            DnsResolveResult(true, latency, addrs.joinToString(", ") { it.hostAddress ?: "?" })
        }.getOrElse {
            DnsResolveResult(false, System.currentTimeMillis() - started, it.message ?: "Resolution failed")
        }
    }

    data class TlsResult(val ok: Boolean, val detail: String)

    /** Real TLS handshake with full certificate validation (no bypass). */
    suspend fun tlsHandshake(host: String, port: Int = 443): TlsResult = withContext(Dispatchers.IO) {
        runCatching {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val socket = factory.createSocket(host, port) as SSLSocket
            socket.soTimeout = 8000
            socket.startHandshake()
            val session = socket.session
            val cert = session.peerCertificates.firstOrNull() as? X509Certificate
            val detail = buildString {
                append("Protocol: ${session.protocol}\n")
                append("Cipher: ${session.cipherSuite}\n")
                if (cert != null) {
                    append("Subject: ${cert.subjectX500Principal.name}\n")
                    append("Issuer: ${cert.issuerX500Principal.name}\n")
                    append("Expires: ${cert.notAfter}")
                }
            }
            socket.close()
            TlsResult(true, detail)
        }.getOrElse { TlsResult(false, "TLS handshake failed: ${it.message ?: it.javaClass.simpleName}") }
    }

    fun totalRxBytes(): Long = TrafficStats.getTotalRxBytes()
    fun totalTxBytes(): Long = TrafficStats.getTotalTxBytes()

    fun formatSpeed(bytesPerSecond: Long): String = when {
        bytesPerSecond < 1024 -> "$bytesPerSecond B/s"
        bytesPerSecond < 1024 * 1024 -> String.format("%.1f KB/s", bytesPerSecond / 1024.0)
        else -> String.format("%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0))
    }
}
