# ALKANG

Light, strong Android VPN client in the style of v2rayNG — Persian RTL UI,
a procedural **3D crocodile (Three.js)**, big animated connect button, and
three real engines. Built with Kotlin + Jetpack Compose (Material 3), MVVM,
Coroutines and StateFlow. applicationId stays `com.alka.vpn`, so v2.0 installs
as an update over ALKA VPN v1.2 (profiles/settings are kept).

## Engines (all real, never fake CONNECTED)

- **V2Ray / Xray** — Xray-core via AndroidLibXrayLite (`libv2ray.aar`,
  pinned release downloaded in CI). Import `vless://`, `vmess://`,
  `trojan://`, `ss://` links from clipboard/manual paste, or subscription
  URLs; server list with **real ping** (`measureOutboundDelay`), tap to
  select, long-press to delete. Connected only after core running + real
  delay measurement through the tunnel. Routing bypasses private ranges via
  explicit CIDRs (no geoip.dat dependency).
- **Tor (free)** — Arti (`org.torproject:arti-mobile`) + hev-socks5-tunnel.
  Connected only after `check.torproject.org` confirms `IsTor: true`.
- **Psiphon** — honest stub: needs PropagationChannelId/SponsorId issued by
  Psiphon Inc. (sponsor@psiphon.ca) + tunnel-core AAR; until then it reports
  "configuration required" and never fakes a tunnel.

## No-disconnect watchdog

While connected with auto-reconnect on, ALKANG health-checks the local SOCKS
port every 25 s and listens for network changes; on failure it reconnects
with exponential backoff (2 s → 30 s cap) until the tunnel is back or the
user disconnects manually. For a full kill switch, enable Android's
"Always-on VPN" + "Block connections without VPN" for ALKANG (shortcut in
Settings).

## Accurate location & speed

After connecting, exit IP / country / city / ISP are queried **through the
tunnel** (ip-api.com, fallbacks ipapi.co / ipify) and shown with flag.
Up/down speeds are real TrafficStats deltas; the speed-test button downloads
through the tunnel and reports honest Mbps.

## 3D crocodile

`app/src/main/assets/croc3d/` — Three.js r160 (MIT, bundled for offline use)
renders a procedural low-poly crocodile (body, toothed snout, tail, legs,
eyes, spikes) in a transparent WebView. States via JS bridge
`window.setState('idle'|'connecting'|'connected')`: idle breathing + tail
sway + blink; connecting eyes glow + energy ring + particles; connected
happy bounce + fast tail wag + green glow. Rendering pauses off-screen;
mascot PNG fallback if WebView fails.

## Light APK

ABI splits (arm64-v8a primary, armeabi-v7a, x86_64, universal). The arm64
APK is the one to install on modern phones and is far smaller than the old
universal build. Release build enables minify + resource shrinking
(debug APK remains the CI deliverable; no fake signing).

## Also included

DNS manager (Auto/Custom/DoH/DoT, real DoH test, applied inside tunnel),
split tunneling per app, advanced network settings, diagnostics (public IP,
DNS timing, TLS handshake with full validation), timestamped logs with no
sensitive data. DNS resolves through the tunnel (Xray DNS / Tor mapdns) —
no DNS leak; the app itself is excluded from the TUN to avoid loops.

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
