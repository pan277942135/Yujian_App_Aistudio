# Work P0 V1.4｜真实识别生产链路恢复 × Mask/FishPath 因果闭环 × Result 端到端执行 × APK 交付

**Task ID：** `YUJIAN_26KF_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_P0_V1_4`

**Repository：** `pan277942135/Yujian_App`

**Target Branch：** `main`

**Development Mode：** Main-only / Goal-driven / Autonomous Execution

**Parent Work：** `YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`

**Parent Goal：** `YUJIAN_APP_GOAL_DRIVEN_AUTONOMOUS_DEVELOPMENT_V1_0`

**Priority：** P0

**Current Goal Status：** ACTIVE

**Current V1.3 Status：** P6 / RUNNING

---

# 第一部分｜任务定位与唯一目标

## 1.1 本轮任务定位

V1.4 是 V1.3 的持续整改与执行延续，不是新产品目标，也不是新架构项目。

本轮必须继承：

- V1.3 已完成的生产代码。
- V1.3 已通过的基础测试和 Android CI。
- V1.3 已经定位的问题及其历史证据。
- V1.3 的 B010、B011 两个未解决 P0 Blocker。
- V1.2 R1 已完成的 Orchestrator 和 Result 双端事务机制。
- Goal V1.0 已激活的 Codex 自主开发授权。

**禁止清空、关闭、覆盖或重新初始化 V1.3。**

V1.3 保留为父任务及完整历史。V1.4 作为其持续执行子任务，在现有控制面中注册和管理。

V1.4 完成不自动代表 Goal V1.0 完成。

## 1.2 唯一产品目标

让用户真实拍摄或选择的一张鱼获照片，完成真实模型推理、鱼体分割、轮廓生成、鱼体绘制、Orb 解体、中文鱼种名称揭晓和 Result 页面交接。

完整业务链：

```text
真实照片输入
      ↓
Photo Identity
      ↓
RecognitionSession / Attempt
      ↓
YOLOX Detector
      ↓
Detector Accepted
      ↓
 ┌───────────────┐
 ↓               ↓
TFLite         SlimSAM
Classifier     Encoder
 ↓               ↓
鱼种结果       Embedding
                 ↓
              Prompt
                 ↓
              Decoder
                 ↓
            Trusted Mask
                 ↓
              Contour
                 ↓
               PStar
                 ↓
             FishPath
                 ↓
          鱼体 A/B/C 绘制
                 ↓
          Fish Stability 1s
                 ↓
             Orb Return
                 ↓
           Orb Dissolve
                 ↓
           中文 Glyph
                 ↓
             Name Stable
                 ↓
         RecognitionResultSnapshot
                 ↓
           Result Handoff
                 ↓
           Result 13.1–13.5
                 ↓
             Result 完成
                 ↓
            鱼获记录流程
```

最终必须证明：

1. 真实 Detector 已执行。
2. Classifier 和 Encoder 真正并行。
3. Decoder 使用当前 Attempt 的有效 Embedding 和 Prompt。
4. SlimSAM 真实生成 Mask。
5. Mask 正确生成 Contour 和 FishPath。
6. 鱼体 A/B/C 真正完成绘制。
7. 鱼体稳定 1000ms。
8. Orb 真实收缩并解体。
9. 中文 Glyph 使用真实分类器结果。
10. Result 正确接收数据并完成事务交接。

不能用 Result 页面出现、Stage 数字推进、APK 编译成功或单元测试通过替代完整业务成功。

## 1.3 本轮最终状态目标

目标状态：

`V1_4_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_PASS_APK_READY_FOR_OWNER_DEVICE_ACCEPTANCE`

这里的 PASS 必须有对应的真实运行证据。

如果 Hosted API36 或历史 Evidence 受外部条件阻断，必须保留相应 BLOCKED 状态，不得把未运行的项目计入 PASS。

用户在 HUAWEI CMS-AL20 / Android 16 上的最终物理设备验收仍是独立 Gate。

---

# 第二部分｜当前基线与 SOURCE LOCK

## 2.1 已知 GitHub 基线

截至 2026-12-03，本轮已核实：

| 项目 | 当前已知值 |
|---|---|
| Repository | pan277942135/Yujian_App |
| Main HEAD | `22b60d3ea0576427b21758d01ee5722505c59e87` |
| V1.3 产品源码 Commit | `94a26d6b38f598eea7f1727ced392265bbfa338e` |
| V1.3 执行基线 | `5e3da1cf55ad8dd329dbd52ca24955db196b9cae` |
| V1.3 C8/API36 历史目标 | `2cc4d947b389647d8512148414913c1522f57c0c` |
| Control Plane Revision | `0066d50fb10aaf93c6b067917ddc7052f2f1a38f` |
| Goal | ACTIVE |

注意：

以上 SHA 具有不同职责，不得混为一个源码基线。

特别是：

- `22b60d3e` 是已核实的 Main 检查点。
- `94a26d6b` 是 V1.3 产品源码基线。
- `2cc4d947` 是历史 C8/API36 目标，不得直接作为 V1.4 最新运行验收 SHA。

如果远端 Main 已经前进，必须以最新远端 Main 重新执行 SOURCE LOCK。

**不得盲目 Checkout 旧 SHA 开发。**

## 2.2 已通过的 CI 证据

当前 Main：

- Goal Final Admission：PASS，Run `46826753774`。
- Main Admission：PASS，Run `46834173079`。
- Android CI：PASS，Run `46834173082`。
- 751 项 JVM 回归通过。
- AndroidTest APK 编译通过。
- 模型和资源检查通过。
- Tensor Binding 检查通过。
- Lint 通过。
- Release Kotlin 编译通过。
- Delivery ZIP 完整性和 GitHub 回读通过。

CI：

https://github.com/pan277942135/Yujian_App/actions/runs/46834173082

但是：

`recognition-result-handoff-api36-physical` 为 SKIPPED。

因此，当前 CI 只证明源码、构建和相应自动化检查通过，不能证明真实模型、GPU、Mask 或 Result Runtime 通过。

当前 APK 和 Delivery ZIP 只能作为 V1.3 基线候选包，不能冒充 V1.4 最终交付物。

## 2.3 必须执行 SOURCE LOCK

开始前：

```bash
git fetch origin
git status --short
git branch --show-current
git rev-parse HEAD
git rev-parse origin/main
git log -12 --oneline --decorate
git merge-base HEAD origin/main
```

必须核实：

1. Repository。
2. 当前 Main SHA。
3. 本地和远端关系。
4. 产品源码实际 Commit。
5. V1.3 历史状态。
6. 当前 Work 状态。
7. Control Plane Revision。
8. Required Checks。
9. Failure Gate Retry Budget。
10. GitHub 推送权限。

必须读取：

```text
AGENTS.md
CONTROL_PLANE_REGISTRY.yaml
PROJECT_MASTER_STATE.yaml
WORK_EXECUTION_STATE.json

harness/FEATURE_MATRIX.yaml
harness/PHASE_TASK_STATE_MACHINE.yaml
harness/UNIFIED_CONTRACT_REGISTRY.yaml
harness/STATE_UPDATE_PROTOCOL.md
harness/CODEX_PROGRESSIVE_DEVELOPMENT_ACCEPTANCE_STANDARD_V1.md

harness/task_contracts/YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3.md
```

执行：

```bash
python scripts/validate_control_plane_admission.py
```

Admission 未通过前禁止产品实现、测试和 Runtime 操作。

## 2.4 V1.4 任务注册

在现有控制面中增量注册：

```text
harness/task_contracts/
  YUJIAN_26KF_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_P0_V1_4.md
```

按照现有权威结构完成必要的：

- `CONTROL_PLANE_REGISTRY.yaml` 静态权威文件登记。
- `PHASE_TASK_STATE_MACHINE.yaml` 任务登记。
- `UNIFIED_CONTRACT_REGISTRY.yaml` 合同登记。
- `FEATURE_MATRIX.yaml` 任务引用。
- `PROJECT_MASTER_STATE.yaml` 动态状态。
- `WORK_EXECUTION_STATE.json` 当前执行状态。
- `harness/build-log.md` 执行记录。

只做最小增量注册，不重建任何控制面。

新任务必须保留 V1.3 的父子关系和历史快照，不得要求先将 V1.3 错误标记为 PASS 才能继续修复。

静态合同和控制面修改必须先通过对应 Main Admission，再开始依赖它的产品实现。

---

# 第三部分｜冻结合同与禁止修改范围

## 3.1 模型资产冻结

必须保留当前生产资产：

- YOLOX Detector。
- TFLite Classifier。
- SlimSAM Vision Encoder。
- SlimSAM Decoder。
- Mask Decoder。
- ONNX Runtime。
- TensorFlow Lite Runtime。

必须从当前 Main 读取实际模型文件和 SHA256，不能只依据文件名或历史文档。

禁止：

1. 替换模型。
2. 重新训练模型。
3. 更改模型结构。
4. 修改 Tensor Shape 或 Type。
5. 修改预处理、Crop、Normalization、Padding。
6. 修改 Postprocess、NMS 或置信度阈值。
7. 修改官方类别映射。
8. 使用模拟模型输出替代真实推理。
9. 使用旧照片的 Embedding、Mask 或结果污染当前 Attempt。

任何模型、输入规格或识别语义变更必须先请求用户批准。

ORT Arena、Native Session、线程数量及生命周期策略同样禁止未经证据和授权擅自调整。

## 3.2 业务时钟冻结

| 参数 | 冻结值 |
|---|---:|
| 主 Stage 数量 | 13 |
| 主视觉时长 | 6000ms |
| Model Attempt Deadline | 60000ms |
| 鱼体稳定时间 | 1000ms |
| Result 子阶段 | 13.1–13.5 |

SceneClock 唯一起点：

`PHOTO_FIRST_FRAME_PRESENTED`

13 Stage：

| Stage | 时长 |
|---|---:|
| PHOTO_STABLE | 0ms |
| ORB_WAKE | 350ms |
| ORB_RELEASE | 600ms |
| PERIMETER_ARRIVAL | 125ms |
| PATH_TO_FISH | 125ms |
| CONTOUR_A | 450ms |
| CONTOUR_B | 450ms |
| CONTOUR_C | 450ms |
| FISH_GOLD_PEAK | 1000ms |
| ORB_RETURN | 350ms |
| ORB_TO_NAME | 850ms |
| GLYPH_REVEAL | 800ms |
| RESIDUE_SETTLE | 450ms |
| **合计** | **6000ms** |

禁止：

- 重置 SceneClock。
- 重启 Attempt 延长 Deadline。
- 通过 Coroutine 重建延长模型等待。
- 用 Timer 强制推进业务 Gate。
- 新建 Stage14–18。
- 建立第二套 SceneClock。

## 3.3 产品范围冻结

本轮只处理真实识别及其结果交接链路。

禁止扩展：

- 首页无关功能。
- 其他 Tab。
- AI-Orb-Demo 独立开发线。
- Fish-Mask-Demo 独立开发线。
- 新 Backend。
- 新数据库。
- 新识别架构。
- 无关页面视觉重构。

---

# 第四部分｜V1.3 未完成问题全部继承

以下 12 项全部保留，不允许漏项。

| 编号 | 问题 | V1.4 目标 |
|---|---|---|
| P0-01 | Detector READY 与 SlimSAM 启动时序竞争 | 唯一 Detector Accepted 事件 |
| P0-02 | SlimSAM 异常被统一包装 | 恢复真实异常与 StackTrace |
| P0-03 | ORB_ANCHOR 提前测量被拒绝 | 真实测量缓存和 Gate 接受 |
| P0-04 | PROCESSING_GEOMETRY Receipt 无效 | 修复 Geometry Producer |
| P0-05 | FishPath 未形成有效绑定 | Mask 到 FishPath 双端闭环 |
| P0-06 | 鱼体 A/B/C 未真实绘制 | 真实 Renderer 和 Draw Receipt |
| P0-07 | Orb Completion 固定 0f | 恢复真实 Completion |
| P0-08 | 中文 Glyph 未真实绘制 | 使用分类结果生成 Glyph |
| P0-09 | STATIC_RESULT 隐藏鱼种名称 | 正确显示有效分类名称 |
| P0-10 | Result Geometry / Handoff 风险 | 三种模式独立交接 |
| P0-11 | 真实推理证据不足 | 完整生产诊断 |
| P0-12 | 测试时序与生产不一致 | 生产 Consumer 集成测试 |

开始前必须对这 12 项重新执行源码审计。

已经被 `94a26d6b` 或后续 Main 代码实际修复的问题，不得重复开发；必须检查是否有完整测试和对应证据。

**以真实源码为准，而不是机械地重复历史整改。**

---

# 第五部分｜P0-01 Detector → Classifier / Encoder → Decoder

这是第一优先级。

## 5.1 Detector 唯一准入事件

必须建立或修复唯一的 Detector 接受入口。

逻辑参考：

```kotlin
acceptDetectorResultAndDispatch(
    sessionIdentity,
    attemptIdentity,
    photoIdentity,
    detectorResult
)
```

必须保证：

1. 当前 Session 有效。
2. 当前 Attempt 有效。
3. Photo Identity 一致。
4. Detector 原始结果有效。
5. BBox 来源真实。
6. Controller 接受 Detector Gate。
7. SessionStore 接受 Detector Result。
8. 生成 Detector Accepted Receipt。
9. Receipt 成功后才允许分发后续模型。

不得分别依赖多个 Compose Effect 竞争更新状态。

不得只凭 `assessment.primary.box` 判断 Controller 已经 READY。

不得在 Detector Gate 未接受时启动 SlimSAM。

## 5.2 Classifier / Encoder 真正并行

Detector Accepted 后：

```text
          DETECTOR_ACCEPTED
                  |
            Identity Check
                  |
             Parallel Run
              /       \
             /         \
      CLASSIFIER    ENCODER
          |             |
          ↓             ↓
     CLASS_RESULT    EMBEDDING
              \       /
               \     /
               DECODER
```

必须满足：

- 同一 Session。
- 同一 Attempt。
- 同一 Photo SHA。
- 独立分支状态。
- 独立真实输入输出。
- 独立失败原因。
- 真实时间戳存在重叠。
- Compose 重组不能重复启动。
- 同一 Attempt 不允许重复 Dispatch。

并行必须由真实模型运行日志证明。

## 5.3 Decoder 前置屏障

Decoder 启动前必须验证：

1. Detector Accepted。
2. Encoder Embedding READY。
3. Prompt READY。
4. Embedding Identity 正确。
5. Prompt Identity 正确。
6. Photo SHA 一致。
7. Decoder Session READY。
8. 当前 Attempt 未过期。

旧 Embedding、旧 Prompt、旧 Mask 和迟到 Native 结果不得覆盖当前 Attempt。

## 5.4 真实模型执行日志

至少记录：

```text
MODEL_BRANCH_DISPATCHED
MODEL_BRANCH_ADMISSION_ACCEPTED
MODEL_INPUT_PREPARE_STARTED
MODEL_INPUT_PREPARE_COMPLETED
NATIVE_SESSION_RUN_STARTED
NATIVE_SESSION_RUN_COMPLETED
MODEL_POSTPROCESS_STARTED
MODEL_POSTPROCESS_COMPLETED
MODEL_BRANCH_TERMINAL
```

每条日志包含：

```text
sessionId
attemptId
photoSha256
modelId
modelSha256
branch
inputTensorShape
inputTensorType
outputTensorShape
startTimestamp
endTimestamp
durationMs
nativeSessionState
resultStatus
failureClass
exceptionClass
exceptionMessage
stackTraceHash
```

---

# 第六部分｜P0-02 SlimSAM 真实 Mask 恢复

## 6.1 必须先确认真实根因

V1.3 已知历史失败：

SlimSAM 在启动后约 40–45ms 失败。

但当前不能直接假设根因仍然相同。

必须检查：

- Detector Gate 接受顺序。
- Encoder Session 初始化。
- Decoder Session 状态。
- Session 是否提前关闭。
- Bitmap 生命周期。
- Tensor 生命周期。
- Embedding Identity。
- Prompt Identity。
- Native Buffer。
- ONNX Runtime 异常。
- Session Poison。
- 并发关闭。
- Attempt Stale。
- Deadline。
- Mask Postprocess。

必须保留完整原始 Throwable、Cause Chain 和 StackTrace。

## 6.2 失败分类

至少区分：

```text
DETECTOR_GATE_NOT_ACCEPTED
SLIMSAM_SESSION_NOT_READY
SLIMSAM_ENCODER_INPUT_INVALID
SLIMSAM_ENCODER_RUN_FAILED
SLIMSAM_EMBEDDING_INVALID
SLIMSAM_PROMPT_INVALID
SLIMSAM_DECODER_INPUT_INVALID
SLIMSAM_DECODER_RUN_FAILED
SLIMSAM_MASK_POSTPROCESS_FAILED
SLIMSAM_NATIVE_SESSION_CLOSED
SLIMSAM_ATTEMPT_STALE
SLIMSAM_DEADLINE_EXPIRED
```

禁止将所有异常包装成：

`MODEL_INFERENCE_FAILED`

## 6.3 Mask 真实成功标准

必须生成：

```text
mask/
  original_mask.png
  processed_mask.png
  mask_metadata.json
```

必须验证：

- 文件真实存在。
- SHA256 正确。
- Mask 非空。
- Mask Coverage 合法。
- 尺寸与照片坐标变换一致。
- 当前 Photo Identity 一致。
- 当前 Attempt Identity 一致。
- 来源是实际 SlimSAM 输出。
- 可信度通过既有合同。

禁止固定 BBox、固定 Mask、手工轮廓和历史 Mask 替代当前模型结果。

## 6.4 Native Memory

必须记录：

- Java Heap。
- Native Heap。
- PSS。
- RSS。
- ORT Session。
- Tensor 分配与释放。
- Bitmap 数量。
- Buffer 生命周期。
- GC。
- LMK。
- Native Crash。

各类内存必须独立记录。

Native Heap 达到 2GB 时触发 P0 根因调查。

禁止通过增加云端 RAM、延长 60 秒 Deadline 或更换线程配置掩盖内存问题。

---

# 第七部分｜P0-03 Geometry / ORB_ANCHOR

重点审计：

```text
RecognitionGateDeadlineTracker.kt
RecognitionSceneAnimationController.kt
RecognizingScreen.kt
```

## 7.1 两种 Receipt 必须分开

**Layout Measurement Receipt**

表示真实布局测量，可以在 Gate 启动前发生。

**Actual Render Receipt**

表示 Renderer 已经真实完成绘制，必须在对应 Gate 启动后产生。

禁止把 Layout Measurement 冒充 GPU Render Receipt。

## 7.2 ORB_ANCHOR 早到缓存

必须支持：

```text
measuredAt < gateStartedAt
```

前提是测量数据真实有效。

Gate 接受时验证：

```text
acceptedAt >= gateStartedAt
acceptedAt <= gateDeadline
acceptedAt <= currentUptime
measuredAt <= acceptedAt
```

同时验证：

- Session Identity。
- Attempt Identity。
- Photo Identity。
- Geometry Version。
- Viewport。
- Transform。
- Anchor 坐标。

必须回归：

```text
Case A: gate 前 34ms 测量
Case B: gate 前 36ms 测量
```

不允许简单删除时间校验。

## 7.3 PROCESSING_GEOMETRY

必须从真实 Producer 找到：

- Compose Size。
- Viewport。
- Photo Content Rect。
- Image Transform。
- Geometry Version。
- Callback 生命周期。
- Attempt 身份。

不得直接设置：

```kotlin
geometryReady = true
```

不得使用固定坐标或固定 Geometry 通过 Gate。

---

# 第八部分｜P0-04 Mask → Contour → PStar → FishPath

必须恢复完整依赖：

```text
TRUSTED_MASK
     ↓
MASK_METADATA
     ↓
CONTOUR_EXTRACTION
     ↓
CONTOUR_CLOSED_VALIDATION
     ↓
PSTAR_RESOLUTION
     ↓
FISHPATH_PREPARE
     ↓
FISHPATH_COMMIT
     ↓
PATH_BIND_ACCEPTED
```

## 8.1 Contour

必须从当前 Mask 真实提取：

- 外轮廓。
- 闭合轮廓。
- 面积。
- 周长。
- 点数量。
- 连通性。
- 几何合法性。
- 自交检查。

禁止固定 77 点。

历史成功的 77 点闭合 Contour 仅作为参考，不是本轮强制点数。

必须确认 Contour 与 Mask SHA、Photo Identity、Attempt Identity 一致。

## 8.2 PStar / FishPath

必须复用：

`RecognitionPathBindingCommitCoordinator`

验证：

- Mask SHA 一致。
- Photo Identity 一致。
- Attempt Identity 一致。
- Geometry Version 一致。
- Path Hash 正确。
- Controller Commit 成功。
- SessionStore Commit 成功。
- Commit Receipt 真实有效。

禁止新建平行 FishPath Runtime。

## 8.3 鱼体 A/B/C 绘制

必须检查：

- KF06。
- KF07。
- KF08。
- Renderer 实际收到 FishPath。
- GL Thread 真正完成 Draw。
- Draw Call ID。
- Frame ID。
- Render Surface 有效。
- GPU 提交帧。
- Render Receipt。

至少输出：

```text
renderStage
attemptId
fishPathHash
maskSha256
geometryVersion
drawCallId
frameId
renderThread
drawStartedAt
drawCompletedAt
renderReceipt
```

不能使用 Stage 推进、Compose Composed 或 Coroutine 完成冒充真实绘制。

## 8.4 1000ms 稳定窗口

必须同时满足：

- 轮廓完整。
- FishPath 不变化。
- Mask Identity 不变化。
- Geometry 不变化。
- Render Surface 有效。
- 连续稳定 1000ms。

发生变化时重新开始稳定窗口。

禁止 Timer 到期直接推进。

---

# 第九部分｜P0-05 Orb 解体与中文 Glyph

重点检查：

```text
AIOrbMotion.kt
AIOrbCore
AIOrbPresentationState
OrbCompletion
OrbDissolve
OrbToGlyph
```

## 9.1 Orb Completion

必须修复：

```kotlin
val orbCompletion = 0f
```

恢复真实 Completion 数据源。

不能改成固定：

```kotlin
val orbCompletion = 1f
```

## 9.2 真实 Stage 交接

```text
STAGE10 ORB_RETURN
        ↓
真实 FishPath Return Energy
        ↓
STAGE11 ORB_TO_NAME
        ↓
Orb Core 收缩
        ↓
真实 Dissolve
        ↓
STAGE12 GLYPH_REVEAL
        ↓
中文 Glyph 绘制
        ↓
STAGE13 RESIDUE_SETTLE
```

必须保留原有：

- Orb Core。
- WebP 内核材质。
- 原有 GPU 渲染。
- 水下能量。
- Resident Filaments。
- 原有光效和材质。

不重新设计 Orb。

## 9.3 中文 Glyph

数据来源必须是：

```text
真实 TFLite Classifier
        ↓
Species Identity
        ↓
官方中文名称映射
        ↓
Glyph Path
        ↓
真实 Glyph Render
        ↓
NAME_STABLE
```

必须记录：

```text
speciesLabel
speciesName
classifierConfidence
glyphPathHash
glyphGeometryVersion
glyphDrawReceipt
glyphRenderFrame
nameStableTimestamp
```

禁止固定中文、随机鱼名、历史鱼名和演示文本。

---

# 第十部分｜P0-06 Result 三种交付模式

必须复用 V1.2 R1 的现有实现。

重点审查：

```text
RecognitionResultScreen.kt
RecognitionResultComponents.kt
RecognitionResultHandoffCommitCoordinator
RecognitionResultHandoffConsumer
RecognitionResultRuntime
RecognitionRevealSessionStore
```

不得新建第二套 Result Runtime。

## 10.1 FULL_REVEAL

必须满足：

- Trusted Mask。
- Contour Valid。
- FishPath Accepted。
- A/B/C Draw Receipt。
- 1000ms Stability。
- Orb Return。
- Orb Dissolve。
- Glyph Render。
- Result Handoff。

任何必要节点失败，不能伪造 FULL_REVEAL。

## 10.2 ORB_ONLY

允许 Mask/FishPath 不可用。

但必须：

- 符合既有 Orb-only 合同。
- 使用真实分类结果。
- 真实完成 Orb Reveal。
- 保留 Mask/FishPath 失败原因。
- 不伪造鱼体绘制。

## 10.3 STATIC_RESULT

必须：

- 使用真实分类器结果。
- 正确生成 ResultSnapshot。
- 不等待不适用的 FULL_REVEAL Gate。
- 不隐藏已确认的鱼种名称。
- 不虚构 Orb 已解体。
- 不跳过 Result 必要 Geometry。
- 保留降级原因。

特别修复：

`holdNameUntilHandoff`

不得错误隐藏 STATIC_RESULT 中已经确认的鱼种名称。

## 10.4 置信度合同

历史测试场景：

| 照片结果 | 历史置信度 | 预期 |
|---|---:|---|
| 黄骨鱼 | 97.67% | 显示黄骨鱼 |
| 鳜鱼 | 82.88% | 显示鳜鱼 |
| 鳜鱼 | 44.94% | 进入低置信度确认流程 |

实际运行允许出现合理的模型浮点变化。

不得为了复现历史结果修改阈值或强制输出指定鱼名。

低置信度不能伪装成确定识别结果。

## 10.5 Result 13.1–13.5

必须逐项执行当前冻结合同规定的五个子阶段。

复用：

- ResultSnapshot commit-once。
- Controller Prepare / Commit。
- Store Prepare / Commit。
- Compensation。
- Transaction In Doubt。
- Scene Owner Transfer。
- Idempotency。
- Result Geometry。
- Result Host 状态。

FULL_REVEAL、ORB_ONLY、STATIC_RESULT 必须各自拥有正确的交接条件。

禁止为了通过 Result 测试删除双端事务保护。

---

# 第十一部分｜生产集成测试与回归

## 11.1 真实生产 Consumer

必须使用现有：

- RecognitionFullFlowOrchestrator。
- RecognitionSceneAnimationController。
- RecognitionGateDeadlineTracker。
- RecognitionRevealSessionStore。
- RecognitionPathBindingCommitCoordinator。
- RecognitionResultHandoffCommitCoordinator。
- RecognitionResultHandoffConsumer。

只允许在 JVM 单元测试中替代外部模型 I/O。

真实模型执行必须使用实际模型文件。

## 11.2 必须保留的负向测试

原有 N01–N12 全部保留。

另外覆盖：

```text
N13 Detector Gate 未接受时启动 SlimSAM
N14 旧 Attempt Embedding 污染
N15 Decoder 使用错误 Prompt
N16 Geometry Version 变化
N17 Orb Completion 固定零值
N18 STATIC_RESULT 隐藏有效名称
N19 Compose Recreation 重复启动模型
N20 Renderer 在 Buffer 释放后继续使用
```

每项必须经过真实生产入口和同一 Consumer。

检查：

- 原始拒绝原因。
- Controller 状态。
- Store 状态。
- Gate。
- Event Sequence。
- Attempt Identity。
- Compensation。
- 是否错误推进 Stage。

不得通过直接修改私有状态伪造成功。

## 11.3 生产时序测试

必须覆盖：

1. Detector Result 先到、Controller Gate 后到。
2. Detector Gate 先到、Classifier 后到。
3. Classifier 先完成。
4. Encoder 先完成。
5. Decoder 提前启动。
6. Compose 重组。
7. 重复回调。
8. Anchor 早到。
9. Geometry 早到。
10. Gate 重复提交。
11. 旧 Attempt 迟到回调。
12. Native Session 关闭。
13. Bitmap 提前回收。
14. Result Consumer 重复交付。

必须证明生产代码和测试使用相同业务事件顺序。

## 11.4 全模块回归

当前 Main Android CI 已有 751 项 JVM 回归通过。

本轮执行策略：

- 每次修复先执行相关模块定向测试。
- 跨模块改动执行相关集成测试。
- 最终检查点执行全模块回归。
- 保留所有既有测试。
- 不允许降低断言、删除测试或 Skip 通过。
- 最终报告真实测试数量，不强制把新增测试数量固定为 751。

执行项目现有 Gradle 全模块测试任务，以及：

```bash
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

另行执行：

- AndroidTest 编译。
- Model Tensor Gate。
- Native Lifecycle Test。
- Evidence Export Test。
- 项目已注册的 API36 Instrumentation。

---

# 第十二部分｜B010 / B011 阻断治理

两个 Blocker 必须继续保留，但不能阻止独立开发。

## 12.1 B010：历史 Evidence 缺失

缺失原始文件：

```text
YuJian_Recognition_Evidence_4adf9e390096.zip
YuJian_Recognition_Evidence_a2434864d909.zip
YuJian_Recognition_Evidence_f3e96741fa31.zip
299389.mp4
```

这些文件用于三次历史失败的原始日志回放和历史 Mask 成功基准核验。

当前状态：

`B010 = OPEN`

必须继续寻找：

- 用户上传附件。
- 原始工作区。
- 历史 Work 目录。
- GitHub Actions Artifact。
- GitHub Releases。
- 已登记的历史 Evidence 索引。

恢复文件时必须验证：

- 原始 SHA256。
- 来源。
- 文件完整性。
- 原始 Photo Identity。
- JSONL 时间戳。
- 模型身份。
- Mask / Contour / FishPath 数据。

禁止用其他视频或 KF 截图冒充原始文件。

**B010 未解除时允许继续使用当前可用的真实照片和合法测试夹具开展新一轮独立复现。**

但必须标记：

`NEW_REPRODUCTION_NOT_HISTORICAL_REPLAY`

不能声称完成了三次原始历史回放。

## 12.2 B011：API36 物理任务授权

当前状态：

`B011 = AUTH_REQUIRED`

已知工作流：

`.github/workflows/android.yml`

物理任务：

`recognition-result-handoff-api36-physical`

必须传入：

```text
run_recognition_result_handoff=true
```

Runner 标签：

```text
self-hosted
yujian-android
```

执行要求：

1. 优先检查共享 Chrome 登录状态。
2. 如果已登录，通过 GitHub Actions UI 执行正确的 workflow_dispatch。
3. 必须明确选择正确的 Main 和 Exact-HEAD。
4. 必须将 `run_recognition_result_handoff` 设置为 true。
5. 提交后检查物理 Job 是否真正 QUEUED/RUNNING。
6. 如果 Runner 不可用，记录 `BLOCKED_INFRA`。
7. 如果浏览器未登录，准确记录 `AUTH_REQUIRED` 并请求用户完成登录。
8. 不得把 SKIPPED 作为 PASS。
9. 不得无限重复提交无效调度。

特别要求：

**V1.4 最终 Runtime 必须绑定 V1.4 实际产品源码 SHA。**

历史 C8/API36 任务可以作为历史证据，但不能替代 V1.4 Exact-HEAD Runtime。

## 12.3 两个阻断项不得阻止独立工作

B010、B011 均允许独立开发继续。

当外部条件未解决时：

- 继续源码整改。
- 继续 JVM 回归。
- 继续模型静态与资产验证。
- 继续可执行的真实推理测试。
- 继续 AndroidTest 编译。
- 继续 Debug APK 构建。
- 继续日志和 Evidence 导出能力修复。

不得因为 GitHub 登录或历史 ZIP 缺失而让整个 V1.4 停止。

---

# 第十三部分｜五轮真实 Attempt 验证

必须在同一应用进程内连续完成五轮识别。

| 轮次 | 场景 | 预期 |
|---|---|---|
| R01 | 黄骨鱼照片 | FULL_REVEAL |
| R02 | 同一黄骨鱼照片重新识别 | 独立 Attempt，FULL_REVEAL |
| R03 | 低置信度鳜鱼 | 合法降级或有效识别 |
| R04 | 高置信度鳜鱼 | FULL_REVEAL |
| R05 | 更换照片重新识别 | 新 Photo Identity，完整执行 |

必须满足：

- 五轮不崩溃。
- 不永久等待。
- 不复用旧 Mask。
- 不复用旧 Embedding。
- 不复用旧 FishPath。
- 不复用旧 ResultSnapshot。
- 不重复关闭 Native Session。
- 不发生 Bitmap 生命周期错误。
- 不发生 Scene Owner 错误。
- 每轮有独立 Evidence。

至少四轮高置信度有效照片完成 FULL_REVEAL。

低置信度轮次不得通过修改阈值强行变成 FULL_REVEAL。

如果 B010 仍然缺失，可以先使用可核验的新照片完成新一轮稳定性验证，但不得把新测试标记成历史三次回放。

---

# 第十四部分｜诊断和 Evidence 导出

## 14.1 FIRST_FAILURE

每个 Attempt 必须记录：

```text
FIRST_FAILURE
FIRST_FAILURE_STAGE
FIRST_FAILURE_COMPONENT
FIRST_FAILURE_REASON
FIRST_FAILURE_EXCEPTION
FIRST_FAILURE_STACKTRACE
FIRST_FAILURE_TIMESTAMP
```

后续错误单独追加。

不得因 Result 最终显示而覆盖之前的模型或 Mask 失败。

## 14.2 必须具备的业务事件

```text
PHOTO_FIRST_FRAME_PRESENTED
PHOTO_GEOMETRY_MEASURED
PHOTO_GEOMETRY_ACCEPTED

DETECTOR_RUN_STARTED
DETECTOR_RUN_COMPLETED
DETECTOR_GATE_ACCEPTED

CLASSIFIER_RUN_STARTED
CLASSIFIER_RUN_COMPLETED

VISION_ENCODER_STARTED
VISION_ENCODER_COMPLETED

DECODER_ADMISSION_ACCEPTED
DECODER_RUN_STARTED
DECODER_RUN_COMPLETED

MASK_TRUSTED
CONTOUR_EXTRACTED
CONTOUR_VALIDATED

PSTAR_ACCEPTED
FISHPATH_COMMITTED

CONTOUR_A_DRAWN
CONTOUR_B_DRAWN
CONTOUR_C_DRAWN

FISH_GOLD_STABLE

ORB_RETURN_STARTED
ORB_RETURN_ACCEPTED
ORB_CONTRACTING
ORB_DISSOLVE_COMPLETED

GLYPH_PATH_READY
GLYPH_RENDER_COMPLETED
NAME_STABLE

RESULT_TRANSACTION_BEGIN
RESULT_TRANSACTION_COMMITTED
RESULT_SCENE_OWNER_TRANSFERRED

RESULT_13_1_ACCEPTED
RESULT_13_2_ACCEPTED
RESULT_13_3_ACCEPTED
RESULT_13_4_ACCEPTED
RESULT_13_5_ACCEPTED
```

每条事件必须包含：

- Session ID。
- Attempt ID。
- Photo SHA256。
- Event Sequence。
- Stage。
- Component。
- Geometry Version。
- Mask SHA256。
- FishPath Hash。
- Model Identity。
- Monotonic Timestamp。
- Result。
- Failure Reason。

## 14.3 Evidence ZIP

每个实际 Attempt 独立生成：

```text
YuJian_Recognition_Evidence_R01.zip
YuJian_Recognition_Evidence_R02.zip
YuJian_Recognition_Evidence_R03.zip
YuJian_Recognition_Evidence_R04.zip
YuJian_Recognition_Evidence_R05.zip
```

至少包含：

```text
manifest.json
build_info.json
device_info.json

session/
  session_identity.json
  session_summary.json

logs/
  recognition_events.jsonl
  model_inference.jsonl
  mask_runtime.jsonl
  stage_timeline.jsonl
  orb_render_trace.jsonl
  gpu_trace.jsonl
  result_geometry_diagnostics.jsonl
  logcat.txt

mask/
  original_mask.png
  processed_mask.png
  mask_metadata.json

contour/
  contour_raw.json
  contour_closed.json
  contour_metadata.json

fishpath/
  fishpath.json
  fishpath_metadata.json

glyph/
  glyph_path.json
  glyph_render_receipt.json

frames/
  frame_index.json
  checkpoint_index.json
  checkpoints/

reports/
  model_summary.json
  full_flow_summary.json
  result_evidence_status.json
  capture_integrity.json
  failure_summary.json

SHA256SUMS.txt
```

未生成文件必须标记：

`NOT_GENERATED`

并记录真实原因。

禁止创建空文件冒充成功。

Evidence ZIP 必须可以在用户真机上直接导出，不依赖 ADB。

---

# 第十五部分｜执行阶段与自主推进

V1.4 必须按照以下阶段持续推进。

## Phase 0｜Admission / Source Lock / Task Registration

完成：

- 最新 Main。
- 六层控制面。
- V1.4 合同登记。
- V1.3 状态继承。
- B010/B011 保留。
- Admission。

未通过不得进入产品实现。

## Phase 1｜生产源码全链路审计

必须实际追踪：

```text
Photo
→ Detector
→ Classifier / Encoder
→ Decoder
→ Mask
→ Contour
→ PStar
→ FishPath
→ Renderer
→ Orb
→ Glyph
→ Result
```

产出：

```text
SOURCE_LOCK_REPORT.md
PRODUCTION_CALL_GRAPH.md
P0_ROOT_CAUSE_MATRIX.md
FIRST_FAILURE_CAUSAL_GRAPH.md
```

必须区分：

- 已修复。
- 已有测试但缺少 Runtime 证据。
- 尚未修复。
- 新发现问题。
- 环境阻断。

不能只生成审计报告就结束。

## Phase 2｜恢复真实模型链路

优先完成：

1. Detector Accepted。
2. Classifier / Encoder 并行。
3. Decoder Barrier。
4. SlimSAM 原始异常。
5. Native 生命周期。
6. Trusted Mask。

每项必须有对应测试。

## Phase 3｜恢复 Geometry / Mask / FishPath

完成：

1. Geometry Producer。
2. Anchor 缓存。
3. Layout Receipt。
4. Mask 到 Contour。
5. PStar。
6. FishPath Prepare。
7. FishPath Commit。
8. 双端 Identity。

## Phase 4｜恢复真实鱼体绘制

完成：

1. Contour A。
2. Contour B。
3. Contour C。
4. GPU Draw Receipt。
5. 1000ms Stability。

## Phase 5｜Orb / Glyph / Result

完成：

1. Orb Completion。
2. Orb Return。
3. Orb Dissolve。
4. 中文 Glyph。
5. Name Stable。
6. Result 三种模式。
7. Result 13.1–13.5。
8. 双端事务。
9. Scene Owner Transfer。

## Phase 6｜真实生产集成

完成：

- 至少一次真实照片 FULL_REVEAL。
- ORB_ONLY 合法降级。
- STATIC_RESULT 正常显示名称。
- 低置信度处理。
- 失败、取消、超时和重新识别。
- Result 完整交接。

## Phase 7｜历史回放和五轮稳定性

B010 解除后执行三次原始历史回放。

同时完成五轮独立 Attempt。

如果 B010 未解除，先完成可用的新测试，历史回放继续保留 BLOCKED。

## Phase 8｜全模块回归

执行定向测试、全模块回归、Lint、AndroidTest 编译和 APK 构建。

## Phase 9｜独立源码复审

重新检查：

- 是否存在重复模型 Dispatch。
- 是否存在绕过 Orchestrator 的入口。
- 是否存在 Fake Receipt。
- 是否存在 Timer 强制推进。
- 是否存在固定 BBox、Mask、Path 或中文名称。
- 是否存在旧 Attempt 污染。
- 是否存在 Native 生命周期问题。
- 是否存在 Result 事务退化。
- 是否存在 Compose Recreation 重复推理。
- 是否存在失败分支永久等待。

本轮引入的问题必须在本轮修复。

## Phase 10｜APK / Evidence / Main 交付

必须绑定最终源码 SHA。

完成：

- Debug APK。
- APK SHA256。
- Delivery ZIP。
- Evidence ZIP。
- Exact-HEAD Admission。
- Exact-HEAD Android CI。
- GitHub Artifact 回读。
- Main 状态更新。

---

# 第十六部分｜自主纠错和持续开发规则

## 16.1 Codex 的自主权限

在 Goal V1.0 授权范围内，Codex 必须主动完成：

1. 源码审查。
2. 根因分析。
3. 修复方案选择。
4. 生产代码修改。
5. 定向测试。
6. 集成测试。
7. 构建。
8. APK 生成。
9. Evidence 导出。
10. Main 提交。
11. CI 验收。
12. 状态更新。
13. 继续下一项可执行任务。

不需要每修复一个普通工程问题就等待用户批准。

ChatGPT 不负责并行修改产品源码。

## 16.2 每次失败必须完成根因闭环

```text
FIRST_FAILURE
      ↓
查找真实 Producer
      ↓
查找真实 Consumer
      ↓
确认 Identity
      ↓
确认事件顺序
      ↓
确认状态 Owner
      ↓
确认实际异常
      ↓
Root Cause Classification
      ↓
最小生产代码修复
      ↓
定向测试
      ↓
跨模块回归
      ↓
APK / Evidence
      ↓
继续下一问题
```

每个问题记录：

- Root Cause：CONFIRMED / PARTIAL / HYPOTHESIS / REJECTED。
- Source File。
- Code Change。
- 修复前失败测试。
- 修复后通过测试。
- 新 Source SHA。
- 剩余风险。

错误码不是根因。

## 16.3 重试熔断

必须使用：

`tools/work_execution_v2/failure_gate.py`

遵守现有 Retry Budget：

- 初始尝试 1 次。
- 自动修复最多 2 次。
- 单 Gate 总尝试最多 3 次。
- 同一失败类别连续两轮没有可验证进步时提前停止。

禁止通过：

- 更换 Task ID。
- 更换 Source SHA。
- 创建新分支。
- 新建工作区。

重置同一个失败的预算。

环境失败和产品代码失败必须分别分类。

## 16.4 允许继续的情况

遇到以下情况不能直接结束整个 Work：

- B010 原始 Evidence 缺失。
- B011 GitHub 浏览器未登录。
- API36 Runner 暂时不可用。
- 某个非必要外部测试服务不可用。

必须继续所有不依赖该条件的工作。

只有必要外部条件完全阻止当前工作、Control Plane Admission 失败、触及用户决策边界或 Retry Budget 耗尽时，才允许暂停对应 Gate。

## 16.5 禁止行为

禁止：

1. 只写报告不修改生产代码。
2. 只增加测试数量不修复业务。
3. 把 SlimSAM 失败改成 ORB_ONLY 后宣称 FULL_REVEAL 成功。
4. 把 ORB_ONLY 改成 STATIC_RESULT 掩盖问题。
5. 固定 Orb Completion。
6. 固定中文名称。
7. 使用 BBox 伪造 Mask。
8. 使用固定路径伪造 FishPath。
9. 使用 Stage 推进伪造 GPU Draw Receipt。
10. 用 Timer 伪造 1000ms Stability。
11. 删除历史失败日志。
12. 修改模型阈值掩盖错误。
13. 修改 6000ms 或 60000ms 合同。
14. 创建第二套 Orchestrator 或 Result Runtime。
15. 为了通过测试降低断言。
16. 把 SKIPPED 解释成 PASS。

---

# 第十七部分｜APK 交付

## 17.1 基础功能验收后必须交付 APK

本轮不能因为 API36 物理 Runner 阻塞就不生成 APK。

只要：

- 生产源码修改完成。
- 相关定向测试通过。
- 基础回归通过。
- Android Debug APK 构建成功。
- 模型资源和 SHA 校验通过。

就应交付可安装的 Debug APK，供用户进行真机验证。

此类 APK 必须明确标记：

`DEVICE_TEST_CANDIDATE_NOT_FINAL_ACCEPTED`

不能宣称产品完整验收通过。

如果后续产品源码继续修改，旧 APK 立即失去最新源码交付资格，必须重新构建。

## 17.2 APK 文件

生成：

```text
YuJian_P0_V1_4_26KF_Debug_<SHA8>.apk

YuJian_P0_V1_4_26KF_Delivery_<SHA8>.zip

APK_BUILD_INFO.txt
MODEL_ASSET_MANIFEST.json
SHA256SUMS.txt
```

执行：

```bash
./gradlew :app:assembleDebug \
  --console=plain \
  --stacktrace \
  --no-daemon \
  --max-workers=1
```

验证：

- Package Name。
- VersionCode。
- VersionName。
- APK 签名。
- 模型资产。
- Detector SHA。
- Classifier SHA。
- Encoder SHA。
- Decoder SHA。
- Tensor Contract。
- SourceRevision。
- APK SHA256。

ZIP 必须验证：

```bash
unzip -t YuJian_P0_V1_4_26KF_Delivery.zip

sha256sum YuJian_P0_V1_4_26KF_Debug.apk

sha256sum -c SHA256SUMS.txt
```

ZIP 内 APK 与独立 APK 必须逐字节一致。

## 17.3 GitHub 交付

必须：

- 直接提交 Main。
- 普通 Fast-forward Push。
- 不创建产品分支。
- 不创建产品 PR。
- 不 Force Push。
- 不改写历史。
- 触发 Exact-HEAD CI。
- 上传 APK Artifact。
- 上传 Delivery ZIP Artifact。
- 回读并验证 Artifact。
- 返回真实 GitHub 下载地址。

N009 发布授权继续有效。

没有明确授权不得创建 Release 或 Tag。

---

# 第十八部分｜报告和状态文件

报告目录：

```text
harness/reports/
  YUJIAN_26KF_REAL_RECOGNITION_MASK_FISHPATH_RESULT_E2E_P0_V1_4/
```

必须生成：

```text
WORK_FINAL_REPORT.md

SOURCE_LOCK_REPORT.md

P0_ROOT_CAUSE_MATRIX.md

PRODUCTION_CALL_GRAPH.md

FIRST_FAILURE_CAUSAL_GRAPH.md

MODEL_CAUSAL_EXECUTION_REPORT.md

SLIMSAM_NATIVE_EXECUTION_REPORT.md

GEOMETRY_ANCHOR_GATE_REPORT.md

MASK_CONTOUR_FISHPATH_REPORT.md

GPU_RENDER_RECEIPT_REPORT.md

ORB_DISSOLVE_GLYPH_REPORT.md

RESULT_DELIVERY_MODE_REPORT.md

RESULT_TRANSACTION_REPORT.md

FULL_FLOW_INTEGRATION_REPORT.md

THREE_FAILURE_REPLAY_REPORT.md

FIVE_ATTEMPT_STABILITY_REPORT.md

UNIT_TEST_REPORT.md

API36_RUNTIME_REPORT.md

NATIVE_MEMORY_REPORT.md

APK_BUILD_INFO.txt

MODEL_ASSET_MANIFEST.json

SHA256SUMS.txt

EVIDENCE_INDEX.md
```

每个问题必须报告：

| 字段 | 要求 |
|---|---|
| 原始问题 | 实际表现 |
| FIRST_FAILURE | 第一个失败事件 |
| Root Cause | 根因等级和证据 |
| Source File | 修改文件 |
| Code Change | 实际修改 |
| Test | 测试结果 |
| Runtime | 真实运行结果 |
| Evidence | 可核验文件 |
| Final Status | PASS / FAIL / BLOCKED / NOT_RUN |

必须更新现有：

- `PROJECT_MASTER_STATE.yaml`
- `WORK_EXECUTION_STATE.json`
- `harness/build-log.md`

保留 V1.3 历史状态、B010/B011 和所有原始证据。

---

# 第十九部分｜最终验收标准

| 编号 | 验收项目 | 目标 |
|---|---|---|
| 01 | Source Lock / Admission | PASS |
| 02 | Detector Accepted | PASS |
| 03 | Classifier 真实推理 | PASS |
| 04 | Encoder 真实推理 | PASS |
| 05 | Classifier / Encoder 并行 | PASS |
| 06 | Decoder Barrier | PASS |
| 07 | SlimSAM 原始异常可追踪 | PASS |
| 08 | SlimSAM 真实 Mask | PASS |
| 09 | Mask Identity / SHA | PASS |
| 10 | Contour 闭合 | PASS |
| 11 | PStar | PASS |
| 12 | FishPath 双端提交 | PASS |
| 13 | Geometry Producer | PASS |
| 14 | ORB_ANCHOR 早到缓存 | PASS |
| 15 | 鱼体 A/B/C 真实绘制 | PASS |
| 16 | GPU Render Receipt | PASS |
| 17 | 鱼体稳定 1000ms | PASS |
| 18 | Orb Return | PASS |
| 19 | Orb 真实解体 | PASS |
| 20 | 中文 Glyph 真实绘制 | PASS |
| 21 | Name Stable | PASS |
| 22 | FULL_REVEAL | PASS |
| 23 | ORB_ONLY | PASS |
| 24 | STATIC_RESULT | PASS |
| 25 | Result 13.1–13.5 | PASS |
| 26 | Result 双端事务 | PASS |
| 27 | 20 项负向测试 | PASS |
| 28 | 生产时序集成测试 | PASS |
| 29 | 三次历史失败回放 | PASS |
| 30 | 五轮稳定性 | PASS |
| 31 | 全模块 JVM 回归 | PASS |
| 32 | AndroidTest 编译 | PASS |
| 33 | API36 真实运行 | PASS |
| 34 | Native Memory 诊断 | PASS |
| 35 | Evidence ZIP | PASS |
| 36 | Debug APK SHA256 | PASS |
| 37 | Delivery ZIP | PASS |
| 38 | Exact-HEAD CI | PASS |
| 39 | Main 远端一致 | PASS |

B010、B011 未解除时，对应项目必须保持 BLOCKED / NOT_RUN，不得伪造 PASS。

用户真实设备验收另行记录。

---

# 第二十部分｜最终执行纪律

本轮 Codex 不需要用户逐项分配任务。

必须主动：

1. 读取最新 Main。
2. 完成 Admission。
3. 建立 V1.4 任务状态。
4. 审视现有生产代码。
5. 确认每个真实问题。
6. 选择最小修改方案。
7. 实施生产代码整改。
8. 完成定向测试。
9. 完成跨模块测试。
10. 构建 Debug APK。
11. 导出诊断 Evidence。
12. 提交 Main。
13. 完成 Exact-HEAD CI。
14. 检查剩余问题。
15. 继续下一项可执行整改。

每轮必须产生至少一项可核验进展：

- 已修复的真实生产问题；
- 已确认的真实根因；
- 可重复的失败复现；
- 已通过的跨模块业务闭环；
- 已解除的外部阻断。

不得只增加代码、文档或测试数量冒充进展。

## 用户与 Codex 的职责

**Codex：**

负责代码、基础功能测试、真实可执行的自动化测试、APK 构建、诊断日志、Evidence、GitHub Main 和 CI。

**用户：**

负责 HUAWEI CMS-AL20 / Android 16 真机安装、实际使用、视觉体验验收和设备日志收集。

**ChatGPT：**

负责独立审视 Codex 的代码与执行结果、分析根因、检查 Evidence、判断是否真正完成，以及制定下一轮整改指令。

Codex 可以采集 GPU 帧、PixelCopy 和技术诊断数据，但不能代替用户完成主观视觉验收。

## 最终停止条件

不能因为：

- 文档完成；
- Admission 通过；
- APK 生成；
- 751 项测试通过；
- 某个模块 PASS；
- 某一轮测试成功；

就自动停止 Goal。

只有完整产品验收达成，或出现真实外部阻断、必须用户决策或安全停止条件，才允许结束当前执行循环。

外部阻断解除后，必须从最新 Main 状态继续，不得重建工程或重复已通过工作。

---

# 最终目标

**让 Yujian_App 真正成为能够识别钓友真实鱼获的 Android AI 产品。**

用户拍摄一张照片：

1. AI 真正识别鱼种。
2. AI 真正分割鱼体。
3. AI 真正生成鱼体轮廓。
4. 鱼体真实完成 A/B/C 绘制。
5. 鱼体稳定后 AI Orb 真实解体。
6. 真实中文鱼种名称从 Orb 中凝聚揭晓。
7. Result 正确显示鱼获信息。
8. 用户能够继续保存鱼获记录。

不是让测试报告变绿。

不是让 APK 能安装就算完成。

不是让 Result 页面出现就算完成。

不是让 STATIC_RESULT 掩盖 Mask 失败。

**必须让真实业务链路从照片输入一直执行到 Result 完成交接，并且每个关键节点都有真实输入、真实执行、真实输出和可核验证据。**

本轮开始执行后，Codex 必须持续推进 V1.4，直至完成所有可执行的产品整改和交付 Gate。V1.3 的历史状态与未解决问题完整保留，Goal V1.0 始终保持 ACTIVE，直至真正完成产品最终验收。