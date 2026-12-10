# Work P0 V1.2｜生产全链路编排闭环 × Result 双端事务补偿 × 12 个同 Consumer 负向测试 × Debug APK 交付

**Task ID:** `YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2`

**Repository:** `pan277942135/Yujian_App`

**Target Branch:** `main`（唯一开发线，禁止创建新分支）

**当前 Main 基线（任务编写时）：**

`8c14b4e97a789489893c3135271fd50428c83977`

**上一轮产品源码：**

`18e1a2ff1043723d4466ef8f5ca504124a5ced33`

**上一轮 Release Tag：**

`v2.4-r1-debug-18e1a2ff`

**上一轮交付状态：** `PARTIAL/BLOCKED`

**本轮目标状态：**

`CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

---

# 第一部分｜本轮唯一目标

本轮不再重新进行一轮全面架构设计，也不重复修复上一轮已经通过的 P0-A、P0-B。

必须集中解决上一轮剩余的三个核心缺口：

1. 生产业务流程分散在 Compose、App、Controller、SessionStore、Result Consumer 中，缺少可注入、可验证的统一生产编排边界。
2. Result Handoff 的 Controller 与 SessionStore 双端提交缺少完整的失败补偿，存在状态不一致风险。
3. 缺少 `RecognitionFullFlowOrchestrationIntegrationTest`，以及 12 个经过同一个生产 Result Consumer 的负向集成测试。

最终交付：

- 真实生产编排边界。
- Result 双端事务提交与补偿机制。
- 一条完整正向业务编排集成测试。
- 12 个独立负向集成测试。
- Classifier / Encoder 并行调度与 Decoder 前置条件验证。
- 全模块 JVM 回归。
- Debug APK。
- SHA256 和交付 ZIP。
- Main 提交及完整执行报告。

**本轮必须真正修改生产代码，不能只新增测试、报告、架构图或日志。**

## 1.1 研发职责冻结

| 角色 | 职责 |
|---|---|
| ChatGPT | 架构规划、技术方案、Codex 指令、代码与结果审视 |
| Codex | 生产代码修改、基础测试、集成测试、Main 提交、APK 构建和交付 |
| 用户 | 下载 APK，使用真实手机完成完整业务流程验证 |
| ChatGPT | 分析用户日志、Evidence ZIP 和视频，提出下一轮根因整改 |

## 1.2 明确禁止

- 不执行 API36 Emulator 测试。
- 不执行 Android Instrumentation 设备测试。
- 不执行真机测试。
- 不执行 PixelCopy、GPU 或视觉验收。
- 不执行截图对比和视觉自动优化。
- 不重新拆解 26KF 资源。
- 不重新设计 AI Orb。
- 不修改 Detector、Classifier、SlimSAM 模型权重。
- 不修改模型 SHA、Tensor Shape、Tensor Type、Preprocess Contract。
- 不调整模型线程数、Arena、Native 内存策略。
- 不修改 60 秒 Attempt Deadline。
- 不增加或删除 13 Stage。
- 不改变 6000ms 主动视觉总时长。
- 不重新建立 FishPath Runtime。
- 不重新建立 Result Runtime。
- 不创建新的平行识别流程。
- 不使用固定 BBox、固定鱼体路径、固定中文鱼名或假 Render Receipt。
- 不使用 Timer 强行跳过 Gate。
- 不以 Compose 已经 Composed 作为 Result 成功。
- 不允许通过删除测试、降低断言或 Skip 测试来通过验收。

本轮仅做：

**生产编排整改 × Result 事务闭环 × JVM 集成测试 × 基础回归 × APK 交付。**

---

# 第二部分｜SOURCE LOCK 与 Main 基线核验

## 2.1 必须从最新 Main 开始

任务开始时：

1. 读取 `AGENTS.md`。
2. 读取 `CONTROL_PLANE_REGISTRY.yaml`。
3. 读取全部六层 Control Plane。
4. 读取 `harness/CODEX_PROGRESSIVE_DEVELOPMENT_ACCEPTANCE_STANDARD_V1.md`。
5. 读取 `WORK_EXECUTION_STATE.json`。
6. 读取 `PROJECT_MASTER_STATE.yaml`。
7. 执行 Main Control Plane Admission。

执行：

```bash
git fetch origin
git status --short
git rev-parse HEAD
git rev-parse origin/main

python scripts/validate_control_plane_admission.py
```

必须确认：

- 当前仓库为 `pan277942135/Yujian_App`。
- 当前开发线为 `main`。
- 当前工作区状态。
- 当前远端 Main SHA。
- 当前 Control Plane Revision。
- 当前 Work State。
- 当前 Required Checks。

任务编写时已知：

- Main：`8c14b4e97a789489893c3135271fd50428c83977`
- Control Plane Admission Run：`46495141047`，PASS。
- Android CI Run：`46495141071`，SUCCESS。

这些只是历史基线证据，不能替代本轮 Exact-HEAD 验收。

如果 Main 已经前进，以任务执行时的最新 Main 为准。

## 2.2 修复工作状态指针

当前 V1.1 状态文件中存在过期引用：

- `WORK_EXECUTION_STATE.json` 的 `base_sha` 为 `7c96f717...`。
- `PROJECT_MASTER_STATE.yaml` 的历史 Main HEAD 为 `d17b180b...`。
- 当前 Main 已经前进到 `8c14b4e9...`。

必须遵循 `harness/STATE_UPDATE_PROTOCOL.md`：

1. 保留 V1.1 历史记录。
2. 保留原始失败和重试账本。
3. 不覆盖历史 SHA。
4. 创建新的 V1.2 Work 状态。
5. 重新绑定当前 Main。
6. 记录真实 Control Plane Revision。
7. 记录本轮执行阶段和检查点。

禁止简单替换旧 SHA，造成历史记录失真。

## 2.3 必须读取的上一轮资料

以下文件是本轮问题定位依据：

```text
harness/reports/
  YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_P0_V1_1/
    WORK_FINAL_REPORT.md
    P0_CROSS_LAYER_CALL_GRAPH.md
    P0_GATE_DEPENDENCY_GRAPH.mmd
    P0_EVENT_IDENTITY_MATRIX.csv
    FULL_FLOW_LOGIC_TEST_REPORT.md
    UNIT_TEST_REPORT.md
    APK_BUILD_INFO.txt
    MODEL_ASSET_MANIFEST.json
    SHA256SUMS.txt
```

必须特别读取：

`FULL_FLOW_LOGIC_TEST_REPORT.md`

其中已经确认：

1. 没有单一可注入生产 Orchestrator。
2. Result Consumer 依赖 Android Main Looper。
3. Controller 与 SessionStore 的双端提交缺少完整补偿。
4. `RecognitionFullFlowOrchestrationIntegrationTest` 未实现。
5. 12 个同 Consumer 负向测试未完成。

不要重复 V1.1 已经完成的全部审计工作。

## 2.4 必须保护的生产源码

重点：

```text
app/src/main/java/com/yujian/ai/YujianApp.kt

recognition-ui/src/main/java/com/yujian/ai/ui/screens/
  RecognizingScreen.kt

recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/
  RecognitionRevealSessionStore.kt
  RecognitionResultHandoffConsumer.kt

recognition-runtime/src/main/java/com/yujian/ai/ui/waterlight/core/
  RecognitionSceneAnimationController.kt
  RecognitionGateDeadlineTracker.kt
  RecognitionPathBindingCommitCoordinator.kt

application-core/src/main/java/com/yujian/ai/ai/
  FishRecognitionPipeline.kt

recognition-result-ui/
  Result Runtime 与 Result Host 相关生产实现
```

实际路径和类名以当前 Main 为准。

必须重新确认实际调用关系，不得只根据历史报告修改代码。

---

# 第三部分｜P0-01：建立唯一生产全链路编排边界

## 3.1 当前架构问题

V1.1 的真实生产流程分散在：

```text
YujianApp
    ↓
RecognizingScreen Compose Effects
    ↓
RecognitionGateDeadlineTracker
    ↓
RecognitionSceneAnimationController
    ↓
RecognitionRevealSessionStore
    ↓
RecognitionResultHandoffConsumer
    ↓
RecognitionResultRuntime
    ↓
RecognitionResultScreen
```

每个模块已经有部分实现。

本轮不是把它们重新开发一遍，而是将跨层事件交接统一到一个可注入的生产编排边界。

## 3.2 建立 RecognitionFullFlowOrchestrator

优先在：

```text
recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/
```

建立：

```kotlin
RecognitionFullFlowOrchestrator
```

如果源码审计证明更合适的位置不同，可以调整，但必须先说明模块依赖原因。

这个 Orchestrator 是唯一的业务事件协调入口，不是新的业务状态所有者。

必须复用现有：

- RecognitionSceneAnimationController
- RecognitionGateDeadlineTracker
- RecognitionRevealSessionStore
- RecognitionResultRuntime
- RecognitionResultHandoffConsumer
- RecognitionPathBindingCommitCoordinator
- RecognitionAttemptDeadline

禁止复制上述模块的状态和规则。

### Orchestrator 的职责

统一接收并协调以下事件：

| 阶段 | 输入事件 | 实际处理 |
|---|---|---|
| PHOTO | 首帧呈现 | Controller + Gate |
| GEOMETRY | Photo Geometry | Controller + Gate |
| ORB | Anchor Measurement | Controller + Gate |
| MODEL | Detector / Classifier / Encoder / Decoder | 当前 Attempt 身份与终态 |
| MASK | Mask Terminal | Controller + Session |
| CONTOUR | Contour Geometry | 真实 Mask 校验 |
| PSTAR | PStar Resolution | 当前 Path Identity |
| FISHPATH | Path Prepare/Commit | Controller + Store |
| DRAW | A/B/C Render Receipt | Controller + Gate |
| STABILITY | 1000ms Stability | SceneClock + Geometry |
| ORB RETURN | Return Receipt | 原始 FishPath |
| GLYPH | Glyph Path / Draw Receipt | 真实分类结果 |
| RESULT | 13.1–13.5 | Result Consumer + 双端事务 |

### 状态所有权必须保持不变

| 状态 | 唯一 Owner |
|---|---|
| 当前 Session / Attempt | YujianApp / SessionStore 既有职责 |
| Scene Stage / SceneClock | RecognitionSceneAnimationController |
| Gate | RecognitionGateDeadlineTracker |
| RecognitionSnapshot | RecognitionRevealSessionStore |
| Model Session | 现有 Model Runtime |
| Result Geometry | RecognitionResultRuntime |
| Result Handoff | Result Handoff Contract |

Orchestrator 只协调，不复制状态。

## 3.3 生产入口必须真正接入

不能只创建一个类，然后在测试中使用。

必须修改实际生产调用关系：

- `YujianApp` 创建并持有当前 Attempt 对应的 Orchestrator。
- `RecognizingScreen` 的业务事件通过 Orchestrator 交接。
- Result Host 的 Result Handoff 事件通过同一 Orchestrator 交接。
- Gate 的 arm、accept、satisfy、fail 必须保持既有语义。
- Result Scene Owner Transfer 也纳入统一协调。
- 所有事件保持原始 Attempt Identity。
- 不允许同一事件绕过 Orchestrator 直接写入第二个状态所有者。

Compose 重组时：

- 不允许重复创建 Orchestrator。
- 不允许重复创建 Result Consumer。
- 不允许重复提交同一个事件。
- 不允许因为页面重组重新初始化 Session。
- 不允许提前释放仍被 Renderer 使用的 Bitmap 或 Native Buffer。

推荐使用稳定的 Attempt Key 管理实例生命周期。

Orchestrator 不负责每一帧动画的渲染；只负责业务状态事件和跨层交接。

## 3.4 可注入能力

为生产编排增加最小必要的接口：

- Main Thread Guard。
- Monotonic Clock。
- Gate Event Port。
- Model Execution Boundary。
- Render Receipt Boundary。

要求：

1. 生产环境使用现有 Android 主线程、SystemClock 和真实生产组件。
2. JVM 测试可以注入确定性时钟和测试适配器。
3. 测试适配器只替代外部 I/O 或物理呈现边界。
4. 所有业务状态转换、身份验证、Gate 校验和 Result Consumer 仍使用生产实现。
5. 不允许出现 `if (isTest)` 后跳过业务校验的逻辑。

---

# 第四部分｜P0-02：Result 双端事务原子性与补偿

这是本轮最重要的生产代码整改。

## 4.1 当前已确认缺陷

当前：

`RecognitionResultHandoffConsumer.consume()`

执行顺序：

```text
1. store.canAcceptResultHandoffEvent()
2. controller.canAcceptResultHandoffEvent()
3. controller.acceptResultHandoffEvent()
4. store.recordResultHandoffEvent()
```

问题：

Controller 已经提交成功后，SessionStore 仍然可能拒绝。

此时：

```text
Controller = ACCEPTED
SessionStore = REJECTED
```

当前实现只记录错误，没有完整回滚 Controller。

这意味着可能产生：

- Controller 的 Event Sequence 已经增加。
- Controller 的 Completed Substage 已经增加。
- Controller 的 Stage 已经关闭。
- SessionStore 没有记录对应事件。
- 两端状态不一致。
- 后续 13.1–13.5 无法正确推进。

必须解决。

## 4.2 建立 RecognitionResultHandoffCommitCoordinator

优先建立：

```text
recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/
  RecognitionResultHandoffCommitCoordinator.kt
```

可以参考现有：

`RecognitionPathBindingCommitCoordinator`

但不能简单复制代码，必须适配 Result 的状态结构。

### 事务数据合同

每次 Result 事件必须具有：

```text
recognitionSessionId
attemptId
imageId
photoSha256
photoIdentity
eventSequence
eventTimestamp
substage
resultIdentity
geometryVersion
payloadHash
transactionId
```

`transactionId` 必须能够唯一标识同一 Attempt 的同一事件内容。

相同事务重试必须幂等。

相同 Sequence、不同 Payload 必须拒绝。

## 4.3 两端 Prepare

Controller 和 SessionStore 必须分别提供只读 Prepare。

推荐接口：

```kotlin
prepareResultHandoffEvent(...)
commitPreparedResultHandoffEvent(...)
compensateResultHandoffEvent(...)
abortPreparedResultHandoffEvent(...)
```

具体接口可以按现有代码调整。

Prepare 阶段：

1. 检查 Attempt Identity。
2. 检查 Photo Identity。
3. 检查 Result Snapshot。
4. 检查 Event Sequence。
5. 检查时间顺序。
6. 检查 Geometry Version。
7. 检查 Stage。
8. 检查 Glyph Readiness。
9. 检查 FishPath Identity。
10. 检查 Substage 顺序。
11. 生成不可变 Prepared Token。

Prepare 不允许改变任何已接受业务状态。

两端必须针对同一个 Event 和 Transaction ID。

## 4.4 Commit 与 Compensation

执行：

```text
BEGIN TRANSACTION
      ↓
Controller PREPARE
      ↓
SessionStore PREPARE
      ↓
两端身份与 Revision 再校验
      ↓
Controller COMMIT
      ↓
SessionStore COMMIT
      ↓
核验两端最终状态一致
      ↓
生成 COMMIT RECEIPT
      ↓
PUBLISH ACCEPTED EVENT
```

失败分支：

```text
Controller COMMIT
      ↓
SessionStore COMMIT FAILED
      ↓
Controller COMPENSATE
      ↓
SessionStore ABORT
      ↓
核验两端恢复原状态
      ↓
TRANSACTION REJECTED
```

### 补偿必须完整

Controller 回滚不能只恢复一个 Boolean。

必须审查并恢复所有被该事件改变的状态：

- Accepted Result Events。
- Completed Substages。
- Last Event Sequence。
- Last Event Timestamp。
- Glyph Readiness。
- Result Scene Stable。
- Current Stage。
- Stage Closure。
- Event Sequence。
- Gate Producer Receipt。
- 与该事务相关的可撤销副作用。

SessionStore 必须恢复：

- Accepted Events。
- Completed Substages。
- Last Event Sequence。
- Last Event Timestamp。
- Event Trace。
- Navigation Trace。
- Playback Status。
- Result Stable Timestamp。
- Result Scene Stable。
- Played Keys。

注意：

拒绝事件的诊断 Trace 可以保留，但不得混入 Accepted Events。

### 强制事务规则

1. 只有两端全部 Commit 成功才能返回 `accepted=true`。
2. 只有两端成功才能生成正式 Commit Receipt。
3. 两端任意一端失败，不能产生部分成功状态。
4. Compensation 必须幂等。
5. 重复提交相同 Event 返回同一有效事务结果。
6. 相同 Sequence 的不同 Event 必须拒绝。
7. 旧 Attempt 不能恢复旧事务。
8. Revision 变化必须使旧 Prepared Token 失效。
9. Compensation 失败必须进入 `TRANSACTION_IN_DOUBT`。
10. `TRANSACTION_IN_DOUBT` 必须阻断后续 Result Event，不能继续伪造正常流程。

如果使用 Gate Receipt 或其他外部副作用，必须保证只在事务提交成功后发布，或建立可恢复的幂等 Outbox。不能出现事务回滚后 Gate 已经被错误满足。

## 4.5 Main Thread 与并发保护

当前 Consumer 使用：

```kotlin
Looper.myLooper() != Looper.getMainLooper()
```

拒绝非 Main 线程。

保留生产线程约束。

为 JVM 集成测试提供注入式 MainThreadGuard，或者使用已经可用的等效 Android Runtime Test Harness。

要求：

- 生产默认实现仍严格检查 Android Main Looper。
- JVM 测试仅替换线程检查器。
- 不允许绕过 Store 和 Controller 校验。
- 不允许另建 Test Consumer。
- 所有 Consumer 测试使用同一生产实现。

SessionStore 的事务方法必须具有明确的并发保护和 Revision 校验。

Controller 的事务提交必须保持单线程串行语义，或者使用等价的锁和 Revision 保护。

不能仅仅依赖两个 `canAccept()` 先后返回 null，就声称事务安全。

## 4.6 Result Scene Owner Transfer

当前 `YujianApp` 在 `RESULT_SCENE_HANDOFF` 后还执行：

```text
Controller.transferResultSceneOwnership()
SessionStore.transferSceneOwner()
```

已经存在部分 Compensation。

必须审查并复用现有：

- `RecognitionSceneOwnerTransferReceipt`
- `transferResultSceneOwnership`
- `abortResultSceneOwnershipTransfer`
- `transferSceneOwner`
- `abortSceneOwnerTransfer`

纳入 Orchestrator 统一协调。

验收：

1. ACK 缺失不得转移 Owner。
2. Controller Transfer 失败，Store 不得转移。
3. Store Transfer 失败，Controller 必须回滚。
4. 两端成功后 Owner 才变为 RESULT。
5. 重复 Transfer 幂等。
6. 旧 Attempt Transfer 拒绝。
7. Snapshot ID 和 Content Hash 必须一致。

---

# 第五部分｜P0-03：RecognitionFullFlowOrchestrationIntegrationTest

必须真正新增：

```text
recognition-ui/src/test/java/com/yujian/ai/ui/recognition/reveal/
  RecognitionFullFlowOrchestrationIntegrationTest.kt
```

如果现有模块依赖要求不同，允许调整目录，但测试必须属于 JVM Unit Test。

## 5.1 正向完整流程

必须使用：

- 真实生产 RecognitionFullFlowOrchestrator。
- 真实 RecognitionSceneAnimationController。
- 真实 RecognitionRevealSessionStore。
- 真实 RecognitionResultHandoffConsumer。
- 真实 Result Handoff Commit Coordinator。
- 真实 RecognitionResultRuntime 合同。
- 真实 Gate 逻辑。

仅在真实模型 I/O 和物理 Frame Presentation 边界使用确定性测试适配器。

测试数据必须标记：

`TEST_FIXTURE`

禁止直接修改生产内部字段制造成功。

### 完整事件链

```text
PHOTO_FIRST_FRAME_PRESENTED
        ↓
PHOTO_GEOMETRY
        ↓
ORB_ANCHOR
        ↓
DETECTOR
        ↓
CLASSIFIER + VISION_ENCODER
        ↓
DECODER
        ↓
TRUSTED_MASK
        ↓
CONTOUR
        ↓
PSTAR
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
        ↓
ORB_RETURN
        ↓
ORB_DISSOLVE
        ↓
GLYPH_PATH
        ↓
GLYPH_RENDER
        ↓
NAME_STABLE
        ↓
PHOTO_SETTLE
        ↓
RESULT_SCENE_HANDOFF
        ↓
SCENE_OWNER_TRANSFER
        ↓
RESULT_INFO_ARRIVAL
        ↓
RESULT_SCENE_STABLE
```

### 必须验证

- 全流程只有一个 RecognitionSession。
- 全流程只有一个 Attempt。
- Photo Identity 不变化。
- Model Identity 不变化。
- Mask SHA 和 Version 一致。
- Contour 与 Mask 对应。
- PStar 来自真实路径输入。
- FishPath 两端身份一致。
- A/B/C Render Receipt 顺序正确。
- 1000ms Stability 完整。
- Orb Return 使用 Stage05 原始 FishPath。
- Glyph 来自 Classifier 对应的真实物种标签映射。
- ResultSnapshot 身份一致。
- 13.1–13.5 顺序正确。
- Scene Owner 转移成功。
- Result 最终稳定。

最后断言：

```text
resultSceneStable = true
playbackStatus = COMPLETED
completedSubstages = 13.1–13.5
sceneOwner = RESULT
```

只有真实生产代码的所有校验都通过，才能得到最终成功。

## 5.2 Classifier / Encoder 并行屏障

必须验证：

```text
DETECTOR_VALID
      ↓
  ┌──────────────┐
  ↓              ↓
CLASSIFIER    VISION ENCODER
  ↓              ↓
CLASSIFIER    EMBEDDING
  READY          READY
  └──────┬───────┘
         ↓
      DECODER
```

要求：

1. Detector 未通过时，不启动后续有效推理分支。
2. Detector 有效后，Classifier 和 Encoder 可以并行启动。
3. 使用 CountDownLatch 或等效同步屏障。
4. 必须证明两个分支真实存在时间重叠，而不是依次执行。
5. Classifier 先完成不得导致 Encoder 被取消。
6. Encoder 先完成不得阻断 Classifier。
7. 两个分支分别有明确成功、失败和超时状态。

这里验证的是生产调度和编排逻辑，不得将测试适配器结果报告成真实 TFLite/ONNX 设备推理。

## 5.3 Decoder 前置屏障

Decoder 必须等待：

- 当前 Attempt 的有效 Vision Encoder Embedding。
- 当前 Attempt 的有效 Prompt。
- 当前 Photo Identity。
- 当前模型身份。
- Decoder Session READY。
- 共享 Attempt Deadline 尚未过期。

必须验证：

- Embedding 属于当前 Attempt。
- Prompt 属于当前 Attempt。
- 不接受上一张照片的 Embedding。
- 不接受旧 Attempt 的 Decoder 输入。
- 不允许 Encoder 尚未完成就启动 Decoder。
- 不允许超时后使用迟到的 Native 结果覆盖当前状态。

---

# 第六部分｜12 个同 Consumer 负向集成测试

必须独立实现以下 12 个负向场景。

测试必须通过：

```text
RecognitionFullFlowOrchestrator
        ↓
RecognitionResultHandoffConsumer
        ↓
RecognitionResultHandoffCommitCoordinator
        ↓
Controller + SessionStore
```

**12 个场景必须使用同一个生产 Consumer 实现，不得创建 Test Consumer、Fake Consumer 或第二套事务验证逻辑。**

每个场景都必须有独立测试结果。

| 编号 | 负向场景 | 注入故障 | 必须验证 |
|---|---|---|---|
| N01 | ORB_ANCHOR 时间竞态 | 测量早于 Gate，接受时间倒退或超时 | Gate 不满足，Result 不接受 |
| N02 | Mask 终态误判 | Classifier 完成，Mask 仍 PENDING/UNTRUSTED | 不得晋升 FULL_REVEAL |
| N03 | Decoder 超时 | 当前 Attempt Decoder 超过共享 Deadline | 不产生 Trusted Mask 和成功 Path |
| N04 | FishPath Prepare 失败 | Controller 或 Store Prepare 失败 | 两端无部分绑定 |
| N05 | FishPath Commit 失败 | 第二端提交失败 | 第一端完整补偿 |
| N06 | Contour Receipt 缺失 | 缺少有效 A/B/C Receipt | 不允许进入完整鱼体揭晓 |
| N07 | 1000ms 稳定中断 | 999ms 时身份或 Geometry 变化 | 稳定窗口重置，不得提前揭晓 |
| N08 | Glyph 生成失败 | Glyph Path 或 Draw Receipt 缺失 | 不接受 NAME_STABLE |
| N09 | Orb Return 路径不匹配 | Return Path ID、Mask SHA 或 Geometry 不匹配 | 拒绝错误路径 |
| N10 | Result Geometry 缺失 | Geometry Version 无效或不属于当前 Result | 拒绝 Result Handoff |
| N11 | Handoff ACK 缺失 | 未完成 13.3 就尝试 13.5 | 拒绝最终稳定 |
| N12 | 旧 Attempt 迟到事件 | 新 Attempt 启动后旧事件到达 | 拒绝旧事件，不能污染新 Attempt |

### 6.1 统一负向验收断言

每个测试必须检查：

```text
consumer.accepted = false
rejectionReason != null
```

并检查：

- Controller Accepted Events 未增加。
- SessionStore Accepted Events 未增加。
- Last Event Sequence 没有错误推进。
- Completed Substages 没有错误推进。
- Result Scene Stable 没有被提前置 true。
- Playback 不得提前 COMPLETED。
- Scene Owner 不得提前转移。
- Gate 不得被错误满足。
- 当前 Attempt 的 Snapshot 不得被旧事件污染。

允许保留拒绝事件的诊断 Trace。

不允许将拒绝 Trace 混入 Accepted Events。

### 6.2 同 Consumer 的严格要求

对 N01–N12：

1. 通过生产 Orchestrator 发起事件交接。
2. 由生产 `RecognitionResultHandoffConsumer.consume()` 执行。
3. 由真实 Controller 和 SessionStore 进行校验。
4. 由同一事务协调器处理结果。
5. 不允许测试直接写入 Controller 私有字段。
6. 不允许直接修改 Store Snapshot。
7. 不允许调用测试专用的状态跳转函数。
8. 不允许构造一个成功 Receipt 绕过生产校验。

对于上游故障导致正常事件无法产生的情况，测试允许向生产 Consumer 提交一个下游事件尝试，以验证 Consumer 能否拒绝非法交接。该事件必须标记为测试注入，不能被报告为真实生产事件。

### 6.3 事务补偿专项测试

除上述 12 项外，还必须增加独立事务测试：

- Controller Commit 失败。
- Store Commit 失败。
- Store 第二端提交失败后的 Controller Compensation。
- Compensation 重复执行。
- Compensation 失败进入 TRANSACTION_IN_DOUBT。
- 相同事件重复提交。
- 相同 Sequence 不同 Payload。
- Prepared Token Revision 失效。
- Result Scene Owner Transfer 第二端失败。

必须证明双端恢复到完全一致的原状态，而不是只检查 `accepted=false`。

---

# 第七部分｜Attempt 与时间合同保护

本轮不得修改以下冻结参数。

## 7.1 13 Stage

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

13.1–13.5 仍是 Stage13 子阶段。

不得新增顶层 Stage。

## 7.2 三时钟

严格区分：

- ModelClock。
- SceneClock。
- MotionClock。

SceneClock 唯一起点：

`PHOTO_FIRST_FRAME_PRESENTED`

模型等待上限：

`60,000ms`

不得通过重启 Coroutine、重新创建 Attempt 或重置 Deadline 延长模型等待时间。

## 7.3 五轮 Attempt 隔离

使用逻辑级测试：

1. Attempt A 成功。
2. Attempt B 换图。
3. Attempt C Mask 失败。
4. Attempt D 超时。
5. Attempt E 再次成功。

验证：

- 不复用旧 Mask。
- 不复用旧 Embedding。
- 不复用旧 FishPath。
- 不复用旧 ResultSnapshot。
- 不接受旧 Attempt Event。
- 不释放仍被 Native 使用的资源。
- 新 Attempt 能够正常建立新的事务。
- 新 Attempt 的 13.1–13.5 从正确状态开始。

Native 硬终止和真实内存根因仍然属于未验证事项，不得在本轮通过 JVM 测试宣称已经解决。

---

# 第八部分｜日志与 Evidence

本轮虽然不做真机测试，但必须建立足以支持下一轮真机根因分析的生产日志。

## 8.1 必须记录的事务事件

```text
ORCHESTRATOR_CREATED
ORCHESTRATOR_ATTEMPT_BOUND
ORCHESTRATOR_EVENT_RECEIVED

RESULT_TRANSACTION_BEGIN
RESULT_CONTROLLER_PREPARE
RESULT_STORE_PREPARE

RESULT_CONTROLLER_COMMIT
RESULT_STORE_COMMIT

RESULT_TRANSACTION_COMMITTED
RESULT_TRANSACTION_ABORTED
RESULT_TRANSACTION_COMPENSATED
RESULT_TRANSACTION_COMPENSATION_FAILED

RESULT_CONSUMER_ACCEPTED
RESULT_CONSUMER_REJECTED

SCENE_OWNER_TRANSFER_PREPARE
SCENE_OWNER_TRANSFER_COMMIT
SCENE_OWNER_TRANSFER_COMPENSATED

RESULT_13_1_ACCEPTED
RESULT_13_2_ACCEPTED
RESULT_13_3_ACCEPTED
RESULT_13_4_ACCEPTED
RESULT_13_5_ACCEPTED
```

每条日志至少包含：

```text
sessionId
attemptId
imageId
photoSha256
eventSequence
substage
transactionId
payloadHash
controllerRevision
storeRevision
eventTimestamp
resultStatus
rejectionReason
```

不得记录 Token、密钥或用户隐私信息。

## 8.2 FIRST_FAILURE

每个 Attempt：

- 只保留第一个失败作为 FIRST_FAILURE。
- 后续失败独立记录。
- Compensation 不能覆盖 FIRST_FAILURE。
- 重试不能删除原始失败。
- 新 Attempt 必须使用新身份。

## 8.3 测试证据

至少生成：

```text
logic-flow-trace.json
result-transaction-ledger.json
negative-test-results.json
```

测试适配器生成的所有事件必须标记：

`TEST_FIXTURE`

禁止将测试逻辑证据混入真实设备运行证据。

---

# 第九部分｜测试执行与回归

## 9.1 必须新增的测试文件

```text
recognition-ui/src/test/java/com/yujian/ai/ui/recognition/reveal/
  RecognitionFullFlowOrchestrationIntegrationTest.kt
  RecognitionResultHandoffTransactionTest.kt
```

可以增加独立测试类，但必须保证：

- 12 个负向场景全部可单独定位。
- 测试结果能够在 JUnit XML 中识别。
- 不允许只输出一个整体 PASS。
- 不允许因为参数化测试而丢失具体失败场景名称。

## 9.2 必须执行全部 JVM 回归

上一轮基线为：

| 模块 | 测试数 |
|---|---:|
| recognition-domain | 8 |
| recognition-runtime | 106 |
| application-core | 120 |
| waterlight-renderer | 64 |
| recognition-ui | 238 |
| recognition-result-components | 0 / NO-SOURCE |
| recognition-result-ui | 20 |
| app | 126 |
| **总计** | **682** |

这只是历史基线，不是本轮执行结果。

必须重新执行：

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

使用 JDK 17 和项目 Gradle Wrapper。

如果现有执行环境使用仓库已有的 Gradle 诊断包装脚本，应继续复用。

离线依赖不可用时，按批准的构建环境解决依赖，不要把环境缺包误判成产品代码缺陷。

## 9.3 额外专项测试

必须单独运行：

```text
RecognitionFullFlowOrchestrationIntegrationTest
RecognitionResultHandoffTransactionTest
RecognitionPathBindingCommitCoordinatorTest
RecognitionPhotoGateOrderTest
RecognitionGateDeadlineTrackerTest
RecognitionResultRuntimeTest
RecognitionEvidenceZipExporterTest
```

要求：

- 12/12 负向测试通过。
- 正向全链路测试通过。
- Controller/Store Compensation 测试通过。
- 并行屏障测试通过。
- Decoder 前置屏障测试通过。
- 五轮 Attempt 隔离测试通过。

不允许减少原有 682 项测试。

## 9.4 Lint 与编译

执行：

```bash
./gradlew :app:lintDebug
```

以及：

```bash
./gradlew :app:assembleDebug
```

如果模块依赖要求额外编译任务，按实际 Gradle 配置补齐。

不执行：

```text
connectedAndroidTest
API36 Emulator
PixelCopy
GPU Visual Test
Physical Device Runtime
```

---

# 第十部分｜Debug APK 构建和交付

## 10.1 APK 必须绑定最终源码 SHA

必须在最终 Main Commit 后构建。

执行：

```bash
SOURCE_SHA="$FINAL_SOURCE_SHA" \
BUILD_SHA="$FINAL_SOURCE_SHA" \
./gradlew :app:assembleDebug \
  --console=plain \
  --stacktrace \
  --no-daemon \
  --max-workers=1
```

APK 预期路径：

```text
app/build/outputs/apk/debug/app-debug.apk
```

不能用之前 `18e1a2ff` 的 APK 冒充 V1.2 APK。

## 10.2 APK 验收

必须验证：

1. APK 文件存在。
2. APK 大小大于零。
3. Package Name 正确。
4. VersionCode / VersionName 正确。
5. Debug 签名有效。
6. APK 内模型资产完整。
7. Detector SHA 正确。
8. Classifier SHA 正确。
9. SlimSAM Encoder/Decoder SHA 正确。
10. Tensor Contract 正确。
11. APK BuildConfig 中 SourceRevision 为最终 SHA。
12. APK SHA256 可重复核验。

不得修改模型资产来解决构建问题。

## 10.3 交付文件

生成：

```text
YuJian_P0_V1_2_Debug_<SHA8>.apk

YuJian_P0_V1_2_Delivery_<SHA8>.zip

APK_BUILD_INFO.txt
SHA256SUMS.txt
MODEL_ASSET_MANIFEST.json
UNIT_TEST_REPORT.md
```

Delivery ZIP 必须包含：

- Debug APK。
- APK_BUILD_INFO。
- SHA256SUMS。
- 模型资产核验报告。
- 全流程集成测试报告。
- 12 项负向测试报告。
- Result 事务报告。
- Main Commit 信息。

ZIP 内 APK 必须与独立 APK 逐字节一致。

重新解压并核验：

- ZIP CRC。
- APK SHA256。
- 文件大小。
- Manifest。
- 内容完整性。

## 10.4 下载交付

必须提供用户可以实际获取的 APK 文件。

优先使用 Codex Work 的文件交付能力或可用 GitHub Actions Artifact。

不能只在报告里写：

`APK_BUILD_SUCCESS`

却不给 APK。

不要覆盖或修改上一轮 Release：

`v2.4-r1-debug-18e1a2ff`

不要擅自替换已有 Release 资产。是否发布新的 GitHub Release，仍须遵循当前 N009 授权规则。

---

# 第十一部分｜Main 提交与治理

必须继续单 Main 线开发。

要求：

- 不创建产品分支。
- 不创建产品 PR。
- 不 Force Push。
- 不 Rebase。
- 不覆盖远端历史。
- 不修改无关模块。
- 不关闭或修改历史 PR #346。
- 不修改 V1.1 冻结合同。
- 不修改模型冻结合同。

执行顺序：

```text
最新 Main Admission
        ↓
SOURCE LOCK
        ↓
生产代码整改
        ↓
专项集成测试
        ↓
全模块 JVM 回归
        ↓
Lint
        ↓
Debug APK
        ↓
APK SHA 验证
        ↓
Main 提交
        ↓
远端 SHA 核验
        ↓
Exact-HEAD CI
        ↓
交付报告
```

提交前：

```bash
git diff --check
git status --short
git diff --stat
```

检查全部变更是否处于 V1.2 授权范围。

所有提交必须记录：

- Parent SHA。
- Commit SHA。
- 修改文件。
- 测试结果。
- APK 对应 SHA。

只允许普通快进推送。

若远端 Main 在执行期间前进，必须先重新核对和协调，禁止强制覆盖。

如果 GitHub Hosted CI 出现环境阻断：

- 不要伪报 PASS。
- 继续执行本地可完成的 JVM 测试。
- 继续构建本地 Debug APK。
- 分开记录本地和 Hosted 证据。
- 不因 API36 不可用而中止本轮，因为本轮根本不要求 API36。

---

# 第十二部分｜最终报告

创建：

```text
harness/reports/
  YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2/
```

必须生成以下文件：

```text
WORK_FINAL_REPORT.md

P0_V1_2_PRODUCTION_ORCHESTRATION_ARCHITECTURE.md

P0_V1_2_CROSS_LAYER_CALL_GRAPH.md

RESULT_TRANSACTION_AUDIT.md

RESULT_TRANSACTION_COMPENSATION_TEST_REPORT.md

FULL_FLOW_LOGIC_TEST_REPORT.md

NEGATIVE_TEST_MATRIX_12.md

UNIT_TEST_REPORT.md

APK_BUILD_INFO.txt

MODEL_ASSET_MANIFEST.json

SHA256SUMS.txt

logic-flow-trace.json

result-transaction-ledger.json

negative-test-results.json
```

## 12.1 最终报告格式

### A. 总体状态

必须明确：

`PASS / PARTIAL / BLOCKED`

### B. Main

- 原始 Main SHA。
- 最终 Main SHA。
- 产品代码 Commit。
- Parent SHA。
- 推送结果。
- Exact-HEAD CI Run ID。
- 工作区是否干净。

### C. 生产编排

说明：

- Orchestrator 所在模块。
- 生产入口。
- App 和 Compose 接入位置。
- 原有状态所有者。
- 事件路由。
- 异步回调身份保护。
- Gate 与 Deadline。
- 失败传播与恢复。

### D. Result 事务

必须列出：

| 测试 | 结果 |
|---|---|
| Controller Prepare | |
| Store Prepare | |
| Controller Commit | |
| Store Commit | |
| 第二端失败 Compensation | |
| Compensation 幂等 | |
| Revision 变化拒绝 | |
| 重复事件幂等 | |
| Sequence 冲突拒绝 | |
| Scene Owner Transfer | |
| Transaction In Doubt | |

必须提供真实测试证据。

### E. 全流程正向测试

按 PHOTO_FIRST_FRAME_PRESENTED 至 RESULT_SCENE_STABLE 逐步报告。

### F. 12 项负向测试

N01–N12 逐项报告：

- 故障注入点。
- 实际生产 Consumer。
- 拒绝原因。
- Controller 状态。
- SessionStore 状态。
- 是否发生补偿。
- 测试结果。

### G. 回归测试

列出各模块：

- 原有测试数量。
- 本轮测试数量。
- PASS。
- FAIL。
- ERROR。
- SKIPPED。
- NO-SOURCE。

### H. APK

- 下载地址。
- Source SHA。
- APK 大小。
- APK SHA256。
- Package Name。
- Version。
- 签名结果。
- 模型资产核验结果。
- Delivery ZIP SHA256。

### I. 未验证项

必须明确保留：

- 真实设备模型推理。
- Native 内存峰值。
- TFLite Native 硬终止。
- 真实 GPU 绘制。
- 26KF 视觉效果。
- 真实手机 Result 13.5。
- 真机 Evidence ZIP。

这些不是本轮测试范围，不得把 JVM 测试通过当作设备验收通过。

---

# 第十三部分｜最终验收门槛

必须同时满足：

| 编号 | 验收项目 | 通过标准 |
|---|---|---|
| P0-01 | 生产 Orchestrator | App/Compose 实际接入同一编排边界 |
| P0-02 | 状态所有权 | 没有重复 Runtime 和重复状态 Owner |
| P0-03 | Result 双端 Prepare | 两端身份、Revision 一致 |
| P0-04 | Result 双端 Commit | 同一事务完成 |
| P0-05 | Result Compensation | 第二端失败可完整回滚 |
| P0-06 | Scene Owner | 双端转移和补偿正确 |
| P0-07 | 正向全流程 | PHOTO_FIRST_FRAME 至 RESULT_SCENE_STABLE |
| P0-08 | Classifier/Encoder | 并行屏障通过 |
| P0-09 | Decoder | Embedding 和 Prompt 前置屏障通过 |
| P0-10 | 12 个负向测试 | 12/12 通过 |
| P0-11 | Attempt 隔离 | 五轮逻辑测试通过 |
| P0-12 | 全模块回归 | 无回归、无跳过 |
| P0-13 | Lint/Build | PASS |
| P0-14 | Debug APK | 构建和 SHA256 验证通过 |
| P0-15 | Main | 最终 Commit 远端核验通过 |

只有全部满足，才允许报告：

`CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

如果 APK 构建成功，但正向集成测试或负向测试未通过：

`PARTIAL_APK_CANDIDATE`

如果关键生产代码没有完成：

`BLOCKED`

严禁报告：

- `DEVICE_MODEL_INFERENCE_PASS`
- `DEVICE_FULL_FLOW_PASS`
- `FULL_FLOW_ACCEPTED`

这些必须等用户真机验证后才能确认。

---

# 第十四部分｜Codex 执行方式

本轮必须连续推进，不允许只完成审计或只输出计划。

按以下顺序执行：

**Phase 0：** Main Admission、SOURCE LOCK、Work State 恢复。

**Phase 1：** 生产调用链审计，明确 Orchestrator 接入边界。

**Phase 2：** 建立并接入生产 Orchestrator。

**Phase 3：** 实现 Result 双端 Prepare/Commit/Compensation。

**Phase 4：** 建立 JVM 可注入的同 Consumer 测试环境。

**Phase 5：** 完成正向 `RecognitionFullFlowOrchestrationIntegrationTest`。

**Phase 6：** 完成 N01–N12 十二项负向测试。

**Phase 7：** 完成双端事务、并行屏障、Decoder 和五轮 Attempt 专项测试。

**Phase 8：** 执行全部 JVM 回归与 Lint。

**Phase 9：** 生成 Debug APK 和 Delivery ZIP。

**Phase 10：** 提交 Main，完成 Exact-HEAD 核验和最终报告。

每个 Phase 都必须有实际代码或测试结果。

发现问题时：

1. 确认真实失败位置。
2. 定位 Producer、Consumer、Owner。
3. 记录 FIRST_FAILURE。
4. 确定根因等级。
5. 修改最小必要生产代码。
6. 执行定向测试。
7. 执行相关回归。
8. 更新 Work 状态。

严格执行现有 `failure_gate.py` 重试预算，不得通过更换 SHA、分支或 Task ID 重置失败次数。

如果发现新的架构风险，先判断是否属于本轮闭环的必要依赖；无关问题记录到报告，不得无限扩大范围。

---

# 最终执行要求

**不要再输出一份新的架构建议就停止。**

本轮唯一目标是：

1. 让生产流程真正通过一个统一、可注入的 Orchestrator。
2. 让 Result Controller 和 SessionStore 的双端事务具备完整补偿。
3. 让完整正向流程和 12 个负向场景经过真实生产 Consumer。
4. 完成全模块基础回归。
5. 生成与最终 Main SHA 一致的 Debug APK。
6. 提供用户可以直接下载的 APK、SHA256 和完整报告。

**完成后将 APK 交给用户进行 HUAWEI CMS-AL20 / Android 16 真机验证。**

真机验证之前，不再提前扩展视觉优化，不再重建模型，不再重复修复已经通过的基础逻辑。

本轮以真实生产代码闭环和可交付 APK 为最终完成标准。