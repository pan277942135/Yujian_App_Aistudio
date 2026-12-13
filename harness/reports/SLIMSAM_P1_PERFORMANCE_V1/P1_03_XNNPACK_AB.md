# P1-03 XNNPACK ARM64 A/B

**结论：`BLOCKED / DEVICE_AB_REQUIRED`**，生产默认保持 `xnnpack = false`（MLAS）。

原因：XNNPACK 的原生 kernel 收益只能在 ARM64 上体现；x86_64 模拟器上测到的是
另一套指令集路径，结论不可迁移。本机无 ARM64 设备与 KVM，故不采集、不宣布。

## 已有的开关（基线里就存在，本轮确认可用）

`SlimSamTuning.kt` 已支持运行期切换，不需要重新编译：

| key | 默认 | 说明 |
| --- | --- | --- |
| `xnnpack` | `false` | 是否为 Vision Encoder 注册 XnnpackExecutionProvider |
| `cpu_arena` | `false` | 是否保留 ORT CPU arena 预留 |
| `memory_pattern` | `false` | 是否启用 memory-pattern 预分配 |
| `preprocess_v2` | `true` | 分带并行像素预处理 |
| `vision_thread_cap` | `6` | Encoder intra-op 线程上限（1..8） |

启用方式（设备端，无需重装 APK）：

```
adb shell "mkdir -p /sdcard/Android/data/com.yujian.ai.uiv2/files"
adb push slimsam_tuning.properties /sdcard/Android/data/com.yujian.ai.uiv2/files/
```

`xnnpack=true` 时日志会打印 `SLIMSAM_TUNING_SOURCE=override_file tuning=xnnpack=true ...`，
这是"配置真的生效"的第一条证据。

## 真机必须验证的六件事（不只是单次 Encoder 速度）

1. Provider 是否真的注册（而不是被静默忽略）
2. Session 是否真的跑在该 Provider 上
3. 是否存在 Provider 回退到 MLAS
4. Session 创建耗时（XNNPACK 初始化本身要花钱）
5. Native Heap / PSS 增量（历史证据：4 vCPU 模拟器上曾 +~800 MB 原生峰值）
6. 连续运行稳定性 + 多线程过度订阅

前三条无法只看耗时，必须从 ORT 的 Session 配置与运行日志确认；
`SlimSamTuning` 的注释已记录历史结论："模拟器上 XNNPACK 增加约 8 s 建会话、
约 800 MB 额外原生峰值，且没有可证明的 Encoder 收益"——这是启用默认值为 false 的原因，
但它来自模拟器，**不构成 ARM64 上的定论**。

## Mask 质量对比（不能用 SHA 相等代替）

同一批固定照片，A/B 各跑一遍，比较：IoU、Mask 面积比、最大连通区域、轮廓闭合、
鱼体几何偏差。允许浮点重排造成的少量像素差异，但必须仍通过现有几何质量门。

## 采纳门槛

端到端收益明确（`TRUSTED_MASK_READY` 提前，而不是只有 Encoder 单段变快）**且**无内存回归，
才允许把 `xnnpack` 默认改为 true。否则永久保持 MLAS。

## 本轮状态

| 项 | 状态 |
| --- | --- |
| 切换开关可用性 | 确认（基线已有，运行期可改） |
| MLAS 基线数据 | 未采集（无 ARM64） |
| XNNPACK 数据 | 未采集（无 ARM64） |
| Provider 注册/回退核验 | 未执行 |
| 选型结论 | **无，标记 DEVICE_AB_REQUIRED** |