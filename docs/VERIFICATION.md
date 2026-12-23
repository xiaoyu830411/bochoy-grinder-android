# Android 验证记录

验证日期：2026-12-21。本文记录当前工程的实际验证结果；Fake BLE、JVM 和模拟器结果不等于真实 CRYSTAL 射频、真实电机或机械验证。

## 环境与同步基线

- macOS / Darwin 25.5.0，arm64。
- JDK：Azul 17.0.2。
- 模拟器：`Medium_Phone_API_36.0`，Android 16 / API 36，arm64，`emulator-5554`。
- iOS 同步基线：`53a372380283eb29d94252a58a8a8a792273472b`；之后的 iOS 提交不在本批次范围内。
- 两个 APK 均使用本机 Android Debug 证书；没有生成正式签名密钥。

## 最终自动化结果

| 验证项 | 结果 | 失败 / 错误 | 跳过 |
| --- | ---: | ---: | ---: |
| `:core:ble:testDebugUnitTest` | 97 tests | 0 / 0 | 0 |
| `:app:testRealDebugUnitTest` | 183 tests | 0 / 0 | 0 |
| `:app:testDemoDebugUnitTest` | 183 tests | 0 / 0 | 0 |
| `:app:connectedDemoDebugAndroidTest` | 92 tests | 0 / 0 | 1 |
| `:app:connectedRealDebugAndroidTest` | 92 tests | 0 / 0 | 4 |
| `:app:lintDemoDebug` | 0 errors | 84 warnings、1 hint | — |
| `:app:lintRealDebug` | 0 errors | 84 warnings、1 hint | — |

测试数量来自最终 Gradle XML 报告，不根据控制台 `Finished ... tests` 行推算。

demo instrumentation 的 1 个跳过项是仅适用于 real 的首次启动测试。real instrumentation 的 4 个跳过项为：2 个 demo 研磨端到端测试，以及 2 个依赖 DemoSeed 的根导航测试。real 首次启动、安全提醒和跳过配对流程已执行并通过。

API 36 端到端测试覆盖真实 Fake transport 状态变化驱动的单段启动/停止/自动建档/快捷补录，以及两段稳定空闲闸门、第二次人工启动、聚合记录和手动停止。测试还覆盖 Activity 重建、权限、根导航、记录弹层、豆子照片清理、滑动与无障碍动作，以及 2 倍字体下准备页操作可达性。

本同步批次的补充回归覆盖默认设备、配置关联与删除转移、配对 Sheet await 期间返回拦截、离线 Ready、只读参数/会话 Recheck、停止失败行内错误、删除占用、连接代次与写结果未知恢复。最终复跑还新增并通过了“快捷补录请求先于 Room 新记录列表快照到达”的回归；修复后 RecordsTab 会等待首次记录发射，只在记录出现后真正被删除时关闭。

键盘专项聚焦回归为 33 项，0 失败/错误。覆盖饮品名、豆子名、烘焙商、实时搜索、磨豆机重命名、补记参数弹窗、记录数值和多行备注：单行 Done 清除焦点并保留原内容，不隐式保存、确认或关闭页面；备注可保存换行，聚焦时显示键盘上方 Done 工具条，点击后焦点和工具条消失且内容不变。回归还修复了 ModalBottomSheet/AlertDialog 使用外层 FocusManager 导致弹窗内 Done 无法清除焦点的问题。

两处研磨配置操作行样式聚焦回归为 22 项，0 失败/错误。新增共用组件与真实饮品/豆子页面几何断言：普通状态总高 83 dp，加号与文字组水平居中，Button 角色和原点击路由不变；2 倍字体下文字可换行、行高增长且不越出操作区域。样式仅作用于“新建研磨配置”和“关联研磨配置”，使用透明背景、`#92C9FF`、16 sp Semibold 和轻量涟漪，不修改全局 `PrimaryButton`。

最终回归中，既有 demo 根导航测试曾出现一次返回后配置页在默认 1 秒内未消失的等待超时。仅把该测试等待上限改为 10 秒，仍要求配置页真正消失；完整 demo 92 项复跑 0 失败/错误，产品导航代码未因此修改。

## 文案与参考素材校验

- `python3 tools/import_localization.py --check --aapt2 .../aapt2` 通过。
- 冻结 xcstrings SHA-256：`117d9cc4fa5ab79fcfb375c687d12826af55744cbc96157cd997d86b24e7b0eb`。
- 374 个 iOS 键中导入 367 个；7 个未使用的占位/旧重连键显式排除；每 locale 保留 371 个 string 和 1 个 plurals，其中包含 Android app_name 与 4 个平台专用 string。
- 24 份归档 iOS 决策、ADR、配置和 UI 测试参考副本均与指定提交逐字节一致。
- 原素材提交与当前同步提交之间没有 asset catalog 差异；12 张饮品 JPEG 与 Android 输出逐字节一致，AppIcon 来源信息见 `reference/ASSETS.md`。

## APK 与共存安装

| 变体 | applicationId | versionName | versionCode | minSdk / targetSdk |
| --- | --- | --- | ---: | --- |
| real | `com.yanglinkui.bochoy.grinder` | `1.0` | 4 | 26 / 36 |
| demo | `com.yanglinkui.bochoy.grinder.demo` | `1.0-demo` | 4 | 26 / 36 |

本次分享产物（旧 `dist/` v1/v2/v3 APK 均保留，未覆盖）：

- **real Debug（真实 Android BLE，非 Fake）**：`dist/Bochoy-Grinder-1.0-v4-real-debug.apk`
  - 20,888,779 bytes（约 19.9 MiB）
  - SHA-256：`678d2b1b40a7dea47df1ddb50811f8adfbc95ef5a6e506b673273e1f4efba472`
- 校验文件：`dist/Bochoy-Grinder-1.0-v4-SHA256SUMS.txt`

### 核心用户对外测试包（推荐分发）

- **real Release（真实 Android BLE，非 debuggable）**：`dist/Bochoy-Grinder-1.0-v4-real-core-test.apk`
  - 14,065,986 bytes（约 13.4 MiB）
  - SHA-256：`b9e241abdfd8a376d8c8b9d3a8b1ecbd0f68d50ab25ed73bddc6489352740c34`
  - 校验文件：`dist/Bochoy-Grinder-1.0-v4-core-test-SHA256SUMS.txt`
- `:app:assembleRealRelease` 成功；未签名输出经过 16 KiB ZIP 对齐后，使用现有本机测试证书和显式 JDK 17 签名。没有生成正式发布密钥，也没有分发 keystore。
- applicationId 为 `com.yanglinkui.bochoy.grinder`，versionName `1.0`、versionCode `4`，签名证书与既有测试版一致，可覆盖旧测试安装。`aapt` 未报告 `application-debuggable`；APK Signature Scheme v2/v3 和 ZIP 对齐检查通过。
- 已在 API 36 模拟器显式先安装 real Debug v4，再对 real Release v4 执行 `adb install -r`，返回 `Success`；安装后 `dumpsys package` 确认 `1.0 (4)`，flags 不含 `DEBUGGABLE`。安装后没有启动 App。Release 包未另行执行 instrumentation，功能自动化结果来自上方同一产品源代码的 Debug 回归。

对应 Gradle 输出为 `app/build/outputs/apk/real/debug/app-real-debug.apk`；已通过 `cmp` 确认与上述 real Debug `dist/` 文件逐字节一致。demo v4 输出为 `app/build/outputs/apk/demo/debug/app-demo-debug.apk`，用于完整回归和共存安装检查，本次未新增 demo 分享文件。

real/demo v4 Debug APK 均通过 `aapt dump badging` 检查，real Release 另通过 `apksigner verify --print-certs`。APK 使用既有本机测试证书；公开文档不记录证书指纹、keystore 路径或签名参数。

`adb install -r` 安装 real/demo Debug v4 均返回 `Success`，随后 Release 覆盖安装也返回 `Success`；`pm list packages` 同时列出 real 与 demo，`dumpsys package` 确认上述 applicationId、versionName、versionCode、minSdk 和 targetSdk。共存与覆盖安装验证环境仅为 API 36 模拟器，安装后没有启动 App。

一台 Android 17 / API 37 手机重新连接后，已从 real Debug v3 对 `dist/Bochoy-Grinder-1.0-v4-real-core-test.apk` 执行 `adb install -r`，返回 `Success`。安装前 `dumpsys package` 确认为 `1.0 (3)`，安装后确认为 `1.0 (4)`，flags 不含 `DEBUGGABLE`。手机安装后没有启动 App、扫描 BLE 或操作磨豆机；这只是安装与版本验证，不构成真实硬件功能验收。

real 产物使用原生 Android BLE、没有 `.demo` applicationId 后缀，也不使用 DemoSeed，目标是连接真实 CRYSTAL；但真实设备尚未验收，不能据此承诺射频、时序或机械行为已经验证。

## 复现命令

```sh
export JAVA_HOME=/path/to/jdk-17

python3 tools/import_localization.py --check

./gradlew \
  :core:ble:testDebugUnitTest \
  :app:testRealDebugUnitTest \
  :app:testDemoDebugUnitTest \
  --rerun-tasks

./gradlew :app:lintDemoDebug :app:lintRealDebug
./gradlew :app:assembleRealDebug :app:assembleDemoDebug

ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDemoDebugAndroidTest
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedRealDebugAndroidTest
```

不得用 `gradlew clean` 掩盖构建或测试问题。

## 尚未验证 / 阻塞项

1. **API 26、API 31 模拟器**：本机仅安装 API 36 系统镜像和 AVD。用户已明确选择暂不下载新的 SDK 工具或系统镜像，因此这两个 API 层级保持未执行，不能算作通过。当前暂停补测，等待真机阶段且全部功能齐备后再统一复测。
2. **Android 真机 + Mac 磨豆机模拟器**：尚未开始；真机阶段应先完成这一层，再进入真实 CRYSTAL。
3. **真实 CRYSTAL**：真实 BLE 扫描、射频连接、GATT 时序、断线恢复、物理按钮、真实电机启停和机械能力均未验证。真实启停必须由用户在场，不进行无人值守测试。
4. **OEM 后台行为**：前台服务和通知已有自动化验证，但各 Android 厂商的省电策略、进程回收和后台限制仍需真机检查。
5. **发布签名与上架**：不在首版范围内；当前 APK 仅供开发测试。

BLE `STOP` 只是协议命令，不是紧急停止或人身安全边界。写响应不代表电机已经启动或停止；未知设备状态绝不能按安全空闲处理。连接本身不得自动启动或停止；写结果未知绝不自动重放，确定未写时才允许按事务预算续做。
