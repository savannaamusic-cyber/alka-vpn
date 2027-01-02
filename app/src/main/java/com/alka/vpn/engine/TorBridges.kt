package com.alka.vpn.engine

enum class TorConnectMode(val labelFa: String, val descFa: String) {
    AUTO_CDN(
        "خودکار",
        "اول مستقیم، نشد Snowflake، نشد obfs4"
    ),
    DIRECT(
        "مستقیم",
        "اول مستقیم، نشد پل"
    ),
    SNOWFLAKE(
        "Snowflake",
        "شبیه تماس تصویری دیده می‌شه"
    ),
    OBFS4(
        "obfs4",
        "پل‌های آماده Tor"
    ),
    MANUAL(
        "پل دستی",
        "پل خودت رو وارد کن"
    )
}

data class TorAttempt(
    val methodLabel: String,
    val bridgeLines: List<String>,
    val needsSnowflake: Boolean,
    val needsObfs4: Boolean,
    val timeoutMs: Long
)

data class BridgeParseResult(
    val lines: List<String>,
    val errorFa: String?
)

object TorBridges {

    val builtinSnowflake: List<String> = listOf(
        "snowflake 192.0.2.4:80 8838024498816A039FCBBAB14E6F40A0843051FA " +
            "fingerprint=8838024498816A039FCBBAB14E6F40A0843051FA " +
            "url=https://1098762253.rsc.cdn77.org/ " +
            "fronts=app.datapacket.com,cdn.kde.org,www.phpmyadmin.net " +
            "ice=stun:stun.epygi.com:3478,stun:stun.uls.co.za:3478," +
            "stun:stun.voipgate.com:3478,stun:stun.mixvoip.com:3478," +
            "stun:stun.telnyx.com:3478,stun:stun.hot-chilli.net:3478," +
            "stun:stun.fitauto.ru:3478,stun:stun.m-online.net:3478 " +
            "utls-imitate=hellorandomizedalpn",
        "snowflake 192.0.2.3:80 2B280B23E1107BB62ABFC40DDCC8824814F80A72 " +
            "fingerprint=2B280B23E1107BB62ABFC40DDCC8824814F80A72 " +
            "url=https://1098762253.rsc.cdn77.org/ " +
            "fronts=app.datapacket.com,cdn.kde.org,www.phpmyadmin.net " +
            "ice=stun:stun.epygi.com:3478,stun:stun.uls.co.za:3478," +
            "stun:stun.voipgate.com:3478,stun:stun.mixvoip.com:3478," +
            "stun:stun.telnyx.com:3478,stun:stun.hot-chilli.net:3478," +
            "stun:stun.fitauto.ru:3478,stun:stun.m-online.net:3478 " +
            "utls-imitate=hellorandomizedalpn"
    )

    val builtinObfs4: List<String> = listOf(
        "obfs4 209.148.46.65:443 74FAD13168806246602538555B5521A0383A1875 " +
            "cert=ssH+9rP8dG2NLDN2XuFw63hIO/9MNNinLmxQDpVa+7kTOa9/m+tGWT1SmSYpQ9uTBGa6Hw iat-mode=0",
        "obfs4 45.145.95.6:27015 C5B7CD6946FF10C5B3E89691A7D3F2C122D2117C " +
            "cert=TD7PbUO0/0k6xYHMPW3vJxICfkMZNdkRrb63Zhl5j9dW3iRGiCx0A7mPhe5T2EDzQ35+Zw iat-mode=0",
        "obfs4 146.57.248.225:22 10A6CD36A537FCE513A322361547444B393989F0 " +
            "cert=K1gDtDAIcUfeLqbstggjIw2rtgIKqdIhUlHp82XRqNSq/mtAjp1BIC9vHKJ2FAEpGssTPw iat-mode=0",
        "obfs4 212.83.43.74:443 39562501228A4D5E27FCA4C0C81A01EE23AE3EE4 " +
            "cert=PBwr+S8JTVZo6MPdHnkTwXJPILWADLqfMGoVvhZClMq/Urndyd42BwX9YFJHZnBB3H0XCw iat-mode=1",
        "obfs4 51.222.13.177:80 5EDAC3B810E12B01F6FD8050D2FD3E277B289A08 " +
            "cert=2uplIpLQ0q9+0qMFrK5pkaYRDOe460LL9WHBvatgkuRr/SL31wBOEupaMMJ6koRE6Ld0ew iat-mode=0",
        "obfs4 37.218.245.14:38224 D9A82D2F9C2F65A18407B1D2B764F130847F8B5D " +
            "cert=bjRaMrr1BRiAW8IE9U5z27fQaYgOhX1UCmOpg2pFpoMvo6ZgQMzLsaTzzQNTlm7hNcb+Sg iat-mode=0",
        "obfs4 212.83.43.95:443 BFE712113A72899AD685764B211FACD30FF52C31 " +
            "cert=ayq0XzCwhpdysn5o0EyDUbmSOx3X/oTEbzDMvczHOdBJKlvIdHHLJGkZARtT4dcBFArPPg iat-mode=1"
    )

    fun plan(mode: TorConnectMode, manualText: String): List<TorAttempt> = when (mode) {
        TorConnectMode.DIRECT -> listOf(
            directAttempt(30_000),
            snowflakeAttempt(55_000),
            obfs4Attempt(50_000),
            snowflakeAttempt(55_000),
            obfs4SubsetAttempt(50_000),
            directAttempt(30_000)
        )
        TorConnectMode.SNOWFLAKE -> listOf(
            snowflakeAttempt(70_000),
            snowflakeAttempt(70_000)
        )
        TorConnectMode.OBFS4 -> listOf(
            obfs4Attempt(70_000),
            obfs4SubsetAttempt(70_000)
        )
        TorConnectMode.MANUAL -> {
            val parsed = parseManual(manualText)
            if (parsed.lines.isEmpty()) emptyList()
            else listOf(
                TorAttempt(
                    methodLabel = "پل دستی",
                    bridgeLines = parsed.lines,
                    needsSnowflake = parsed.lines.any { transportOf(it) == "snowflake" },
                    needsObfs4 = parsed.lines.any { transportOf(it) == "obfs4" },
                    timeoutMs = 70_000
                ),
                TorAttempt(
                    methodLabel = "پل دستی",
                    bridgeLines = parsed.lines.reversed(),
                    needsSnowflake = parsed.lines.any { transportOf(it) == "snowflake" },
                    needsObfs4 = parsed.lines.any { transportOf(it) == "obfs4" },
                    timeoutMs = 70_000
                )
            )
        }
        TorConnectMode.AUTO_CDN -> listOf(
            snowflakeAttempt(55_000),
            obfs4Attempt(50_000),
            directAttempt(30_000),
            obfs4SubsetAttempt(50_000),
            snowflakeAttempt(55_000),
            directAttempt(30_000)
        )
    }

    private fun directAttempt(timeoutMs: Long) = TorAttempt(
        methodLabel = "مستقیم",
        bridgeLines = emptyList(),
        needsSnowflake = false,
        needsObfs4 = false,
        timeoutMs = timeoutMs
    )

    private fun snowflakeAttempt(timeoutMs: Long) = TorAttempt(
        methodLabel = "Snowflake",
        bridgeLines = builtinSnowflake,
        needsSnowflake = true,
        needsObfs4 = false,
        timeoutMs = timeoutMs
    )

    private fun obfs4Attempt(timeoutMs: Long) = TorAttempt(
        methodLabel = "obfs4",
        bridgeLines = builtinObfs4,
        needsSnowflake = false,
        needsObfs4 = true,
        timeoutMs = timeoutMs
    )

    private fun obfs4SubsetAttempt(timeoutMs: Long) = TorAttempt(
        methodLabel = "obfs4",
        bridgeLines = builtinObfs4.reversed(),
        needsSnowflake = false,
        needsObfs4 = true,
        timeoutMs = timeoutMs
    )

    fun transportOf(line: String): String? {
        val first = line.trim().split(Regex("\\s+")).firstOrNull()?.lowercase() ?: return null
        return when (first) {
            "obfs4", "snowflake", "webtunnel", "meek", "meek_lite" -> first
            else -> null
        }
    }

    fun parseManual(text: String): BridgeParseResult {
        val rawLines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (rawLines.isEmpty()) {
            return BridgeParseResult(emptyList(), "پلی وارد نکردی.")
        }
        val out = mutableListOf<String>()
        for ((index, raw) in rawLines.withIndex()) {
            val line = raw.removePrefix("Bridge ").removePrefix("bridge ").trim()
            val transport = transportOf(line)
            if (transport == "webtunnel" || transport == "meek" || transport == "meek_lite") {
                return BridgeParseResult(
                    emptyList(),
                    "خط ${index + 1}: پل $transport کار نمی‌کنه؛ " +
                        "پل obfs4 یا Snowflake وارد کن."
                )
            }
            val parts = line.split(Regex("\\s+"))
            val addrIndex = if (transport != null) 1 else 0
            val addr = parts.getOrNull(addrIndex)
            if (addr == null || !isValidAddrPort(addr)) {
                return BridgeParseResult(
                    emptyList(),
                    "خط ${index + 1} درست نیست؛ مثل نمونه بنویسش"
                )
            }
            val fingerprint = parts.getOrNull(addrIndex + 1)
            if (fingerprint == null || !fingerprint.matches(Regex("[0-9A-Fa-f]{40}"))) {
                return BridgeParseResult(
                    emptyList(),
                    "خط ${index + 1}: اثر‌انگشت پل نیست."
                )
            }
            if (transport == "obfs4" && parts.none { it.startsWith("cert=") }) {
                return BridgeParseResult(
                    emptyList(),
                    "خط ${index + 1}: cert= نداره."
                )
            }
            out += line
        }
        return BridgeParseResult(out, null)
    }

    private fun isValidAddrPort(addr: String): Boolean {
        val hostPort = if (addr.startsWith("[")) {
            val close = addr.indexOf(']')
            if (close < 0 || addr.getOrNull(close + 1) != ':') return false
            addr.substring(close + 2)
        } else {
            addr.substringAfterLast(':', "")
        }
        val port = hostPort.toIntOrNull() ?: return false
        if (port !in 1..65535) return false
        val host = addr.substringBeforeLast(':').trim('[', ']')
        return host.isNotBlank() && !host.contains(' ')
    }

    fun parseCmethod(line: String): Pair<String, Int>? {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 4 || parts[0] != "CMETHOD" || parts[2] != "socks5") return null
        val port = parts[3].substringAfterLast(':').toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return parts[1] to port
    }

    fun snowflakeParam(lines: List<String>, key: String): String {
        val line = lines.firstOrNull { transportOf(it) == "snowflake" } ?: return ""
        return line.split(Regex("\\s+"))
            .firstOrNull { it.startsWith("$key=") }
            ?.removePrefix("$key=")
            ?: ""
    }
}
