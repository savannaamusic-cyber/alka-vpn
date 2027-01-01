# ALKANG 3.2

Light, strong Android VPN client in the style of v2rayNG — Persian RTL UI
(Vazirmatn), a minimal home with one round connect button, dark/light
themes, and two real engines. Built with Kotlin + Jetpack Compose
(Material 3), MVVM, Coroutines and StateFlow.
applicationId stays `com.alka.vpn` (versionCode 7), so v3.2 installs as an
update over v3.1 and keeps profiles/settings.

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

## 3D crocodile

`app/src/main/assets/croc3d/` — Three.js r160 (MIT, bundled for offline use)
renders a procedural low-poly crocodile in a transparent WebView, reacting
to connection state via `window.setState(...)`. Shown in About (Home is
minimal); rendering pauses off-screen; mascot PNG fallback if WebView fails.

## Light APK

ABI splits (arm64-v8a primary, armeabi-v7a, x86_64, universal). Release
build enables minify + resource shrinking (debug APK remains the CI
deliverable; no fake signing).

## Also included

DNS manager (Auto/Custom/DoH/DoT, real DoH test, applied inside tunnel),
split tunneling per app, advanced network settings, diagnostics (public IP,
DNS timing, TLS handshake with full validation), timestamped logs with no
sensitive data. DNS resolves through the tunnel — no DNS leak; the app
itself is excluded from the TUN so core sockets never loop.

## Build

CI (`.github/workflows/android.yml`): JDK 17, builds hev-socks5-tunnel with
NDK 26, downloads pinned `libv2ray.aar`, runs unit tests + lint, builds
debug APK splits, uploads `alkang-debug-apk` artifact.
Local: download `libv2ray.aar` (AndroidLibXrayLite release v26.12.31) into
`app/libs/`, build hev-socks5-tunnel into `app/src/main/jniLibs/<abi>/`,
then `./gradlew assembleDebug`.

## Licenses

Three.js MIT · Xray-core MPL 2.0 · AndroidLibXrayLite (see upstream) ·
Arti MIT/Apache 2.0 · hev-socks5-tunnel MIT · Jetpack Compose Apache 2.0 ·
Vazirmatn OFL · Logo/mascot original artwork for ALKANG.
