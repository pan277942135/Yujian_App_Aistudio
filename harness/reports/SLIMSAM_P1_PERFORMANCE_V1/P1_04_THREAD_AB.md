# P1-04 Encoder 线程 2 / 4 / 6 对比

**结论：`BLOCKED / DEVICE_AB_REQUIRED`**，生产默认继续用策略计算值（`processors / 2`，上限 6）。

原因：三组实验必须在同一台 ARM64 真机上跑，本机只有 x86_64 模拟器。
模拟器的 vCPU 是 QEMU 线程，`Runtime.availableProcessors()` 与实际算力、调度竞争、
温度降频都没有对应关系，测出来的"最优线程数"不能迁移到华为设备。

## 本轮修掉的一个真实缺陷

实验开始前先核对"能不能真的指定 6 线程"，结论是**不能**：

```kotlin
// RecognitionModelThreadPolicy（基线）
val visionThreads = (processors / 2).coerceIn(1, visionThreadCap.coerceAtLeast(1))
```

8 核设备上 `processors / 2 = 4`，因此 `vision_thread_cap=6` 仍然得到 4 线程，
"6 线程"这一组根本无法构成。三组实验在旧代码上跑出来的会是 2 / 4 / 4，
等于只有两组，结论无效。

已新增精确覆盖项：

| key（`slimsam_tuning.properties`） | 含义 |
| --- | --- |
| `vision_thread_override` | Encoder intra-op 线程数，1..8，精确值，压过策略计算 |

`SlimSamSegmenter` 在 `vision_thread_override` 存在时用该值覆盖策略分配，否则保持原策略，
所以生产默认行为没有变化。启动日志会打印
`vision_thread_override=<n|POLICY>`，可确认三组实验配置真的生效。

## 真机实验矩阵（其余参数全部固定）

| 组 | `vision_thread_override` | Detector / Classifier 线程 |
| --- | --- | --- |
| A | 2 | 不变（同一份 APK、同一份 policy） |
| B | 4 | 不变 |
| C | 6 | 不变 |

每组采集：Encoder P50 / P90、Decoder P50、`TRUSTED_MASK_READY`（Mask READY 总耗时）、
整链路识别耗时、CPU 占用、Native Heap、PSS、超时率。

必须注意的两件事：

1. `Runtime.availableProcessors()` 不等于持续可用性能。设备降频、大小核调度会让 6 线程
   反而更慢；因此判定依据是"端到端 mask ready 时间 + 超时率 + 内存"，不是单次 Encoder 数字。
2. 若不同设备类别（4 核 / 8 核）最优值不同，可以形成设备分级策略，
   但不得引入未经验证的复杂自适应逻辑——本轮不做运行时探测式调参。

## 本轮状态

| 项 | 状态 |
| --- | --- |
| 精确线程覆盖能力 | 已完成（基线缺此能力） |
| 2 / 4 / 6 三组数据 | 未采集（无 ARM64） |
| 最优线程结论 | **无，标记 DEVICE_AB_REQUIRED** |