# Bochoy Grinder

[简体中文](README.zh-CN.md)

Bochoy Grinder (菠菜研磨) is an Android app that pairs with CRYSTAL coffee grinders over Bluetooth Low Energy (BLE): send grind parameters, run multi-step grind plans, and keep a local history of your grinds.

## Features

- **Drinks, beans, and grind profiles** — manage your coffee library with per-drink grind parameters (grind setting, motor RPM, feed RPM, optional reference dose).
- **Multi-step grinding** — 1–5 segments per profile, each prepared and started deliberately.
- **On-demand BLE connection** — the app connects when you pair, send, start, or stop; idle pages never hold a connection. Interrupted writes are recovered read-only and never replayed.
- **Grind records** — optional per-session history with elapsed time and multi-segment outcomes.
- **Bilingual UI** — English and Simplified Chinese, switchable in Settings.
- **Local-first** — all data stays on your device (Room and DataStore). No account, no server.

## GitHub Release

Download **Bochoy Grinder 1.0 (versionCode 4)** from GitHub:

https://github.com/xiaoyu830411/bochoy-grinder-android/releases/tag/v1.0

The release includes `Bochoy-Grinder-1.0-core-test.apk` and its SHA-256 checksum file. The APK uses native Android BLE and is signed with a test certificate for core-user testing.

A real CRYSTAL grinder is required for end-to-end use. The demo variant works without hardware. Real CRYSTAL and motor acceptance remain pending.

## Related Projects

- [Bochoy Grinder for iOS](https://github.com/xiaoyu830411/bochoy-grinder-ios) — the original iOS app and the product behavior reference for this Android version.

## Requirements

- Android 8.0 (API 26) or newer; real BLE use requires a physical Android device
- JDK 17
- Android SDK with compile/target SDK 36
- The included Gradle Wrapper; no separate Gradle installation is required

## Build & Test

```bash
git clone https://github.com/xiaoyu830411/bochoy-grinder-android.git
cd bochoy-grinder-android

export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

# Build the real and demo variants
./gradlew :app:assembleRealDebug :app:assembleDemoDebug

# Build an unsigned real Release APK
./gradlew :app:assembleRealRelease

# JVM tests
./gradlew \
  :core:ble:testDebugUnitTest \
  :app:testRealDebugUnitTest \
  :app:testDemoDebugUnitTest

# Lint
./gradlew :app:lintRealDebug :app:lintDemoDebug

# Instrumentation on a dedicated emulator or test device
ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedRealDebugAndroidTest
ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedDemoDebugAndroidTest
```

The `real` variant uses native Android BLE with application ID `com.yanglinkui.bochoy.grinder`. The `demo` variant uses Fake BLE and sample data with application ID `com.yanglinkui.bochoy.grinder.demo`, and can be installed alongside real.

## Documentation

- [Frozen iOS baseline](docs/reference/BASELINE.md) — reference commits and synchronization scope
- [Porting decisions](docs/PORTING_DECISIONS.md) — product and engineering decisions
- [Acceptance matrix](docs/ACCEPTANCE_MATRIX.md) — feature and workflow coverage
- [Verification record](docs/VERIFICATION.md) — test results, safety boundaries, and pending hardware checks
- [CRYSTAL protocol snapshot](docs/reference/CRYSTAL_PROTOCOL.md) — archived protocol reference

## AI-Assisted Development

This project was developed with AI assistance under human direction, with source review and automated verification. To use an AI coding assistant on this codebase, start with the short bilingual prompt in [docs/ai-development.md](docs/ai-development.md).

## License

MIT — see [LICENSE](LICENSE). Copyright (c) 2026 Bochoy Grinder.
