<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" alt="VaultX Icon" width="96" height="96">

# VaultX

**Offline-first Android password, 2FA authenticator, and card wallet manager built natively with Kotlin and Jetpack Compose.**

[![F-Droid](https://img.shields.io/f-droid/v/com.chiranth7.vaultx?logo=f-droid&logoColor=white&color=blue)](https://f-droid.org/packages/com.chiranth7.vaultx/)
[![Version](https://img.shields.io/badge/Version-2.0.0%20(3000)-2563EB.svg)](#download)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--36)-10B981.svg)](#build-from-source)
[![License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

<a href="https://f-droid.org/packages/com.chiranth7.vaultx/">
  <img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="75">
</a>

[Download](#download) | [Screenshots](#screenshots) | [Features](#features) | [Security](#security-architecture) | [Permissions](#permissions) | [Build](#build-from-source)

</div>

---

## Overview

VaultX stores passwords, 2FA TOTP secrets, secure notes, and identity/payment cards strictly on your device. There are no accounts, no remote servers, no analytics, and no internet permissions in the APK. Built purely with Kotlin, Jetpack Compose, and FOSS libraries from Google Maven and Maven Central, it ships as a single ~3.1 MB universal APK.

### Core Principles

- **100% Offline by Design** - `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, and `SYSTEM_ALERT_WINDOW` are explicitly stripped via the Android manifest merger.
- **Zero Cloud or Telemetry** - Nothing leaves your device unless you explicitly export an encrypted `.vxb` backup file.
- **Authenticated On-Device Crypto** - Live vaults use AES-256-GCM (`gcm:v2`) with 600,000-iteration PBKDF2-HMAC-SHA256 and atomic disk writes (`fd.sync()`).
- **Compact Single Universal APK** - Rewritten natively from React Native/Expo to Kotlin + Jetpack Compose (`versionCode 3000`, `applicationId: com.chiranth7.vaultx`).

---

## Download

- **F-Droid (Recommended):** Install or update via the F-Droid client or the [VaultX F-Droid Package Page](https://f-droid.org/packages/com.chiranth7.vaultx/).
- **GitHub Releases:** Download the signed universal APK (`app-release.apk` / `vaultx-<tag>.apk`) with SHA-256 checksums from [GitHub Releases](https://github.com/Chiranth-Janardhan-moger/vaultx-offline-password-manager/releases/latest).

---

## Screenshots

| Unlock & Biometrics | Workspaces | Vault & 2FA | Authenticator |
| :---: | :---: | :---: | :---: |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Unlock Screen"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="Workspaces"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="200" alt="Vault Dashboard"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="2FA Authenticator"> |

| Card Wallet | Password Generator | Password Health | Settings |
| :---: | :---: | :---: | :---: |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="200" alt="Card Wallet"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="200" alt="Password Generator"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="200" alt="Password Health"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="200" alt="Settings"> |

---

## Features

### Password Vault, Workspaces & Notes
- Separate entries cleanly across `Personal`, `Work`, and custom workspaces with quick switching from the header pill.
- Organize with built-in categories or custom tags, plus configurable Favorite icons and accent colors.
- Store logins, website URLs, custom fields, PINs, and Secure Notes with fast search and multi-select bulk Move/Delete actions.

### Offline 2FA Authenticator & Password Health
- Local 6-digit 30s SHA1 TOTP generator with live countdown ring, expiring next-code preview, strict Base32 secret validation, and safe error handling for malformed secrets.
- Built-in offline CameraX + ZXing QR scanner (`QrScannerActivity`) and batch importer supporting Google Authenticator, Aegis, 2FAS, Ente Auth, and CSV files (Chrome, Edge, Bitwarden).
- **Password Health:** Offline strength and reuse audit with animated score gauge, Weak/Reused filters, and one-tap Fix navigation.
- **Password Generator:** `java.security.SecureRandom`-backed generator supporting 8 to 64 characters and persisted character-class preferences.

### Card Wallet
- Overlapping stacked deck for payment cards, IDs, and custom passes with customizable card gradients.
- Masked single-tap detail viewer, selective field sharing, and multi-select bulk actions.

### Crash-Safe Backups & Undo Restore
- Passphrase-encrypted `.vxb` v2.2 exports via Android's `CreateDocument` flow and 16 MB-capped off-thread document parsing on import.
- Scheduled single-file Storage Access Framework auto-backups (`vaultx-auto-backup.vxb`) with `.bak`/`.tmp` fallback rotation on providers without `renameTo`, duplicate cleanup, and 1.5s `ON_CHANGE` debouncing.
- Restore preview displaying item counts before applying backups, paired with one-tap **Undo Last Restore** backed by an encrypted pre-restore snapshot.

### Interface & Accessibility
- System, Light, and Dark themes with optional solid borders, floating bottom navigation dock with scrub navigation, and TalkBack semantics across controls.

---

## Security Architecture

| Component | Implementation |
| --- | --- |
| Live Vault Encryption | `gcm:v2:<ivHex>:<base64>` (AES-256-GCM, 12-byte random IV, 128-bit auth tag), atomic temp-file + `fd.sync()` |
| Key Derivation | PBKDF2-HMAC-SHA256 with 600,000 iterations for master password and `.vxb` backups |
| Biometric Unlock | Android Keystore AES-GCM key bound to `BiometricPrompt.CryptoObject` |
| Recovery | Optional 24-character random recovery key (legacy security questions supported on upgrade) |
| Export Backup Format | `.vxb` v2.2 using AES-256-CBC + domain-separated HMAC-SHA256; master credentials are never exported |
| Mutation & Lock Safety | `Mutex`-serialized writes with `sessionEpoch` guard preventing post-lock stale writes |
| Screen & Clipboard Hardening | `FLAG_SECURE`, `android:allowBackup="false"`, Android 13+ sensitive clipboard marking, auto-clear timer, idle/exit auto-lock |
| Legacy Upgrade Path | Automatic CBC-to-GCM vault migration on unlock; `.vxb` v2.0/v2.1 backups remain supported |

---

## Permissions

Only the minimum permissions needed for on-device features are requested in [AndroidManifest.xml](app/src/main/AndroidManifest.xml):

| Permission | Purpose |
| --- | --- |
| `USE_BIOMETRIC` / `USE_FINGERPRINT` | Hardware-backed biometric vault unlock |
| `CAMERA` (`required="false"`) | Optional local QR code scanning for adding 2FA accounts |
| `VIBRATE` | Haptic feedback on interactions |

Removed explicitly via `tools:node="remove"`: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `SYSTEM_ALERT_WINDOW`. No storage permissions are declared; exports, imports, and auto-backups use Android's Storage Access Framework.

---

## Build from Source

### Prerequisites
- JDK 21 (bytecode target JVM 17)
- Android SDK (`compileSdk 36`, `minSdk 26`, `targetSdk 36`)

### Commands

```bash
# Run JVM unit tests and Android Lint
./gradlew :app:testDebugUnitTest :app:lintDebug

# Build signed/unsigned single universal release APK
./gradlew :app:assembleRelease
```

### Output Location

```text
app/build/outputs/apk/release/app-release.apk          # signed
app/build/outputs/apk/release/app-release-unsigned.apk # unsigned
```

Local release APKs built without release credentials are unsigned. The GitHub release workflow requires the production signing secrets and the repository variable `ANDROID_RELEASE_CERT_SHA256` set to the production APK signing certificate’s SHA-256 fingerprint.

---

## License

Licensed under the MIT License - see [LICENSE](LICENSE) for details.

## Contact

- **GitHub:** [@Chiranth-Janardhan-moger](https://github.com/Chiranth-Janardhan-moger)
- **Issues:** [Report a bug](https://github.com/Chiranth-Janardhan-moger/vaultx-offline-password-manager/issues)
- **Discussions:** [Feature requests](https://github.com/Chiranth-Janardhan-moger/vaultx-offline-password-manager/discussions)
