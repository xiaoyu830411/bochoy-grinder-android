# Bochoy Grinder Android 版

[English](README.md) | **简体中文**

[下载 1.0 核心用户测试包](https://github.com/xiaoyu830411/bochoy-grinder-android/releases/tag/v1.0) · [发布说明](docs/RELEASE_NOTES_v1.0.md) · [MIT 许可证](LICENSE)

基于冻结的 Bochoy Grinder iOS 1.0 (7) 行为基线开发的原生 Android 版本，使用 Kotlin、Jetpack Compose、Material 3、Room 和 DataStore。

> **项目状态：**1.0（versionCode 4）以 GitHub **Pre-release 核心用户测试版**发布。API 26/31 验证以及真实 CRYSTAL 的 BLE、电机和机械验收仍未完成。这不是使用正式签名发布的商店稳定版。

## 主要功能

- 饮品管理、内置饮品图片、别名、照片、排序和多语言。
- 一至五段研磨配置的新建与编辑、可空豆子关联和磨豆机关联。
- 豆子库存、搜索、照片、收藏、喝完状态和风味评分。
- CRYSTAL BLE 按需准备、已验证的离线 Ready、手动启停、多段空闲闸门和保守恢复。
- 自动研磨记录、补记对账、筛选和记录编辑。
- 多磨豆机登记、默认设备规则、重命名、断开和删除流程。
- 固定深色品牌主题、跟随系统/简体中文/English、无障碍操作和大字体支持。
- 独立的 `real` 与 `demo` 构建变体；无账号、后端、统计分析、云同步或第三方崩溃上报。

## 安全边界与硬件状态

- 只有 `SYS_STATE=0` 被视为已知空闲；未知设备状态绝不按安全空闲处理。
- App 不自动启动电机。启动必须由用户明确操作，并受事务内联锁约束。
- BLE `STOP` 只是协议命令，**不是紧急停止或人身安全边界**。
- 写结果未知绝不自动重放；只有确定未写的操作才允许在事务预算内续做。
- Fake BLE、JVM 和模拟器结果不能证明真实射频时序、电机行为或机械安全能力。
- 真实电机测试必须有人值守，不进行无人值守测试。

## 下载与安装

打开 [v1.0 Pre-release](https://github.com/xiaoyu830411/bochoy-grinder-android/releases/tag/v1.0)，下载：

- `Bochoy-Grinder-1.0-core-test.apk`
- `Bochoy-Grinder-1.0-core-test-SHA256SUMS.txt`

APK SHA-256：

```text
b9e241abdfd8a376d8c8b9d3a8b1ecbd0f68d50ab25ed73bddc6489352740c34
```

系统要求：Android 8.0（API 26）或更高版本。`real` 包使用原生 Android BLE，applicationId 为 `com.yanglinkui.bochoy.grinder`。

APK 使用既有本机**测试证书**签名，不是正式发布密钥。后续覆盖升级必须使用兼容签名。卸载 App 或清除数据会永久删除本地资料库和照片。

## 从源码构建

### 环境要求

- JDK 17
- Android SDK，compile/target SDK 36
- 使用工程自带 Gradle Wrapper，不要求另装特定 Gradle 版本

```sh
git clone https://github.com/xiaoyu830411/bochoy-grinder-android.git
cd bochoy-grinder-android

export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./gradlew :app:assembleRealDebug :app:assembleDemoDebug
```

也可以通过 `local.properties` 配置本机 `sdk.dir`；该文件已被 Git 忽略。

### 构建变体

| 变体 | 用途 | Application ID | 版本 |
| --- | --- | --- | --- |
| `real` | 原生 Android BLE，无预置业务数据 | `com.yanglinkui.bochoy.grinder` | `1.0 (4)` |
| `demo` | Fake BLE 和示例数据，可与 real 共存 | `com.yanglinkui.bochoy.grinder.demo` | `1.0-demo (4)` |

Debug 输出：

```text
app/build/outputs/apk/real/debug/app-real-debug.apk
app/build/outputs/apk/demo/debug/app-demo-debug.apk
```

编译未签名的 real Release APK：

```sh
./gradlew :app:assembleRealRelease
```

仓库不包含 Release 签名材料。不要提交私钥、keystore、密码或本机签名 APK。

## 验证

```sh
./gradlew \
  :core:ble:testDebugUnitTest \
  :app:testRealDebugUnitTest \
  :app:testDemoDebugUnitTest

./gradlew :app:lintRealDebug :app:lintDemoDebug

ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedRealDebugAndroidTest
ANDROID_SERIAL=your-device-serial ./gradlew :app:connectedDemoDebugAndroidTest
```

1.0 (4) 的参考验证结果，记录于 2026-12-21：

| 检查 | 结果 |
| --- | --- |
| Core JVM 测试 | 97 项通过 |
| Real JVM 测试 | 183 项通过 |
| Demo JVM 测试 | 183 项通过 |
| Real API 36 instrumentation | 92 项，0 失败/错误，4 个变体专属项跳过 |
| Demo API 36 instrumentation | 92 项，0 失败/错误，1 个变体专属项跳过 |
| Real/demo Lint | 每个变体均 0 errors |

准确范围和待验证项见[验证记录](docs/VERIFICATION.md)。API 26/31 测试尚未执行。

## AI 辅助开发

本项目在人工主导下使用 AI 辅助开发，并经过源码审查和自动化验证。以下提示词由实际开发任务整理而来，便于复用，不是私人聊天记录的转录。

有效的提示词通常应说明**上下文、范围、约束、验收测试和交付物**。

### 1. 按冻结的 iOS 基线移植功能

```text
以 <path> 下的 iOS 工程为只读参考，在 Android 工程中使用 Kotlin、Compose、
Material 3、Room 和 DataStore 实现 <feature>。匹配 <commit> 的行为和界面，
不采用之后的提交，不修改 iOS 工程。先列出行为差异和测试要求，再以最小
完整改动实现，并运行相关回归。
```

### 2. 修复键盘行为但不触发隐式操作

```text
审查所有逻辑单行输入框，使用单行模式和 IME Done。Done 只收起键盘、清除
焦点并保留文字，不自动保存、发送参数、启动磨豆机、确认弹窗或关闭页面。
真正的多行备注继续支持换行，并提供明确的 Done 入口。增加 UI 测试，验证
焦点、内容保留以及没有发生隐式操作。
```

### 3. 对齐限定范围的界面差异

```text
对照提供的 iOS 和 Android 参考，只修改 <named controls>，不改变全局按钮
组件或无关页面。保留点击行为、路由、无障碍角色和原测试标识。先增加几何
和大字体测试，验证内容可增长且不截断，再重新构建可分发 APK。
```

### 4. 安全审查 BLE 事务改动

```text
根据现有事务契约审查这项 BLE 改动。只有 SYS_STATE=0 是已知空闲，未知
状态必须保守处理。写结果未知绝不重放，不自动启动电机，不把 STOP 描述为
紧急停止。为请求身份、超时、只读恢复以及 NotWritten/WriteUnknown 分类
增加测试。不得把 Fake Transport 或模拟器结果称为真实硬件验证。
```

### 5. 验证完成后构建测试发布包

```text
完整 JVM、Lint 和 real/demo instrumentation 全部通过后，构建 real 核心
用户测试 APK。保留旧产物，未经明确批准不修改版本。验证 applicationId、
版本、非 debuggable Manifest、ZIP 对齐、v2/v3 签名和 SHA-256。安装后
不启动 App、不扫描 BLE、不操作磨豆机。
```

## 工程结构

- `app/`：Compose UI、Room/DataStore 持久化、会话编排、权限、前台服务和构建变体。
- `core/ble/`：CRYSTAL 协议、原生 Android BLE Transport、Controller、诊断和 Fake Transport。
- `docs/`：移植决策、验收矩阵、验证记录和冻结参考资料。
- `tools/`：可复现的本地化及辅助检查。

主要参考：

- [冻结基线](docs/reference/BASELINE.md)
- [移植决策](docs/PORTING_DECISIONS.md)
- [验收矩阵](docs/ACCEPTANCE_MATRIX.md)
- [CRYSTAL 协议快照](docs/reference/CRYSTAL_PROTOCOL.md)

## 许可证

Copyright (c) 2026 Bochoy Grinder。基于 [MIT 许可证](LICENSE)发布。
