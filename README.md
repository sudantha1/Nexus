# Nexus

**Nexus** is a lightweight, privacy-hardened native Android WebView browser built with **Kotlin** and **Jetpack Compose** (`minSdk 24`, `targetSdk 36`). It is engineered for ultra-low RAM, low CPU/battery draw, one-handed bottom ergonomics, reliable background media playback, and direct stream handoff to [`sudantha1/nextplayer`](https://github.com/sudantha1/nextplayer).

## Highlights

- **Restrained Monochrome & Frosted Design**: Material 3 neutral slate and pure AMOLED dark palettes with frosted translucent chrome and automatic low-RAM / battery-saver animation & GPU alpha degradation.
- **Full-Screen Edge-to-Edge Ergonomics**: Bottom-docked omnibar, horizontal swipe on the address bar to switch tabs, left/right edge swipe back/forward, scroll-guarded pull-to-refresh, optional immersive reading/video fullscreen, and dual-pane split view for tablets/landscape or link previews.
- **Privacy & Security (Zero DoH / Zero VPN Bloat)**:
  - Per-domain controls for JavaScript, Cookies, Local Storage, Ad/Tracker Shield, Camera, Microphone, Location, and User-Agent (`Mobile` / `Desktop` / `Custom`).
  - Fast EasyList + Hosts network request interceptor (`shouldInterceptRequest`) blocking ads, trackers, and crypto-miners with updatable HTTPS filter lists.
  - HTTPS-Only mode with explicit cleartext fallback confirmation and strict TLS/SSL error dialogs.
  - URL tracking stripper (`utm_*`, `fbclid`, `gclid`, `msclkid`, etc.), shortened-link redirect hop previewer, and hardened `intent://` deep-link handling.
  - One-tap **Panic / Wipe** action and **AES-256-GCM encrypted JSON backup/restore** using atomic `fsync` + rename file swaps.
- **Background Playback & Media Notification**:
  - Reliable background audio/video across any site (including `m.youtube.com` and HTML5 media) surviving screen lock and tab switches.
  - `FOREGROUND_SERVICE_MEDIA_PLAYBACK` service with dark `MediaSession` / `MediaStyle` card (Title, Artist/Host, Artwork, Seekbar, and **Previous, Play/Pause, Next, Stop** controls), AudioFocus ducking/headphone-unplug protection, and Picture-in-Picture (PiP).
- **Power-User Suite & `sudantha1/nextplayer` Integration**:
  - Native `PLAYER_API.md` intent/result handoff (`dev.anilbeesetti.nextplayer`) passing stream URL, MIME type, HTTP headers (`User-Agent`, `Referer`, `Cookie`), title, and playback position with resume-position callback sync.
  - Built-in HTTP `Range` pause/resume Download Manager with Scoped Storage (`MediaStore.Downloads`).
  - Distraction-free Reader Mode (RTL & Sinhala Unicode audited), Find-in-Page with match counter & jump pills, Offline MHTML snapshots, custom `!bang` search engines, sandboxed UserScripts, and a live Debug Drawer.
- **Single-Active-WebView Memory Architecture**: Serializes inactive tab `Bundle` states to disk so 30+ tabs consume roughly the RAM of a single WebView, with `onRenderProcessGone` crash isolation, R8 minification, resource shrinking, and Baseline Profiles.

## Building Locally

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleRelease
```

## Optional GitHub Actions Signing Secrets

`.github/workflows/build-apk.yml` builds both Debug and Release APKs automatically on every push/PR (falling back cleanly to unsigned + debug-signed preview Release APKs if secrets are not yet configured). To produce production-signed Release APKs in CI, add these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded `.jks` / `.keystore` file (`base64 -w0 release.jks`) |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Signing key password |