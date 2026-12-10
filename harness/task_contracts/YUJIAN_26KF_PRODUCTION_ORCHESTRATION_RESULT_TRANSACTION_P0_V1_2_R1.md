# Work P0 V1.2 R1｜生产全链路统一 Orchestrator × 三种 Result 交付合同修复 × P* Deadline 自动恢复 × Result 双端原子事务 × 完整业务集成测试 × Debug APK 交付

**Task ID:** `YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2_R1`

**Repository:** `pan277942135/Yujian_App`

**Target Branch:** `main`（唯一开发线，禁止创建新分支）

**当前已知 Main HEAD：**

`ea7a88b3aadcee360c9e5d00d07595a63b73230a`

**Parent Task：**

`YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2`

**Parent Contract：**

`harness/task_contracts/YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2.md`

**R1 Contract：**

`harness/task_contracts/YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2_R1.md`

**最终目标状态：**

`CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

---

# 第一部分｜任务定位与执行原则

## 1.1 本轮唯一目标

在现有 V1.2 基础上，完成真正的生产业务编排闭环。

V1.2 原有任务已经规定：

1. 建立唯一生产 RecognitionFullFlowOrchestrator。
2. 完成 Result Controller / SessionStore 双端事务补偿。
3. 实现 RecognitionFullFlowOrchestrationIntegrationTest。
4. 完成 N01–N12 十二个同 Consumer 负向测试。
5. 验证 Classifier / Encoder 并行。
6. 验证 Decoder 前置条件。
7. 验证五轮 Attempt 隔离。
8. 完成全模块 JVM 回归。
9. 生成 Debug APK 和 Delivery ZIP。
10. 推送 Main 并完成 SHA256 核验。

以上要求全部继承，不得删除、降低或替换。

R1 在此基础上增加四个必须解决的缺口：

**P0-A：RecognitionResultSnapshot 数据合同与 STATIC_RESULT 交付冲突。**

**P0-B：P* Deadline 触发不完整，异步回调顺序可能导致无法恢复。**

**P0-C：ORB_ONLY_RETURN_PATH 失败没有可靠的 STATIC_RESULT 降级。**

**P0-D：三种业务交付模式没有形成统一、可测试的生产决策闭环。**

同时完成 Activity Recreation 状态恢复验证。

## 1.2 研发职责冻结

| 角色 | 职责 |
|---|---|
| ChatGPT | 架构规划、代码走查、根因分析、Codex 指令、结果审视 |
| Codex | 生产代码修改、基础测试、集成测试、Main 提交、APK 生成 |
| 用户 | 下载 APK，HUAWEI CMS-AL20 / Android 16 真机验收 |
| ChatGPT | 根据真机日志、Evidence ZIP 和测试结果制定下一轮整改 |

Codex 不负责视觉验收。

## 1.3 本轮明确禁止

- 不重新开发 Detector。
- 不重新开发 Classifier。
- 不重新开发 SlimSAM。
- 不修改模型权重、模型 SHA、Tensor Shape、Tensor Type。
- 不修改模型 Preprocess / Postprocess 合同。
- 不调整 ONNX Runtime / TFLite 线程配置。
- 不调整 CPU Arena、Native Memory 参数。
- 不修改 60,000ms Attempt Deadline。
- 不修改 13 Stage 数量。
- 不修改 6000ms 主动视觉总时长。
- 不修改 1000ms 鱼体稳定时间。
- 不重新开发 Mask、Contour、FishPath。
- 不重建 AI Orb、Glyph 或 Result Runtime。
- 不新增第二套识别流程。
- 不创建第二个状态所有者。
- 不允许固定 BBox、固定鱼体轮廓、固定中文鱼名。
- 不伪造 Mask、Path、Render Receipt 或 Glyph Receipt。
- 不通过 Timer 强制推进 Stage。
- 不通过删除测试或降低断言获得 PASS。
- 不执行 API36 Emulator 验收。
- 不执行 Android Instrumentation 运行测试。
- 不执行 PixelCopy、GPU 或视觉测试。
- 不执行真机测试。
- 不擅自发布 GitHub Release。

本轮只做：

**生产编排 × 业务合同修复 × 异步恢复 × Result 事务 × JVM 集成测试 × 基础回归 × APK 交付。**

---

# 第二部分｜Phase 0：Main Admission 与 V1.2 基线恢复

## 2.1 当前基线

已知：

- 最新 Main：`ea7a88b3aadcee360c9e5d00d07595a63b73230a`
- V1.2 Source Lock：`34e59d638cfce3507c2e9356e2c91170b38a3da6`
- 两者之间的提交为状态、报告和治理文件更新。
- 未发现受保护生产源码路径在这两个提交之间发生变化。

但必须在 Codex 执行环境中重新验证，不能直接沿用上述结论。

## 2.2 执行前检查

首先读取：

```text
AGENTS.md
CONTROL_PLANE_REGISTRY.yaml
harness/CODEX_PROGRESSIVE_DEVELOPMENT_ACCEPTANCE_STANDARD_V1.md
harness/STATE_UPDATE_PROTOCOL.md
harness/UNIFIED_CONTRACT_REGISTRY.yaml
harness/PHASE_TASK_STATE_MACHINE.yaml
WORK_EXECUTION_STATE.json
PROJECT_MASTER_STATE.yaml
```

执行：

```bash
git fetch origin
git status --short
git branch --show-current
git rev-parse HEAD
git rev-parse origin/main
git log --oneline -10
```

检查：

```bash
git diff --check
```

执行项目规定的 Main Control Plane Admission。

## 2.3 Work State 迁移

目前存在历史状态指针不一致：

- `WORK_EXECUTION_STATE.json` 的 current_work.exact_head 仍指向 `25b109f0...`。
- `PROJECT_MASTER_STATE.yaml` 的部分状态指针指向 `d1a82241...`。
- 当前 Main 已推进到 `ea7a88b3...`。

必须：

1. 保留完整 V1.2 历史。
2. 不覆盖旧 SHA。
3. 创建新的 V1.2 R1 Work State。
4. 将当前 Main 绑定到 R1。
5. 记录 V1.2 为 Parent Task。
6. 更新 Control Plane Revision。
7. 注册 R1 Gate。
8. 保留原始失败记录与 Retry Ledger。
9. 重新运行完整 Admission。

建议 Gate ID：

`G-YUJIAN-26KF-PRODUCTION-ORCHESTRATION-RESULT-TRANSACTION-P0-V1-2-R1`

如果现有 Gate 注册规则要求不同，按仓库规范执行。

**Admission 未通过，不允许修改生产源码。**

## 2.4 刷新 Source Lock

重新计算以下生产文件的 SHA256：

```text
app/src/main/java/com/yujian/ai/YujianApp.kt

recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognizingScreen.kt

recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/
  RecognitionRevealSessionStore.kt
  RecognitionResultHandoffConsumer.kt
  RecognitionRevealHandoff.kt
  RecognitionResultRuntime.kt

recognition-runtime/src/main/java/com/yujian/ai/ui/recognition/reveal/
  RecognitionRevealDecisionGate.kt

recognition-runtime/src/main/java/com/yujian/ai/ui/waterlight/core/
  RecognitionSceneAnimationController.kt
  RecognitionGateDeadlineTracker.kt
  RecognitionGateDeadlinePolicy.kt
  RecognitionSceneGateRequirements.kt

recognition-domain/src/main/kotlin/com/yujian/ai/recognition/domain/
  RecognitionResultSnapshot.kt
```

记录：

- Main SHA。
- Source SHA。
- 每个受保护文件 SHA256。
- 模型资产 SHA256。
- Source Lock 对比结果。
- 原始 V1.2 Source Lock 文件引用。

创建：

```text
harness/reports/
  YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2_R1/
    SOURCE_LOCK.json
    SOURCE_LOCK_AND_CALL_CHAIN_AUDIT.md
```

如果发现 V1.2 Source Lock 之后存在生产源码变化，必须重新审计这些变化，不允许直接使用旧报告。

---

# 第三部分｜P0-R1-01：建立唯一生产 RecognitionFullFlowOrchestrator

## 3.1 架构目标

继续使用 V1.2 规定的唯一名称：

`RecognitionFullFlowOrchestrator`

禁止另外建立：

- RecognitionProductionOrchestrator。
- RecognitionBusinessOrchestrator。
- RecognitionResultOrchestrator。

不能因为新增加了三种交付模式，就建立第二个编排系统。

## 3.2 生产模块职责

```text
YujianApp
    │
    ▼
RecognitionFullFlowOrchestrator
    │
    ├── RecognitionSceneAnimationController
    │
    ├── RecognitionGateDeadlineTracker
    │
    ├── RecognitionRevealSessionStore
    │
    ├── RecognitionPathBindingCommitCoordinator
    │
    ├── RecognitionResultHandoffConsumer
    │
    ├── RecognitionResultHandoffCommitCoordinator
    │
    └── RecognitionAttemptDeadline
```

模型执行继续复用：

```text
FishRecognitionPipeline
    ├── FishDetectorEngine
    └── FishRecognitionEngine

SlimSamRuntimeManager
    └── SlimSamSegmenter
```

禁止复制模型 Session、Mask 或 Path 的内部状态。

## 3.3 状态所有权冻结

| 数据 | 唯一 Owner |
|---|---|
| RecognitionSession | 现有 SessionStore |
| RecognitionAttempt | 现有 Attempt 管理 |
| Detector / Classifier 运行状态 | 现有 Model Runtime |
| SlimSAM 运行状态 | SlimSamRuntimeManager |
| Mask / Contour | 现有 Subject Runtime |
| FishPath | 现有 PathLedger / SessionStore |
| Scene Stage / SceneClock | RecognitionSceneAnimationController |
| Gate / Gate Deadline | RecognitionGateDeadlineTracker |
| RecognitionResultSnapshot | RecognitionRevealSessionStore |
| Result Handoff | Result Handoff Contract |
| Result Geometry | RecognitionResultRuntime |

Orchestrator 不允许建立第二份 mutable 状态。

## 3.4 统一事件入口

必须将以下事件接入同一生产 Orchestrator：

```text
PHOTO_FIRST_FRAME_PRESENTED
PHOTO_GEOMETRY_READY
ORB_ANCHOR_READY

DETECTOR_STARTED
DETECTOR_TERMINAL

CLASSIFIER_STARTED
CLASSIFIER_TERMINAL

SLIMSAM_STARTED
ENCODER_TERMINAL
DECODER_TERMINAL
MASK_TERMINAL

CONTOUR_READY
PSTAR_READY
PSTAR_TERMINAL_UNAVAILABLE

FISHPATH_PREPARED
FISHPATH_COMMITTED

ORB_ONLY_RETURN_PATH_READY
ORB_ONLY_RETURN_PATH_FAILED

CONTOUR_A_RECEIPT
CONTOUR_B_RECEIPT
CONTOUR_C_RECEIPT

FISH_GOLD_STABLE
ORB_RETURN_RECEIPT
GLYPH_PATH_READY
GLYPH_RENDERED
NAME_STABLE

RESULT_HANDOFF
RESULT_SCENE_OWNER_TRANSFER
RESULT_SCENE_STABLE
```

每个事件必须执行：

1. Attempt Identity 校验。
2. PhotoIdentity 校验。
3. Event Sequence 校验。
4. 状态 Owner 校验。
5. 当前 Gate 校验。
6. 状态更新。
7. Reveal Decision 重算。
8. Deadline 状态检查。
9. 交付模式判断。
10. 必要时启动下一阶段。

## 3.5 所有异步回调必须触发统一 Reconcile

必须重点修改当前分散的：

- Classifier 保存回调。
- SubjectGeometry 回调。
- ProcessingPhoto 回调。
- FishPath 回调。
- OrbOnlyReturnPath 回调。
- Gate Failure 回调。

任何一个事件改变了当前 Reveal Decision，都必须触发：

```text
orchestrator.onStateChanged()
        ↓
validateAttemptIdentity()
        ↓
recomputeRevealDecision()
        ↓
reconcileDeliveryMode()
        ↓
ensureRequiredDeadline()
        ↓
tryCompleteBusinessHandoff()
```

不能再出现：

```text
状态已经变为 WAITING_PSTAR_PATH
        ↓
retryReadyRecognitionHandoff()
        ↓
发现不可导航
        ↓
直接 return false
        ↓
没有启动 Deadline
```

Orchestrator 必须确保每次状态转移都有明确的下一步。

## 3.6 Compose 接入要求

- YujianApp 持有当前 Attempt 的 Orchestrator。
- RecognizingScreen 不再直接决定跨模块业务终态。
- Result Host 使用同一 Orchestrator。
- 同一个事件不能绕过 Orchestrator 修改第二个状态 Owner。
- Compose 重组不得重复创建 Orchestrator。
- 同一个 Attempt 不得重复提交。
- 不允许重组重置 Deadline。
- 不允许因为导航重新创建 Model Session。

禁止只新增一个测试用 Orchestrator，而生产代码仍然保持原来的分散调用。

---

# 第四部分｜P0-R1-02：三种 Result 交付合同修复

这是本轮新增的最高优先级问题。

## 4.1 当前已确认的冲突

当前：

`recognition-domain/.../RecognitionResultSnapshot.kt`

定义：

```kotlin
enum class RecognitionOutcome {
    FULL_REVEAL,
    ORB_ONLY,
    CLASSIFICATION_FAILED
}
```

当前严格验证：

```text
FULL_REVEAL
    classifier READY
    mask trusted
    contour closed
    PStar valid
    FishPath valid

ORB_ONLY
    classifier READY
    mask NOT trusted
    contour NOT closed
    PStar null
    FishPath null

CLASSIFICATION_FAILED
    classifier NOT READY
    species null
```

这些已有规则必须保留。

问题在于：

`RecognitionRevealSessionStore.completeAttempt()` 当前将所有非 FULL_REVEAL 的成功交付映射到 ORB_ONLY。

这导致：

```text
Classifier READY
Mask TRUSTED
Contour CLOSED
PStar MISSING
Delivery STATIC_RESULT
        ↓
RecognitionOutcome.ORB_ONLY
        ↓
Snapshot.isValid() = false
        ↓
SnapshotCommitter.INVALID
        ↓
Result 无法交付
```

这是真实源码合同冲突，必须修复。

## 4.2 建立明确的交付模式

新增独立交付模式：

```kotlin
enum class RecognitionDeliveryMode {
    FULL_REVEAL,
    ORB_ONLY,
    STATIC_RESULT,
}
```

放在适合的 domain / business contract 模块，避免引入循环依赖。

注意：

`RecognitionRevealEligibility` 已经包含 FULL_REVEAL、TITLE_FADE_ONLY、PHOTO_ONLY、STATIC_RESULT。

它是原有视觉资格合同，不能简单用它替代新的业务交付模式。

两者必须保持各自职责。

## 4.3 扩展 RecognitionOutcome

建议增加：

```kotlin
enum class RecognitionOutcome {
    FULL_REVEAL,
    ORB_ONLY,
    STATIC_RESULT,
    CLASSIFICATION_FAILED,
}
```

严格要求：

**不能放宽现有 FULL_REVEAL 和 ORB_ONLY 的有效性规则。**

新增加的 STATIC_RESULT 必须满足：

1. Classifier 已经真实 READY。
2. Top1 SpeciesResult 有效。
3. RecognitionSession 有效。
4. Attempt Identity 有效。
5. PhotoIdentity 有效。
6. ModelBundleIdentity 有效。
7. Detector Result 有效。
8. Classifier Result 有效。
9. MaskOutcome 反映实际 Mask 状态。
10. ContourOutcome 反映实际 Contour 状态。
11. PStar 如果存在，必须有效。
12. FishPath 如果存在，必须有效并绑定当前 PhotoIdentity。
13. 不要求 Mask 一定可信。
14. 不要求 Contour 一定闭合。
15. 不要求 FishPath 一定存在。
16. 不允许伪造缺失的 PStar 或 FishPath。

重点：

**STATIC_RESULT 可以保留真实成功的 Mask、Contour 数据，不得为了通过 Snapshot 校验而把真实 TRUSTED Mask 改成 UNTRUSTED。**

## 4.4 Snapshot Schema 与 Hash

当前：

`CURRENT_SCHEMA_VERSION = 1`

由于增加了新的 RecognitionOutcome，必须：

- 更新 Snapshot Schema。
- 更新 Canonical Content Hash。
- 更新 Snapshot Committer 测试。
- 更新序列化与 Evidence 相关测试。
- 验证 Commit Once 的幂等行为。

如存在旧版本持久化读取路径，必须保持旧 Schema 的读取兼容或提供显式迁移。

如果不存在持久化读取路径，应在审计报告中明确说明，不得无依据地增加迁移系统。

## 4.5 RecognitionRevealSessionStore 修复

重点修改：

```kotlin
RecognitionRevealSessionStore.completeAttempt()
RecognitionRevealSessionStore.createAndCommitSnapshot()
```

禁止：

```kotlin
if (eligibility == FULL_REVEAL) {
    FULL_REVEAL
} else {
    ORB_ONLY
}
```

改为显式映射：

```text
FULL_REVEAL
    → RecognitionOutcome.FULL_REVEAL

ORB_ONLY
    → RecognitionOutcome.ORB_ONLY

STATIC_RESULT
    → RecognitionOutcome.STATIC_RESULT

CLASSIFICATION_FAILED
    → RecognitionOutcome.CLASSIFICATION_FAILED
```

每一种结果都必须经过对应的 Snapshot 校验。

如果提交失败：

- 记录具体字段和拒绝原因。
- 保留真实 Model / Mask / Geometry 状态。
- 不伪造成功。
- 不允许直接忽略 Snapshot Commit 失败。

## 4.6 强制 Snapshot 测试

至少覆盖：

| 用例 | 预期 |
|---|---|
| FULL_REVEAL + Trusted Mask + Closed Contour + PStar + Path | PASS |
| ORB_ONLY + Untrusted Mask + 无 Path | PASS |
| ORB_ONLY + Trusted Mask | REJECT |
| STATIC_RESULT + Trusted Mask + Closed Contour + 无 Path | PASS |
| STATIC_RESULT + Untrusted Mask | PASS |
| STATIC_RESULT + Classifier READY + Mask PENDING | PASS |
| STATIC_RESULT + Classifier FAILED | REJECT |
| STATIC_RESULT + PhotoIdentity 无效 | REJECT |
| STATIC_RESULT + 伪造 FishPath | REJECT |
| 同一 Snapshot 重复提交 | IDEMPOTENT |
| 同一 Attempt 不同 Snapshot 内容 | CONFLICT |
| 旧 Attempt Snapshot | STALE_ATTEMPT |

以上测试必须使用真实 `RecognitionSnapshotCommitter`。

---

# 第五部分｜P0-R1-03：三种交付模式的完整业务决策

## 5.1 产品业务规则冻结

最终只有三种有效交付：

### A. FULL_REVEAL

条件：

```text
Classifier READY
AND
High Confidence
AND
Current Photo Identity
AND
Trusted Mask
AND
Closed Contour
AND
Valid PStar
AND
Valid FishPath
AND
Controller / SessionStore Path Binding Accepted
```

交付：

```text
真实鱼体轮廓
    ↓
Contour A/B/C
    ↓
1000ms Fish Gold Stability
    ↓
Orb Return
    ↓
Glyph
    ↓
中文鱼种揭晓
    ↓
Result
```

不得降低任何原有信任条件。

### B. ORB_ONLY

条件：

```text
Classifier READY
AND
Current Photo Identity
AND
Mask Untrusted / Failed
AND
Valid OrbOnlyReturnPath
```

交付：

```text
AI Orb
    ↓
真实 OrbOnlyReturnPath
    ↓
中文鱼种揭晓
    ↓
Result
```

不得伪造鱼体轮廓。

注意：现有 `RecognitionOutcome.ORB_ONLY` 对 Untrusted Mask 的约束继续有效。

### C. STATIC_RESULT

条件：

```text
Classifier READY
AND
Current Photo Identity
AND
No Valid Full Reveal
AND
No Valid Orb Only Delivery
OR
Explicit STATIC_RESULT Decision
```

交付：

```text
真实照片
    ↓
真实 Classifier Top1
    ↓
中文鱼种名称
    ↓
Result
```

不要求：

- FishPath。
- OrbOnlyReturnPath。
- Glyph Path。
- Render Receipt。
- 13.1–13.5 动画交接。

不能伪造视觉过程已经完成。

## 5.2 三种模式决策表

| 真实模型状态 | 真实几何状态 | 路径状态 | 交付 |
|---|---|---|---|
| Classifier HIGH | Mask TRUSTED / Contour CLOSED | FishPath READY | FULL_REVEAL |
| Classifier HIGH | Mask FAILED / UNTRUSTED | OrbOnly Path READY | ORB_ONLY |
| Classifier LOW | 任意真实状态 | 任意 | STATIC_RESULT |
| Classifier MEDIUM | 任意真实状态 | 任意 | STATIC_RESULT |
| Classifier HIGH | Mask TRUSTED / Contour CLOSED | PStar TERMINAL UNAVAILABLE | STATIC_RESULT |
| Classifier HIGH | Mask UNTRUSTED | OrbOnly Path TIMEOUT | STATIC_RESULT |
| Classifier READY | SlimSAM 仍 PENDING | 尚未满足视觉路径 | 按分支 Deadline 处理 |
| Classifier FAILED | 任意 | 任意 | CLASSIFICATION_FAILED |
| Attempt CANCELLED | 任意 | 任意 | CANCELLED，不允许交付旧结果 |

Classifier 的现有置信度规则保持不变：

```text
Top1 < 0.45
    → RESULT_LOW

Top1 >= 0.45
AND
Top1 - Top2 < 0.12
    → RESULT_MEDIUM

其他
    → RESULT_HIGH
```

不修改 15 类分类模型和分类阈值。

## 5.3 低置信度立即交付

如果 Classifier 已经 READY，且业务结果为 RESULT_LOW / RESULT_MEDIUM：

- 不等待完整 Mask。
- 不等待 FishPath。
- 不等待 OrbOnlyReturnPath。
- 不等待 Glyph。
- 直接选择 STATIC_RESULT。
- 不允许因为 SlimSAM 尚未结束而无限阻塞 Result。

如果 Native 模型任务仍在运行：

- 只允许通过现有安全生命周期机制取消或隔离。
- 不得在 Native Run 尚未返回时释放其仍在使用的资源。
- 迟到的 Mask 回调不能修改已经冻结的 ResultSnapshot。
- 迟到事件必须记录并拒绝。

---

# 第六部分｜P0-R1-04：P* Deadline 与自动恢复闭环

这是本轮第二个最高优先级问题。

## 6.1 现有 Deadline 必须保留

当前 Gate Policy 已经定义：

| Gate | Deadline | Retry |
|---|---:|---:|
| MASK_CONTOUR_PSTAR | 2000ms | 0 |
| ORB_ONLY_RETURN_PATH | 1500ms | 1 |
| MODEL ATTEMPT | 60000ms | 共享原始 Attempt Deadline |

同时：

- 非模型 Gate 累计阻塞预算：10000ms。
- Gate Deadline 使用原始 Monotonic Clock。
- 不得因为重试而重置 Gate 的原始 Deadline。
- 不得因为 Compose 重组而重新计时。

本轮禁止修改这些冻结数值。

## 6.2 修复 P* Deadline 触发缺口

当前存在：

```text
Classifier READY
    ↓
WAITING_SLIMSAM
    ↓
首次 Result Dispatch
    ↓
WAITING_SLIMSAM，不启动 P* Deadline
    ↓
SlimSAM READY
    ↓
WAITING_PSTAR_PATH
    ↓
retryReadyRecognitionHandoff()
    ↓
不可导航
    ↓
return false
```

缺少统一 Deadline 触发。

必须修改为：

```text
任意业务事件更新 SessionStore
        ↓
RecognitionFullFlowOrchestrator
        ↓
Reconcile Reveal Decision
        ↓
发现 WAITING_PSTAR_PATH
        ↓
确保 MASK_CONTOUR_PSTAR Gate 已启动
        ↓
读取原始 Gate Deadline
        ↓
监听真实 Path / Geometry 回调
```

无论 Classifier 和 SlimSAM 谁先完成，都必须走同一个调度入口。

## 6.3 P* Gate 超时处理

当：

```text
MASK_CONTOUR_PSTAR = EXPIRED
```

并且身份仍然是当前 Attempt：

必须执行：

1. 验证 Gate ID。
2. 验证 Attempt ID。
3. 验证 PhotoIdentity。
4. 验证 Gate 的原始 Deadline。
5. 标记 PStar 路径不可用。
6. 记录真实失败原因。
7. 重新计算 Reveal Decision。
8. 进入 STATIC_RESULT 交付。

推荐新增：

```kotlin
markPStarTerminalUnavailable(
    key,
    gateFailureReceipt,
    reason,
    nowUptimeMs,
)
```

该方法必须要求真实 Gate 终态证据。

现有：

```kotlin
expirePendingPathBinding()
```

仍然保留 60 秒 Attempt Deadline 保护，不允许将其改成无条件提前终止方法。

P* Gate 超时与 60 秒模型 Attempt 超时是两个不同的合同。

## 6.4 ORB_ONLY_RETURN_PATH 超时处理

当：

```text
ORB_ONLY_RETURN_PATH = EXPIRED
```

并且当前分支确实选择 ORB_ONLY：

必须：

```text
ORB_ONLY_RETURN_PATH FAILED
        ↓
Orchestrator 收到 Gate Terminal
        ↓
验证当前 Attempt
        ↓
DeliveryMode = STATIC_RESULT
        ↓
重新执行 Result Handoff
```

不能因为 Gate 类别为 OPTIONAL 就完全不处理失败。

同时：

- 未选择 ORB_ONLY 的 Attempt 不受此失败影响。
- FULL_REVEAL 不得被未选中的 OrbOnly Gate 失败阻断。
- 不允许伪造 OrbOnlyReturnPath。
- 不允许重复启动 Optional Gate。

## 6.5 统一 Deadline Supervisor

Orchestrator 必须统一处理：

- Gate Deadline。
- Attempt Deadline。
- PStar 终态。
- OrbOnly 路径终态。
- 迟到回调。
- 重复回调。
- 新 Attempt 替换旧 Attempt。

要求：

1. 一个 Attempt 的同一个 Gate 只允许一个有效调度实例。
2. 使用原始 Attempt Identity。
3. 使用现有 Monotonic Clock。
4. 使用原始 Gate Start Time。
5. 重复事件不重置 Deadline。
6. 重新组合不重置 Deadline。
7. 不允许创建无限 Coroutine Retry。
8. 不允许每 250ms 无限轮询。
9. 超时处理必须幂等。
10. 超时后的迟到成功事件必须拒绝。

优先复用：

`RecognitionGateDeadlineTracker.nextDeadlineUptimeMs()`

不得另建第二套 Gate Deadline Tracker。

---

# 第七部分｜P0-R1-05：Result 双端原子事务

完整继承 V1.2 第四部分。

必须建立：

`RecognitionResultHandoffCommitCoordinator`

优先位置：

```text
recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/
  RecognitionResultHandoffCommitCoordinator.kt
```

## 7.1 两端提交顺序

```text
RESULT EVENT
    ↓
Controller PREPARE
    ↓
SessionStore PREPARE
    ↓
Revision / Identity / Sequence 双端复核
    ↓
Controller COMMIT
    ↓
SessionStore COMMIT
    ↓
双端最终状态核验
    ↓
COMMIT RECEIPT
    ↓
PUBLISH ACCEPTED
```

## 7.2 失败补偿

```text
Controller COMMIT
    ↓
SessionStore COMMIT FAILED
    ↓
Controller COMPENSATE
    ↓
SessionStore ABORT
    ↓
恢复双端原始状态
    ↓
TRANSACTION_REJECTED
```

必须保留 V1.2 的完整补偿范围：

- Accepted Events。
- Event Sequence。
- Completed Substages。
- Event Timestamp。
- Glyph Readiness。
- Result Stable。
- Stage Closure。
- Gate Receipt。
- Navigation Trace。
- Scene Owner。
- Result Playback Status。

## 7.3 事务终态

```text
COMMITTED
ABORTED
COMPENSATED
REJECTED
TRANSACTION_IN_DOUBT
```

`TRANSACTION_IN_DOUBT`：

- 阻止后续 Result Event。
- 不允许伪造成功。
- 不允许 Scene Owner 继续转移。
- 必须输出事务诊断。
- 必须保留原始 FIRST_FAILURE。

## 7.4 Scene Owner Transfer

复用现有：

- RecognitionSceneOwnerTransferReceipt。
- transferResultSceneOwnership。
- abortResultSceneOwnershipTransfer。
- transferSceneOwner。
- abortSceneOwnerTransfer。

必须纳入统一 Orchestrator。

不得在 `YujianApp` 中再保留绕过事务协调器的独立双端提交入口。

---

# 第八部分｜P0-R1-06：完整生产业务集成测试

必须新增：

```text
RecognitionFullFlowOrchestrationIntegrationTest.kt
RecognitionResultHandoffTransactionTest.kt
RecognitionDeliveryModeIntegrationTest.kt
RecognitionDeadlineRecoveryIntegrationTest.kt
RecognitionOrchestratorRecreationTest.kt
```

按实际模块依赖允许调整目录，但不得删除测试职责。

## 8.1 FULL_REVEAL 正向流程

必须经过真实生产：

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
GLYPH_PATH
        ↓
GLYPH_RENDER
        ↓
NAME_STABLE
        ↓
RESULT_HANDOFF
        ↓
SCENE_OWNER_TRANSFER
        ↓
RESULT_INFO_ARRIVAL
        ↓
RESULT_SCENE_STABLE
```

必须使用：

- 真实生产 Orchestrator。
- 真实 Scene Controller。
- 真实 Gate Tracker。
- 真实 SessionStore。
- 真实 Snapshot Committer。
- 真实 Result Consumer。
- 真实 Result Transaction Coordinator。
- 真实 Result Runtime Contract。

只允许在 Model Native I/O 和物理 Frame Presentation 边界注入确定性适配器。

所有测试数据标记：

`TEST_FIXTURE`

## 8.2 三种正向交付测试

必须独立验证：

| 测试 | 输入 | 最终交付 |
|---|---|---|
| P01 | HIGH + Trusted Mask + Valid FishPath | FULL_REVEAL |
| P02 | HIGH + Untrusted Mask + Valid OrbOnlyPath | ORB_ONLY |
| P03 | LOW / MEDIUM | STATIC_RESULT |

额外验证：

- Trusted Mask + PStar Timeout → STATIC_RESULT。
- Untrusted Mask + OrbOnlyPath Timeout → STATIC_RESULT。
- STATIC_RESULT 不生成虚假 Stage Receipt。
- STATIC_RESULT 不伪造 13.1–13.5 完成。
- 三种结果均可进入 Result 页面。
- 三种结果均使用相同业务 Snapshot 身份合同。
- 三种结果均能正常编辑和保存鱼获记录。

## 8.3 原 V1.2 N01–N12 必须全部保留

| 编号 | 负向测试 |
|---|---|
| N01 | ORB_ANCHOR 时间竞态 |
| N02 | Mask 终态误判 |
| N03 | Decoder 超时 |
| N04 | FishPath Prepare 失败 |
| N05 | FishPath Commit 失败 |
| N06 | Contour Receipt 缺失 |
| N07 | 1000ms 稳定中断 |
| N08 | Glyph 生成失败 |
| N09 | Orb Return 路径不匹配 |
| N10 | Result Geometry 缺失 |
| N11 | Handoff ACK 缺失 |
| N12 | 旧 Attempt 迟到事件 |

12 项全部通过：

```text
RecognitionFullFlowOrchestrator
        ↓
Production RecognitionResultHandoffConsumer
        ↓
RecognitionResultHandoffCommitCoordinator
        ↓
Real Controller + Real SessionStore
```

禁止建立 Test Consumer。

## 8.4 新增 R1 专项测试

必须新增以下独立场景：

| 编号 | 测试内容 | 通过标准 |
|---|---|---|
| D01 | LOW + Trusted Mask + Closed Contour + 无 Path | STATIC_RESULT Snapshot 合法 |
| D02 | LOW + Mask PENDING | 不等待 SlimSAM，立即交付静态结果 |
| D03 | Trusted Mask + PStar Gate Timeout | 自动降级 STATIC_RESULT |
| D04 | ORB_ONLY + Return Path Timeout | 自动降级 STATIC_RESULT |
| D05 | Untrusted Mask + 有效 OrbOnly Path | ORB_ONLY 成功 |
| D06 | OrbOnly Path 在 Deadline 内返回 | 正确提交 ORB_ONLY |
| D07 | Classifier 先完成、SlimSAM 后完成 | 自动进入 PStar Deadline |
| D08 | SlimSAM 先完成、Classifier 后完成 | 自动进入相同 PStar Deadline |
| D09 | 重复回调、Compose 重组 | Deadline 只启动一次 |
| D10 | PStar Gate 超时 | 终态只提交一次 |
| D11 | 静态结果完成后迟到 Path 回调 | 拒绝迟到事件 |
| D12 | Attempt 60 秒到期 | 不重置 Deadline，不影响新 Attempt |

另外必须验证：

- Classifier FAILED 不允许变成 STATIC_RESULT。
- STATIC_RESULT 不允许生成虚假视觉 Receipt。
- Snapshot Commit Once。
- STATIC_RESULT 保存真实 MaskOutcome。
- 同一 Attempt 不允许重复生成不同结果 Snapshot。

## 8.5 Result 事务专项测试

全部继承 V1.2：

- Controller Prepare 失败。
- Store Prepare 失败。
- Controller Commit 失败。
- Store Commit 失败。
- 第二端失败后的 Compensation。
- Compensation 重复执行。
- Compensation 失败。
- Transaction In Doubt。
- Revision 变化。
- Sequence 冲突。
- 相同事件幂等。
- Scene Owner Transfer 失败。

## 8.6 Classifier / Encoder 并行屏障

必须证明：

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

不得以两个 Coroutine 已创建就宣称并行。

必须有真实的执行区间重叠证据。

## 8.7 Decoder 前置条件

Decoder 必须等待：

- 当前 Attempt Embedding。
- 当前 Attempt Prompt。
- 当前 PhotoIdentity。
- 当前模型身份。
- Decoder Session READY。
- 共享 Attempt Deadline 有效。

旧 Attempt 的 Embedding 和 Prompt 必须拒绝。

## 8.8 Activity Recreation

新增生命周期测试：

1. Photo Selected 后 Recreation。
2. Detector 完成后 Recreation。
3. Classifier 完成后 Recreation。
4. SlimSAM 执行期间 Recreation。
5. FishPath 完成后 Recreation。
6. Result Handoff 前 Recreation。
7. Result 页面显示后 Recreation。

当前 SessionStore 使用 ViewModel，而 Scene Controller 等对象有 Compose `remember` 生命周期风险。

必须保证：

- SessionStore 与 Controller Identity 一致。
- Gate Tracker 与 Attempt 一致。
- Orchestrator 不重复初始化。
- 不重复启动 Model Attempt。
- 不重复提交 Result。
- 不丢失已完成结果。

优先选择稳定的 ViewModel 作用域或明确的不可变状态恢复机制。

不能建立第二份状态 Owner。

---

# 第九部分｜日志与根因证据

必须继续继承 V1.2 原有事务日志。

新增以下事件：

```text
DELIVERY_MODE_SELECTED
DELIVERY_MODE_CHANGED
DELIVERY_MODE_REJECTED

PSTAR_GATE_ARMED
PSTAR_GATE_SATISFIED
PSTAR_GATE_EXPIRED
PSTAR_TERMINAL_UNAVAILABLE

ORB_ONLY_GATE_ARMED
ORB_ONLY_GATE_SATISFIED
ORB_ONLY_GATE_EXPIRED

STATIC_FALLBACK_SELECTED

LATE_PATH_EVENT_REJECTED
LATE_MASK_EVENT_REJECTED

SNAPSHOT_COMMIT_STARTED
SNAPSHOT_COMMIT_ACCEPTED
SNAPSHOT_COMMIT_REJECTED
SNAPSHOT_COMMIT_CONFLICT
```

每条记录至少包含：

```text
sessionId
attemptId
imageId
photoSha256
modelRunId
eventSequence
eventTimestamp
decisionBefore
decisionAfter
deliveryMode
maskStatus
maskSha256
contourStatus
pStarState
fishPathId
orbOnlyPathId
gateId
gateStartTime
gateDeadline
gateTerminalStatus
snapshotId
snapshotHash
transactionId
rejectionReason
```

要求：

- FIRST_FAILURE 不得被覆盖。
- 迟到事件必须记录。
- Deadline 必须记录原始开始时间。
- 降级必须记录具体原因。
- STATIC_RESULT 必须记录真实 Mask 状态。
- 不允许只记录 `NAVIGATION_FAILED` 而没有上游根因。

Evidence 必须区分：

- TEST_FIXTURE。
- PRODUCTION_LOGIC。
- DEVICE_RUNTIME。

测试 Fixture 不得伪装成真机推理证据。

生成：

```text
logic-flow-trace.json
result-transaction-ledger.json
delivery-mode-ledger.json
deadline-recovery-ledger.json
negative-test-results.json
```

---

# 第十部分｜Attempt、时间和视觉合同保护

以下参数全部冻结：

## 10.1 13 Stage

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

13.1–13.5 保持原 Result 子阶段。

## 10.2 三时钟

继续区分：

- ModelClock。
- SceneClock。
- MotionClock。

SceneClock 唯一起点：

`PHOTO_FIRST_FRAME_PRESENTED`

Model Attempt 上限：

`60,000ms`

## 10.3 五轮 Attempt 隔离

必须继承 V1.2 五轮逻辑测试：

- A 成功。
- B 换图。
- C Mask 失败。
- D 超时。
- E 再次成功。

验证：

- 无旧 Mask 污染。
- 无旧 Embedding 污染。
- 无旧 Path 污染。
- 无旧 ResultSnapshot 污染。
- 无旧 Deadline 污染。
- 无旧 Event 污染。
- 新 Attempt 可以正常交付。

---

# 第十一部分｜全模块基础测试与 APK 交付

## 11.1 测试要求

V1.2 历史基线为 682 项 JVM 测试。

本轮必须先从当前 Main 重新统计实际测试数量，再执行所有模块。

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

执行：

```bash
./gradlew :app:lintDebug
```

执行：

```bash
./gradlew :app:assembleDebug
```

必须保留：

- 原有全部测试。
- 新增所有 R1 测试。
- 独立 JUnit XML。
- 每项测试的具体名称和结果。

禁止 Skip、Ignore 或降低断言。

## 11.2 APK 交付

必须在最终 Main 产品 Commit 后构建：

```bash
SOURCE_SHA="$FINAL_SOURCE_SHA" \
BUILD_SHA="$FINAL_SOURCE_SHA" \
./gradlew :app:assembleDebug \
  --console=plain \
  --stacktrace \
  --no-daemon \
  --max-workers=1
```

生成：

```text
YuJian_P0_V1_2_R1_Debug_<SHA8>.apk

YuJian_P0_V1_2_R1_Delivery_<SHA8>.zip

APK_BUILD_INFO.txt
MODEL_ASSET_MANIFEST.json
SHA256SUMS.txt
UNIT_TEST_REPORT.md
```

APK 必须核验：

- Source SHA。
- Package Name。
- VersionCode / VersionName。
- Debug 签名。
- 文件大小。
- APK SHA256。
- Detector 模型 SHA。
- Classifier 模型 SHA。
- SlimSAM 模型 SHA。
- Tensor Contract。
- 资源完整性。

Delivery ZIP 必须包含：

- Debug APK。
- 完整 SHA256。
- 模型核验报告。
- 生产编排报告。
- Result 合同审计。
- Result 事务测试报告。
- 三种交付模式测试报告。
- P* Deadline 恢复测试报告。
- N01–N12 测试报告。
- R1 D01–D12 测试报告。
- 全模块 JVM 回归。
- Main Commit 信息。

重新解压 ZIP 并验证内部 APK 与独立 APK 完全一致。

必须提供可以直接获取的 APK。

不得用旧 Release APK 代替本轮产物。

---

# 第十二部分｜Main 提交与治理

继续单 Main 线开发：

```text
main
```

禁止：

- 创建新产品分支。
- 创建新的产品 PR。
- Force Push。
- Rebase。
- 覆盖远端历史。
- 修改历史 PR #346。
- 修改 V1.1 / V1.2 历史合同。
- 未经 N009 授权发布新的 GitHub Release。

提交顺序：

```text
Main Admission
        ↓
R1 Source Lock
        ↓
生产 Orchestrator
        ↓
Snapshot 合同修复
        ↓
Deadline 自动恢复
        ↓
三种交付模式
        ↓
Result 双端事务
        ↓
正向集成测试
        ↓
N01–N12
        ↓
R1 D01–D12
        ↓
五轮 Attempt / 并行 / Decoder / Recreation
        ↓
全模块 JVM
        ↓
Lint
        ↓
Debug APK
        ↓
SHA256
        ↓
Main Commit
        ↓
远端 SHA 核验
        ↓
Exact-HEAD CI
        ↓
交付
```

必须使用普通快进推送。

如果 Hosted CI 失败：

- 明确失败类型。
- 保留日志。
- 不得伪报 PASS。
- 继续完成本地允许执行的测试和 APK 构建。
- 不得因为 API36 环境不可用而停止本轮。

---

# 第十三部分｜最终验收标准

必须全部满足：

| 编号 | 验收项目 | 通过标准 |
|---|---|---|
| R1-01 | Source Lock | 最新 Main 生产源码核验完成 |
| R1-02 | Control Plane | Admission PASS |
| R1-03 | Orchestrator | 生产入口统一接入 |
| R1-04 | 状态所有权 | 不存在重复 Owner |
| R1-05 | Snapshot | STATIC_RESULT 合法提交 |
| R1-06 | FULL_REVEAL | 原有严格合同保留 |
| R1-07 | ORB_ONLY | 原有严格合同保留 |
| R1-08 | PStar Deadline | 自动触发和终态闭环 |
| R1-09 | OrbOnly Deadline | 失败自动降级 |
| R1-10 | STATIC Fallback | 不依赖可选视觉路径 |
| R1-11 | Result 双端事务 | Prepare / Commit / Compensation 完成 |
| R1-12 | Scene Owner | 双端事务完成 |
| R1-13 | 正向完整流程 | FULL_REVEAL 完整通过 |
| R1-14 | 三种交付模式 | FULL / ORB / STATIC 全部通过 |
| R1-15 | N01–N12 | 12/12 通过 |
| R1-16 | D01–D12 | 12/12 通过 |
| R1-17 | Classifier / Encoder | 并行屏障通过 |
| R1-18 | Decoder | 前置条件通过 |
| R1-19 | Attempt | 五轮隔离通过 |
| R1-20 | Recreation | 状态恢复通过 |
| R1-21 | 全模块回归 | 无回归、无跳过 |
| R1-22 | Lint / Build | PASS |
| R1-23 | Debug APK | 构建通过 |
| R1-24 | APK SHA256 | 与最终源码绑定 |
| R1-25 | Delivery ZIP | 完整性验证通过 |
| R1-26 | Main | 最终 SHA 远端一致 |

只有全部通过，才能报告：

`CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

如果 APK 成功，但核心集成测试没有通过：

`PARTIAL_APK_CANDIDATE`

如果核心生产业务无法闭环：

`BLOCKED`

不得将 JVM 测试通过报告为：

- DEVICE_MODEL_INFERENCE_PASS。
- DEVICE_MASK_PASS。
- DEVICE_FULL_FLOW_PASS。
- DEVICE_RESULT_13_5_PASS。
- GPU_VISUAL_PASS。

---

# 第十四部分｜最终交付报告

创建：

```text
harness/reports/
  YUJIAN_26KF_PRODUCTION_ORCHESTRATION_RESULT_TRANSACTION_P0_V1_2_R1/
```

必须生成：

```text
WORK_FINAL_REPORT.md

SOURCE_LOCK.json
SOURCE_LOCK_AND_CALL_CHAIN_AUDIT.md

P0_V1_2_R1_PRODUCTION_ARCHITECTURE.md
CROSS_LAYER_CALL_GRAPH.md

RESULT_SNAPSHOT_CONTRACT_AUDIT.md
DELIVERY_MODE_DECISION_MATRIX.md
DEADLINE_RECOVERY_AUDIT.md

RESULT_TRANSACTION_AUDIT.md
RESULT_TRANSACTION_COMPENSATION_TEST_REPORT.md

FULL_FLOW_LOGIC_TEST_REPORT.md
DELIVERY_MODE_TEST_REPORT.md
NEGATIVE_TEST_MATRIX_12.md
R1_DEADLINE_TEST_MATRIX_12.md

ATTEMPT_ISOLATION_REPORT.md
LIFECYCLE_RECREATION_REPORT.md

UNIT_TEST_REPORT.md
APK_BUILD_INFO.txt
MODEL_ASSET_MANIFEST.json
SHA256SUMS.txt

logic-flow-trace.json
result-transaction-ledger.json
delivery-mode-ledger.json
deadline-recovery-ledger.json
negative-test-results.json
```

最终报告必须分别说明：

1. 原 V1.2 哪些工作已经继承。
2. 本轮修改了哪些生产代码。
3. 新增了哪些业务合同。
4. 三种交付模式分别如何运行。
5. P* Deadline 如何启动、到期、降级和恢复。
6. Result 双端事务如何补偿。
7. 正向和负向测试实际结果。
8. 全模块回归实际结果。
9. APK 下载地址及 SHA256。
10. 未验证的设备和 Native 项目。

---

# 第十五部分｜Codex 执行要求

必须连续执行，不得停留在方案分析。

按顺序：

**Phase 0：** Main Admission、Work State 迁移、Source Lock。

**Phase 1：** 读取 V1.2 合同，重新审计生产调用链。

**Phase 2：** 建立并接入 RecognitionFullFlowOrchestrator。

**Phase 3：** 修复 RecognitionResultSnapshot / STATIC_RESULT 合同。

**Phase 4：** 建立三种 DeliveryMode 决策和降级机制。

**Phase 5：** 完成 PStar / OrbOnly Deadline 自动恢复。

**Phase 6：** 完成 Result 双端事务和补偿。

**Phase 7：** 完成 FULL_REVEAL、ORB_ONLY、STATIC_RESULT 三条正向业务测试。

**Phase 8：** 完成 V1.2 N01–N12 和 R1 D01–D12。

**Phase 9：** 完成并行、Decoder、五轮 Attempt、Recreation 测试。

**Phase 10：** 全模块 JVM、Lint、Debug APK、Delivery ZIP。

**Phase 11：** Main 提交、远端 SHA 核验、Exact-HEAD CI。

**Phase 12：** 输出最终报告并交付 APK。

每个阶段必须实际完成，不允许用报告代替生产代码。

发现问题：

1. 记录 FIRST_FAILURE。
2. 定位 Producer / Consumer / Owner。
3. 复现问题。
4. 找到根因。
5. 修改最小必要代码。
6. 运行定向测试。
7. 运行相关回归。
8. 更新 Work State。
9. 继续后续阶段。

不允许因为局部失败就重新设计整套架构。

不允许因为 APK 构建成功就跳过集成测试。

不允许因为测试通过就宣称真机成功。

---

# 最终执行目标

**把已经开发出来的三个模型、真实鱼体 Mask、Contour、FishPath、AI Orb、Glyph 和 Result，真正连接成一条可以稳定交付的识鱼业务链。**

本轮结束时，用户应当可以拿到 APK，在真实手机上验证：

1. 正常高置信度识别：完整鱼体绘制与 AI Orb 鱼种揭晓。
2. 低置信度识别：直接显示真实鱼种候选和确认结果。
3. Mask 或 FishPath 失败：优先尝试 OrbOnly，无法完成时自动进入静态结果。
4. 任何可选视觉路径失败，都不能让已经成功的 Classifier 结果永久卡住。
5. 最终 Result 能正常展示、编辑和保存鱼获记录。

**以业务结果可交付、异常可恢复、日志可定位、APK 可真机验证为最终完成标准。**
---

## Execution baseline addendum — 2026-12-01

The original task text's “currently known Main HEAD” is a historical value and was revalidated before R1 admission. V1.2 is complete with product source commit `400c614f62adf562e40693371732cf51faab8340` (parent `ea7a88b3aadcee360c9e5d00d07595a63b73230a`) and a state-only Main checkpoint `ca978be3fa0db7a6a5779c5e7f1871a80a8f80f8`. The product-to-checkpoint diff contains only `PROJECT_MASTER_STATE.yaml` and `WORK_EXECUTION_STATE.json`. Android CI Run `46604067888` and Control Plane Admission Run `46604067944` both passed against the exact remote Main SHA `ca978be3fa0db7a6a5779c5e7f1871a80a8f80f8`. R1 is an incremental continuation from this admitted Main line, with `400c614f62adf562e40693371732cf51faab8340` retained as the V1.2 product code parent. No product branch is created. No new GitHub Release is authorized by this addendum; N009 remains controlling.
