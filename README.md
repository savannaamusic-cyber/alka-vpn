# CROCO VPN

Premium gaming-inspired Android VPN client with an animated crocodile mascot,
built with Kotlin + Jetpack Compose (Material 3), MVVM, Coroutines and StateFlow.

![CROCO mascot](app/src/main/res/drawable-nodpi/croco_connected.png)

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
- **Servers**: honest empty state. Locations/latency come from the engine at
  connection time; CROCO never fabricates them.
- **Speed/duration**: real `TrafficStats` deltas, shown only while connected.

## Psiphon integration (important, honest status)

There is **no public Maven Psiphon SDK**. Official integration uses
[Psiphon Tunnel Core](https://github.com/Psiphon-Labs/psiphon-tunnel-core)
(gomobile) plus a client configuration containing a `PropagationChannelId`
and `SponsorId` **issued by Psiphon Inc.** to partners.

This project is wired for that integration and refuses to fake a tunnel:

- `engine/VpnEngine.kt` — engine interface + real state machine.
- `engine/PsiphonEngine.kt` — adapter. It reads
  `app/src/main/assets/psiphon_config.json` (git-ignored). Without valid
  credentials, Connect reports a clear error and returns to Disconnected.
- `engine/CrocoVpnService.kt` — real `VpnService` with foreground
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
   `CrocoVpnService`, pass the TUN fd from `establishInterface()` to the
   core, and translate core notices into `EngineState` — emitting
   `Connected` only on the core's tunnel-established notice.

## Architecture

Single Gradle module (compile-safety first), clean packages mirroring modules:

```
app/src/main/java/com/croco/vpn/
├── MainActivity.kt
├── ui/          Theme, components (connect button, glass cards), screens, ViewModel
├── mascot/      Animated crocodile + energy particles (native Compose)
├── engine/      VpnEngine, PsiphonEngine adapter, CrocoVpnService
├── dns/         Providers, validation, real DoH test
├── monitor/     IP status, public IP, DNS timing, TLS handshake, traffic stats
├── settings/    SharedPreferences-backed settings repository (StateFlow)
└── data/        In-app log store
```

**Dependency injection:** manual DI (constructor injection) instead of
Hilt/KSP — fewer moving parts, faster and safer CI builds; the package
boundaries keep a later Hilt migration straightforward.

## Build

Requirements: JDK 17, Android SDK 35. Gradle wrapper 8.9 is included.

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
- applicationId `com.croco.vpn`, version 1.0 (1)

## Privacy & security

- Settings and logs stay on-device; logs exclude sensitive data.
- Diagnostics network calls (public IP, DoH test, TLS test) run only on tap.
- No `QUERY_ALL_PACKAGES`; split tunneling lists launchable apps via
  `<queries>` only.
- TLS certificate validation is never bypassed.
