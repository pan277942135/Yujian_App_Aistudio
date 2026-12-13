# P1-02 ONNX Runtime 1.29.0 vs 1.31.1 真机 A/B

**结论：`BLOCKED / DEVICE_AB_REQUIRED`**

原因（事实，不是推测）：当前环境只有 `emulator-5554`，ABI `x86_64` + SwiftShader 软渲染，
宿主 4 物理核 / 16 GB。没有 ARM64 设备，也没有 KVM。
在 x86_64 模拟器上比较两个 ORT 版本的原生推理，测出的是"模拟器 + QEMU 翻译层"的行为，
与华为 CMS-AL20 的 ARM64 内核完全不是同一件事，不能作为选型依据。
按任务书要求，不得仅凭版本号判断新版更快，也不得用非目标 ABI 的数据宣布胜出。
因此本轮**不宣布任何版本胜出**，生产默认保持 `1.29.0`。

## 已落地的实验配置（真的进代码了，不是文档承诺）

两个构建文件现在都从同一个 Gradle property 取版本：

```kotlin
implementation("com.microsoft.onnxruntime:onnxruntime-android:${project.providers.gradleProperty("yujianOrtVersion").getOrElse("1.29.0")}")
```

- 位置：`app/build.gradle.kts`、`application-core/build.gradle.kts`
- 默认值仍是 `1.29.0`，不传参数时构建产物与基线二进制等价
- 候选构建：`.\gradlew.bat :app:assembleDebug -PyujianOrtVersion=1.31.1`
- 两个 APK 必须分别安装、分别执行，**不得同时把两套原生库加载进同一进程**
  （通过"一次只装一个 APK"天然满足，不需要额外开关）

配套的一行必须同步：`SlimSamSegmenter.ORT_VERSION`（事件里记录的 `ortVersion`）。
已在代码注释里写明，避免候选构建上报错误版本号而污染 A/B 结论。

## 真机执行清单（照做即可，不需要改代码）

对 1.29.0 与 1.31.1 各执行一遍，且每遍都要满足：相同模型 SHA、相同输入照片、
相同输入 Tensor SHA、相同线程配置、相同质量门、相同系统环境。

1. 每次安装前 `adb shell pm clear com.yujian.ai.uiv2`，保证冷启动样本干净。
2. 每组：
   - 5 次冷启动样本（进程被杀后首次识别）
   - 10 次预热样本
   - 至少 20 次有效测量样本
3. 从 `logs/slimsam_timing.jsonl` 提取：`SESSION_CREATE`（`VISION_SESSION_CREATE` /
   `DECODER_SESSION_CREATE`）、`VISION_ENCODER_NATIVE`、`MASK_DECODER_NATIVE`、
   `TRUSTED_MASK_READY`（Mask READY 总耗时）、`ENCODER_OUTPUT_READBACK`。
4. 内存：`dumpsys meminfo com.yujian.ai.uiv2`（Native Heap / PSS），
   以及事件里自带的 `androidNativeHeapAllocatedBytes`、`androidProcessPssKb`。
5. 统计 P50 / P90 / 最大值，保留 `raw/` 原始样本。
6. 失败与超时次数单独计数（`result=ERROR/ABORTED` 不算 PASS 样本）。

## 采纳门槛（写死在报告里，防止事后放宽）

只有 1.31.1 在**性能、内存、稳定性、Mask 质量**四项同时不劣于 1.29.0，
且至少一项有统计意义的改善，才允许切换生产默认。
Mask 质量按几何门判定（IoU / 面积比 / 最大连通区域 / 轮廓闭合 / 鱼体几何偏差），
不允许用字节级 SHA 相等代替。

## 本轮状态

| 项 | 状态 |
| --- | --- |
| 版本可切换的构建配置 | 完成 |
| 1.29.0 基线数据 | 未采集（无 ARM64） |
| 1.31.1 候选数据 | 未采集（无 ARM64） |
| 版本选型结论 | **无，标记 DEVICE_AB_REQUIRED** |