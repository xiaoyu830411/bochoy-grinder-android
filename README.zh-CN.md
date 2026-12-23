# Bochoy Grinder（菠菜研磨）

[English](README.md)

Bochoy Grinder（菠菜研磨）是一款 Android App，通过低功耗蓝牙（BLE）连接 CRYSTAL 磨豆机：发送研磨参数、执行多段研磨计划，并在本机保存研磨记录。

## 功能

- **饮品、豆子与研磨配置** — 管理咖啡资料库，按饮品设置研磨度、电机值、下豆值与可选参考豆重。
- **多段研磨** — 每份配置支持 1–5 段，每段独立准备、手动启动。
- **按需 BLE 连接** — 仅在配对、发送、启动、停止时连接；空闲页面不保持连接。写命令中断后只读恢复，绝不自动重放。
- **研磨记录** — 可选的会话历史，记录正计时与多段结果。
- **中英双语** — 设置内即时切换。
- **本地优先** — 全部数据保存在本机（Room 和 DataStore），无账号、无服务器。

## GitHub Release

从 GitHub 下载 **Bochoy Grinder 1.0（versionCode 4）**：

https://github.com/xiaoyu830411/bochoy-grinder-android/releases/tag/v1.0

Release 包含 `Bochoy-Grinder-1.0-core-test.apk` 及对应的 SHA-256 校验文件。APK 使用原生 Android BLE，采用测试证书签名，供核心用户测试。

完整功能需要真实 CRYSTAL 磨豆机；无硬件时可使用 demo 变体。真实 CRYSTAL 和真实电机验收仍未完成。

## 相关项目

- [Bochoy Grinder iOS 版](https://github.com/xiaoyu830411/bochoy-grinder-ios) — 原始 iOS App，也是本 Android 版本的产品行为参考。

## 环境要求

- Android 8.0（API 26）或更高版本；真实 BLE 功能需要 Android 真机
- JDK 17
- Android SDK，compile/target SDK 36
- 使用工程自带 Gradle Wrapper，无需另装 Gradle

## 构建与测试

```bash
git clone https://github.com/xiaoyu830411/bochoy-grinder-android.git
cd bochoy-grinder-android

export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

# 构建 real 和 demo 变体
./gradlew :app:assembleRealDebug :app:assembleDemoDebug

# 构建未签名的 real Release APK
./gradlew :app:assembleRealRelease

# JVM 测试
./gradlew \
  :core:ble:testDebugUnitTest \
  :app:testRealDebugUnitTest \
  :app:testDemoDebugUnitTest

# Lint
./gradlew :app:lintRealDebug :app:lintDemoDebug

# 在专用模拟器或测试设备上运行 instrumentation
ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedRealDebugAndroidTest
ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedDemoDebugAndroidTest
```

`real` 变体使用原生 Android BLE，applicationId 为 `com.yanglinkui.bochoy.grinder`。`demo` 变体使用 Fake BLE 和示例数据，applicationId 为 `com.yanglinkui.bochoy.grinder.demo`，可与 real 同时安装。

## 文档

- [冻结 iOS 基线](docs/reference/BASELINE.md) — 参考提交与同步范围
- [移植决策](docs/PORTING_DECISIONS.md) — 产品与工程决策
- [验收矩阵](docs/ACCEPTANCE_MATRIX.md) — 功能与流程覆盖
- [验证记录](docs/VERIFICATION.md) — 测试结果、安全边界与待验证硬件项
- [CRYSTAL 协议快照](docs/reference/CRYSTAL_PROTOCOL.md) — 归档协议参考

## AI 辅助开发

本项目在人工主导下使用 AI 辅助开发，并经过源码审查和自动化验证。如果你想让 AI 助手参与本仓库开发，可直接使用 [docs/ai-development.md](docs/ai-development.md) 中的简明双语提示词。

## 许可

MIT — 见 [LICENSE](LICENSE)。Copyright (c) 2026 Bochoy Grinder。
