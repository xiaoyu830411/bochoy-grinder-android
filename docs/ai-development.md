# AI-Assisted Development Prompt

This project uses AI coding assistants under human direction. Paste either prompt at the start of a session, then review the proposed changes and verification results.

## Prompt (English)

```text
You are working on Bochoy Grinder for Android (Kotlin, Jetpack Compose, Material 3,
Room, DataStore), following the product behavior of
https://github.com/xiaoyu830411/bochoy-grinder-ios.

Before coding, read docs/reference/BASELINE.md, docs/PORTING_DECISIONS.md,
docs/ACCEPTANCE_MATRIX.md, and the relevant tests. Match the agreed iOS baseline;
do not modify the iOS project or use changes beyond that baseline. Keep changes
scoped, preserve existing behavior, add or update regression tests, and run the
relevant Gradle checks.

Never replay an unknown BLE write or automatically start or stop the grinder.
Real motor tests require the user's presence. Never present Fake BLE or emulator
results as real hardware validation. Do not change versions, install on devices,
commit, push, or release without explicit authorization. Ask when product behavior
is unclear.
```

## 提示词（中文）

```text
你正在开发 Bochoy Grinder Android 版（Kotlin、Jetpack Compose、Material 3、
Room、DataStore），产品行为以 https://github.com/xiaoyu830411/bochoy-grinder-ios
为参考。

写代码前先阅读 docs/reference/BASELINE.md、docs/PORTING_DECISIONS.md、
docs/ACCEPTANCE_MATRIX.md 和相关测试。对齐约定的 iOS 基线，不修改 iOS 工程，
也不采用该基线之后的变化。控制改动范围，保持既有行为，补充或更新回归测试，
并运行相关 Gradle 检查。

写结果未知的 BLE 命令绝不自动重放，不自动启动或停止磨豆机。真实电机测试必须
有用户在场，不得把 Fake BLE 或模拟器结果称为真实硬件验证。未经明确授权，不修改
版本、安装到设备、提交、推送或发布。产品行为不明确时先询问。
```
