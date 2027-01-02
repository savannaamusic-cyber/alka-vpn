# ALKANG 5.0.0

Light, strong Android VPN client in the style of v2rayNG — Persian RTL UI
(Vazirmatn), a minimal home with one round connect button, dark/light
themes, and four real engines. Built with Kotlin + Jetpack Compose
(Material 3), MVVM, Coroutines and StateFlow.
applicationId stays `com.alka.vpn` (versionCode 42), so v5.0.0 installs as
an update over earlier versions and keeps profiles/settings.

**5.0.0:** Engines checked against official sources and kept on the
latest stable releases: AndroidLibXrayLite v26.12.31, arti-mobile
1.7.0.1, lyrebird 0.10.2, Snowflake v2.15.5, usque v5.0.0 (WARP
MASQUE), ByeDPI and hev-socks5-tunnel pinned to current upstream.
Sensitive stored data (configs, subscriptions, WARP account, manual
bridges, CDN lists, routing domains) is encrypted with AES-256-GCM
using an Android Keystore key, with automatic migration of older
plain data. Combined mode labels its Tor step as Tor with CDN
(Snowflake fronts from the CDN domain list). Connect sounds are
synthesized in-app, so no large raw audio files ship in the APK.

**4.2.0:** Combined mode tries WARP auto,
then Tor with bridges, then the selected config (no DPI). Faster,
more reliable connection attempts with smarter retries and health
checks; a more natural, polished red rocker switch. Telegram link
(t.me/PVALKA) in About; no 3D crocodile.

**4.0.0:** Bigger native red rocker. WARP has four manual modes
(auto, MASQUE, WireGuard, Cloudflare direct) in Settings, with an
optional CDN combination (built-in plus user IPs as alternate
endpoints, user domains as SNI/front). Auto tries MASQUE, WireGuard,
Cloudflare direct and MASQUE direct with backoff, verifying inside
the tunnel before reporting connected. Home only shows the switch,
speed, exit location with flag and the current method; all
connection settings live in Settings.

**3.9.0:** Settings is now seven collapsible categories (connection,
WARP, Tor and bridges, CDN, DPI, configs, app) with a one-line summary
each; nothing was removed, options only moved (config ports, mux,
sniffing, routing rules and friends now live under the configs
category). The More tab is grouped too: tools (real speed test, exit
location with flag, diagnostics, logs), traffic (split tunneling,
DNS) and app (advanced, about).

**3.8.1:** WARP MASQUE and WARP WireGuard are separate, clearly
visible choices in Settings under "connection method"; all Persian
UI text rewritten short and plain.

**3.8.0:** home is minimal again (small header, status, the native
red rocker switch, one method line and one exit-location line with
flag; timer/traffic only as one small line while connected, plus a
real in-tunnel speed test). Connection methods (combined, auto,
V2Ray, Tor, WARP, DPI and their sub-modes) live in Settings under
"connection method". Colors are back to the original black/emerald
palette.

**3.7.0:** WARP now has two real modes: MASQUE (usque, MIT, compiled
in CI from pinned source, separate on-device account, local SOCKS5
behind tun2socks, QUIC with HTTP/2 fallback, connected only after
trace confirms warp=on) and WireGuard. Combined auto mode tries
DPI, then WARP MASQUE, then WARP WireGuard, then Tor CDN/bridges
until one really connects. CDN settings: automatic built-in lists
or manual edge IP/CIDR and front-domain lists; manual IPs are tried
as WARP endpoints and manual domains are used as Snowflake fronts
and MASQUE SNI. New navy home with a glowing power button, real
timer and traffic cards, engine pills and a floating bottom bar.

**3.6.0:** Cloudflare WARP and ByeDPI engines in Settings, next to
V2Ray and Tor. WARP registers its own free account on the device
(same public registration API the open-source wgcf tool uses; the
WireGuard private key is generated on the device and stored only in
the app's private storage, never shared) and connects through the
Xray core's WireGuard outbound with a direct TUN. Connected is shown
only after Cloudflare's trace endpoint confirms `warp=on` through the
tunnel. Traffic is encrypted to Cloudflare and the exit IP changes,
but Cloudflare sees connection destinations, the exit country cannot
be chosen, and the unofficial registration method may stop working
one day. ByeDPI (hufrea/byedpi, MIT) is compiled from pinned source
in CI and runs as a local SOCKS5 proxy behind the existing tun2socks,
with simple Persian presets (auto / split / disorder / fake). DPI
does not change the IP and does not encrypt traffic; it only bypasses
DPI filtering, so it is fast but cannot open IP-blocked services.

**3.5.0:** Tor CDN/bridge modes in Settings (auto: direct, then Snowflake,
then obfs4; or direct / Snowflake / obfs4 / manual bridge lines). Built-in
Snowflake and obfs4 bridges come from the Tor Project
(bridges.torproject.org/moat/circumvention/builtin); pluggable transports
run as standalone lyrebird (obfs4) and Snowflake client
binaries compiled in CI from pinned Tor Project sources. Bridges help when direct Tor is
blocked; they do not make Tor faster.

**3.2:** full v2rayNG tools menu in the configs section (restart
service, delete group / duplicates / invalid-after-test, export group to
clipboard, find selected config, sort by test results, TCPing, real-delay
test, update current/all subscriptions), subscription group chips,
masked addresses + orange protocol labels, bottom play/stop status bar,
separate config-name and exit-location lines on Home, glossy spider
connect button, and the VPN keeps running when the app is closed
(sticky foreground service, `stopWithTask=false`, notification disconnect
action; Settings toggle, default on). If another app's VPN is active,
ALKANG asks before connecting instead of silently replacing it, and the
watchdog only reconnects when the tunnel is really dead.

**3.1 fixes:** flat outbound `settings` for all protocols (Xray-core
>= v26.12.22 removed `settings.vnext`/`settings.servers`; verified against
XTLS/Xray-core `infra/conf`), minimal home (just the connect button),
cancellable connect attempt, hard connect timeouts (V2Ray <= 25 s,
Tor <= 90 s), bounded auto-reconnect (max 3 tries), short Persian errors
(raw core text only in Logs).

## Engines (all real, never fake CONNECTED)

- **V2Ray / Xray** — Xray-core via AndroidLibXrayLite (`libv2ray.aar`,
  pinned release downloaded in CI). The TUN fd is handed straight to the
  core's `tun` inbound (`startLoop(config, tunFd)`), exactly like v2rayNG;
  a local SOCKS inbound stays up for exit-location/speed/health checks.
  Connected only after the core is running **and** a real request through
  the tunnel (`measureDelay`) succeeds. Routing bypasses private ranges via
  explicit CIDRs (no geoip.dat/geosite.dat dependency), DNS (port 53) goes
  through the proxy, and an explicit catch-all rule sends the rest to the
  proxy. Per-server ping uses `measureOutboundDelay` with a stripped
  speedtest-style config (no inbounds/routing/DNS), like v2rayNG.
- **Tor (free)** — Arti (`org.torproject:arti-mobile`) + hev-socks5-tunnel.
  Connected only after `check.torproject.org` confirms `IsTor: true`.

### Auto-switch to Tor

When there is **no V2Ray config** (none imported or none selected), ALKANG
automatically switches to Tor and says so in the UI
(«Tor (خودکار — کانفیگی نیست)»). Importing/selecting a config switches to
V2Ray. Settings offers Auto (recommended) / V2Ray / Tor (always).

## V2Ray configs section (v2rayNG-style)

Separate «کانفیگ‌ها» tab: server list with flag, name, protocol/address and
**colored real ping**, radio select, long-press/menu delete with
confirmation, "+" menu to import from clipboard, manual paste
(`vless://`/`vmess://`/`trojan://`/`ss://`, multi-line), or subscription
URL (base64 or plain; add/update/delete), ping one/all (max 4 concurrent),
search, sort by ping, view/edit config details, copy share link.

## Connect button & theme

- **Round spider button**: plain circle with a colored ring and a small
  spider in the middle. No motion animation — only color: neutral ->
  amber (connecting) -> **green** (connected), **red** on failure, then
  back to neutral. Tapping while connecting **cancels** the attempt.
  Persian label («وصل شو» / «لغو» / «قطع کن») + haptics. Home is minimal:
  just this button, one status line, one engine/server line.
- **Dark/light switch** (Uiverse sun/moon switch recreated in Canvas with
  the exact CSS colors/proportions): sky capsule + sun + clouds in light,
  navy capsule + spotted moon + stars in dark, springy motion. The whole
  app supports both themes; the choice is saved and the switch lives in the
  home header and Settings.

## Notification

Foreground-service notification with the **real** state: connecting, then
connected with engine/server name and exit IP/country/city when known, plus
a «قطع اتصال» (disconnect) action. Updated on exit-location enrichment and
removed on disconnect/error. `POST_NOTIFICATIONS` (Android 13+) is asked
once before connecting; denial never blocks or crashes the tunnel.

## No-disconnect watchdog

While connected with auto-reconnect on, ALKANG health-checks the real
engine (Xray core + SOCKS + delay probe; Tor SOCKS) every 25 s and listens
for network changes; on failure it reconnects with backoff, **at most 3 attempts**, then stops
and tells the user instead of retrying forever.
For a full kill switch, enable Android's "Always-on VPN" + "Block
connections without VPN" for ALKANG (shortcut in Settings).

## Accurate location & speed

After connecting, exit IP / country / city / ISP are queried **through the
tunnel** (ip-api.com, fallbacks ipapi.co / ipify) and shown with flag, in
the app and in the notification. Up/down speeds are real TrafficStats
deltas; the speed-test button downloads through the tunnel and reports
honest Mbps.


## Light APK

ABI splits (arm64-v8a primary, armeabi-v7a, x86_64, universal). Release
build enables minify + resource shrinking and is signed with ALKANG's own
upload key (see Signing).

## Also included

DNS manager (Auto/Custom/DoH/DoT, real DoH test, applied inside tunnel),
split tunneling per app, advanced network settings, diagnostics (public IP,
DNS timing, TLS handshake with full validation), timestamped logs with no
sensitive data. DNS resolves through the tunnel — no DNS leak; the app
itself is excluded from the TUN so core sockets never loop.

## Build

CI (`.github/workflows/android.yml`): JDK 17, builds hev-socks5-tunnel with
NDK 26, downloads pinned `libv2ray.aar`, runs unit tests + lint, builds
signed release APK splits + AAB, verifies signatures with apksigner and
jarsigner, uploads `alkang-release-apk` and `alkang-release-aab` artifacts.
Local: download `libv2ray.aar` (AndroidLibXrayLite release v26.12.31) into
`app/libs/`, build hev-socks5-tunnel into `app/src/main/jniLibs/<abi>/`,
then `./gradlew assembleDebug`.

## Signing

Release builds are signed with ALKANG's own dedicated upload key
(RSA 4096, SHA-256, PKCS12, certificate valid until 2056), unique to this
application and never shared with any other app. The keystore and its
password live only in GitHub Actions secrets
(`ALKANG_KEYSTORE_BASE64` / `ALKANG_KEYSTORE_PASSWORD` / `ALKANG_KEY_ALIAS`);
CI fails instead of producing an unsigned release, verifies the APK with
apksigner and the AAB with jarsigner, and deletes the keystore from the
runner afterwards.

Upload-key certificate SHA-256 fingerprint:
`AF:1D:31:80:D5:06:3E:78:E0:F1:92:0E:47:2C:CC:B0:1C:B0:8D:60:D7:23:D5:25:3F:26:39:4C:72:B7:4D:31`

For Google Play publication, enroll in Play App Signing on first AAB
upload: this key remains the upload key, while Google generates and holds
the separate app signing key that signs the APKs delivered to users.

## Licenses

Xray-core MPL 2.0 · AndroidLibXrayLite (see upstream) ·
Arti MIT/Apache 2.0 · hev-socks5-tunnel MIT · Jetpack Compose Apache 2.0 ·
Vazirmatn OFL · Logo/mascot original artwork for ALKANG.

Licenses: ByeDPI core by hufrea (MIT), compiled from source in CI.
