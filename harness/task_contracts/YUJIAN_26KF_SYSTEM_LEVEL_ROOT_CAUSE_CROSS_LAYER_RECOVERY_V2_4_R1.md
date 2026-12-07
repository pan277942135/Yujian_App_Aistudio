# Work P0 V2.4 R1｜26KF 全链路系统级根因审计 × 跨层故障闭环 × 统一恢复机制

**Task ID:** `YUJIAN_26KF_SYSTEM_LEVEL_ROOT_CAUSE_CROSS_LAYER_RECOVERY_V2_4_R1`

**Repository:** `pan277942135/Yujian_App`

**Target:** GitHub `main`

**Work Mode:** Main-only Single Thread

**Priority:** P0

**Execution Type:** 全链路代码审计 → 根因确认 → 架构与恢复合同 → P0 实施 → 完整回归 → Debug APK 交付

---

# 一、任务背景与唯一目标

## 1.1 当前问题

YuJian 鱼获识别系统已经具备以下主要实现：

- Detector 真实鱼体检测。
- Classifier 官方 15 类鱼种分类。
- SlimSAM Encoder / Decoder 真实推理。
- Fish Mask 与真实鱼体轮廓生成。
- FishPath / OrbPath 路径绑定。
- RecognitionSession / RecognitionAttempt。
- 26KF Stage / Gate 控制。
- AI Orb / Glyph / Result。
- ResultSnapshot 与 Result Handoff。
- Runtime Evidence 与 ZIP 导出。

但是，系统在多轮开发和测试中持续出现：

1. 识别页面长时间停留，流程不推进。
2. Detector 或 Classifier 完成后，鱼体绘制没有继续。
3. SlimSAM Encoder 完成后，Decoder 或 Mask 阶段没有推进。
4. FishPath 已经产生，但后续视觉交接没有完成。
5. Stage10、RETURN 或 Result 阶段卡死。
6. 识别已经成功，但无法进入最终结果页面。
7. 发生超时或取消后，下一次识别仍然可能受到影响。
8. Native Session、Tensor、Bitmap 生命周期存在跨 Attempt 风险。
9. Evidence 导出失败，无法完整定位真机故障。
10. 同一问题反复修复，局部测试通过，但完整流程仍然失败。

这些问题不能继续采用单点修复方式处理。

## 1.2 本轮唯一目标

从整个 App 的系统架构出发，完成一次真正完整的根因审计。

必须回答：

1. 一次识鱼 Attempt 从哪里开始？
2. 哪些模块参与执行？
3. 哪些任务并行、哪些任务串行？
4. 每个任务由谁创建、调度、等待、取消和释放？
5. 每个 Stage/Gate 的状态由谁生产、谁消费？
6. 每份 Bitmap、Tensor、Embedding、Mask、Geometry 和 Snapshot 由谁拥有？
7. 哪些故障会导致整个 Attempt 无法推进？
8. 一次 Attempt 失败后，哪些资源和状态可能污染下一次 Attempt？
9. Native Session 超时后，系统能否安全恢复？
10. Result 是否真正具备独立于可选视觉效果的业务交付能力？
11. 所有等待是否有界？
12. 所有失败是否都有明确终态、错误码和恢复责任人？

最终实现：

**一次识鱼 Attempt，无论成功、超时、取消、模型异常、Mask 失败、路径失败或页面生命周期变化，都必须进入明确的终态，不允许无限等待、静默失败、跨 Attempt 污染或永久阻塞。**

---

# 二、GitHub 基线与仓库治理

## 2.1 仓库执行规则

唯一工程：

`pan277942135/Yujian_App`

本轮严格执行：

- 只在 GitHub Main 上开发。
- 单 Main 线程连续推进。
- 不创建新功能分支。
- 不创建新 PR。
- 不继续在 PR #346 分支开发。
- 不合并 PR #346。
- 不强制推送。
- 不重写已有 Git 历史。
- 不删除或覆盖现有未合并成果。

PR #346 保持 Open / Draft，作为历史代码和诊断参考，只读，不修改。

## 2.2 已知基线

以下是最近确认的仓库状态，执行时必须重新核实：

| 项目 | 已知 SHA |
|---|---|
| Main checkpoint / HEAD | `e57371bb0263c59ee1c997ff6e1a98a3b0829fe0` |
| Main 实际代码基线 | `cea24b53556fb1c83a65fda8b6da671a75dc68ad` |
| Main-only 规则提交 | `ef6adfdc854a0715c745d916a9b763966bfe85c9` |
| PR #346 HEAD | `38097b5c5a72beb4fe5d3f9a5a24e6d970e63336` |

执行前：

1. 检查 GitHub `origin/main`。
2. 检查本地 `HEAD`。
3. 检查工作区是否干净。
4. 检查上述 Commit 的真实关系。
5. 检查 PR #346 是否仍为 Open / Draft。
6. 记录本轮实际 SOURCE SHA。

如果 Main 已经产生新的合法提交，以最新远端 Main 为准，不允许回退到旧基线。

如果本地存在未提交成果，必须先识别并保护，不允许直接 reset、clean 或覆盖。

**PR #346 的代码可以用于差异分析，但不得未经确认直接合并、Cherry-pick 或覆盖 Main。**

## 2.3 开发前必须读取的规范

先读取 Main 上当前有效的：

- AGENTS.md。
- Main-only 开发治理规范。
- Work Execution Contract。
- Recognition Architecture Contract。
- Recognition Attempt / Session Contract。
- Runtime Evidence Contract。
- Stage / Gate Contract。
- Result Handoff Contract。
- 当前模型和 Native Runtime 合同。
- 当前测试与 APK 交付规范。

不得自行建立与现有合同重复的第二套架构。

---

# 三、系统级审计总体架构

本轮必须从七个层次审计整个 App。

## L1｜App Lifecycle & Navigation

审计范围：

- Application 初始化。
- MainActivity 生命周期。
- Compose 页面生命周期。
- Recognition 页面创建与销毁。
- Activity 重建。
- App 前后台切换。
- 相册 Photo Picker。
- Camera / Photo Input。
- 用户重新选择照片。
- Back Navigation。
- Navigation Stack。
- 页面切换与任务取消。
- 页面退出后的 Bitmap / Model 资源所有权。

重点检查：

1. Activity 重建是否创建重复 Attempt。
2. 页面离开后是否仍然有后台任务运行。
3. 新照片是否正确取消旧照片的识别任务。
4. 旧 Attempt 的回调是否可能覆盖新 Attempt 的状态。
5. Compose 重组是否错误地重新启动模型任务。
6. 页面退出时是否错误释放仍被其他模块使用的 Bitmap。
7. 页面重新进入时是否错误复用旧的 Stage/Gate 状态。
8. Result 导航是否存在状态丢失或重复提交。

必须输出：

`APP_LIFECYCLE_AUDIT.md`

## L2｜Recognition Orchestration

审计范围：

- FishRecognitionPipeline。
- RecognitionAttempt。
- RecognitionSession。
- RecognitionSubjectAttemptRunner。
- Detector Task。
- Classifier Task。
- SlimSAM Task。
- CoroutineScope。
- SupervisorJob。
- Executor。
- Dispatcher。
- Callback。
- Shared Deadline。
- Task Cancellation。
- Task Join。

重点检查：

1. Detector 与 Classifier 是否真正按业务合同执行。
2. Classifier 是否能够独立于 SlimSAM 完成。
3. SlimSAM 是否会占用分类器的执行资源。
4. 是否存在 Dispatcher 饥饿。
5. 是否存在线程池队列积压。
6. 是否存在重复提交任务。
7. 是否存在协程取消后 Native 任务仍运行。
8. 是否存在 Native 返回后迟到结果覆盖当前 Attempt。
9. 是否存在等待一个永远不会产生的回调。
10. 是否存在父任务等待子任务，而子任务又等待父任务的循环依赖。

必须输出：

`RECOGNITION_ORCHESTRATION_AUDIT.md`

## L3｜Model & Native Runtime

审计范围：

- FishDetectorEngine。
- FishRecognitionEngine。
- SlimSamSegmenter。
- SlimSamRuntimeManager。
- ONNX Runtime。
- TFLite Interpreter。
- OrtSession。
- RunOptions。
- Native Run Lifecycle。
- Native Session Gate。
- Session Recovery。
- Tensor。
- Embedding。
- Memory Arena。
- Native Heap。

重点检查：

1. Model Session 初始化是否可靠。
2. Session 是否被多个任务并发使用。
3. Native Run 是否具备完整的开始、返回和释放记录。
4. Deadline 到期后是否错误地认为 Native 已经停止。
5. Native Run 未返回时是否仍然释放 Tensor 或 Session。
6. Session Poison 后是否可以恢复。
7. Session Close 后是否存在继续使用旧对象的可能。
8. Interpreter 被关闭后是否可以重新初始化。
9. ONNX Session 恢复是否存在旧 Generation 污染。
10. Embedding Cache 是否可能复用旧照片数据。
11. ORT Arena 和 Native 中间张量是否产生不可控内存峰值。
12. Bitmap 和 Tensor 是否存在重复持有。
13. Native Run 是否阻塞后续模型任务。
14. OOM 或 LMK 风险是否被正确记录。

必须输出：

`MODEL_NATIVE_RUNTIME_AUDIT.md`

## L4｜Recognition State & Data Ownership

审计范围：

- SelectedImage。
- PhotoIdentity。
- RecognitionSessionIdentity。
- RecognitionAttemptIdentity。
- ProductionRecognitionResult。
- RecognitionSnapshot。
- FishSubjectResult。
- FishMask。
- ContourGeometry。
- SubjectGeometry。
- FishPathSnapshot。
- OrbOnlyReturnPathSnapshot。
- RecognitionResultSnapshot。

重点检查：

1. 所有数据是否属于同一个 Session / Attempt / Photo。
2. 是否存在 Photo SHA 不一致。
3. 是否存在 Bitmap 被提前回收。
4. 是否存在两个模块同时认为自己拥有同一个 Bitmap。
5. 是否存在 Mask 生成成功但 Geometry 未提交。
6. 是否存在 Geometry 提交成功但 FishPath 未绑定。
7. 是否存在旧 Mask 被新照片复用。
8. 是否存在异步回调导致状态倒退。
9. 是否存在可变对象在多个模块间共享。
10. Result 是否使用不可变 Snapshot。

必须输出：

`RECOGNITION_DATA_OWNERSHIP_AUDIT.md`

## L5｜26KF Stage & Gate Control

审计范围：

- RecognitionSceneAnimationController。
- Stage State Machine。
- Gate State Machine。
- RecognitionAttemptDeadline。
- RecognitionModelWatchdog。
- RecognitionNativeRunDeadlineGuard。
- Gate Retry。
- Stage Transition。
- Failure Transition。
- Stage10。
- RETURN。
- KF01–KF26。

重点检查：

1. 每个 Stage 是否有唯一进入条件。
2. 每个 Gate 是否有明确生产者。
3. 每个 Gate 是否有明确消费者。
4. Gate 是否存在无法满足的依赖。
5. Gate 是否存在提前完成但状态未被消费。
6. Gate 是否存在重复提交。
7. Gate 是否存在失败后没有终态。
8. Gate 是否存在超时后仍然接受迟到事件。
9. Stage 是否可能重复进入。
10. Stage 是否可能在状态已经结束后继续执行。
11. Stage10 到 RETURN 是否存在事件交接缺口。
12. Gate 是否可能等待不存在的 Geometry、Receipt 或 Canvas Frame。

必须输出：

`STAGE_GATE_SYSTEM_AUDIT.md`

## L6｜Result & Handoff

审计范围：

- RecognitionRevealDecisionGate。
- RecognitionRevealSessionStore。
- RecognitionResultNavigationReadiness。
- RecognitionResultSnapshot。
- Result Handoff。
- ORB_RETURN。
- Glyph。
- Result UI。
- Result Geometry。
- Result Navigation。
- Return Canvas Receipt。

重点检查：

1. Classifier 成功后是否可以独立获得业务结果。
2. Mask 失败是否错误阻断 Result。
3. FishPath 失败是否错误阻断 Result。
4. OrbPath 失败是否错误阻断 Result。
5. Glyph 失败是否错误阻断 Result。
6. Result Layout Gate 是否错误阻断业务导航。
7. ResultSnapshot 是否原子提交。
8. Result Handoff 是否可能丢失。
9. Result Handoff 是否可能重复执行。
10. ORB_RETURN 是否可能重复消费。
11. Result 页面是否可能等待不存在的视觉事件。

必须输出：

`RESULT_HANDOFF_AUDIT.md`

## L7｜Evidence & Device Runtime

审计范围：

- RecognitionSessionEvidenceRecorder。
- RecognitionEvidenceZipExporter。
- Runtime Timing。
- Native Memory Profile。
- PixelCopy。
- Model Tensor Receipt。
- Evidence ZIP。
- Instrumentation。
- Crash。
- ANR。
- LMK。
- APK Runtime Logs。

重点检查：

1. 每次 Attempt 是否有唯一日志标识。
2. 失败是否保留首次异常。
3. 后续异常是否覆盖根因。
4. Native Run 是否有完整开始与返回事件。
5. Session 是否有完整关闭事件。
6. 是否记录线程和等待队列。
7. 是否记录内存变化。
8. 是否记录每个 Gate 的等待时长。
9. Evidence ZIP 是否具备完整性校验。
10. 导出失败时是否有可读错误。
11. 日志是否可能因页面退出而丢失。
12. 是否可以从单个 ZIP 还原一次完整 Attempt。

必须输出：

`RUNTIME_EVIDENCE_AUDIT.md`

---

# 四、F0｜完整源码调用链与状态所有权审计

本阶段只做审计，不允许提前修改生产代码。

## F0-01｜建立真实模块依赖图

必须从真实源码和 Gradle Module Dependency 建立：

- Application → Recognition UI。
- Recognition UI → Recognition Runtime。
- Recognition Runtime → Application Core。
- Application Core → Detector。
- Application Core → Classifier。
- Application Core → SlimSAM。
- Recognition Runtime → Stage/Gate。
- Recognition Runtime → Result。
- Result → SessionStore。
- 全部模块 → Evidence。

必须标记：

- 真实调用关系。
- 仅接口依赖。
- 回调关系。
- 异步依赖。
- 资源所有权。
- 失败传播方向。

禁止仅根据目录名称绘制架构图。

## F0-02｜建立完整函数调用链

从以下入口开始追踪：

`Photo Selected`

一直到：

`Recognition Result Visible`

必须包含：

1. Photo Decode。
2. Photo Identity。
3. RecognitionSession 创建。
4. RecognitionAttempt 创建。
5. SlimSAM Preload。
6. Detector Inference。
7. Classifier Inference。
8. SlimSAM Encoder。
9. SlimSAM Decoder。
10. Mask Postprocess。
11. Contour Geometry。
12. FishPath Binding。
13. Stage/Gate Transition。
14. Orb Return。
15. Glyph。
16. ResultSnapshot。
17. Result Navigation。
18. Evidence Finalization。

每个节点必须提供：

- 文件路径。
- 类名。
- 函数名。
- 真实调用方。
- 调用方式。
- 输入数据。
- 输出数据。
- 状态所有权。
- 失败传播路径。

## F0-03｜建立状态所有权矩阵

必须回答：

| 状态 | 唯一所有者 | 生产者 | 消费者 | 失败处理 |
|---|---|---|---|---|
| Session | 待审计 | 待审计 | 待审计 | 待定义 |
| Attempt | 待审计 | 待审计 | 待审计 | 待定义 |
| PhotoIdentity | 待审计 | 待审计 | 待审计 | 待定义 |
| Detector Result | 待审计 | 待审计 | 待审计 | 待定义 |
| Classifier Result | 待审计 | 待审计 | 待审计 | 待定义 |
| SlimSAM Result | 待审计 | 待审计 | 待审计 | 待定义 |
| Mask | 待审计 | 待审计 | 待审计 | 待定义 |
| Geometry | 待审计 | 待审计 | 待审计 | 待定义 |
| FishPath | 待审计 | 待审计 | 待审计 | 待定义 |
| ResultSnapshot | 待审计 | 待审计 | 待审计 | 待定义 |
| Evidence | 待审计 | 待审计 | 待审计 | 待定义 |

不能出现多个模块拥有同一个状态的最终写入权。

---

# 五、F0.1｜全量异步任务与等待审计

这是本轮最重要的审计内容之一。

## 5.1 必须搜索所有异步和等待位置

包括但不限于：

### Coroutine

- launch。
- async。
- await。
- join。
- cancel。
- cancelAndJoin。
- withContext。
- withTimeout。
- withTimeoutOrNull。
- delay。
- yield。
- receive。
- send。
- collect。
- first。
- StateFlow。
- Channel。

### Android / Compose

- LaunchedEffect。
- DisposableEffect。
- rememberCoroutineScope。
- withFrameNanos。
- Handler。
- post。
- postDelayed。
- LifecycleObserver。
- Activity Result。
- Navigation Callback。

### Native / Executor

- ExecutorService。
- ScheduledExecutorService。
- Future。
- CountDownLatch。
- Semaphore。
- Mutex。
- OrtSession.run。
- Interpreter.run。
- Native Run Controller。
- Session Close。
- Memory Sampling。

### 代码结构

- while。
- do/while。
- for。
- return@。
- try/catch/finally。
- suspendCancellableCoroutine。
- 自定义 Callback。

## 5.2 Async Execution Matrix

每个异步任务必须登记：

| 字段 | 要求 |
|---|---|
| taskId | 唯一任务标识 |
| sessionId | 所属 Session |
| attemptId | 所属 Attempt |
| photoId | 所属照片 |
| producer | 任务创建者 |
| executor | 实际执行线程 |
| dependency | 上游依赖 |
| waitCondition | 等待条件 |
| startTime | 单调时钟开始时间 |
| deadline | 最迟结束时间 |
| cancelOwner | 取消责任人 |
| nativeBoundary | 是否进入 Native |
| resourceOwner | 资源所有者 |
| successCallback | 成功出口 |
| failureCallback | 失败出口 |
| timeoutCallback | 超时出口 |
| terminalState | 最终状态 |

必须输出：

`ASYNC_EXECUTION_MATRIX.csv`

`ASYNC_EXECUTION_MATRIX.json`

## 5.3 所有等待必须有界

重点检查以下历史代码位置：

`RecognizingScreen.kt`

### A. Photo First Frame

历史代码存在：

```kotlin
while (
    latestPhotoPresentedAtMs == null &&
    currentCoroutineContext().isActive
) {
    withFrameNanos { }
}
```

必须确认：

- 谁负责产生 First Frame。
- 是否可能永远不产生。
- 页面退出时是否取消。
- Attempt 超时后是否仍然等待。
- Result Handoff 是否被该循环阻断。

修复要求：

使用现有统一 Deadline 或明确的局部 Deadline。

超过截止时间必须产生明确失败事件。

禁止无限等待。

### B. Result Handoff Retry

历史代码存在：

```kotlin
while (
    isActive &&
    !delivered &&
    !dispatchFinished(result)
) {
    delay(250L)
}
```

必须检查：

- `dispatchFinished()` 为什么会返回 false。
- 哪些条件可以让它重新成功。
- 是否可能永久返回 false。
- 是否存在状态永远不再变化。
- 页面退出后是否继续等待。

优先使用 StateFlow / Event-driven 等待。

如必须重试，必须具有：

- 明确截止时间。
- 有界重试次数。
- 明确失败原因。
- 明确最终状态。
- 资源清理。

禁止无限轮询。

## 5.4 Deadline 分层

必须区分三种时钟：

**A. Recognition Attempt Deadline**

- 当前冻结的模型等待上限：60 秒。
- 统一使用单调时钟。
- 子任务必须继承同一个 Attempt Deadline。
- 禁止每个模型重新获得完整的 60 秒预算。

**B. 26KF Visual Clock**

- 总视觉时间：6000ms。
- 13 Stage。
- 起点：照片稳定第一帧。
- 不能因为模型等待、线程调度或页面重组而重新启动。
- 不能把视觉时钟与模型推理时钟混为一谈。

**C. Individual Gate Deadline**

- 读取现有冻结合同。
- 每个 Gate 使用明确的等待上限。
- 不允许通过延长超时掩盖依赖缺失。
- 必须明确失败或降级出口。

必须保留三个时间体系的独立语义。

---

# 六、F0.2｜模型 Native 生命周期与内存根因审计

## 6.1 SlimSAM Runtime

重点检查：

`SlimSamRuntimeManager.kt`

`SlimSamSegmenter.kt`

`SlimSamNativeRunLifecycle.kt`

必须追踪：

1. Session 初始化。
2. Encoder Native Run。
3. Decoder Native Run。
4. Native Lease 获取。
5. Native Run 提交。
6. Deadline 到期。
7. Termination 请求。
8. Native 实际返回。
9. Output Tensor 处理。
10. RunOptions 释放。
11. Tensor 释放。
12. Native Lease 释放。
13. Session Close。
14. Runtime Poison。
15. Recovery。
16. 新 Session Generation。

特别检查：

`recoverPoisonedRuntime()`

必须确认它是否存在真实生产调用入口。

如果只有函数定义和测试调用，而生产流程没有恢复协调者，必须作为正式缺陷处理。

不得仅因为存在 `recoverPoisonedRuntime()` 方法，就判定系统已经具备恢复能力。

恢复前必须验证：

- Native Run 已返回。
- Active Native Lease 为 0。
- 旧 Generation 已失效。
- 所有旧资源释放完成。
- 旧 Session 关闭得到确认。
- 没有其他任务仍在使用旧 Session。
- 不存在旧结果继续提交。

全部满足后才允许重建。

如果 Native 永远不返回：

- 不得假装已经终止。
- 不得释放仍被 Native 使用的资源。
- 不得重新使用 Poisoned Session。
- 不得创建可能与旧 Native Run 冲突的新 Session。
- 必须产生明确的不可恢复状态和 Evidence。

## 6.2 TFLite Interpreter

重点检查：

`FishRecognitionEngine.kt`

`RecognitionTfliteNativeRunLifecycle.kt`

历史实现存在：

```kotlin
if (nativeRunLifecycle.finish(token)) {
    closeInterpreterAfterSafeReturn()
}
```

必须验证：

1. Interpreter 关闭后，Engine 是否还会被继续使用。
2. `interpreterLazy` 是否可能持有已经关闭的 Interpreter。
3. 后续 Attempt 是否仍然调用旧 Engine。
4. 是否存在新的 Interpreter Factory。
5. 是否存在 Runtime Generation。
6. 关闭后的 Interpreter 是否能被真正重新创建。
7. Native Run 超时后是否安全等待返回。
8. 输出结果是否正确丢弃。
9. 是否存在新旧任务共享旧输入输出 Buffer。

如果当前实现不能恢复，必须补齐生产级重建机制。

禁止通过重新调用同一个已关闭的 Lazy Interpreter 解决问题。

## 6.3 Detector

同样审计 Detector：

- Session 创建。
- Native Run。
- 输入 Tensor。
- 输出 Tensor。
- RunOptions。
- 取消。
- Deadline。
- Session Close。
- 重试。
- 下一次 Attempt。

不得因为 Detector 当前较少出现问题就跳过。

## 6.4 历史内存问题

必须纳入历史 API36 证据：

- 曾出现 Encoder 47.34 秒。
- 曾出现 SlimSAM RSS 约 2.2GB。
- 曾出现 Swap 约 2.2GB。
- 曾出现 Native Heap 从约 56MB 增长到约 2.62GB。
- 曾出现第二次 Encoder 启动后 LMK。

以上均属于历史诊断数据，不得直接认定为当前 Main 的现状。

必须重新核验当前源码及运行数据。

重点审查：

- 1024×1024 输入 Tensor。
- 256×64×64 Embedding。
- Positional Embedding。
- ONNX Runtime CPU Arena。
- Native 中间 Tensor。
- Output Tensor。
- Java Direct ByteBuffer。
- Bitmap。
- Decoder Input。
- Embedding Cache。
- 多任务并发峰值。

输出：

`MODEL_MEMORY_ROOT_CAUSE_REPORT.md`

必须区分：

- 代码确定缺陷。
- 历史运行证据。
- 当前尚未复现的风险。
- 需要真机验证的假设。

---

# 七、F0.3｜历史故障与真实根因映射

必须整理历史出现过的全部卡死问题：

| 故障编号 | 历史现象 | 必须审计的根因 |
|---|---|---|
| F01 | 识别页面停留 | Pipeline 是否结束或回调丢失 |
| F02 | 鱼体绘制后不动 | SlimSAM、Geometry、Gate、Renderer |
| F03 | Encoder 超时 | Native Run、内存、资源调度 |
| F04 | Decoder 未执行 | Encoder 输出、共享 Deadline、任务交接 |
| F05 | Mask 不推进 | Mask Postprocess、Contour、Geometry |
| F06 | FishPath 不绑定 | Path Commit、Receipt、Identity |
| F07 | Stage10 卡死 | Gate 依赖、RETURN 交接 |
| F08 | Orb Return 不完成 | Canvas Receipt、EnergyEvent |
| F09 | Glyph 不揭晓 | Classifier、Glyph Path、Reveal Decision |
| F10 | Result 不出现 | Snapshot、SessionStore、Navigation |
| F11 | 下一轮仍然失败 | Native Session、旧 Attempt、缓存污染 |
| F12 | 日志导出失败 | Recorder、Exporter、ZIP Integrity |

每项必须输出：

1. 首次发生位置。
2. 历史日志证据。
3. 对应源码位置。
4. 当前 Main 是否仍然存在。
5. 是否能够复现。
6. 根因分类。
7. 最小修复方案。
8. 回归测试。
9. 修复后验证证据。

根因分类统一使用：

- `ROOT_CAUSE_CONFIRMED`
- `ROOT_CAUSE_HIGH_CONFIDENCE`
- `ROOT_CAUSE_PARTIALLY_CONFIRMED`
- `ROOT_CAUSE_UNKNOWN`

没有代码和运行证据，不得标记 CONFIRMED。

输出：

`26KF_FAILURE_ROOT_CAUSE_MATRIX.md`

---

# 八、F1｜统一 Attempt 生命周期与跨层恢复合同

完成 F0 后，建立统一的生命周期和恢复机制。

不得重新开发已经存在的 Session、Attempt、Gate、Snapshot。

优先复用现有实现，只有在确认现有模块不能满足合同后，才进行最小必要调整。

## 8.1 统一 Attempt Identity

所有参与任务必须携带同一组身份：

- recognitionSessionId。
- recognitionAttemptId。
- imageId。
- photoSha256。
- modelSessionId。
- modelSessionGeneration。
- taskId。
- inferenceId。

所有异步结果提交前，必须验证身份仍然有效。

任何不属于当前 Attempt 的迟到结果：

- 不得改变当前状态。
- 不得提交当前 Geometry。
- 不得覆盖当前 Mask。
- 不得覆盖当前 Classifier Result。
- 不得触发当前 Stage Transition。
- 不得导航到 Result。

必须有对应拒绝事件。

## 8.2 统一生命周期状态

优先映射到现有状态类型，不得创建重复状态机。

必须确保业务结果和视觉结果分离。

业务结果至少区分：

- PENDING。
- READY。
- FAILED。
- TIMED_OUT。
- CANCELLED。

视觉结果至少区分：

- FULL_REVEAL。
- ORB_ONLY。
- STATIC_RESULT。
- NOT_READY。

两者不能互相替代。

Classifier 成功，不代表 SlimSAM 必须成功。

SlimSAM 失败，不代表真实鱼种识别结果必须丢失。

## 8.3 统一终态

每个 Attempt 最终只能进入一个终态：

- `COMPLETED_FULL`
- `COMPLETED_DEGRADED`
- `FAILED`
- `TIMED_OUT`
- `CANCELLED`
- `RECOVERY_UNAVAILABLE`

终态必须具备：

- 结束时间。
- 结束原因。
- Failure Code。
- 所有子任务最终状态。
- Native 资源状态。
- Result 是否已提交。
- Evidence 是否完成。

终态不可被迟到回调覆盖。

## 8.4 统一 Recovery Ownership

明确恢复责任：

| 故障 | 恢复责任人 |
|---|---|
| App 生命周期变化 | App Lifecycle Coordinator |
| Attempt 取消 | Attempt Supervisor |
| Pipeline 异常 | Recognition Orchestrator |
| Detector 异常 | Detector Runtime |
| Classifier 异常 | Classifier Runtime |
| SlimSAM Native Poison | SlimSAM Runtime Manager |
| Native Session Close | Model Runtime |
| Geometry 失败 | Geometry Coordinator |
| FishPath 失败 | Path Binding Coordinator |
| Stage/Gate 超时 | Stage Supervisor |
| Result Handoff 失败 | Result Handoff Coordinator |
| Evidence 导出失败 | Evidence Exporter |

禁止多个模块同时负责恢复同一状态。

---

# 九、F2｜P0 跨层故障修复

根据 F0 实际审计结果实施。

不得将所有问题简单归结为 Gate 问题。

## P0-01｜Attempt 全局生命周期

必须实现：

- Attempt 创建唯一。
- Attempt 取消唯一。
- Attempt Deadline 统一。
- Attempt 终态唯一。
- 子任务状态完整追踪。
- 迟到回调统一拒绝。
- 旧 Attempt 与新 Attempt 完全隔离。

## P0-02｜异步任务与等待闭环

修复所有已经确认的无界等待。

要求：

- 所有等待有明确所有者。
- 所有等待具有有效截止时间或明确的长生命周期所有权。
- 所有取消能够传播。
- 所有超时能够进入终态。
- 不存在无效无限轮询。
- 不存在永远等待不存在的事件。
- 不存在吞掉 CancellationException 后继续运行。

## P0-03｜Native Session 跨 Attempt 恢复

分别处理：

- Detector。
- Classifier。
- SlimSAM Encoder。
- SlimSAM Decoder。

实现安全的：

`RUNNING → TIMEOUT → QUARANTINED → NATIVE_RETURNED → RESOURCE_RELEASED → SESSION_CLOSED → REINITIALIZED → READY`

注意：

Native Timeout 不等于 Native Terminated。

任何无法确认 Native 已经返回的情况，都不得提前释放其仍然持有的资源。

## P0-04｜Native Memory 与执行调度

根据 F0 证据实施最小必要修复。

重点：

- 限制不必要的并发 Native Run。
- 避免 Executor 队列积压。
- 避免同一 Session 并发使用。
- 避免 Embedding 重复计算。
- 避免 Direct Buffer 重复分配。
- 避免大对象跨 Attempt 持有。
- 避免旧 Tensor 未释放。
- 避免 Bitmap 提前回收。
- 避免 OOM 后继续执行无效流程。

不允许仅通过修改线程数或延长超时解决问题。

任何模型线程、Arena、内存参数修改，必须有独立的根因证据和前后对比。

## P0-05｜Recognition Data Ownership

必须确保：

- PhotoIdentity 唯一。
- Mask Identity 与 Photo 一致。
- Geometry Identity 与 Mask 一致。
- FishPath Identity 与 Geometry 一致。
- ResultSnapshot Identity 与 Attempt 一致。

所有数据必须具备明确的所有权、借用和释放时机。

## P0-06｜Stage/Gate 全量闭环

每个 Gate 必须具备：

- Producer。
- Consumer。
- Identity。
- Required Condition。
- Deadline。
- Success Transition。
- Failure Transition。
- Timeout Transition。
- Recovery Owner。

禁止 Gate 成功后没有消费者。

禁止 Gate 失败后 Stage 仍然无限等待。

禁止 Stage 重复进入。

禁止终态后继续接受新的状态更新。

## P0-07｜Result 独立交付能力

必须真正建立三种业务交付路径：

### FULL_REVEAL

要求：

- Classifier READY。
- Identity Current。
- Trusted Mask。
- Valid Contour。
- Closed Contour。
- FishPath Bound。
- ResultSnapshot Complete。

### ORB_ONLY

要求：

- Classifier READY。
- Identity Current。
- 真实 Orb 结果交接路径可用。
- 不依赖完整鱼体视觉路径。

### STATIC_RESULT

要求：

- Classifier READY。
- Identity Current。
- 真实鱼种名称。
- 真实照片身份。
- 完整业务 ResultSnapshot。

不依赖：

- SlimSAM 成功。
- Mask 成功。
- FishPath 成功。
- Glyph 动效成功。
- Orb Return 动效成功。
- 可选 Result Geometry。

如果 ORB_ONLY 路径也无法完成，必须能够进入 STATIC_RESULT。

不得用假鱼种、假 Mask、固定 BBox 或伪造成功事件兜底。

## P0-08｜Result Handoff 事务闭环

必须检查：

- ResultSnapshot 原子提交。
- Handoff 幂等。
- 重复回调处理。
- SessionStore 状态一致性。
- Result Navigation。
- ORB_RETURN。
- Canvas Receipt。
- Glyph。
- Result First Frame。

提交失败必须有补偿机制或明确终态。

不得出现：

业务结果已经完成，但页面永远无法进入的情况。

## P0-09｜Evidence 全链路闭环

每次 Attempt 必须记录：

- Session / Attempt / Photo Identity。
- Stage / Gate。
- Task / Inference ID。
- Model Session / Generation。
- Native Run。
- Thread。
- Queue Wait。
- Start / End / Duration。
- Deadline。
- Cancellation。
- Timeout。
- Failure Code。
- Exception。
- Native Memory。
- Java Heap。
- PSS / RSS / Swap。
- Tensor Allocation。
- Resource Release。
- Result Handoff。
- Navigation。
- Evidence Export。

首次失败必须被保留。

后续异常不得覆盖最初根因。

---

# 十、F3｜完整回归测试

必须先建立测试矩阵，再执行测试。

## 10.1 单元测试

覆盖：

1. Attempt 状态转换。
2. Attempt Deadline。
3. Gate Deadline。
4. 迟到事件拒绝。
5. 重复事件幂等。
6. Session Generation。
7. Native Poison。
8. Native Recovery Readiness。
9. Interpreter Reinitialization。
10. Bitmap Ownership。
11. Geometry Identity。
12. FishPath Binding。
13. Result Decision。
14. Result Handoff。
15. Static Result。
16. Evidence Integrity。

## 10.2 异步与故障注入测试

必须使用可控 Fake Native Runner / Fake Clock，验证：

| 场景 | 预期 |
|---|---|
| 正常 Native Run | 正常释放 |
| Native Run 超时 | Quarantine |
| Native 迟到返回 | 丢弃迟到结果 |
| Native 永不返回 | 不错误释放 |
| Session Close 失败 | 明确记录 |
| Session Recovery | 只在安全条件满足后执行 |
| Attempt 取消 | 所有子任务收到取消 |
| 新照片进入 | 旧 Attempt 失效 |
| 重复 Callback | 只接受一次 |
| Classifier 失败 | 进入业务失败终态 |
| SlimSAM 失败 | 允许业务降级 |
| Geometry 失败 | 允许静态结果 |
| FishPath 失败 | 允许静态结果 |
| Result Handoff 失败 | 明确失败或补偿 |
| Evidence 导出失败 | 提供明确错误 |

## 10.3 端到端功能测试

必须验证完整业务顺序：

`PHOTO_SELECTED`

→ `PHOTO_STABLE_FIRST_FRAME`

→ `RECOGNITION_SESSION_CREATED`

→ `ATTEMPT_STARTED`

→ `DETECTOR_COMPLETED`

→ `CLASSIFIER_COMPLETED`

→ `SLIMSAM_ENCODER_COMPLETED`

→ `SLIMSAM_DECODER_COMPLETED`

→ `MASK_READY`

→ `CONTOUR_READY`

→ `FISH_PATH_BOUND`

→ `26KF_STAGE_TRANSITIONS`

→ `ORB_RETURN`

→ `GLYPH_REVEAL`

→ `RESULT_SNAPSHOT_COMMITTED`

→ `RESULT_NAVIGATED`

→ `RESULT_FIRST_FRAME`

→ `ATTEMPT_COMPLETED`

所有事件必须携带一致的 Attempt Identity。

## 10.4 连续 Attempt 测试

必须验证至少五次连续独立识别。

每次使用独立 PhotoIdentity 和 AttemptIdentity。

重点检查：

- 第一次成功。
- 第二次成功。
- 连续模型初始化。
- Native Session 是否可复用。
- 资源是否持续增长。
- Embedding Cache 是否污染。
- 是否存在旧回调。
- 是否出现第二次开始即失败。
- Result 是否每次都能交付。

如果中间出现失败，必须保留对应完整 Evidence，不能将失败轮次排除后再统计 PASS。

---

# 十一、F4｜API36 与 Debug APK 交付

## 11.1 Codex 验收边界

Codex 负责：

- 代码审查。
- 代码修改。
- 基础功能测试。
- Unit Test。
- AndroidTest 编译。
- Lint。
- 模型集成检查。
- 构建 Debug APK。
- 生成诊断日志。
- 生成 Evidence ZIP。
- 交付 APK 和 SHA256。

Codex 不负责视觉高保真验收。

真机视觉效果由用户检查。

## 11.2 Hosted Runner

如果现有 Hosted Runner 可用，使用：

- `ubuntu-24.04`。
- `/dev/kvm` 检查。
- API36 Emulator。
- ADB。
- APK 安装。
- Instrumentation。

必须记录真实测试结果。

不得把 Emulator 启动失败当成业务代码失败。

也不得把 Emulator 启动失败当成业务 PASS。

如果 Hosted Runner 基础环境反复失败，不允许无限消耗本轮开发时间。

在代码编译和基础功能测试通过后，仍然必须生成可安装的 Debug APK，交给用户真机测试。

## 11.3 APK 交付

必须：

1. 从实际测试通过的 Main Commit 构建。
2. 确认 APK 与源代码 SHA 对应。
3. 记录 APK 文件大小。
4. 计算 SHA256。
5. 上传可下载 APK。
6. 生成 APK Build Report。

输出：

- Debug APK。
- APK SHA256。
- Main Commit SHA。
- Build Report。
- 测试报告。
- Evidence ZIP。

禁止交付未完成构建的 APK。

禁止使用旧 APK 冒充本轮产物。

---

# 十二、F5｜Main 提交与基线更新

全部必要代码和测试完成后：

1. 检查工作区。
2. 检查本轮所有修改。
3. 确认没有修改无关页面或模型资产。
4. 确认 PR #346 未被修改。
5. 生成完整变更报告。
6. 在 Main 上创建正常提交。
7. 仅允许 Fast-forward 推送。
8. 不允许 Force Push。
9. 不允许创建替代分支。
10. 不允许绕过保护规则。

如果 Main 写权限或保护规则阻止推送：

- 保留本地修改。
- 记录完整 Commit。
- 不创建新分支作为绕过方式。
- 明确报告 BLOCKED。

最终记录：

- Main Before SHA。
- Main After SHA。
- Commit SHA。
- 修改文件清单。
- 测试结果。
- APK SHA256。

---

# 十三、必须交付的审计与开发材料

Codex 必须按照仓库现有文档规范归档，不得重复创建已有合同。

本轮至少交付：

| 编号 | 文件 | 内容 |
|---|---|---|
| D01 | `SYSTEM_ARCHITECTURE_AUDIT.md` | 七层完整架构审计 |
| D02 | `SYSTEM_CALL_GRAPH.md` | 真实源码调用链 |
| D03 | `ASYNC_EXECUTION_MATRIX.csv` | 全量异步任务 |
| D04 | `ASYNC_EXECUTION_MATRIX.json` | 机器可读异步任务 |
| D05 | `STATE_OWNERSHIP_MATRIX.md` | 状态和资源所有权 |
| D06 | `FAILURE_ROOT_CAUSE_MATRIX.md` | 历史故障根因 |
| D07 | `MODEL_MEMORY_ROOT_CAUSE_REPORT.md` | 模型与内存根因 |
| D08 | `CROSS_LAYER_RECOVERY_CONTRACT.md` | 统一恢复合同 |
| D09 | `P0_REPAIR_CHANGELOG.md` | 实际修复记录 |
| D10 | `REGRESSION_TEST_REPORT.md` | 完整测试结果 |
| D11 | `APK_BUILD_REPORT.md` | APK 构建与 SHA256 |
| D12 | `WORK_FINAL_REPORT.md` | 最终交付报告 |

文档中必须保留真实文件路径、函数名、代码位置、Commit SHA 和测试证据。

禁止只输出概念性架构图。

---

# 十四、强制禁止事项

本轮严禁：

1. 不审计全链路就直接修改 Gate。
2. 为了测试通过而伪造 Mask。
3. 使用固定 BBox。
4. 使用固定中文鱼种名称。
5. 用模拟事件冒充真实模型完成。
6. 通过无限重试掩盖失败。
7. 通过无限等待掩盖依赖缺失。
8. 通过单纯延长 Timeout 掩盖性能问题。
9. Native 尚未返回就释放资源。
10. 关闭 Interpreter 后继续复用旧对象。
11. 忽略旧 Attempt 迟到回调。
12. 使用旧 Bitmap 覆盖新照片。
13. 因为 Classifier 成功就假定视觉链路成功。
14. 因为视觉链路失败就丢弃有效分类结果。
15. 为了解决问题而重写全部模型架构。
16. 未经证据修改模型参数、线程策略或模型结构。
17. 为了视觉效果修改已冻结的 26KF 视觉规范。
18. 为了通过 CI 隐藏测试失败。
19. 无限修复模拟器基础环境而不交付 APK。
20. 把代码 PASS、模拟器 PASS 和真机 PASS 混为一谈。

---

# 十五、最终验收标准

## Gate A｜系统审计完成

必须：

- 七层架构审计全部完成。
- 真实调用链完整。
- 异步任务全量登记。
- 状态所有权明确。
- 历史故障逐项映射。
- 所有根因有分类。
- 未知问题明确列出。

## Gate B｜跨层恢复完成

必须：

- Attempt 生命周期统一。
- 异步任务全部有界。
- Native 超时安全隔离。
- Native Session 恢复可验证。
- TFLite 关闭后可安全重建。
- 旧 Attempt 无法污染新 Attempt。
- Bitmap / Tensor 生命周期闭环。
- Stage/Gate 具备终态。
- Result 三条交付路径完整。
- Handoff 幂等。
- Evidence 可完整导出。

## Gate C｜代码与基础测试

必须：

- 相关 Unit Tests PASS。
- AndroidTest 编译 PASS。
- Lint PASS。
- 故障注入测试 PASS。
- 连续 Attempt 测试 PASS。
- 代码工作区干净。

## Gate D｜API36 验收

能够运行时必须：

- API36 Emulator 启动。
- APK 安装成功。
- 真实模型初始化。
- 真实 Detector 推理。
- 真实 Classifier 推理。
- 真实 SlimSAM 推理。
- Mask / Geometry 完成。
- 26KF 流程推进。
- Result 页面交付。
- Evidence 导出。

未执行的项目必须标记 `NOT_RUN`，不得假定 PASS。

## Gate E｜APK 交付

必须：

- Debug APK 可下载。
- APK 对应准确 Main SHA。
- APK SHA256 已记录。
- Build Report 完整。
- Evidence ZIP 可导出。

---

# 十六、最终状态分类

整个 Work 最终只能采用以下状态：

| 状态 | 定义 |
|---|---|
| `PASS` | 所有要求的审计、整改、测试和交付均通过 |
| `PASS_WITH_LIMITATIONS` | 代码和 APK 已完成，但部分设备验证未执行 |
| `BLOCKED` | 存在未解决的 P0 问题，无法完成交付 |
| `PARTIAL` | 部分审计或整改完成，尚未完成整体闭环 |

特别注意：

**生成 APK 不代表 26KF 全流程已经通过。**

**API36 模拟器 PASS 不代表华为真机 PASS。**

**代码没有编译错误不代表 Native Runtime 已经稳定。**

---

# 十七、最终执行报告格式

Codex 必须按以下结构返回：

## 1. 最终状态

PASS / PASS_WITH_LIMITATIONS / BLOCKED / PARTIAL。

## 2. Main 基线

- Before SHA。
- After SHA。
- Commit SHA。
- PR #346 状态。

## 3. 系统级根因

列出全部 P0 问题：

- 根因。
- 代码位置。
- 证据。
- 修复。
- 回归结果。

## 4. 七层架构审计

逐层报告 PASS / FAIL / UNKNOWN。

## 5. 跨层生命周期

说明 Attempt、Task、Session、Native Run、Result 的实际恢复机制。

## 6. 测试结果

逐项报告：

- Unit。
- AndroidTest。
- Lint。
- API36。
- 连续 Attempt。
- 故障注入。
- Evidence。

## 7. APK 交付

- 下载链接。
- 文件大小。
- SHA256。
- 对应 Main SHA。

## 8. 未解决问题

明确列出：

- 未修复根因。
- 未验证路径。
- 设备相关风险。
- 仍然可能导致卡死的条件。

## 9. 真机测试指导

提供最少必要的操作步骤和日志导出方式。

---

# 十八、本轮最终目标

这轮不是再完成一次局部修复。

我们要建立的是一套真正可以持续迭代的鱼获识别系统：

**App 生命周期可控。**

**Attempt 生命周期可控。**

**模型推理可控。**

**Native 资源可控。**

**Mask 和 Geometry 数据可控。**

**26KF Stage/Gate 可控。**

**Result 业务交付独立可靠。**

**任何异常都能定位、终止、隔离或安全恢复。**

**任何一次真机失败，都能通过 Evidence 找到真实根因，而不是重新猜测。**

最终交付一个可以安装、可以测试、可以完整记录运行过程的 Debug APK。

**本轮执行原则：先找完整根因，再修复真正的根因；先建立跨层故障闭环，再进行完整功能验收。禁止再次陷入局部修复、反复卡死、重复返工的循环。**