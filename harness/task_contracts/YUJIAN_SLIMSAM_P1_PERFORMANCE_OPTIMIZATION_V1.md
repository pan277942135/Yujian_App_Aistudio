# 渔见 AI P1 性能专项 · SlimSAM 原生推理提速 × 识别链路启动优化 × Mask 交接优化 Goal V1.0

**Task ID：** `YUJIAN_SLIMSAM_P1_PERFORMANCE_OPTIMIZATION_V1`

**Repository：** `pan277942135/Yujian_App_Aistudio`

**Target Branch：** `main`

**Phase：** P6（生产实现阶段内的性能专项，不改变业务阶段归属）

**唯一目标：** 在现有生产代码上缩短「选择照片 → 可信 Mask → 鱼体轮廓 → 识别结果」的等待时间。不推翻 SlimSAM 架构、不换模型、不降识别质量、不改业务流程。

---

## 1. 三个待解决问题

1. Encoder 原生推理耗时过高。
2. Detector / Classifier 初始化与模型并行调度不充分（冷启动等待）。
3. Mask PNG / SHA / Contour 之间存在重复数据处理。

## 2. 生产架构保护合同（不可修改）

模型与张量：SlimSAM Encoder / Decoder 权重、Detector 权重、Classifier 权重、模型 SHA256、Tensor Schema、归一化、1024×1024 FLOAT32 NCHW、Padding 规则、Mask Decoder 三候选输出、IoU / 面积 / 连通区域质量门。

业务与身份：RecognitionSessionId、AttemptId、PhotoId、Photo SHA、Photo Content Version、Model Identity、Embedding Cache Identity、Native Session Gate、Native Timeout、Native Poison Recovery、Recognition Deadline、Mask Quality Gate、FishPath 可信几何、Result 非阻塞交付、Evidence ZIP。

**不得为提速绕过任何可信验证。** 不得未经验证修改输入分辨率。不得修改权重、结构、归一化公式与输出解释。不得改变质量门阈值。

## 3. 七项任务

| 编号 | 任务 | 强制产出 |
|---|---|---|
| P1-01 | Detector / Classifier / SlimSAM 启动预热 | NOT_STARTED / LOADING / READY / FAILED / RELEASED 五态；LOADING 时等待已有任务不得重复创建；禁止 UI 主线程初始化；不阻塞首帧 |
| P1-02 | ORT 1.29.0 vs 1.31.1 真机 A/B | 同模型、同输入 Tensor SHA、同线程；5 冷启 + 10 预热 + ≥20 有效样本；P50/P90/max；版本不同时载入同一进程即失败 |
| P1-03 | XNNPACK ARM64 A/B | 校验 Provider 真正注册、无回退；几何质量门通过；不得以字节 SHA 相等替代几何验证 |
| P1-04 | Encoder 线程 2 / 4 / 6 对比 | 其他参数不变；记录 P50/P90/Mask READY/CPU/Heap/PSS；不把 availableProcessors 等同持续可用性能 |
| P1-05 | 输入 SHA / 输出 Receipt 计时分离 | 14 个阶段独立计时，含 startUptimeNs / endUptimeNs / durationMs / 身份 / threadName；推理耗时不包含 Receipt 与 Evidence 序列化；审计不得关闭 |
| P1-06 | Mask PNG 与轮廓交接优化 | 优先复用同一次 Attempt 的可信 Mask Buffer；减少 Bitmap↔PNG↔Alpha 往返；PNG 仅作 Evidence；FishPath 必须来自同一次 Attempt 的真实 Mask |
| P1-07 | 完整识别链路质量回归 | 覆盖十类照片与控制链路节点；对比优化前后类别、置信度、Detector 几何、Mask IoU、面积比、闭合率、FishPath、成功率、端到端耗时 |

## 4. 结论语义（不得混用）

- `PASS`：受控证据证明有效且无质量回归。
- `PARTIAL`：实现完成，真机证据不足。
- `NO_GAIN`：实验完成，未发现有效收益。
- `BLOCKED`：环境或依赖导致无法执行。
- `FAILED`：出现功能、质量或稳定性回归。

`PARTIAL` / `NO_GAIN` / `BLOCKED` 不得伪装为 `PASS`。缺少 ARM64 证据时标记 `DEVICE_AB_REQUIRED`。

## 5. 交付物

`harness/reports/SLIMSAM_P1_PERFORMANCE_V1/` 下按 P1_01…P1_07 分列，含 BASELINE、raw、summaries、evidence；每轮记录 Git SHA、APK SHA256、ORT 版本、模型 SHA、输入照片 SHA、输入 Tensor SHA、设备型号、Android 版本、CPU ABI、核心数、线程配置、XNNPACK 状态、原始样本。

## 6. 与并行视觉任务的关系

本任务是性能专项，与 `YUJIAN_TAB3_WATER_WORLD_ORB_KERNEL_CORRECTION_P0_V1_0`（视觉内核迁移）以及暂停中的 `YUJIAN_KF00_KF01_PRODUCTION_VISUAL_ALIGNMENT_V1` 并行登记、串行执行。视觉迁移的 WIP 保存在分支 `wip/tab3-orb-visual-correction`，不参与本任务基线。

本任务不得修改 Orb / Waterlight 视觉代码，不得修改 Detector / Classifier / SlimSAM 的业务语义，只允许在明确的性能接缝处改动。