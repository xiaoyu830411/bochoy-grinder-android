# Bochoy Grinder for Android

**English** | [简体中文](README.zh-CN.md)

[Download 1.0 Core Test](https://github.com/xiaoyu830411/bochoy-grinder-android/releases/tag/v1.0) · [Release Notes](docs/RELEASE_NOTES_v1.0.md) · [MIT License](LICENSE)

A native Android port of the frozen Bochoy Grinder iOS 1.0 (7) behavior baseline, built with Kotlin, Jetpack Compose, Material 3, Room, and DataStore.

> **Project status:** version 1.0 (versionCode 4) is published as a GitHub **pre-release for core-user testing**. API 26/31 validation and real CRYSTAL BLE, motor, and mechanical acceptance remain pending. This is not a production-signed store release.

## Highlights

- Drink management, bundled drink artwork, aliases, photos, reordering, and localization.
- Grind-profile creation and editing with one to five steps, optional bean links, and grinder association.
- Bean inventory, search, photos, favorites, finished state, and taste ratings.
- On-demand CRYSTAL BLE preparation, verified offline readiness, manual start/stop, multi-step gates, and conservative recovery.
- Automatic grind records, reconciliation, filtering, and record editing.
- Multiple grinder registration, default-grinder rules, rename, disconnect, and removal workflows.
- Fixed dark brand theme, system/Chinese/English language selection, accessibility actions, and large-font support.
- Separate `real` and `demo` build variants; no account, backend, analytics, cloud sync, or third-party crash reporting.

## Safety and Hardware Status

- Only `SYS_STATE=0` is treated as known idle. Unknown device state is never treated as safe or idle.
- The app does not automatically start the motor. Starting requires an explicit user gesture and transaction-level interlocks.
- BLE `STOP` is a protocol command, **not an emergency stop or a personal-safety boundary**.
- An unknown write result is never replayed automatically. Only an operation known not to have been written may be continued within its transaction budget.
- Fake BLE, JVM tests, and emulator tests do not prove real radio timing, motor behavior, or mechanical safety.
- Real motor testing must be attended; do not run unattended motor tests.

## Download and Install

Open the [v1.0 pre-release](https://github.com/xiaoyu830411/bochoy-grinder-android/releases/tag/v1.0) and download:

- `Bochoy-Grinder-1.0-core-test.apk`
- `Bochoy-Grinder-1.0-core-test-SHA256SUMS.txt`

APK SHA-256:

```text
b9e241abdfd8a376d8c8b9d3a8b1ecbd0f68d50ab25ed73bddc6489352740c34
```

Requirements: Android 8.0 (API 26) or newer. The `real` package uses native Android BLE and has application ID `com.yanglinkui.bochoy.grinder`.

The APK is signed with an existing local **test certificate**, not a production release key. Updates must use a compatible signature. Uninstalling or clearing app data permanently deletes local library data and photos.

## Build from Source

### Requirements

- JDK 17
- Android SDK with compile/target SDK 36
- The included Gradle Wrapper; no separately installed Gradle version is required

```sh
git clone https://github.com/xiaoyu830411/bochoy-grinder-android.git
cd bochoy-grinder-android

export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./gradlew :app:assembleRealDebug :app:assembleDemoDebug
```

`local.properties` may instead provide your local `sdk.dir`; it is intentionally ignored by Git.

### Build variants

| Variant | Purpose | Application ID | Version |
| --- | --- | --- | --- |
| `real` | Native Android BLE; no seeded business data | `com.yanglinkui.bochoy.grinder` | `1.0 (4)` |
| `demo` | Fake BLE transport and sample data; installs alongside real | `com.yanglinkui.bochoy.grinder.demo` | `1.0-demo (4)` |

Debug outputs:

```text
app/build/outputs/apk/real/debug/app-real-debug.apk
app/build/outputs/apk/demo/debug/app-demo-debug.apk
```

To compile an unsigned real Release APK:

```sh
./gradlew :app:assembleRealRelease
```

Release signing material is not included. Do not commit private keys, keystores, passwords, or locally signed APKs.

## Verification

```sh
./gradlew \
  :core:ble:testDebugUnitTest \
  :app:testRealDebugUnitTest \
  :app:testDemoDebugUnitTest

./gradlew :app:lintRealDebug :app:lintDemoDebug

ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedRealDebugAndroidTest
ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedDemoDebugAndroidTest
```

Reference results for 1.0 (4), recorded on 2026-12-21:

| Check | Result |
| --- | --- |
| Core JVM tests | 97 passed |
| Real JVM tests | 183 passed |
| Demo JVM tests | 183 passed |
| Real API 36 instrumentation | 92 tests, 0 failures/errors, 4 variant-specific skips |
| Demo API 36 instrumentation | 92 tests, 0 failures/errors, 1 variant-specific skip |
| Real/demo Lint | 0 errors in each variant |

See [the verification record](docs/VERIFICATION.md) for exact scope and pending checks. API 26/31 suites have not been executed.

## AI-Assisted Development

AI assistance was used under human direction, with source review and automated verification. The following are concise, reusable prompts derived from actual development tasks—not a transcript of private conversations.

A useful prompt normally states **context, scope, constraints, acceptance tests, and delivery artifacts**.

### 1. Port a frozen iOS behavior baseline

```text
Using the iOS project at <path> as a read-only reference, implement <feature>
in this Android project with Kotlin, Compose, Material 3, Room, and DataStore.
Match the behavior and UI at commit <commit>; do not use later commits or modify
the iOS project. First identify behavioral differences and test requirements,
then implement the smallest complete change and run the relevant regressions.
```

### 2. Fix keyboard behavior without implicit actions

```text
Audit every logically single-line input. Use single-line mode and IME Done:
Done only dismisses the keyboard, clears focus, and preserves text. It must not
save, send parameters, start the grinder, confirm a dialog, or close a page.
Keep true multiline notes multiline and provide an explicit Done affordance.
Add UI tests for focus, preserved content, and the absence of implicit actions.
```

### 3. Align a narrowly scoped UI difference

```text
Compare the supplied iOS and Android references. Change only <named controls>;
do not alter the global button component or unrelated screens. Preserve click
behavior, routes, accessibility roles, and existing test tags. Add geometry and
large-font tests, including content growth without clipping, before rebuilding
the distributable APK.
```

### 4. Review a BLE transaction change safely

```text
Review this BLE change against the existing transaction contract. Only
SYS_STATE=0 is known idle; unknown states must remain conservative. Never
replay an unknown write result, never start the motor automatically, and do not
describe STOP as an emergency stop. Add tests for request identity, timeouts,
read-only recovery, and NotWritten versus WriteUnknown behavior. Do not claim
real hardware validation from fake transports or emulators.
```

### 5. Build a testable release after verification

```text
After the full JVM, Lint, and real/demo instrumentation suites pass, build the
real core-user test APK. Preserve older artifacts and do not change the version
unless explicitly approved. Verify application ID, version, non-debuggable
manifest, ZIP alignment, v2/v3 signatures, and SHA-256. Do not launch the app,
scan BLE, or operate a grinder after installation.
```

## Project Map

- `app/`: Compose UI, Room/DataStore persistence, session orchestration, permissions, foreground service, and product flavors.
- `core/ble/`: CRYSTAL protocol, native Android BLE transport, controller, diagnostics, and fake transport.
- `docs/`: porting decisions, acceptance matrix, verification record, and frozen reference material.
- `tools/`: reproducible localization and supporting checks.

Key references:

- [Frozen baseline](docs/reference/BASELINE.md)
- [Porting decisions](docs/PORTING_DECISIONS.md)
- [Acceptance matrix](docs/ACCEPTANCE_MATRIX.md)
- [CRYSTAL protocol snapshot](docs/reference/CRYSTAL_PROTOCOL.md)

## License

Copyright (c) 2026 Bochoy Grinder. Released under the [MIT License](LICENSE).
