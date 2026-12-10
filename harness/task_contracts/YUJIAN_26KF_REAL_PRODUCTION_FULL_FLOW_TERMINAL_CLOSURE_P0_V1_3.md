# Work P0 V1.3｜26KF 真实生产全链路一次性终局整改

**真实模型推理恢复 × Detector/Mask 因果闭环 × Geometry/Anchor Gate 修复 × FishPath 真实绘制 × Orb 解体与中文 Glyph × Result 完整交接 × 五轮稳定性 × Debug APK 交付**

---

## 0. 任务基本信息

**Task ID：**

`YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_TERMINAL_CLOSURE_P0_V1_3`

**Repository：**

`pan277942135/Yujian_App`

**Target Branch：**

`main`

**唯一开发线：** Main，不创建新分支，不创建产品 PR。

**任务编写时已知 Main：**

`07cd77b3122c633805f536af4a987aa405adbbb4`

**对应产品代码 Commit：**

`17a29a990a25b590ca7f7e61946172eae629456d`

**上一轮：**

`Work P0 V1.2 R1`

**上一轮状态：**

`CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

**本轮目标状态：**

`REAL_PRODUCTION_FULL_FLOW_PASS_APK_READY_FOR_FINAL_DEVICE_ACCEPTANCE`

**本轮唯一目标：**

彻底解决 V1.2 R1 真机测试中暴露的生产问题，使真实鱼获照片能够完成：

`照片加载 → Detector → Classifier/Encoder 并行 → Decoder → Trusted Mask → Contour → PStar → FishPath → 鱼体 A/B/C 绘制 → 鱼体稳定 → Orb Return → Orb 解体 → 中文 Glyph 凝字 → Result 13.1–13.5`

并完成连续五轮真实识别验证，交付最终 Debug APK 和完整 Evidence ZIP。

**本轮不是新一轮架构设计，不是局部 Hotfix，也不是增加测试数量的任务。**

必须以实际生产代码、真实模型执行和完整业务运行证据证明问题已经解决。

---

# 第一部分｜本轮问题清单与根因基线

## 1.1 当前 Main 已经发现的生产问题

以下问题已经通过 V1.2 R1 生产源码及真机日志定位。

必须全部纳入本轮整改，不允许遗漏。

| 编号 | 问题 | 当前证据 | 整改目标 |
|---|---|---|---|
| P0-01 | Detector READY 与 SlimSAM 启动存在时序竞争 | 三次 Mask 均在约40–45ms失败，Controller Detector READY 晚到 | 统一事件准入与模型启动顺序 |
| P0-02 | SlimSAM 异常被统一转换为 MODEL_INFERENCE_FAILED | 缺少原始异常堆栈 | 恢复真实分割并完整记录失败原因 |
| P0-03 | ORB_ANCHOR 提前测量被 Gate 拒绝 | 第一次早到34ms，第三次早到36ms | 修复缓存测量与 Gate 时间合同 |
| P0-04 | PROCESSING_GEOMETRY 未形成有效 Receipt | 第二次 Geometry Version=0 | 修复真实 Geometry Producer |
| P0-05 | FishPath 未形成有效绑定 | 三次 Mask/Contour 失败 | 恢复真实 Mask 到 FishPath 闭环 |
| P0-06 | 鱼体 A/B/C 绘制没有启动 | 三次均未取得有效 Render Receipt | 恢复实际 Renderer 绘制 |
| P0-07 | Orb Completion 固定为 0f | RecognizingScreen.kt | 恢复真实 Orb 收缩与解体进度 |
| P0-08 | 中文 Glyph 没有实际绘制 | Orb/Reveal Gate 未完成 | 恢复真实鱼种名称 Glyph |
| P0-09 | STATIC_RESULT 错误隐藏鱼种名称 | Result Components holdNameUntilHandoff | 降级结果必须显示真实分类名称 |
| P0-10 | Result Geometry / HANDOFF_ACK 存在分支适配风险 | 第二次 FIRST_FAILURE=HANDOFF_ACK_TIMEOUT | 三种交付模式独立完成交接 |
| P0-11 | 真实模型执行证据不足 | 日志只保留通用失败码 | 建立端到端诊断闭环 |
| P0-12 | 测试与生产事件时序不一致 | JVM 测试未覆盖真实 Compose/模型调度竞态 | 建立真实生产事件回放和运行验收 |

以上12项全部为本轮 P0。

## 1.2 三次真机测试的固定证据

必须读取和复用以下三个 ZIP：

```text
YuJian_Recognition_Evidence_4adf9e390096.zip
YuJian_Recognition_Evidence_a2434864d909.zip
YuJian_Recognition_Evidence_f3e96741fa31.zip
```

以及：

```text
299389.mp4
```

重点检查：

```text
logs/
  model_inference.jsonl
  mask_runtime.jsonl
  recognition_events.jsonl
  stage_timeline.jsonl
  orb_render_trace.jsonl
  gpu_trace.jsonl
  result_geometry_diagnostics.jsonl
  logcat.txt
  waterlight_paths.jsonl

reports/
  model_summary.json
  result_evidence_status.json
  evidence_availability.json

session/
  session_identity.json
  session_summary.json

frames/
  26kf_checkpoint_index.json
  frame_index.json
  checkpoints/
```

不得只阅读上一轮生成的摘要。

必须读取原始 JSONL、时间戳、异常信息、事件顺序和模型身份。

### 三次测试的已知事实

| 项目 | 第一次 | 第二次 | 第三次 |
|---|---|---|---|
| 分类结果 | 黄骨鱼 | 鳜鱼 | 鳜鱼 |
| 置信度 | 97.67% | 44.94% | 82.88% |
| SlimSAM | FAILED | FAILED | FAILED |
| Mask | 无 | 无 | 无 |
| Contour | 0点 | 0点 | 0点 |
| FishPath | 未生成 | 未生成 | 未生成 |
| 鱼体绘制 | 未启动 | 未启动 | 未启动 |
| Result | 已显示 | 低置信度页面 | 已显示 |

特别关注：

**第一次和第三次：**

ORB_ANCHOR 测量早于 Gate 开始约34ms、36ms，但接受时间合法。

**第二次：**

PROCESSING_GEOMETRY_TIMEOUT，Geometry Version=0，最终没有进入 ORB_WAKE。

**SlimSAM：**

三次均在启动后约40–45ms失败，必须确认究竟是前置条件异常、模型 Session 问题、输入准备错误，还是 ONNX Native 执行异常。

不得预先假设根因已经全部确认。

## 1.3 历史成功证据必须复用

V2.4 R1 历史记录中，存在相同黄骨鱼照片成功生成：

- Mask Quality：GOOD。
- 闭合 Contour：77点。
- SlimSAM：READY。

必须找到对应的历史：

- 原始照片 SHA256。
- Detector 输出。
- Classifier 输出。
- Mask 文件。
- Mask SHA256。
- Contour Geometry。
- FishPath。
- 模型资产 SHA256。
- 预处理配置。

建立：

`HISTORICAL_MASK_SUCCESS_BASELINE`

以此作为本轮回归基准。

必须确认照片内容和 SHA256 一致。

如果原始照片文件无法从历史 Evidence 或仓库恢复，明确报告缺失，不得拿 KF02 截图冒充原始照片。

---

# 第二部分｜SOURCE LOCK 与范围冻结

## 2.1 必须从最新 Main 开始

执行：

```bash
git fetch origin
git status --short
git rev-parse HEAD
git rev-parse origin/main
git log -8 --oneline --decorate
```

读取：

```text
AGENTS.md
CONTROL_PLANE_REGISTRY.yaml
WORK_EXECUTION_STATE.json
PROJECT_MASTER_STATE.yaml
harness/CODEX_PROGRESSIVE_DEVELOPMENT_ACCEPTANCE_STANDARD_V1.md
harness/STATE_UPDATE_PROTOCOL.md
```

执行：

```bash
python scripts/validate_control_plane_admission.py
```

必须确认：

1. Repository 正确。
2. Main 当前 SHA。
3. 本地和远端同步状态。
4. Control Plane Admission。
5. 当前 Work State。
6. Failure Gate 重试预算。
7. Required Checks。
8. GitHub 推送权限。

如果 Main 已经前进，以最新远端 Main 为准，禁止回退到旧 SHA。

必须保护：

- 历史 PR #346。
- V1.1 合同。
- V1.2 R1 生产代码。
- 历史 Mask 成功证据。
- 已有模型资产。
- 历史失败账本。

不得修改旧提交历史。

## 2.2 必须复用 V1.2 R1

重点复用：

```text
RecognitionFullFlowOrchestrator
RecognitionResultHandoffCommitCoordinator
RecognitionResultHandoffConsumer
RecognitionAttemptRuntimeViewModel
RecognitionPathBindingCommitCoordinator
RecognitionSceneAnimationController
RecognitionRevealSessionStore
RecognitionResultRuntime
```

**禁止重新开发第二套 Orchestrator、Result Runtime、FishPath Runtime 或模型调度系统。**

本轮采用最小必要修改原则。

## 2.3 冻结参数

以下参数全部保持原样：

| 参数 | 冻结值 |
|---|---|
| 顶层 Stage | 13 |
| 主动视觉总时长 | 6000ms |
| Model Attempt Deadline | 60000ms |
| 鱼体稳定时间 | 1000ms |
| Detector | 原生产模型 |
| Classifier | 原生产模型 |
| SlimSAM | 原生产模型 |
| Model Input / Output Tensor | 不变 |
| 模型 SHA256 | 不变 |
| Preprocess / Postprocess | 不变 |
| Native Session 策略 | 不随意修改 |
| 线程配置 | 不随意修改 |

13 Stage：

```text
01 PHOTO_STABLE             0ms
02 ORB_WAKE                350ms
03 ORB_RELEASE             600ms
04 PERIMETER_ARRIVAL       125ms
05 PATH_TO_FISH            125ms
06 CONTOUR_A               450ms
07 CONTOUR_B               450ms
08 CONTOUR_C               450ms
09 FISH_GOLD_PEAK         1000ms
10 ORB_RETURN              350ms
11 ORB_TO_NAME             850ms
12 GLYPH_REVEAL            800ms
13 RESIDUE_SETTLE          450ms
--------------------------------
合计                     6000ms
```

13.1–13.5 仍为 Result 子阶段。

SceneClock 唯一起点：

`PHOTO_FIRST_FRAME_PRESENTED`

禁止通过重置 SceneClock、重启 Attempt 或重新创建 Coroutine 延长模型等待时间。

---

# 第三部分｜P0-01 Detector → Classifier / Encoder / Decoder 因果闭环

这是整个任务的第一优先级。

## 3.1 当前生产问题

当前：

`RecognizingScreen.kt`

存在不同 Compose Effect 分别处理：

- Detector 结果更新。
- Controller Detector Gate 更新。
- SlimSAM 启动。
- Encoder 预计算。

这使：

`assessment.primary.box != controller.modelGates.detector READY`

两者不是同一时刻成立。

而 Orchestrator 的：

`executeModelBoundaryInternal()`

又严格检查 Detector READY。

最终造成：

- SlimSAM 被提前拒绝。
- 异常被包装为 MODEL_INFERENCE_FAILED。
- Mask FAILED。
- Contour 不存在。
- FishPath 不存在。
- 鱼体绘制无法开始。

## 3.2 建立唯一 Detector Accepted 事件

必须建立唯一生产入口：

```kotlin
acceptDetectorResultAndDispatch(
    sessionIdentity,
    attemptIdentity,
    photoIdentity,
    detectorResult,
)
```

实际接口可以按照现有架构调整。

但是必须保证以下操作属于同一个有序业务事件：

1. 验证当前 Session。
2. 验证 Attempt。
3. 验证 Photo Identity。
4. 验证 Detector 原始结果。
5. 验证真实 BBox。
6. Controller 接受 Detector Gate。
7. SessionStore 记录有效 Detector Result。
8. 生成 Detector Accepted Receipt。
9. 只有 Receipt 成功后才允许启动后续模型分支。

不得让 `assessment` 更新成为唯一的 Detector 完成依据。

不得通过另一个 Compose Effect 猜测 Controller 是否已经 READY。

## 3.3 Classifier 与 Encoder 并行

Detector Accepted 后：

```text
             DETECTOR_ACCEPTED
                    |
             Identity Validation
                    |
              Parallel Dispatch
                 /       \
                /         \
               ↓           ↓
          CLASSIFIER    VISION_ENCODER
               |           |
               ↓           ↓
         CLASSIFICATION  EMBEDDING
            READY         READY
                \         /
                 \       /
                  ↓     ↓
                 DECODER
```

要求：

- Classifier 与 Encoder 真实并行。
- 两者共用同一 Attempt Identity。
- 两者共用同一 Photo Identity。
- 各自拥有独立执行状态。
- 任一分支失败不得伪造另一分支成功。
- Classifier 完成不能取消 Encoder。
- Encoder 完成不能阻断 Classifier。
- 不允许重复启动同一个分支。
- Compose 重组不能重新执行模型。

并行必须通过真实时间戳证明存在重叠。

禁止用两个串行 Fake Task 伪造并行。

## 3.4 Decoder 前置屏障

Decoder 必须等待：

1. Detector Accepted。
2. Vision Encoder Embedding READY。
3. Prompt READY。
4. Embedding Identity 与当前 Attempt 一致。
5. Prompt Identity 与当前 Attempt 一致。
6. Photo SHA 一致。
7. Decoder Session READY。
8. 共享 Attempt Deadline 未过期。

不得：

- 复用旧照片 Embedding。
- 使用旧 Attempt Prompt。
- 使用上一轮 Mask。
- 使用迟到 Native 结果覆盖当前 Attempt。

## 3.5 真实推理边界

必须确认真实调用：

- YOLOX Detector Session。
- TFLite Classifier Interpreter。
- SlimSAM Vision Encoder Session。
- SlimSAM Decoder Session。
- Mask Decoder。

不能仅通过更新：

`modelStatus = READY`

制造模型成功。

必须记录：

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

每条事件包含：

```text
sessionId
attemptId
imageId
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

禁止记录用户敏感数据。

---

# 第四部分｜P0-02 SlimSAM 真实分割恢复

## 4.1 首先找到 40–45ms 快速失败的真正异常

当前只记录：

`MODEL_INFERENCE_FAILED`

这不足以定位。

必须修改异常处理：

1. 保留原始 Throwable。
2. 保留完整 StackTrace。
3. 保留原始 Cause Chain。
4. 区分准入失败、预处理失败、Session 失败、Native Run 失败、后处理失败。
5. 区分 CancellationException。
6. 区分 Stale Attempt。
7. 区分 ONNX Runtime Exception。
8. 区分 Native Session 已关闭。
9. 区分 Tensor Shape / Type 不匹配。

不能将所有异常统一转换成：

`MODEL_INFERENCE_FAILED`

### 失败分类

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

可以扩展，但必须保留真实原始异常。

## 4.2 重点检查

逐项审查：

- Encoder Session 是否已经初始化。
- Session 是否在模型预热完成前被关闭。
- Bitmap 是否被过早回收。
- Encoder 输入 Tensor 是否释放过早。
- Prompt Tensor 是否与 Embedding 一致。
- Session 是否发生并发关闭。
- ORT Session 是否处于 POISONED。
- Native Buffer 是否重复释放。
- 模型资产 SHA 是否正确。
- 模型输入是否与历史成功版本完全一致。
- Decoder 是否等待了正确的 Encoder Embedding。
- 当前 Attempt 是否被错误判定为旧 Attempt。

不得未经证据就修改 ORT Arena、线程数量、模型结构或量化方式。

## 4.3 Mask 成功标准

必须产生：

```text
mask/original_mask.png
mask/processed_mask.png
mask/mask_metadata.json
```

必须验证：

- Mask 文件真实存在。
- Mask SHA256 有效。
- Mask 尺寸与输入图像变换一致。
- Mask 非空。
- Mask Coverage 合法。
- Mask 来源属于当前 Attempt。
- Mask 可信度通过现有合同。
- Mask 不得使用固定 BBox 生成。
- Mask 不得使用人工固定鱼体轮廓替代。

优先恢复历史77点闭合 Contour 的真实成功路径。

如果历史参数与当前参数不一致，先定位具体差异，禁止直接复制旧模型输出作为本轮成功结果。

---

# 第五部分｜P0-03 PROCESSING_GEOMETRY / ORB_ANCHOR Gate 修复

## 5.1 修复真实测量与 Gate 时间合同

必须重点修改：

```text
RecognitionGateDeadlineTracker.kt
RecognitionSceneAnimationController.kt
RecognizingScreen.kt
```

当前问题：

Controller 支持真实测量提前缓存：

```text
onOrbAnchorAvailable()
submitCachedOrbAnchorReceipt()
```

但是 Tracker 仍然拒绝：

```kotlin
measuredAt < run.startedAt
```

这与缓存合同冲突。

## 5.2 必须区分两种 Receipt

### A. Layout Measurement Receipt

表示真实布局测量。

允许在 Gate Start 之前完成，并缓存。

Gate 启动后重新验证：

- Session Identity。
- Attempt Identity。
- Photo Identity。
- Geometry Version。
- Viewport。
- Transform。
- Anchor 坐标。
- 测量有效性。
- 当前 Geometry 是否已失效。

接受时间必须满足：

```text
acceptedAt >= gateStartedAt
acceptedAt <= gateDeadline
acceptedAt <= currentUptime
measuredAt <= acceptedAt
```

如果当前 Photo、Viewport 或 Geometry Version 已发生变化，必须拒绝旧测量。

不得修改原始 measuredAt。

### B. Actual Render Receipt

表示真实 Renderer 已经完成对应阶段的绘制。

必须在该 Gate 启动后真实产生。

不能使用提前缓存的 Layout Measurement 冒充实际绘制完成。

不能用 Timer 伪造 Render Receipt。

## 5.3 PROCESSING_GEOMETRY 修复

第二次测试：

```text
PHOTO_TRANSITION_GEOMETRY_PENDING
geometryReady=false
geometryVersion=0
```

必须追查：

- Photo Geometry Producer 是否被调用。
- Compose Size 是否真实产生。
- Viewport 是否为零。
- Photo Content Rect 是否为空。
- Image Transform 是否有效。
- Geometry Version 是否生成。
- Geometry 是否被旧 Attempt 覆盖。
- Gate 是否早于 Geometry Producer 启动。
- Geometry Callback 是否因重组丢失。

必须使真实 Photo Geometry 在对应 Gate 内被正确接受。

不能直接设置：

`geometryReady=true`

不能制造固定 Geometry。

## 5.4 ORB_ANCHOR 修复测试

必须原样复现：

```text
Case A:
measuredAt = gateStartedAt - 34ms

Case B:
measuredAt = gateStartedAt - 36ms
```

验证：

- 真实测量被缓存。
- Gate 启动后重新接受。
- acceptedAt 合法。
- Geometry Version 一致。
- Anchor 位置有效。
- ORB_ANCHOR Gate 满足。
- 后续 ORB_WAKE 正常推进。

另外必须测试：

- 旧 Attempt Anchor。
- 旧 Photo Anchor。
- Viewport 变化后的 Anchor。
- Geometry Version 变化后的 Anchor。
- 无效坐标。
- Gate Deadline 已过期。
- 重复 Receipt。

不能为了通过早到测试而删除全部时间检查。

---

# 第六部分｜P0-04 Mask → Contour → PStar → FishPath → 真实鱼体绘制

## 6.1 完整数据依赖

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
     ↓
CONTOUR_A
     ↓
CONTOUR_B
     ↓
CONTOUR_C
     ↓
FISH_GOLD_STABILITY_1000MS
```

任何一个节点失败，必须保留实际失败原因。

## 6.2 Contour

必须从真实 Mask 提取：

- 原始轮廓。
- 外轮廓。
- 闭合轮廓。
- 轮廓面积。
- 轮廓周长。
- 点数量。
- 连通性。
- 几何合法性。

必须验证：

- Contour 与 Mask SHA 一致。
- Contour 属于当前 Photo。
- Contour 属于当前 Attempt。
- Contour 闭合。
- 无异常自交。
- 不存在孤立矩形或退化路径。

禁止固定77点、固定 BBox 或固定 Path。

77点仅是历史成功参考，不是固定点数目标。

## 6.3 PStar 与 FishPath

必须使用真实 Mask、Contour、Anchor 和 Geometry。

执行：

```text
PSTAR_PREPARED
PSTAR_ACCEPTED
FISHPATH_PREPARED
FISHPATH_COMMITTED
PATH_BIND_ACCEPTED
```

要求：

- Controller 与 SessionStore 两端身份一致。
- FishPath Mask SHA 一致。
- Photo Identity 一致。
- Geometry Version 一致。
- Path Hash 一致。
- Commit Receipt 真实有效。

复用现有：

`RecognitionPathBindingCommitCoordinator`

禁止新建平行 Path 系统。

## 6.4 鱼体 A/B/C 真实绘制

必须检查：

- KF06 / KF07 / KF08。
- Contour A / B / C。
- Renderer 是否真正收到 FishPath。
- GL Thread 是否完成 Draw。
- Render Receipt 是否真实生成。
- GPU 是否提交对应帧。
- Render Surface 是否仍然有效。
- Bitmap 和 Mask Buffer 是否在绘制完成前释放。

每个阶段都必须记录：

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

必须取得真实像素证据。

不得以：

- Stage 已推进。
- Coroutine 已完成。
- Compose 已 Composed。
- Renderer 已创建。

代替实际 GPU 绘制成功。

## 6.5 1000ms 稳定窗口

鱼体绘制完成后，必须：

1. 真实轮廓完整。
2. FishPath 不变化。
3. Geometry 不变化。
4. Mask Identity 不变化。
5. Render Surface 有效。
6. 连续稳定1000ms。

任何身份或 Geometry 变化，稳定窗口重新开始。

禁止 Timer 到期直接强制推进。

---

# 第七部分｜P0-05 AI Orb 真实解体与中文 Glyph

这是本轮必须真正修复的视觉核心。

## 7.1 修复固定 orbCompletion=0f

当前源码：

```kotlin
val orbCompletion = 0f
```

属于明确的生产问题。

必须移除固定零值，恢复真实 Completion 数据源。

不能简单替换成：

```kotlin
val orbCompletion = 1f
```

也不能直接在 Result 导航时隐藏 Orb。

## 7.2 Completion 必须与真实 Scene Stage 关联

要求：

```text
STAGE10 ORB_RETURN
        ↓
Orb 接收真实 FishPath Return Energy
        ↓
STAGE11 ORB_TO_NAME
        ↓
Orb Core CONTRACTING
        ↓
Orb Dissolve
        ↓
STAGE12 GLYPH_REVEAL
        ↓
Chinese Glyph Draw
        ↓
STAGE13 RESIDUE_SETTLE
```

Orb Completion 应由现有 SceneClock、Stage Start 和 Stage Elapsed 计算。

要求：

- Stage10：Orb 真实接收 Return Energy。
- Stage11：Orb 真实收缩、能量释放和解体。
- Stage12：真实中文 Glyph 揭晓。
- Stage13：余辉稳定。

必须保留：

- 真实 Orb Core。
- WebP 内核材质。
- 原有光效。
- 水下能量流动。
- Resident Filaments。
- 现有 GPU 渲染实现。

禁止为了修复解体而重新设计整个 Orb。

## 7.3 必须修复 AIOrbMotion

检查：

```text
AIOrbMotion.kt
AIOrbCore
AIOrbPresentationState
OrbCompletion
OrbDissolve
OrbToGlyph
```

要求：

- `completion=0` 时正常显示完整 Orb。
- 进入 ORB_TO_NAME 后 Completion 连续增加。
- Completion 达到对应阶段终值后 Orb 真实消失。
- Orb Core 不得在 Glyph 出现后继续作为完整球体遮挡文字。
- Dissolve 不得提前发生。
- Result 导航不能作为唯一动画结束机制。

必须生成连续帧证据，证明 Orb 从完整状态到解体状态真实变化。

## 7.4 中文 Glyph 必须使用真实分类结果

数据来源：

```text
TFLite Classifier
     ↓
Species Identity
     ↓
Chinese Species Name Mapping
     ↓
Glyph Path
     ↓
Glyph Render
     ↓
NAME_STABLE
```

必须验证：

- Glyph 名称来自真实分类器结果。
- Classifier Label 与中文映射一致。
- 不允许固定中文。
- 不允许把分类错误结果映射成其他鱼名。
- Glyph Path 真实生成。
- Glyph Draw Receipt 真实生成。
- Glyph 与当前 Attempt 一致。
- Orb 解体与 Glyph 出现之间有真实交接。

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

---

# 第八部分｜P0-06 Result 鱼种名称和三种交付模式修复

## 8.1 当前问题

当前 Result UI：

```kotlin
holdNameUntilHandoff =
    !revealAlreadyPlayed &&
    (
        revealHandoff == null ||
        revealHandoff.revealDecision !in setOf(
            FISH_FOCUS_READY,
            ORB_ONLY_READY
        )
    )
```

缺少 STATIC_RESULT 的正确处理。

导致：

Classifier 已经识别出黄骨鱼，但 Result 页面仍然不绘制名称。

必须修改：

```text
recognition-result-ui/
  RecognitionResultScreen.kt

recognition-result-components/
  RecognitionResultComponents.kt
```

实际路径以当前 Main 为准。

## 8.2 三种交付模式必须分开处理

| 模式 | Mask | FishPath | Orb | 中文名称 |
|---|---|---|---|---|
| FULL_REVEAL | 必须真实成功 | 必须真实成功 | 完整解体 | Glyph 揭晓后显示 |
| ORB_ONLY | 可以不可用 | 不要求完整 FishPath | 按真实 Orb 合同揭晓 | 正常揭晓 |
| STATIC_RESULT | 不要求 | 不要求 | 不等待动效 | 立即显示已确认分类结果 |

### FULL_REVEAL

必须满足：

- Mask Trusted。
- Contour Valid。
- FishPath Accepted。
- A/B/C Draw Receipt。
- Fish Gold Stability。
- Orb Return。
- Glyph Render。
- Result Handoff。

### ORB_ONLY

允许 Mask/FishPath 不可用，但不能伪造鱼体绘制。

必须满足真实 Orb Reveal Contract。

### STATIC_RESULT

必须：

- 允许模型识别结果交付。
- 不等待不存在的鱼体绘制 Receipt。
- 不等待 FULL_REVEAL 专属 Glyph Gate。
- 不允许隐藏已确认的高置信度鱼种名称。
- 不允许虚构 Orb 解体已经完成。
- 保留失败原因和降级模式。

STATIC_RESULT 仍必须完成真实 Result Snapshot、必要 Geometry 和事务交接。

不能用跳过所有 Result 校验的方式完成降级。

## 8.3 鱼种名称显示

保持当前分类置信度合同，不擅自修改阈值。

本轮已知测试：

- 97.67%：必须显示黄骨鱼。
- 82.88%：必须显示鳜鱼。
- 44.94%：进入低置信度确认流程。

高置信度：

```text
selectedName = actualClassifierSpeciesName
```

必须保证：

- ResultSnapshot 包含真实鱼种名称。
- Result UI 正确初始化。
- 静态降级不依赖 Glyph 是否完成。
- `holdNameUntilHandoff` 不得错误隐藏 STATIC_RESULT。
- 页面重组不能清空名称。
- Result 导航不能丢失 Species Identity。

低置信度：

- 显示无法确认或候选鱼种。
- 保留手动选择入口。
- 不把低置信度预测伪装成确定结果。

---

# 第九部分｜P0-07 Result 13.1–13.5 与事务交接

复用 V1.2 R1：

```text
RecognitionResultHandoffCommitCoordinator
RecognitionResultHandoffConsumer
RecognitionResultRuntime
RecognitionRevealSessionStore
```

禁止重建。

必须逐项验证：

```text
13.1 RESULT_INFO_ARRIVAL
13.2 RESULT_LAYOUT_READY
13.3 RESULT_HANDOFF_ACK
13.4 RESULT_SCENE_STABLE
13.5 RESULT_COMPLETED
```

实际名称以冻结合同为准。

## 9.1 三种模式独立交接

FULL_REVEAL：

必须等待完整 Glyph 与视觉交接。

ORB_ONLY：

必须等待有效 Orb Reveal 与结果身份。

STATIC_RESULT：

使用明确的静态结果交付合同，不等待不适用的视觉 Gate。

所有模式都必须：

- 有效 ResultSnapshot。
- 有效 Result Identity。
- 有效 Scene Owner Transfer。
- 双端事务成功。
- Result Host Geometry 有效。
- 正确播放状态。
- 明确最终状态。

## 9.2 保留双端事务补偿

必须复用 R1 已经通过的：

- Controller Prepare。
- Store Prepare。
- Controller Commit。
- Store Commit。
- Compensation。
- Transaction In Doubt。
- Scene Owner Transfer。
- Idempotency。

不能因为本轮重点在视觉问题就删除或弱化 R1 的事务保护。

---

# 第十部分｜P0-08 三次真实故障回放与生产测试

本轮必须新增或修复测试，但不能只增加 Fake Test。

## 10.1 三次真实失败回放

### Replay A：黄骨鱼 97.67%

输入：历史成功 Mask 的同一张照片。

要求：

1. Detector 真实执行。
2. Classifier 输出与历史一致或记录合理差异。
3. Encoder 真实执行。
4. Decoder 真实执行。
5. Mask Trusted。
6. Contour 闭合。
7. FishPath Commit。
8. A/B/C Draw。
9. 1000ms Stability。
10. Orb Dissolve。
11. 黄骨鱼 Glyph。
12. Result 13.5。

### Replay B：鳜鱼 44.94%

要求：

1. 真实 Detector。
2. 真实 Classifier。
3. 正确进入低置信度确认模式。
4. 如果 Mask 有效，允许正常完成视觉路径。
5. 如果 Mask 失败，正确降级。
6. Result 不得无限等待。
7. 不得显示未经确认的确定鱼名。
8. Result 完成。

### Replay C：鳜鱼 82.88%

要求：

1. Detector 真实执行。
2. Classifier 真实执行。
3. SlimSAM 真实分割。
4. FishPath 真实绘制。
5. Orb 解体。
6. 鳜鱼 Glyph。
7. Result 完成。

注意：分类置信度是历史记录，不要求模型每次浮点值完全一致，但输入照片和模型身份必须可核验。

## 10.2 生产事件时序测试

必须覆盖：

- Detector 结果先到，Controller Gate 后到。
- Detector Gate 先到，Classifier 后到。
- Classifier 先完成。
- Encoder 先完成。
- Decoder 提前启动。
- Compose 重组。
- 同一 Attempt 重复回调。
- Geometry 早到。
- Anchor 早到。
- Gate 重复提交。
- 旧 Attempt 回调。
- Native Session 关闭。
- Bitmap 提前回收。

必须使用真实生产：

- Orchestrator。
- Controller。
- Gate Tracker。
- SessionStore。
- Model Boundary。
- Result Consumer。

只允许在 JVM 单元测试中替代外部模型 I/O。

真实模型运行必须另外使用实际模型资产。

## 10.3 负向测试

保留原12项：

```text
N01 ORB_ANCHOR 时间竞态
N02 Mask 终态误判
N03 Decoder 超时
N04 FishPath Prepare 失败
N05 FishPath Commit 失败
N06 Contour Receipt 缺失
N07 1000ms 稳定中断
N08 Glyph 生成失败
N09 Orb Return 路径不匹配
N10 Result Geometry 缺失
N11 Handoff ACK 缺失
N12 旧 Attempt 迟到事件
```

另外新增：

```text
N13 Detector Gate 未接受时启动 SlimSAM
N14 Encoder Embedding 旧 Attempt 污染
N15 Decoder 使用错误 Prompt
N16 Geometry Version 变化
N17 Orb Completion 固定零值
N18 STATIC_RESULT 隐藏有效鱼种名称
N19 Compose Recreation 重复启动模型
N20 Renderer 在 Buffer 释放后继续使用
```

每项测试必须：

1. 通过生产事件入口。
2. 通过同一生产 Consumer。
3. 检查原始拒绝原因。
4. 检查 Controller 状态。
5. 检查 Store 状态。
6. 检查 Gate。
7. 检查 Event Sequence。
8. 检查 Attempt Identity。
9. 检查是否发生补偿。
10. 检查没有错误推进 Stage。

不得直接修改私有状态伪造结果。

---

# 第十一部分｜五轮真实 Attempt 稳定性验证

必须在同一个应用进程内完成五轮识别。

每轮都必须有独立 Session/Attempt Identity 和 Evidence。

| 轮次 | 场景 | 预期 |
|---|---|---|
| R01 | 历史黄骨鱼照片 | FULL_REVEAL |
| R02 | 相同黄骨鱼照片再次识别 | FULL_REVEAL，不能复用上一轮缓存 |
| R03 | 低置信度鳜鱼照片 | 正确降级或完成有效识别 |
| R04 | 高置信度鳜鱼照片 | FULL_REVEAL |
| R05 | 更换照片并在新 Attempt 重新识别 | 新 Attempt 完整完成 |

要求：

- 五轮均不崩溃。
- 不发生永久等待。
- 不发生旧 Mask 污染。
- 不发生旧 Embedding 污染。
- 不发生旧 FishPath 污染。
- 不发生旧 ResultSnapshot 污染。
- 不发生 Native Session 重复关闭。
- 不发生 Bitmap 生命周期错误。
- 不发生 Result Owner 错误。
- 每轮都有完整日志。

R03 不强制 FULL_REVEAL，因为低置信度结果必须遵循真实分类策略。

但五轮中至少四轮必须使用高置信度有效照片完成 FULL_REVEAL，不能通过 STATIC_RESULT 冒充。

如果历史照片因当前模型输出变化无法满足条件，必须记录实际模型输出和原因，不能强行修改置信度。

---

# 第十二部分｜诊断与 Evidence 完整性

## 12.1 建立 FIRST_FAILURE 体系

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

后续失败单独记录。

不能因为后续 Result 成功，就覆盖此前的 Mask 或 Gate 失败。

## 12.2 生产事件日志

至少记录：

```text
PHOTO_FIRST_FRAME_PRESENTED
PHOTO_GEOMETRY_MEASURED
PHOTO_GEOMETRY_ACCEPTED

ORB_ANCHOR_MEASURED
ORB_ANCHOR_CACHED
ORB_ANCHOR_ACCEPTED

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

每条事件包含：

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

## 12.3 必须导出的 Evidence ZIP

每轮独立生成：

```text
YuJian_Recognition_Evidence_R01.zip
YuJian_Recognition_Evidence_R02.zip
YuJian_Recognition_Evidence_R03.zip
YuJian_Recognition_Evidence_R04.zip
YuJian_Recognition_Evidence_R05.zip
```

每份包含：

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
  waterlight_paths.jsonl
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

没有生成的文件必须明确标记 NOT_GENERATED 和根因。

禁止创建空文件冒充成功。

Evidence ZIP 必须可在真机上独立导出，不依赖 Android Debug Bridge。

---

# 第十三部分｜真实运行验收环境

本轮必须优先使用真实模型运行，而不是只完成 JVM 回归。

## 13.1 Hosted API36

优先复用现有 Hosted CI。

要求：

- Ubuntu 24.04。
- `/dev/kvm` 预检。
- Android API36 Emulator。
- 真实 APK 安装。
- ADB。
- Instrumentation。
- 模型资产 SHA256。
- 真实照片输入。
- 真实模型推理。
- 完整 Evidence ZIP 导出。

优先使用项目已验证的：

```text
4 CPU Cores
RAM 4096M
VM Heap 512M
```

如果环境不具备 KVM：

1. 记录 INFRA_BLOCKED。
2. 不要反复浪费构建额度。
3. 保留本地基础测试和 APK 构建。
4. 尝试已有 Hosted Runner 方案。
5. 不得伪报 API36 PASS。

## 13.2 GPU 验收

必须取得：

- 实际 GL 初始化成功。
- GL Surface 有效。
- FishPath Draw Call。
- A/B/C 帧提交。
- Orb Completion 连续帧。
- Glyph Draw Call。
- PixelCopy 或等价可验证像素证据。

不能以单元测试证明 GPU 绘制完成。

## 13.3 Native 内存

必须记录：

- Java Heap。
- Native Heap。
- PSS。
- RSS。
- ONNX Session。
- Tensor 生命周期。
- Bitmap 数量。
- Buffer 生命周期。
- GC。
- LMK。
- Native Crash。

重点观察连续五轮是否发生内存持续增长。

本轮不允许未经证据修改模型参数或线程策略。

---

# 第十四部分｜完整测试与自主纠错循环

本轮必须连续执行，不允许停留在审计报告。

## Phase 0：Admission / Source Lock

- 最新 Main。
- Control Plane。
- Work State。
- Failure Gate。
- 历史证据读取。

## Phase 1：完整生产调用链审计

- Detector。
- Classifier。
- Encoder。
- Decoder。
- Mask。
- Geometry。
- Anchor。
- FishPath。
- Orb。
- Glyph。
- Result。

生成当前实际调用图和 FIRST_FAILURE 因果图。

## Phase 2：集中整改 P0-01～P0-04

- Detector 因果顺序。
- SlimSAM。
- Geometry。
- Anchor。

完成定向回归。

## Phase 3：集中整改 P0-05～P0-06

- Mask 到 FishPath。
- 鱼体 A/B/C。
- Orb Completion。
- Orb Dissolve。
- Glyph。
- Result 鱼种名称。

完成定向回归。

## Phase 4：Result 事务和三种模式

复用 R1 事务机制。

验证 FULL_REVEAL、ORB_ONLY、STATIC_RESULT。

## Phase 5：真实生产全链路运行

真实模型、真实照片、真实 Runtime、真实 Renderer。

至少一次完整 FULL_REVEAL。

## Phase 6：三次失败回放

复现并修复历史三个场景。

## Phase 7：五轮稳定性

完成五次 Attempt。

## Phase 8：全模块 JVM 回归

保留 V1.2 R1 的741项回归基线。

执行：

```bash
./gradlew \
  :recognition-domain:test \
  :recognition-runtime:test \
  :application-core:testDebugUnitTest \
  :waterlight-renderer:testDebugUnitTest \
  :recognition-ui:testDebugUnitTest \
  :recognition-result-components:testDebugUnitTest \
  :recognition-result-ui:testDebugUnitTest \
  :app:testDebugUnitTest \
  --rerun-tasks \
  --console=plain \
  --stacktrace \
  --no-daemon \
  --max-workers=1
```

另外执行：

```bash
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

以及项目实际配置的：

- AndroidTest 编译。
- API36 Instrumentation。
- Model Tensor Gate。
- Native Lifecycle Test。
- Evidence Export Test。

不允许删除旧测试、降低断言或使用 Skip 通过。

## Phase 9：完整源码复审

必须进行第二次独立审计：

1. 检查本轮修改是否引入新的竞态。
2. 检查是否存在绕过 Orchestrator 的入口。
3. 检查是否存在重复 Model Dispatch。
4. 检查 Result 双端事务是否仍然有效。
5. 检查所有失败分支是否能终止。
6. 检查是否存在 Timer 强制推进。
7. 检查是否存在固定 BBox、固定鱼名、假 Mask。
8. 检查所有 Native Buffer 生命周期。
9. 检查 Compose 重组。
10. 检查五轮 Attempt 隔离。

发现本轮引入的问题必须在本轮修复。

## Phase 10：APK / Evidence / Main 交付

只有完成前面所有必要测试，才进入最终交付。

---

# 第十五部分｜自主纠错规则

这是本轮 Work 的强制执行方式。

不能遇到第一次失败就结束任务，也不能无限重复执行相同测试。

每次失败必须：

1. 读取 FIRST_FAILURE。
2. 找到实际 Producer。
3. 找到实际 Consumer。
4. 找到唯一状态 Owner。
5. 找到事件顺序。
6. 找到实际异常。
7. 确认是生产代码、模型、Native、GPU 还是环境问题。
8. 修改最小必要生产代码。
9. 执行定向测试。
10. 执行相关模块回归。
11. 再次执行完整受影响流程。
12. 更新 Evidence 和 Work 状态。

### 禁止以下行为

- 只修测试，不修生产代码。
- 只修日志，不修业务。
- 将 SlimSAM 失败改成 ORB_ONLY 就宣称完成。
- 将 ORB_ONLY 改成 STATIC_RESULT 就宣称完成。
- 只让 Result 页面出现就宣称完整流程通过。
- 将固定 Orb Completion 改成固定1f。
- 用固定中文替代 Glyph。
- 用 YOLOX BBox 伪造 Mask。
- 用固定路径伪造 FishPath。
- 用 Stage 推进伪造 GPU Draw Receipt。
- 用 Timer 伪造稳定窗口。
- 删除失败日志。
- 通过修改模型阈值掩盖模型问题。
- 通过降低置信度门槛制造高置信度结果。
- 修改6000ms或60000ms冻结值。
- 创建第二套 Runtime 绕开现有问题。

### 重试规则

必须遵守：

```text
harness/failure_gate.py
```

以及当前 Control Plane 的 Retry Budget。

同一根因不得通过更换 SHA、分支、Task ID 重置失败预算。

环境阻断与产品代码失败必须分别分类。

---

# 第十六部分｜Debug APK 最终交付

## 16.1 最终 APK 必须绑定最终产品源码

必须在最终产品代码 Commit 后重新构建。

记录：

- Source SHA。
- Build SHA。
- Parent SHA。
- Model Asset SHA。
- APK SHA256。

执行：

```bash
./gradlew :app:assembleDebug \
  --console=plain \
  --stacktrace \
  --no-daemon \
  --max-workers=1
```

APK：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 16.2 APK 验收

必须验证：

- APK 存在。
- Package Name 正确。
- VersionCode 正确。
- VersionName 正确。
- 签名有效。
- 模型资产完整。
- Detector SHA 正确。
- Classifier SHA 正确。
- Encoder SHA 正确。
- Decoder SHA 正确。
- Tensor Contract 正确。
- SourceRevision 正确。
- APK SHA256 可复算。

不能使用历史 APK 冒充最新构建。

## 16.3 交付文件

生成：

```text
YuJian_P0_V1_3_26KF_Debug_<SHA8>.apk

YuJian_P0_V1_3_26KF_Delivery_<SHA8>.zip

APK_BUILD_INFO.txt
MODEL_ASSET_MANIFEST.json
SHA256SUMS.txt
```

Delivery ZIP 包含：

- Debug APK。
- 构建信息。
- 模型资产清单。
- 全模块测试报告。
- API36 运行报告。
- 五轮稳定性报告。
- 全流程 Evidence。
- Mask / Contour / FishPath 证据。
- Orb / Glyph 视频或连续帧。
- Result 事务报告。
- SHA256。

必须执行：

```bash
unzip -t YuJian_P0_V1_3_26KF_Delivery.zip
sha256sum YuJian_P0_V1_3_26KF_Debug.apk
sha256sum -c SHA256SUMS.txt
```

ZIP 内 APK 与独立 APK 必须逐字节一致。

## 16.4 GitHub 交付

- 普通快进推送 Main。
- 不 Force Push。
- 不覆盖历史。
- 触发 Exact-HEAD CI。
- 上传 APK Artifact。
- 上传 Delivery ZIP Artifact。
- 返回真实 GitHub 下载链接。

遵守 N009 发布授权规则。

没有授权不得擅自创建 Release 或 Tag。

不能只给本地 `/workspace` 或 `/tmp` 路径。

---

# 第十七部分｜最终报告

报告目录：

```text
harness/reports/
  YUJIAN_26KF_REAL_PRODUCTION_FULL_FLOW_P0_V1_3/
```

必须生成：

```text
WORK_FINAL_REPORT.md

SOURCE_LOCK_REPORT.md

P0_ROOT_CAUSE_MATRIX.md

PRODUCTION_CALL_GRAPH.md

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

## 17.1 每个问题必须报告

| 字段 | 内容 |
|---|---|
| 原始问题 | 真机具体现象 |
| FIRST_FAILURE | 第一个失败事件 |
| Root Cause | 实际根因 |
| Source File | 修改位置 |
| Code Change | 实际生产修改 |
| Test | 回归测试 |
| Runtime Evidence | 真实运行证据 |
| Final Status | PASS / FAIL / BLOCKED |

不能用「已优化」「已完善」「已加强」代替真实结果。

## 17.2 最终总体状态

只有全部通过才允许：

`REAL_PRODUCTION_FULL_FLOW_PASS_APK_READY_FOR_FINAL_DEVICE_ACCEPTANCE`

如果 JVM 通过但真实模型失败：

`PARTIAL_MODEL_RUNTIME_FAIL`

如果模型成功但鱼体绘制失败：

`PARTIAL_FISHPATH_RENDER_FAIL`

如果鱼体绘制成功但 Orb/Glyph 失败：

`PARTIAL_ORB_GLYPH_FAIL`

如果完整流程成功但五轮稳定性未完成：

`PARTIAL_STABILITY_PENDING`

如果 API36 被环境阻断：

`INFRA_BLOCKED_DEVICE_RUNTIME_PENDING`

不能因为 APK 已生成而标记整体 PASS。

---

# 第十八部分｜最终验收清单

以下全部必须逐项验收：

| 编号 | 最终验收 | 必须结果 |
|---|---|---|
| P0-01 | Detector Gate 与模型启动顺序 | PASS |
| P0-02 | Classifier / Encoder 并行 | PASS |
| P0-03 | Decoder 前置屏障 | PASS |
| P0-04 | SlimSAM 真实 Encoder | PASS |
| P0-05 | SlimSAM 真实 Decoder | PASS |
| P0-06 | Trusted Mask | PASS |
| P0-07 | Contour 闭合 | PASS |
| P0-08 | PStar | PASS |
| P0-09 | FishPath 双端提交 | PASS |
| P0-10 | Contour A/B/C GPU 绘制 | PASS |
| P0-11 | 1000ms 鱼体稳定 | PASS |
| P0-12 | PHOTO_GEOMETRY | PASS |
| P0-13 | ORB_ANCHOR 早到缓存 | PASS |
| P0-14 | ORB_RETURN | PASS |
| P0-15 | Orb 真实收缩解体 | PASS |
| P0-16 | 中文 Glyph 真实绘制 | PASS |
| P0-17 | NAME_STABLE | PASS |
| P0-18 | STATIC_RESULT 名称显示 | PASS |
| P0-19 | FULL_REVEAL Result | PASS |
| P0-20 | ORB_ONLY Result | PASS |
| P0-21 | STATIC_RESULT Result | PASS |
| P0-22 | Result 13.1–13.5 | PASS |
| P0-23 | Result 双端事务补偿 | PASS |
| P0-24 | 三次历史故障回放 | PASS |
| P0-25 | 五轮稳定性 | PASS |
| P0-26 | 全模块 JVM 回归 | PASS |
| P0-27 | API36 真实模型运行 | PASS |
| P0-28 | Native Memory 诊断 | PASS |
| P0-29 | Evidence ZIP | PASS |
| P0-30 | Debug APK SHA256 | PASS |
| P0-31 | Exact-HEAD CI | PASS |
| P0-32 | Main 远端一致 | PASS |

---

# 第十九部分｜Codex 最终执行指令

本轮必须持续推进至最终交付，不允许只输出诊断报告或实施计划。

**第一优先级：**

修复 SlimSAM 的 Detector Gate 时序问题，恢复真实 Mask。

**第二优先级：**

修复 PROCESSING_GEOMETRY 和 ORB_ANCHOR 真实 Receipt。

**第三优先级：**

恢复真实 Contour、FishPath 和 A/B/C 鱼体绘制。

**第四优先级：**

恢复 Orb Completion、真实解体和中文 Glyph。

**第五优先级：**

修复 STATIC_RESULT 鱼种名称显示及 Result 三种交付模式。

**第六优先级：**

完成真实模型运行、三次故障回放和五轮 Attempt 稳定性。

**第七优先级：**

全模块回归、API36、APK、Evidence ZIP、Main 和 CI 交付。

### 执行纪律

1. 先读取最新 Main，不得盲目套用旧 SHA。
2. 先确认原始故障，再修改生产代码。
3. 每项修复必须有对应回归测试。
4. 每个跨模块事件必须有真实身份和时间戳。
5. 每个阶段必须取得实际运行证据。
6. 发现新问题，必须判断是否为本轮全链路的直接依赖；是则继续修复。
7. 不得把一个模块的 PASS 扩大解释为整个业务 PASS。
8. 不得用 STATIC_RESULT 替代 FULL_REVEAL。
9. 不得在生产代码没有完成时提前生成最终交付报告。
10. 不得在真实模型运行失败时宣称全流程完成。

**本轮内部允许多次诊断、修改和定向重跑，但不得拆成新的 Work 任务，不得让用户每修复一个问题就下载一次 APK。**

最终只向用户交付经过完整验收的候选 APK、下载地址、SHA256 和完整 Evidence。

如果 Hosted 环境无法完成某项真实验证，必须如实报告阻断原因、已经完成的代码修复和可交付 APK，不得伪造设备通过记录。

---

# 最终目标

**让真实鱼获照片真正完成识别、分割、鱼体描边、AI Orb 解体、中文鱼种凝字和结果页面交接。**

不是让测试报告变绿。

不是让 Stage 数字推进。

不是让 Result 页面提前显示。

不是让 STATIC_RESULT 掩盖完整流程失败。

而是让每一个关键业务节点都有真实输入、真实执行、真实输出和可核验的运行证据。

**本轮是 V1.3 终局整改任务。完成前不再扩展架构、不再启动独立 Demo、不再重复修复已经通过的模块。**

交付后由用户在 HUAWEI CMS-AL20 / Android 16 进行最终物理设备验收。