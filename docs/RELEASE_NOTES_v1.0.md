# Bochoy Grinder 1.0

## English

Bochoy Grinder 1.0 is the first public Android source release, published as a **pre-release for core-user testing**.

### Included

- Drink, grind-profile, bean, grinder, record, and settings workflows.
- One-to-five-step grind profiles and bean/profile linking.
- On-demand BLE preparation, manual start/stop, conservative recovery, and multi-step idle gates.
- Fixed dark UI, English and Simplified Chinese, accessibility actions, and large-font support.
- Native Android `real` variant and a separate Fake BLE `demo` variant for development.

### Download

- `Bochoy-Grinder-1.0-core-test.apk`
- `Bochoy-Grinder-1.0-core-test-SHA256SUMS.txt`

- APK version: `1.0` (versionCode `4`)
- Application ID: `com.yanglinkui.bochoy.grinder`
- Minimum Android version: Android 8.0 / API 26
APK SHA-256:

```text
b9e241abdfd8a376d8c8b9d3a8b1ecbd0f68d50ab25ed73bddc6489352740c34
```

### Verification

- Core JVM: 97 tests passed.
- Real JVM: 183 tests passed.
- Demo JVM: 183 tests passed.
- Real API 36 instrumentation: 92 tests, 0 failures/errors, 4 variant-specific skips.
- Demo API 36 instrumentation: 92 tests, 0 failures/errors, 1 variant-specific skip.
- Real/demo Lint: 0 errors in each variant.
- APK: non-debuggable, 16 KiB ZIP-aligned, and verified with APK Signature Scheme v2/v3.

### Important limitations

- This APK is signed with a local **test certificate**, not a production release key.
- API 26/31 validation has not been executed.
- Real CRYSTAL radio timing, GATT behavior on hardware, physical controls, motor start/stop, and mechanical behavior have not been accepted on real hardware.
- Fake BLE and emulator results are not real hardware validation.
- BLE `STOP` is not an emergency stop or a personal-safety boundary. Real motor testing must be attended.

See the [verification record](https://github.com/xiaoyu830411/bochoy-grinder-android/blob/v1.0/docs/VERIFICATION.md) and [README](https://github.com/xiaoyu830411/bochoy-grinder-android/blob/v1.0/README.md) for build instructions, AI-assisted development prompts, and technical scope.

---

## 简体中文

Bochoy Grinder 1.0 是首个公开 Android 源码版本，以 **Pre-release 核心用户测试版**发布。

### 包含内容

- 饮品、研磨配置、豆子、磨豆机、记录和设置完整流程。
- 一至五段研磨配置以及豆子/配置关联。
- 按需 BLE 准备、手动启停、保守恢复和多段空闲闸门。
- 固定深色界面、英文和简体中文、无障碍操作及大字体支持。
- 原生 Android `real` 变体，以及供开发使用的独立 Fake BLE `demo` 变体。

### 下载文件

- `Bochoy-Grinder-1.0-core-test.apk`
- `Bochoy-Grinder-1.0-core-test-SHA256SUMS.txt`

- APK 版本：`1.0`（versionCode `4`）
- Application ID：`com.yanglinkui.bochoy.grinder`
- 最低系统：Android 8.0 / API 26
APK SHA-256：

```text
b9e241abdfd8a376d8c8b9d3a8b1ecbd0f68d50ab25ed73bddc6489352740c34
```

### 验证结果

- Core JVM：97 项通过。
- Real JVM：183 项通过。
- Demo JVM：183 项通过。
- Real API 36 instrumentation：92 项，0 失败/错误，4 个变体专属项跳过。
- Demo API 36 instrumentation：92 项，0 失败/错误，1 个变体专属项跳过。
- Real/demo Lint：每个变体均 0 errors。
- APK：非 debuggable，通过 16 KiB ZIP 对齐及 APK Signature Scheme v2/v3 验证。

### 重要限制

- APK 使用本机**测试证书**签名，不是正式发布密钥。
- API 26/31 验证尚未执行。
- 真实 CRYSTAL 的射频时序、硬件 GATT 行为、物理按键、真实电机启停和机械行为尚未完成硬件验收。
- Fake BLE 和模拟器结果不等于真实硬件验证。
- BLE `STOP` 不是紧急停止或人身安全边界。真实电机测试必须有人值守。

构建方法、AI 辅助开发提示词和技术范围详见[验证记录](https://github.com/xiaoyu830411/bochoy-grinder-android/blob/v1.0/docs/VERIFICATION.md)与 [README](https://github.com/xiaoyu830411/bochoy-grinder-android/blob/v1.0/README.zh-CN.md)。
