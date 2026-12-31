# ALKA VPN

Premium gaming-inspired Android VPN client with an animated crocodile mascot,
built with Kotlin + Jetpack Compose (Material 3), MVVM, Coroutines and StateFlow.

![ALKA mascot](app/src/main/res/drawable-nodpi/alka_connected.png)

## Screenshots

<!-- Add device screenshots here: Home (resting/connecting/connected), DNS, Advanced. -->

## What's real today

- **Animated mascot** (original artwork): resting breathing idle, wake-up glow
  while connecting, victory bounce + energy particles when connected.
- **Signature connect button**: rotating neon sweep ring, pulsing glow,
  expanding energy waves, haptics, double-tap protection. It only shows
  CONNECTED when the engine confirms a tunnel — never optimistically.
- **DNS Manager**: Auto / Custom / DNS-over-HTTPS / DNS-over-TLS, provider
  presets (Cloudflare, Google, Quad9, AdGuard), IP/URL/hostname validation,
  and a **real DoH test query** with latency. Settings are clearly labeled as
  applied inside the tunnel, not device-wide.
- **Advanced settings**: real IPv4/IPv6/interface status, MTU validation
  (1280–1500), auto-reconnect, connection timeout, proxy fields (stored;
  applied only if the engine supports them), VPN permission status.
- **Split tunneling**: real launchable-apps list with icons and search,
  include/exclude modes, persisted per-app selection.
- **Network diagnostics**: connectivity, transport, public IP, DNS resolution
  timing — all measured live, nothing fabricated.
- **TLS diagnostics**: real handshake showing protocol, cipher and certificate
  details, with full certificate validation preserved. No domain impersonation,
  no validation bypass.
- **Connection logs**: timestamped in-app log, share/clear, no sensitive data.
- **Servers**: honest state. With Tor, the real exit IP is shown after
  connecting (verified via check.torproject.org); ALKA never fabricates
  locations or latency.
- **Speed/duration**: real `TrafficStats` deltas, shown only while connected.

## Tor engine (default — really connects, free)

ALKA VPN connects for real through the **Tor network**, which is free and
open to anyone — no account, no credentials:

- **Arti** (`org.torproject:arti-mobile`, the official Tor client in Rust,
  via the Guardian Project maven repo) runs a local SOCKS5 proxy.
- **hev-socks5-tunnel** (tun2socks, MIT) forwards the Android TUN interface
  into that SOCKS proxy. DNS uses hev's *mapdns*, so name resolution happens
  through Tor — no DNS leak.
- CONNECTED is shown only after bootstrap **and** a real request through
  Tor to `check.torproject.org/api/ip` returns `IsTor: true`; the exit IP
  shown in the app comes from that check.
- Expect slower speeds than a commercial VPN, and some sites block Tor
  exit relays. First bootstrap can take up to a minute.

Pick the engine in **تنظیمات → موتور VPN**: *Tor (رایگان)* is the default;
*V2Ray/Xray* uses your own configs; *Psiphon* remains an alternative (below).

## V2Ray / Xray engine (v1.2 — bring your own config)

A v2rayNG-style section (**کانفیگ‌ها** tab) powered by real **Xray-core**
via [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite)
(`libv2ray.aar`, pinned release downloaded in CI into `app/libs/`):

- Import share links from clipboard or paste: `vless://`, `vmess://`,
  `trojan://`, `ss://` (incl. REALITY, WS/gRPC/HTTPUpgrade/XHTTP, TLS).
- Subscription URLs (base64 list) with add/update; profiles persist locally.
- Real per-server ping via `measureOutboundDelay`; no bundled/fake servers —
  you add your own config or subscription.
- Xray runs a local SOCKS5 inbound; hev tun2socks forwards the TUN into it
  (same data plane as Tor). CONNECTED only after `measureDelay` through the
  tunnel succeeds; exit IP is fetched through the tunnel.

## Persian UI + water-glass button (v1.2)

Full Persian RTL interface with Vazirmatn font. The connect button is a
**glass of water**: it fills with animated water while connecting and turns
green when connected, while the crocodile mascot walks/swims inside the
glass. Launcher icon is the **ALKA VPN** wordmark.

> Renamed from CROCO VPN to **ALKA VPN** in v1.1; `applicationId` is now
> `com.alka.vpn`, so it installs as a new app alongside any old build.
> The crocodile mascot stays as the visual identity.

## Psiphon integration (alternative engine, honest status)

There is **no public Maven Psiphon SDK**. Official integration uses
[Psiphon Tunnel Core](https://github.com/Psiphon-Labs/psiphon-tunnel-core)
(gomobile) plus a client configuration containing a `PropagationChannelId`
and `SponsorId` **issued by Psiphon Inc.** to partners.

This project is wired for that integration and refuses to fake a tunnel:

- `engine/VpnEngine.kt` — engine interface + real state machine.
- `engine/PsiphonEngine.kt` — adapter. It reads
  `app/src/main/assets/psiphon_config.json` (git-ignored). Without valid
  credentials, Connect reports a clear error and returns to Disconnected.
- `engine/AlkaVpnService.kt` — real `VpnService` with foreground
  notification, TUN builder applying DNS servers, MTU and split-tunneling
  rules from settings. The interface is established only when the engine has
  a real tunnel to attach.

### To enable real tunneling

1. Contact Psiphon Inc. (https://psiphon.ca) for a partnership and obtain a
   `PropagationChannelId` and `SponsorId`.
2. Build the Tunnel Core AAR from psiphon-tunnel-core (gomobile) and place it
   at `app/libs/psiphon-tunnel-core.aar`; add to `app/build.gradle.kts`:
   `implementation(files("libs/psiphon-tunnel-core.aar"))`
3. Copy `app/src/main/assets/psiphon_config.example.json` to
   `psiphon_config.json` and fill in your credentials. Never commit it.
4. Implement `PsiphonEngine.startTunnelCore()`: construct the gomobile
   tunnel with the config (mapping DNS/MTU/split-tunnel settings), start
   `AlkaVpnService`, pass the TUN fd from `establishInterface()` to the
   core, and translate core notices into `EngineState` — emitting
   `Connected` only on the core's tunnel-established notice.

## Architecture

Single Gradle module (compile-safety first), clean packages mirroring modules:

```
app/src/main/java/com/alka/vpn/
├── MainActivity.kt
├── ui/          Theme, components (connect button, glass cards), screens, ViewModel
├── mascot/      Animated crocodile + energy particles (native Compose)
├── engine/      VpnEngine, TorEngine (Arti + tun2socks), PsiphonEngine, AlkaVpnService
├── dns/         Providers, validation, real DoH test
├── monitor/     IP status, public IP, DNS timing, TLS handshake, traffic stats
├── settings/    SharedPreferences-backed settings repository (StateFlow)
└── data/        In-app log store
```

**Dependency injection:** manual DI (constructor injection) instead of
Hilt/KSP — fewer moving parts, faster and safer CI builds; the package
boundaries keep a later Hilt migration straightforward.

## Build

Requirements: JDK 17, Android SDK 35, Android NDK 26 (for the
hev-socks5-tunnel native library). Gradle wrapper 8.9 is included.

First build the tun2socks native library into `app/src/main/jniLibs/`
(CI does this automatically; the `.so` files are git-ignored):

```bash
mkdir -p /tmp/hev-build
git clone --recursive https://github.com/heiher/hev-socks5-tunnel /tmp/hev-build/jni
cd /tmp/hev-build/jni && git checkout 7e0a318bb157b25f660fdf5477b8e89a13097065
git submodule update --init --recursive
cd /tmp/hev-build
$ANDROID_NDK_HOME/ndk-build APP_ABI="arm64-v8a armeabi-v7a x86_64"
for abi in arm64-v8a armeabi-v7a x86_64; do
  mkdir -p /path/to/alka-vpn/app/src/main/jniLibs/$abi
  cp libs/$abi/libhev-socks5-tunnel.so /path/to/alka-vpn/app/src/main/jniLibs/$abi/
done
```

Then:

```bash
./gradlew assembleDebug        # debug APK
./gradlew testDebugUnitTest    # unit tests
./gradlew lintDebug            # lint
```

CI (`.github/workflows/android.yml`) runs unit tests, lint and
`assembleDebug` on every push/PR and uploads the debug APK artifact.
Release builds are configured but intentionally unsigned in this repo —
add your own upload keystore signing config before publishing; no fake
signing is included.

- minSdk 26 (Android 8.0+), target/compile SDK 35
- applicationId `com.alka.vpn`, version 1.1 (2)

## Privacy & security

- Settings and logs stay on-device; logs exclude sensitive data.
- Diagnostics network calls (public IP, DoH test, TLS test) run only on tap.
- No `QUERY_ALL_PACKAGES`; split tunneling lists launchable apps via
  `<queries>` only.
- TLS certificate validation is never bypassed.
- Licenses: Arti MIT/Apache-2.0, hev-socks5-tunnel MIT, AndroidX Apache-2.0.
  Psiphon Tunnel Core is GPLv3 *only if* you bundle it.

## Licenses

- Xray-core: MPL-2.0. AndroidLibXrayLite: see its repository.
- hev-socks5-tunnel: MIT. Arti / arti-mobile: MIT OR Apache-2.0.
- Vazirmatn font: SIL Open Font License.
- Psiphon tunnel core (not bundled): GPL-3.0; using the Psiphon network
  requires credentials from Psiphon Inc. (sponsor@psiphon.ca).
