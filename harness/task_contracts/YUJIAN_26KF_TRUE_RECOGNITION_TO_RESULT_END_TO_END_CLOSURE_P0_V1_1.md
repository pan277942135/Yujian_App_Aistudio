# Work P0 V1.1｜26KF 真实识别 × Mask × FishPath × 鱼体绘制 × Orb 揭晓 × Result 全链路系统级一次性闭环整改

**Task ID:** `YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_END_TO_END_CLOSURE_P0_V1_1`

**Repository:** `pan277942135/Yujian_App`

**Target Branch:** `main`（唯一开发线）

**已知 Main 基线：** `385ffea33b77cbb40946d76cf3277da695b20ce4`

**V2.4 R1 产品代码修复提交：** `44bfec941a08003fa005b45457c442172a08112f`

**历史 PR：** #346，只读参考，不再作为本轮开发目标。

**本轮交付状态目标：** `CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

---

# 第一部分｜任务目标与不可改变的执行原则

## 1.1 唯一目标

完成 Yujian_App 当前真实识鱼流程的生产代码闭环。

必须从用户拍摄或选择照片开始，使用真实模型推理、真实 Mask、真实 FishPath、真实鱼体轮廓绘制、真实 Orb-to-Glyph 和真实 ResultSnapshot，最终进入完整的 Result 页面。

完整业务链：

`PHOTO → DETECTOR → CLASSIFIER + SLIMSAM → MASK → CONTOUR → PSTAR → FISHPATH → FISH DRAW → GOLD → ORB RETURN → ORB DISSOLVE → GLYPH → NAME STABLE → PHOTO SETTLE → RESULT HANDOFF → RESULT STABLE`

必须保证所有环节消费的是同一个 RecognitionAttempt 的真实数据。

本轮不允许：

- 只修复当前卡死页面。
- 只修改 Gate 超时。
- 只增加日志但不修复生产逻辑。
- 使用固定 BBox 或固定鱼体轮廓。
- 使用固定中文鱼名。
- 用普通 Text 淡入冒充 Glyph Path。
- 使用假 FishPath 或默认 Orb Return Path。
- 用计时器强制进入下一 Stage。
- 以 ResultScreen 已经 Composed 作为 Result 成功。
- 删除现有功能或重新建立平行 Runtime。

**目标不是让页面看起来能够继续，而是让真实业务数据和真实生产事件能够完整通过整条链路。**

## 1.2 已冻结的研发职责

| 责任方 | 工作 |
|---|---|
| ChatGPT | 架构审视、根因分析、技术方案和执行合同 |
| Codex | 代码修改、基础测试、编译、提交 Main、生成 APK、导出报告 |
| 用户 | HUAWEI CMS-AL20 / Android 16 真机测试、视频和 Evidence ZIP |
| ChatGPT | 审查真机日志、视频、ZIP，确定下一轮根因和整改 |

## 1.3 本轮明确不做

- 不运行 API36 Emulator。
- 不进行真机测试。
- 不进行 PixelCopy 视觉验收。
- 不进行视频视觉对比。
- 不进行 GPU 画面验收。
- 不进行五轮设备稳定性测试。
- 不重新拆分 26KF 视觉资源。
- 不重新设计 AI Orb。
- 不修改冻结模型参数、权重、SHA、Tensor Schema、识别阈值。
- 不调整模型线程数、Arena、并发策略或内存限制来掩盖问题。
- 不新建 Demo 工程。
- 不新建开发分支。
- 不强制推送、不覆盖远端历史。

本轮严格执行：

**代码审查 → 根因确认 → 生产代码整改 → 单元与逻辑集成测试 → Debug APK → Main 提交 → APK 交付。**

---

# 第二部分｜SOURCE LOCK：已有成果必须完整复用

## 2.1 基线与提交核验

开始执行：

1. `git fetch origin`
2. 核验 `origin/main` 当前 SHA。
3. 核验工作区是否干净。
4. 核验 `44bfec941a08003fa005b45457c442172a08112f` 是否已经包含在当前 Main 历史中。
5. 核验 `385ffea33b77cbb40946d76cf3277da695b20ce4` 与当前 Main 的关系。
6. 如果远端 Main 已前进，以最新远端 Main 为实际基线，先做差异审计。
7. 保留所有用户已有修改，禁止使用破坏性 Git 命令清理工作区。

如果 Main 与已知基线不同，不允许直接覆盖或退回旧版本。

## 2.2 必须读取的控制合同

从 `AGENTS.md` 开始，读取其指定的全部 Control Plane、Admission、Feature Matrix、Task State Machine、Unified Contract、State Update Protocol 和开发验收规范。

重点：

- `WORK_EXECUTION_STATE.json`
- `harness/CODEX_PROGRESSIVE_DEVELOPMENT_ACCEPTANCE_STANDARD_V1.md`
- 当前有效的 Feature Matrix
- 当前有效的 Phase Task State Machine
- 当前有效的 Unified Contract Registry

先完成 Main Control Plane Admission。

注意：旧状态中的历史 `base_sha`、`exact_head` 不得直接复制到新任务。必须重新核验。

## 2.3 六份冻结合同：直接复用，不重新设计

必须逐份读取并遵守以下合同：

1. [Recognition Runtime Contract V1](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/docs/contracts/yujian-ai-v2/02_RECOGNITION_RUNTIME_CONTRACT_V1.md)
2. [Recognition Result Snapshot Contract V1](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/docs/contracts/yujian-ai-v2/03_RECOGNITION_RESULT_SNAPSHOT_CONTRACT_V1.md)
3. [Reveal Timeline Contract V1](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/docs/contracts/yujian-ai-v2/04_REVEAL_TIMELINE_CONTRACT_V1.md)
4. [Orb-to-Glyph Rendering Contract V1](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/docs/contracts/yujian-ai-v2/05_ORB_TO_GLYPH_RENDERING_CONTRACT_V1.md)
5. [Result Handoff Contract V1](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/docs/contracts/yujian-ai-v2/06_RESULT_HANDOFF_CONTRACT_V1.md)
6. [Runtime Evidence Contract V1](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/docs/contracts/yujian-ai-v2/07_RUNTIME_EVIDENCE_CONTRACT_V1.md)

上述六份合同是唯一业务规范来源。

不允许 Codex 自行创造第二套 Stage、Gate、Snapshot、Glyph 或 Result 体系。

## 2.4 V2.4 R1 已完成成果必须保护

参考：

- [F01–F12 根因矩阵](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/harness/reports/YUJIAN_26KF_SYSTEM_LEVEL_RECOVERY_V2_4_R1/26KF_FAILURE_ROOT_CAUSE_MATRIX.md)
- [Stage Gate 审计](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/harness/reports/YUJIAN_26KF_SYSTEM_LEVEL_RECOVERY_V2_4_R1/STAGE_GATE_SYSTEM_AUDIT.md)
- [Recognition Orchestration 审计](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/harness/reports/YUJIAN_26KF_SYSTEM_LEVEL_RECOVERY_V2_4_R1/RECOGNITION_ORCHESTRATION_AUDIT.md)
- [Result Handoff 审计](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/harness/reports/YUJIAN_26KF_SYSTEM_LEVEL_RECOVERY_V2_4_R1/RESULT_HANDOFF_AUDIT.md)
- [P0 Repair Changelog](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/harness/reports/YUJIAN_26KF_SYSTEM_LEVEL_RECOVERY_V2_4_R1/P0_REPAIR_CHANGELOG.md)
- [Regression Test Report](https://github.com/pan277942135/Yujian_App/blob/385ffea33b77cbb40946d76cf3277da695b20ce4/harness/reports/YUJIAN_26KF_SYSTEM_LEVEL_RECOVERY_V2_4_R1/REGRESSION_TEST_REPORT.md)

以下代码修复不得回退：

| 已完成整改 | 必须保护的行为 |
|---|---|
| Result Dispatcher | 不再无界等待首帧 |
| Result Dispatch Gate | 每个 Scene/Result 只交接一次 |
| P* Deadline | 从 WAITING_PSTAR_PATH 决策时开始调度 |
| Attempt Deadline | 继续使用共享 60,000ms |
| SlimSAM Poison Recovery | 保留生产 awaitReady 恢复入口和安全隔离 |
| TFLite Lifecycle | 保留串行运行、Native 返回及 Session 关闭确认 |
| Session Close | 必须同时满足 Session 已关闭、没有活动 Native Run |
| Model Identity | 保持真实模型 SHA 和 Schema 校验 |

已有 JVM 回归基线：

- recognition-domain：8/8
- recognition-runtime：101/101
- application-core：120/120
- waterlight-renderer：64/64
- recognition-ui：238/238
- recognition-result-ui：20/20
- app：126/126

**合计 677/677。**

这只是已有历史基线。本轮必须重新执行，不得把历史 PASS 复制成新一轮 PASS。

---

# 第三部分｜最新真机失败现场与根因分级

## 3.1 原始证据必须保留

本轮参考的最新失败现场：

- Source SHA：`385ffea33b77cbb40946d76cf3277da695b20ce4`
- 视频：`3d57fad03845a81326634c6ad7461501.mp4`
- 视频 SHA256：`d187d454d4988a6a32121d7295f2eedb90fdebbf5c79f91506aadcffbe80b5f1`
- Evidence ZIP：`YuJian_Recognition_Evidence_244979f583ba.zip`
- ZIP SHA256：`b50ad3024f2ba65a522275425cb4b0511b9132db2f03a72846e8495cb44b9fd8`
- 设备：HUAWEI CMS-AL20 / Android 16

不得覆盖原始视频和 ZIP。

必须核对 ZIP 中的 APK 身份。如果其 APK SHA 与 `7d86786cb403d8ece02f834871ffd297c297021395f518d8a6f4b6158bfb5eb6` 不一致，必须分别记录，不得混合证据。

## 3.2 P0-A｜ORB_ANCHOR 时间戳竞态：最新运行已确认

历史事件：

| 项目 | Uptime |
|---|---:|
| ORB_ANCHOR 测量 | 34,570,387ms |
| ORB_WAKE Gate 启动 | 34,570,420ms |
| Receipt 时间 | 34,570,416ms |
| Receipt 拒绝 | 34,570,421ms |

根因：

真实测量早于 Gate 启动，Receipt 又使用早于 Gate Start 的时间，导致真实布局测量被拒绝。

必须修复：

1. 区分真实测量时间与接受时间。
2. 统一单调时钟。
3. 允许真实测量结果提前缓存。
4. Gate Arm 后重新校验身份、几何版本和有效性。
5. Gate Arm 后生成新的真实接受回执。
6. Receipt 的 `acceptedAtMonotonicMs` 必须不早于 `gateStartedAtMonotonicMs`。
7. 保留原始 `measuredAtMonotonicMs`，不得篡改历史测量时间。
8. 禁止使用旧 `lastNowMs` 伪造当前事件时间。

禁止通过放宽 Gate 时间校验来修复。

## 3.3 P0-B｜Mask 终态误判：最新源码机制已确认

当前已定位到：

`RecognitionSceneAnimationController.currentSceneStage()`

存在由：

`subjectTerminal && !slimSamTerminal`

推断 Mask 失败并触发：

`onMaskTerminal(false, contourValid=false, contourClosed=false, ...)`

的生产逻辑。

问题：

- Classifier 终态不等于 SlimSAM 终态。
- READY 和 FAILED 都属于模型终态。
- 阶段查询不能拥有模型终态提交权。
- 通过 Controller `lastNowMs` 生成的 Receipt 可能是过期时间戳。

必须：

1. 删除由 `currentSceneStage()` 推断 Mask 终态的副作用。
2. 阶段查询改成纯查询。
3. SlimSAM 的终态只能由真实推理回调或正式 Attempt Deadline 提交。
4. 每个 Mask Attempt 只允许一次有效终态提交。
5. 重复回调幂等。
6. 旧 Attempt 回调拒绝。
7. READY_TRUSTED、READY_UNTRUSTED、FAILED、TIMED_OUT、CANCELLED 严格区分。

最新运行中 Mask 实际曾经 READY/TRUSTED，质量 GOOD，轮廓闭合，77 点，Fallback NONE。不得再让分类器完成事件覆盖 Mask 成功结果。

## 3.4 P0-C｜FishPath 未生产：上游阻断，不得误判

最新运行中：

- PStar 已生成。
- PStar：`(0.49865568, 0.8957229)`。
- `FISH_PATH_BINDING_STATE=NOT_APPLICABLE`。
- `PATH_BIND_ACCEPTED` 缺失。

但当时 ORB_WAKE Gate 已失败，Controller 已进入 FAILED。

因此：

本次没有执行 FishPath 生产，不能认定 SessionStore 是根因。

必须在修复上游 Gate 后，真实触发 FishPath Producer，并验证双端 Prepare、Commit 和 Receipt。

---

# 第四部分｜F01–F12 全量根因整改矩阵

本轮必须逐项关闭，不能只修复最新出现的两个问题。

| 编号 | 历史问题 | 当前证据状态 | 本轮要求 |
|---|---|---|---|
| F01 | 识别页面停留 | 部分机制已修复 | 保护无界等待修复，验证正式交接 |
| F02 | 鱼体绘制停止 | ROOT_CAUSE_UNKNOWN | 完整审查 Geometry、Stage、Renderer 异步所有权 |
| F03 | Encoder 内存/超时 | 部分修复，根因未知 | 保留 Poison Recovery；不修改内存参数，保留诊断 |
| F04 | Decoder 未执行 | 历史顺序部分确认 | 校验 Encoder→Decoder 真实依赖和终态传递 |
| F05 | Mask 不推进 | ROOT_CAUSE_UNKNOWN | 真实 Decoder 输出、Mask Terminal、质量和身份 |
| F06 | FishPath 不绑定 | ROOT_CAUSE_UNKNOWN | Controller/Store 双端事务 |
| F07 | Stage10 阻断 | 历史父 Gate 顺序已有修复 | 回归 PHOTO_FIRST_FRAME → PROCESSING_GEOMETRY → Stage |
| F08 | Orb Return 不完整 | ROOT_CAUSE_UNKNOWN | 原始 Return Path 身份和实际渲染回执 |
| F09 | Glyph 不揭晓 | ROOT_CAUSE_UNKNOWN | 真实中文名称、Glyph Path、绘制和稳定回执 |
| F10 | Result 不出现 | 部分机制已修复 | 完整 13.1–13.5 |
| F11 | 下一次 Attempt 污染 | 部分生命周期修复 | 五轮逻辑级隔离测试 |
| F12 | Evidence 导出失败 | ROOT_CAUSE_UNKNOWN | 完整导出、校验、失败注入 |

每一项必须记录：

- 历史症状。
- 当前源码机制。
- 已有修复。
- 当前缺陷。
- 本轮修改文件。
- 修改前后行为。
- 对应测试。
- 实际测试结果。
- 剩余未知项。

**不得把 ROOT_CAUSE_UNKNOWN 直接改成 ROOT_CAUSE_CONFIRMED。**

如果本轮通过代码和测试消除了某个风险，只能标记 `SOURCE_CODE_VERIFIED` 或 `LOGIC_TEST_VERIFIED`；没有设备复现，不得标记 `DEVICE_REPRODUCED`。

---

# 第五部分｜第一阶段强制交付：跨层调用链和故障依赖图

这是本轮正式修改代码前的强制工作。

Codex 必须检查当前 Main 的真实生产源码，而不是只依据报告或合同猜测实现。

重点入口：

- `app/src/main/java/com/yujian/ai/YujianApp.kt`
- `recognition-runtime/src/main/java/com/yujian/ai/ui/waterlight/core/RecognitionSceneAnimationController.kt`
- `recognition-runtime/src/main/java/com/yujian/ai/ui/waterlight/core/RecognitionGateDeadlineTracker.kt`
- `recognition-runtime/src/main/java/com/yujian/ai/ui/waterlight/core/RecognitionSceneFrame.kt`
- `recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognizingScreen.kt`
- `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/RecognitionFishFocus.kt`
- `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/RecognitionRevealSessionStore.kt`
- `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/RecognitionResultRuntime.kt`

其他生产模块根据实际调用关系继续追踪。

必须生成：

`harness/reports/YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_P0_V1_1/P0_CROSS_LAYER_CALL_GRAPH.md`

`harness/reports/YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_P0_V1_1/P0_GATE_DEPENDENCY_GRAPH.mmd`

`harness/reports/YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_P0_V1_1/P0_EVENT_IDENTITY_MATRIX.csv`

每个节点必须明确：

| 维度 | 必须回答 |
|---|---|
| Producer | 谁真正产生数据或事件 |
| Consumer | 谁真正接收和消费 |
| Owner | 谁拥有该状态 |
| Identity | 绑定哪些 Session/Attempt/Photo/Mask/Geometry |
| Gate | 哪个 Gate 等待 |
| Receipt | 什么真实事件可以接受 |
| Deadline | 谁负责超时 |
| Failure | 失败传播到哪里 |
| Recovery | 如何恢复 |
| Evidence | 如何证明成功或失败 |

必须检查：

1. 是否存在循环依赖。
2. 是否存在等待不存在的 Producer。
3. 是否存在事件已经发生但 Consumer 未订阅。
4. 是否存在 Gate 已完成但 Stage 未推进。
5. 是否存在 Stage 已推进但下游数据未准备。
6. 是否存在 Compose 重组重复触发。
7. 是否存在异步回调乱序。
8. 是否存在旧 Attempt 事件污染。
9. 是否存在多个状态所有者相互覆盖。
10. 是否存在无界等待。
11. 是否存在只有 UI 状态变化、没有业务 Receipt。
12. 是否存在失败后无法导出 Evidence。

**完成图谱后必须继续本轮代码整改，不得只交架构审计报告就停止。**

---

# 第六部分｜统一业务身份、时间与状态机

## 6.1 唯一 RecognitionAttempt

复用现有数据合同，不新建重复 Snapshot。

同一 Attempt 必须绑定：

- recognitionSessionId
- attemptId
- photoId
- sourceBytesSha256
- canonicalPixelSha256
- modelBundleIdentity
- maskId / maskSha256 / maskVersion
- contourId / contourHash
- geometryVersion
- fishPathId / pathVersion
- snapshotId
- handoffId

每个异步回调写入前验证身份。

旧 Attempt 迟到回调只记录并丢弃，不允许修改新 Attempt。

Photo 文件 SHA 与规范化像素 SHA 必须分开。

## 6.2 三时钟严格分离

| 时钟 | 职责 |
|---|---|
| ModelClock | Detector、Classifier、Encoder、Decoder 的真实推理时间 |
| SceneClock | 13 Stage 的统一主动视觉时间 |
| MotionClock | Orb、水光、Resident、Task Energy 的连续运动时间 |

SceneClock 唯一起点：

`PHOTO_FIRST_FRAME_PRESENTED`

冻结预算：

- 主动视觉总时长 6000ms。
- 模型等待总上限 60,000ms。

必要 Gate WAITING 期间可以暂停 SceneClock 主动预算，但必须记录独立等待时长。

MotionClock 不得因为模型等待或 Stage 暂停而随意重置。

任何 Renderer 不得自己启动独立 Timer 取代统一时间源。

## 6.3 Gate 统一状态

每个 Gate：

`PENDING → ARMED → SATISFIED`

失败分支：

`FAILED / TIMED_OUT / CANCELLED`

每个 Receipt 至少区分：

- measuredAtMonotonicMs
- acceptedAtMonotonicMs
- gateStartedAtMonotonicMs
- eventSequence
- sessionId
- attemptId
- producerId
- consumerId

禁止使用陈旧的 Controller 时间生成新 Receipt。

`currentSceneStage()`、Stage 查询和 UI 重组不得产生业务副作用。

---

# 第七部分｜13 Stage × 26KF 冻结执行合同

严格复用 `26KF_RUNTIME_TRACE_MATRIX_V2.json`。

不增加、不删除、不重编号。

## 7.1 13 Stage 唯一顺序

| Stage | 名称 | 主动预算 | 对应 KF |
|---|---|---:|---|
| 01 | PHOTO_STABLE | 0ms | KF02 |
| 02 | ORB_WAKE | 350ms | KF03 |
| 03 | ORB_RELEASE | 600ms | KF04–05 |
| 04 | PERIMETER_ARRIVAL | 125ms | KF06–07 |
| 05 | PATH_TO_FISH | 125ms | KF08–09 |
| 06 | CONTOUR_A | 450ms | KF10 |
| 07 | CONTOUR_B | 450ms | KF11 |
| 08 | CONTOUR_C | 450ms | KF12 |
| 09 | FISH_GOLD_PEAK | 1000ms | KF13 |
| 10 | ORB_RETURN | 350ms | KF14 |
| 11 | ORB_TO_NAME | 850ms | KF15–17 |
| 12 | GLYPH_REVEAL | 800ms | KF18–19 |
| 13 | RESIDUE_SETTLE / RESULT_HANDOFF | 450ms | KF20–24 |
| | **总计** | **6000ms** | |

KF00、KF01 是前置入口。

KF25 是真实保存操作。

13.1–13.5 是 Stage13 子阶段，不是新增顶层 Stage。

## 7.2 26KF 事件矩阵

| KF | 必须发生的真实事件 |
|---|---|
| KF00 | HOME_IDENTIFY_TAP |
| KF01 | CAMERA_CAPTURE_SUCCESS |
| KF02 | PHOTO_FIRST_FRAME_PRESENTED |
| KF03 | ORB_WAKE_RENDER |
| KF04 | ORB_RELEASE + 五条 Resident ACTIVE |
| KF05 | RELEASE accepted |
| KF06 | ARRIVAL accepted |
| KF07 | PERIMETER_BRANCH accepted |
| KF08 | FISH_PATH 注册及进入可信 Mask 的真实路径 |
| KF09 | PSTAR_RESOLUTION + PATH_BIND_ACCEPTED |
| KF10 | CONTOUR_A_RENDER_COMPLETE |
| KF11 | CONTOUR_B_RENDER_COMPLETE |
| KF12 | CONTOUR_C_RENDER_COMPLETE |
| KF13 | GOLD_RENDER_COMPLETE + 鱼体稳定 |
| KF14 | RETURN accepted + RETURN_PATH_RENDER |
| KF15 | TASK_ENERGY_MERGED |
| KF16 | ORB_CORE_STRETCH |
| KF17 | ORB_DISSOLVE_RECEIPT |
| KF18 | GLYPH_PATH_READY |
| KF19 | GLYPH_DRAW_RECEIPT |
| KF20 | NAME_STABLE |
| KF21 | PHOTO_SETTLE |
| KF22 | RESULT_SCENE_HANDOFF |
| KF23 | RESULT_INFO_ARRIVAL |
| KF24 | RESULT_SCENE_STABLE |
| KF25 | 用户触发 SAVE_ENTRY_TAP / SAVE_RESULT_ACCEPTED |

KF08 与 KF09 必须按照冻结矩阵中的 Producer/Consumer 和实际数据依赖执行。不要因为事件名称存在重叠，就提前提交 FishPathSnapshot。

Stage05 结束前必须完成 Controller 和 SessionStore 对同一 FishPath 身份的接受，并冻结 FishPathSnapshot。

每个 KF 都必须有明确状态：

`CAPTURED / CAPTURE_FAILED / NOT_REACHED / NOT_APPLICABLE`

不得用空白、默认成功或虚构回执填充。

---

# 第八部分｜P0 生产代码整改任务

## P0-01｜ORB_ANCHOR 与 Gate 时间竞态

重点审查：

`RecognitionSceneAnimationController`

`RecognitionGateDeadlineTracker`

`YujianApp`

`RecognitionSceneFrame`

必须实现：

- 测量和接受时间分离。
- 早到的真实几何可以缓存。
- Gate Arm 后重新验证。
- 接受时间必须合法。
- 身份和 Geometry Version 必须一致。
- Receipt 只能由真实 Producer 产生。
- 同一 Gate 只能接受一次。

新增测试：

- 测量早于 Gate Start。
- Receipt 晚于 Gate Start。
- 旧测量与新 Geometry Version 不匹配。
- 重复 Receipt。
- 时间倒退。
- 新 Attempt 收到旧 Anchor。

## P0-02｜Mask 终态和阶段副作用

删除：

- 通过 Classifier terminal 推断 Mask FAILED。
- 通过阶段查询触发 Mask Terminal。
- 使用 `lastNowMs` 产生过期 Receipt。

统一 Mask 终态：

`PENDING / RUNNING / READY_TRUSTED / READY_UNTRUSTED / FAILED / TIMED_OUT / CANCELLED`

必须由真实 SlimSAM 回调和正式 Deadline 决定。

每次 Attempt 只提交一次 Mask Terminal。

## P0-03｜真实模型执行和并行关系

必须严格遵守 Runtime Contract：

`Detector → Classifier + Vision Encoder 并行 → Mask Decoder`

Detector 是后续分支的前置条件。

Detector 有效后：

- TFLite Classifier 启动。
- SlimSAM Vision Encoder 启动。
- 两者并行执行。

Mask Decoder 等待：

- 当前 Photo 对应的有效 Encoder Embedding。
- 当前 Attempt 的有效 Prompt/Box/Point。
- 当前 Decoder Session READY。

禁止把 Decoder 错误地与 Encoder 并列为独立起点。

必须保留：

- 真实模型 SHA。
- Tensor 名称。
- Tensor 类型。
- Tensor Shape。
- Preprocess Version。
- Model Identity。
- Inference ID。
- Native Session ID。
- 开始和结束时间。
- 错误及取消状态。

分类和分割互不覆盖终态。

60 秒为同一 Attempt 的必要模型依赖总上限，不能通过串行重置 Deadline 无限延长。

**不修改模型权重、输入尺寸、阈值、线程、Arena 和内存策略。**

## P0-04｜Mask、Contour 和 Geometry

真实数据链：

`Decoder Output → Mask Validation → Trusted Mask → Contour Geometry`

验证：

1. Mask SHA。
2. Photo Identity。
3. Model Identity。
4. Prompt Identity。
5. Mask Version。
6. Geometry Version。
7. Coordinate Space。
8. Mask Dimensions。
9. Contour Point Count。
10. Contour Closed。
11. Area/Quality。
12. Original Mask 与后处理 Mask 对应关系。

Contour 必须从可信 Mask 真实生成。

不允许用 BBox 或固定路径补齐。

## P0-05｜FishPath 双端绑定

这是重点整改模块。

必须复用：

- `WaterLightPathLedger`
- `RecognitionRevealPathGeometry`
- `recognitionMaskContactPointSource`
- `RecognitionRevealSessionStore`
- `fishPathSnapshotCallback`
- `prepareFishPathSnapshot`
- `commitFishPathBinding`

实际函数和接口以当前 Main 源码为准。

业务依赖：

1. 真实 Mask READY_TRUSTED。
2. 真实 Photo Transform。
3. 真实 Task Path 注册。
4. 真实 PStar 解析。
5. 真实 FishPath 身份匹配。
6. Controller Prepare。
7. SessionStore Prepare。
8. 两端 Commit。
9. PATH_BIND_ACCEPTED。
10. RecognitionFishPathSnapshot 冻结。

必须验证：

- Path ID。
- PStar。
- Mask SHA。
- Photo Identity。
- Geometry Version。
- Coordinate Space。
- Return Path ID。
- Return Path Segments。
- Snapshot Version。

双端提交必须具备原子性或等价的补偿机制。

任何一端失败，不允许部分成功。

禁止新建独立 FishPath Runtime。

禁止在 Stage10 重新计算 Stage05 已冻结的路径。

## P0-06｜真实鱼体绘制

重点：

`RecognitionFishFocus`

`RecognizingScreen`

绘制数据必须来自：

- 当前 Attempt 的 Trusted Mask。
- 当前 Contour Geometry。
- 当前 FishPathSnapshot。
- 当前 Geometry Transform。

必须解决：

- 坐标空间不一致。
- 图片缩放与裁剪。
- 视口偏移。
- Mask Buffer 生命周期。
- Bitmap 回收。
- Renderer 异步回执。
- Compose 重组。
- 旧 Attempt 绘制污染。
- Draw Receipt 丢失。
- Stage Gate 不接受回执。

Contour A/B/C 按顺序实际绘制：

- A：累计 1/3。
- B：累计 2/3。
- C：闭合完成。

Receipt 必须绑定当前 Attempt、Mask SHA、Geometry Version、FishPath Snapshot Version 和实际 Render Sequence。

只有真实绘制完成，才能接受对应 Gate。

Draw Submission、Compose 重组、Progress=1.0 均不等于真实绘制完成。

## P0-07｜鱼体稳定 1 秒与中文揭晓

**严格保留鱼体绘制完成并稳定 1 秒后揭晓中文名称。**

不得新增第 14 个 Stage，也不得在 6000ms 之外额外增加固定视觉阶段。

使用冻结的 Stage09 `FISH_GOLD_PEAK = 1000ms` 作为鱼体稳定窗口：

- Stage06–08 完成真实 A/B/C 绘制。
- C 的闭合 Render Receipt 被接受。
- 进入 Stage09。
- Gold 峰值绘制与几何稳定条件在该 1000ms 窗口内完成。
- 整个稳定窗口内，Mask、Contour、FishPath、Attempt 和 Geometry Identity 不得改变。
- 任何几何或身份变化都必须重置稳定条件。
- 不满足完整 1000ms，不允许进入 Stage10。
- 必须保留稳定开始时间、结束时间和对应 Receipt。

中文名称必须来自：

`真实 Classifier Top1 → speciesKey → 官方中文标签映射`

禁止固定写入鱼名。

## P0-08｜Orb Return 和 Orb-to-Glyph

### Orb Return

FULL_REVEAL 必须使用 Stage05 冻结的原始 FishPathSnapshot。

严格保持：

- returnPathId。
- PStar。
- Mask SHA/version。
- Geometry Version。
- 三段 Return Path。
- Path Identity。

禁止生成默认路径替代原路径。

只有真实 RETURN Event 和 Return Render Receipt 都完成，才允许进入 Orb 解体。

### Orb-to-Glyph

必须复用现有 Orb Renderer 和 Glyph 机制。

执行：

`ORB_ACTIVE → ORB_RETURN_RECEIVED → CORE_STRETCH → HORIZONTAL_STRETCH → LAYER_DECONSTRUCTION → ENERGY_TRANSFER → GLYPH_EMERGENCE → GLYPH_AGGREGATION → NAME_STABLE`

必须保留五条 Resident：

`G01 / G02 / A01 / A02 / C01`

Resident 与 Task Energy 分离。

GlyphPath 必须来自真实字体轮廓。

必须记录：

- fontIdentity/hash。
- typographyTokenVersion。
- speciesKey/name。
- glyphPathId。
- pathHash。
- characterCount。
- geometryVersion。
- coordinateSpace。

粒子 Source 来自真实 Orb/Resident 几何。

粒子 Target 来自真实 Glyph Path 轮廓。

不允许普通 Text 淡入代替真实 Glyph。

## P0-09｜Result Handoff 13.1–13.5

严格按照：

`NAME_STABLE → PHOTO_SETTLE → RESULT_SCENE_HANDOFF → RESULT_INFO_ARRIVAL → RESULT_SCENE_STABLE`

执行。

必须复用：

- `RecognitionResultSnapshot`
- `RecognitionResultRuntime`
- `RecognitionResultHandoff`
- `RecognitionResultHandoffConsumer`
- `ResultGeometryReceipt`
- `PhotoSettleReceipt`
- `HandoffEnvelope`
- `ResultHandoffAck`

实际类和接口以当前 Main 为准。

### 13.1 NAME_STABLE

消费真实 NameStableReceipt。

### 13.2 PHOTO_SETTLE

同一 PhotoIdentity 从 Processing Source Geometry 连续归位到 Result Hero Target Geometry。

### 13.3 RESULT_SCENE_HANDOFF

Result Host 校验身份，生成真实 ACK。

ACK 成功后才允许原子转移 Scene Owner。

### 13.4 RESULT_INFO_ARRIVAL

真实 Result 信息必须经过实际绘制和可见性确认。

### 13.5 RESULT_SCENE_STABLE

必须满足前四个阶段全部接受，布局几何有效，照片、Glyph、结果信息和页面稳定。

只有 13.5 完成才能：

`resultSceneStable=true`

`Playback=COMPLETED`

禁止使用 Navigation Requested、Screen Composed、Host Mounted 代替 ACK。

## P0-10｜合法降级和失败恢复

严格遵守 Recognition Result Snapshot Contract。

| 结果类型 | 允许条件 |
|---|---|
| FULL_REVEAL | 真实分类 + Trusted Mask + 有效 Contour/PStar/FishPath |
| ORB_ONLY | 真实分类有效，Mask 已终态但不可信 |
| CLASSIFICATION_FAILED | 不生成鱼种 Glyph |
| FAILED/TIMED_OUT/CANCELLED | 不提交伪成功 Snapshot |

注意：

- MASK_PENDING 不是终态。
- 不得提前 ORB_ONLY。
- ORB_ONLY 不得绘制虚假鱼体轮廓。
- ORB_ONLY 不得伪造 FishPath。
- CLASSIFICATION_FAILED 不得显示固定鱼名。
- STATIC_RESULT 等既有合法结果分支必须保留原有决策策略。
- 不允许为了让页面继续而降低 FULL_REVEAL 条件。

所有失败必须可恢复或进入明确终态，不允许无限 Loading。

## P0-11｜Attempt 与 Native 生命周期

必须保护 V2.4 R1 的安全恢复。

重点检查：

- Session。
- Embedding。
- Decoder Prompt。
- Mask Buffer。
- Bitmap。
- Coroutine。
- Executor。
- TFLite Interpreter。
- ONNX Session。
- Native Tensor。
- RecognitionSessionStore。

五轮逻辑级 Attempt 测试：

1. 第一次识别成功。
2. 第二次换图。
3. 第三次 Mask 失败。
4. 第四次超时。
5. 第五次重新识别。

验证：

- 不跨 Attempt 污染。
- 不使用旧 Mask。
- 不使用旧 FishPath。
- 不接收迟到结果。
- 不提前释放 Native 仍在使用的 Buffer。
- Session 关闭必须确认。
- 新 Attempt 的 Snapshot 独立。

TFLite 硬终止仍未验证，不允许把业务取消报告成 Native 已终止。

Encoder Native Memory 根因仍未知，不允许擅自修改 Arena 或模型线程。

## P0-12｜Evidence 导出

Evidence 是只读订阅者，不得推进业务 Stage 或补造 Receipt。

必须保留：

- FIRST_FAILURE。
- lastSuccessfulEvent。
- firstFailedEvent。
- Attempt Identity。
- Model Trace。
- Mask。
- Original Mask。
- Contour。
- PStar。
- FishPath。
- Render Receipts。
- Glyph Path。
- Orb Return。
- ResultSnapshot。
- Handoff ACK。
- 13.1–13.5。
- Failure Classification。

导出 ZIP 必须经过：

`Temporary Files → Manifest → SHA256 → ZIP → CRC → 解压验证 → 内容验证 → Atomic Finalize`

缺失文件标记 `NOT_RUN / UNAVAILABLE / NOT_REACHED`，不允许空文件冒充成功。

压缩和 Hash 不得阻塞主线程。

必须验证失败场景下仍可导出诊断信息。

---

# 第九部分｜完整测试合同

## 9.1 测试总原则

本轮只执行：

- JVM Unit Test。
- 生产代码逻辑集成测试。
- 模型资产与 Tensor Contract 静态验证。
- Gradle 编译。
- Debug APK 构建。
- Evidence Export 测试。

不执行 API36、Instrumentation 设备运行和视觉验收。

## 9.2 P0 专项测试矩阵

| 编号 | 测试 | 通过条件 |
|---|---|---|
| T01 | ORB Anchor 早到测量 | 合法缓存 |
| T02 | Gate Arm 后接受 | 接受时间合法 |
| T03 | 旧 Attempt Receipt | 拒绝 |
| T04 | Classifier 先完成 | 不影响 Mask 终态 |
| T05 | SlimSAM READY | 正确提交 Trusted Mask |
| T06 | Mask FAILED | 只提交一次 |
| T07 | Classifier/Encoder 并行 | 使用同步屏障证明真实并行 |
| T08 | Decoder 前置条件 | 必须等待有效 Embedding 和 Prompt |
| T09 | Mask SHA | 不匹配拒绝 |
| T10 | Contour | 真实 Mask 输入 |
| T11 | PStar | 不允许固定坐标 |
| T12 | FishPath 生产 | 真实 Path Producer |
| T13 | 双端 Prepare | 两端身份一致 |
| T14 | 双端 Commit | 原子或补偿成功 |
| T15 | FishPath 版本不匹配 | 拒绝 |
| T16 | Contour A/B/C | 顺序严格 |
| T17 | Render Receipt | 身份和帧序列有效 |
| T18 | Fish Stability | 完整 1000ms |
| T19 | 稳定期间身份变化 | 重新计时 |
| T20 | 中文名称 | 来自真实 Classifier 标签 |
| T21 | Glyph Path | 真实字体路径 |
| T22 | Orb Return | 原始 Return Path |
| T23 | ResultSnapshot | 不可变、身份完整 |
| T24 | Result 13.1–13.5 | 顺序完整、ACK 有效 |
| T25 | Result 重复交接 | 幂等 |
| T26 | 60 秒 Deadline | 终态明确 |
| T27 | 新旧 Attempt | 完全隔离 |
| T28 | Evidence ZIP | 完整性和 SHA 正确 |

每项必须有明确测试类、测试方法、命令和结果。

## 9.3 完整业务逻辑集成测试

必须新增一项：

`RecognitionFullFlowOrchestrationIntegrationTest`

要求：

- 使用真实生产 Orchestrator、Gate Tracker、Controller、SessionStore、Snapshot 和 Handoff 代码。
- 只在外部模型、真实设备 Frame Presenter 等边界使用确定性测试适配器。
- 测试中产生的模型输出、Mask 和 Render Receipt 必须明确标记 `TEST_FIXTURE`。
- 不得让测试桩绕过生产代码直接修改内部状态。
- 必须通过与生产相同的身份校验和 Receipt Consumer。

测试从：

`PHOTO_FIRST_FRAME_PRESENTED`

一直执行到：

`RESULT_SCENE_STABLE`

必须验证完整事件顺序、唯一 Attempt、Snapshot Hash、FishPath 身份、Result ACK 和最终状态。

至少增加以下负向用例：

1. ORB_ANCHOR 时间竞态。
2. Mask 误判。
3. Decoder 超时。
4. FishPath Prepare 失败。
5. FishPath Commit 失败。
6. Contour Receipt 缺失。
7. 1 秒稳定中断。
8. Glyph 生成失败。
9. Orb Return 路径不匹配。
10. Result Geometry 缺失。
11. Handoff ACK 缺失。
12. 旧 Attempt 迟到事件。

重要：这项测试通过只能证明生产业务编排逻辑闭环，不能宣称真实模型推理或真机渲染通过。

## 9.4 原有 677 项测试保护

重新运行所有适用 JVM 测试。

不得：

- 删除历史测试。
- 降低断言。
- 将失败测试标记为 Skip。
- 使用空实现绕过生产行为。
- 修改模型输出以满足测试。

输出新旧测试差异。

---

# 第十部分｜执行阶段与每阶段完成条件

必须按以下顺序连续执行，不得完成计划后就停止。

| 阶段 | 工作 | 完成标准 |
|---|---|---|
| Phase 0 | Source Lock / Admission | 基线和规范核验完成 |
| Phase 1 | 跨层调用链、故障依赖图 | 生产数据流和 Gate 依赖完整 |
| Phase 2 | ORB_ANCHOR / Mask Gate | P0-A、P0-B 修复 |
| Phase 3 | Model / Mask | 并行和 Mask 终态闭环 |
| Phase 4 | Contour / FishPath | 真实路径与双端 Commit |
| Phase 5 | Fish Render / Stability | A/B/C 和 1000ms |
| Phase 6 | Orb / Glyph | Return、解体、真实名称 |
| Phase 7 | Result Handoff | 13.1–13.5 |
| Phase 8 | Attempt / Recovery / Evidence | 隔离、失败恢复、ZIP |
| Phase 9 | Full Flow Logic Tests | 业务编排正向和负向测试 |
| Phase 10 | 基础回归与 APK | 测试、编译、APK 校验 |
| Phase 11 | Main 提交 | 普通快进并核验 |

每阶段必须记录：

- 修改文件。
- 生产行为变化。
- 测试命令。
- PASS/FAIL。
- 依赖的上游阶段。
- 剩余问题。

如果某个阶段失败，继续定位和修复，不得直接跳过进入下一阶段。

---

# 第十一部分｜Main 提交与 APK 交付

## 11.1 Main 治理

- 单 Main 线开发。
- 不创建新分支。
- 不 Force Push。
- 不覆盖远端历史。
- 不修改无关模块。
- 每次提交记录 Parent SHA。
- 最终从远端重新核验 Main SHA。
- 工作区最终干净。

## 11.2 GitHub Actions 构建

优先使用仓库现有 Android CI Workflow。

必须：

1. 以最终 Main Exact-HEAD 触发构建。
2. 记录 Workflow Run ID。
3. 检查真实 Job 结果。
4. 确认 APK Artifact 来自该 Exact-HEAD。
5. 记录 Artifact 名称、大小、SHA（如果可读取）。
6. 不把被跳过的 API36 测试报告为通过。

如果 GitHub Actions 下载被代理 403 阻断：

- 不要伪称已经下载。
- 使用可用 Codex 工作环境从同一个 Exact-HEAD 构建。
- 记录本地 Gradle 命令、JDK、Gradle、SDK、Source SHA。
- 本地 APK 与 CI APK 必须分别记录，不得混用。

## 11.3 Debug APK 验收

至少执行：

`./gradlew :app:assembleDebug`

根据项目实际任务执行相关模块 Unit Test。

检查：

- APK 文件存在。
- APK 非空。
- Package Name。
- Version。
- APK 签名。
- YOLOX 模型资产。
- TFLite 分类器资产。
- SlimSAM Encoder/Decoder 资产。
- 所有模型 SHA。
- Tensor Schema。
- APK SHA256。

交付文件：

1. `app-debug.apk`
2. `SHA256SUMS.txt`
3. `APK_BUILD_INFO.txt`
4. `MODEL_ASSET_MANIFEST.json`
5. `UNIT_TEST_REPORT.md`
6. `P0_F01_F12_CLOSURE_MATRIX.md`
7. `P0_CROSS_LAYER_CALL_GRAPH.md`
8. `P0_GATE_DEPENDENCY_GRAPH.mmd`
9. `FULL_FLOW_LOGIC_TEST_REPORT.md`
10. `EVIDENCE_EXPORT_TEST_REPORT.md`

APK 必须能明确对应最终 Main SHA。

---

# 第十二部分｜最终验收状态与禁止虚报

必须严格区分以下状态：

| 状态 | 含义 |
|---|---|
| SOURCE_AUDIT_PASS | 源码审查完成 |
| LOGIC_TEST_PASS | 生产逻辑集成测试通过 |
| MODEL_ASSET_PASS | APK 模型资产验证通过 |
| BUILD_PASS | APK 构建成功 |
| APK_READY | APK 完整性和 SHA 校验通过 |
| CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST | 代码整改、基础回归和 APK 交付全部完成 |
| DEVICE_MODEL_INFERENCE_PASS | 真机真实模型推理通过 |
| DEVICE_FULL_FLOW_PASS | 真机全业务流程通过 |
| FULL_FLOW_ACCEPTED | 同一 Exact APK/Model/Attempt 的完整业务与独立运行证据验收通过 |

本轮目标：

`CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

本轮不允许报告：

`DEVICE_FULL_FLOW_PASS`

或：

`FULL_FLOW_ACCEPTED`

除非实际取得符合冻结合同的设备运行证据。

对 F03 Native Memory、TFLite 硬终止、F04 Decoder 真实设备执行、F12 真实设备 Evidence 导出等未验证项，必须明确报告。

不得为了整体 PASS 隐藏任何未验证项。

---

# 第十三部分｜最终执行报告

必须生成：

`harness/reports/YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_P0_V1_1/WORK_FINAL_REPORT.md`

按以下格式：

### 1. 总体结果

`PASS / PARTIAL / BLOCKED`

### 2. Main

- 原始 Main SHA。
- 最终 Main SHA。
- Product Commit。
- Parent SHA。
- 推送结果。
- 工作区状态。

### 3. 历史问题关闭情况

F01–F12 逐项列出：

- 根因状态。
- 生产代码整改。
- 测试证据。
- 剩余风险。

### 4. 跨层架构审计

- 完整生产调用链。
- Gate 依赖图。
- 状态所有者。
- 数据身份。
- 失败传播路径。
- 恢复机制。

### 5. 业务链路

逐项报告：

| 环节 | 生产代码整改 | 测试 | 状态 |
|---|---|---|---|
| Detector | | | |
| Classifier | | | |
| Encoder | | | |
| Decoder | | | |
| Mask | | | |
| Contour | | | |
| PStar | | | |
| FishPath | | | |
| Fish Draw | | | |
| Fish Stability | | | |
| Gold | | | |
| Orb Return | | | |
| Orb Dissolve | | | |
| Glyph | | | |
| NAME_STABLE | | | |
| PHOTO_SETTLE | | | |
| RESULT_HANDOFF | | | |
| RESULT_INFO_ARRIVAL | | | |
| RESULT_SCENE_STABLE | | | |

### 6. 测试

- 历史 677 项回归结果。
- 本轮新增测试。
- 完整业务逻辑集成测试。
- 失败测试。
- 未运行测试。

### 7. APK

- APK 下载链接。
- GitHub Actions Run ID。
- Artifact 名称。
- Source SHA。
- APK SHA256。
- APK 大小。
- Package Name。
- 模型资产校验。
- 签名校验。

### 8. Evidence

- 导出测试。
- ZIP SHA256。
- 文件完整性。
- FIRST_FAILURE 保留。
- 真实设备未执行项目。

### 9. 最终结论

明确回答：

1. 已经修复了哪些生产问题？
2. 哪些跨层业务依赖已经闭环？
3. 哪些只通过逻辑测试？
4. 哪些必须由用户真机验证？
5. 这份 APK 对应哪个精确 Main SHA？
6. 用户真机测试后需要重点观察哪些日志？

---

# 最终执行命令

这不是一轮只做审计的任务，也不是一轮只补测试的任务。

**必须完成生产代码整改、完整逻辑集成测试、基础回归、Main 提交和 Debug APK 交付。**

优先解决已确认的 ORB_ANCHOR 时间戳竞态与 Mask 终态误判，再恢复真实 Mask → FishPath → Fish Draw → Orb → Glyph → Result 的完整业务链。

复用 V2.4 R1 的所有有效代码和测试，不重新造轮子。

不改变 26KF 冻结合同，不改变模型参数，不扩展视觉工作。

如果遇到某个生产环节无法闭环，必须继续追踪真实 Producer、Consumer、状态所有者和 Gate，不允许用默认值、超时跳过或假 Receipt 让流程看起来成功。

**最终交付一个经过完整基础回归、能够供用户真机测试的 Main 最新 Debug APK，并附带完整根因整改报告、测试报告和 SHA256。**