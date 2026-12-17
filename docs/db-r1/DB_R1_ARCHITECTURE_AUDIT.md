# DB_R1 生产识鱼全链路架构审计报告

- 专项：《DB｜渔见 AI 生产识鱼全链路重构与高保真闭环 V1.0》第一阶段只读审计
- 审计时间：2026-12-17（UTC+8）
- 审计人：DB（本地静态审计 + 本机环境核验；未修改任何生产代码）
- 仓库：https://github.com/pan277942135/Yujian_App_Aistudio
- 审计基线 Commit：`fc74eeeff2a796e16512ca4a41b0c3f7039c5af9`
- Git Tree：`30df3d103ce085cc8f62b058b8a187ab45a3d651`
- 原分支：`codex/yujian-orb-v21-final`（远端 HEAD 即基线，未前进）
- 包名 / versionCode / versionName：`com.yujian.ai.uiv2` / `6` / `2.3.3-orb-wake-v1.1-20261103`
- 证据目录：`DB_R1_BASELINE_EVIDENCE/`（git-identity.txt、device.txt）

> 证据分级约定：
> **[FIELD]** 用户提供的华为 CMS-AL20 真机实测/录屏/日志结论，本轮尚未在模拟器复现；
> **[STATIC]** 本轮在 `fc74eee` 源码中直接读到的代码事实（带文件:行）；
> **[HYPOTHESIS]** 基于静态事实与字段证据的根因假设，必须经运行时实验确认，不得当作已证实根因；
> **[RUNTIME-PENDING]** 需 Round01+ 模拟器/真机埋点验证的事项。

---

## 0. 身份与工作树核验结论

| 核验项 | 结论 |
|---|---|
| 远端 orb 分支 | `ls-remote` = `fc74eee… refs/heads/codex/yujian-orb-v21-final`，与交接 SHA 完全一致，**分支未前进** |
| 远端 Main | `d6c7a79e… refs/heads/main`；`d6c7a79` 是 `fc74eee` 的祖先（`merge-base` = main HEAD），即 orb 分支包含 Main 全部提交，Main 无 orb 缺失提交 |
| 本地工作树 | 审计 checkout 前位于 KF00 分支，有 1 个未提交测试修复；已在 KF00 本地提交 `dfc0daca` 保存。**该提交 push 为 non-fast-forward**：KF00 远端已被推进到 `52a0ab29`（疑似 CI/其他会话），R1 不对其 rebase/force，保留现场 |
| R1 工作树 | 当前 detached HEAD = `fc74eee`，`git status` 干净；R1 开发分支将在第二阶段设计完成后按合同创建 |
| 交接 APK `53bebad6…` | 本机 `app/build/outputs`、`D:\DB\Evidence`、Downloads 未发现该 SHA 的 APK；现存 APK 为 2026-12-17 KF00 构建（`F23CCFDB…`，298,809,908 B）。**基线 APK 物证缺失**，需从该 commit 的 CI artifact 重新获取或由 clean HEAD 重建；不能用 KF00 APK 冒充 R1 基线 |
| 模拟器 | `emulator-5554` 在线，API 36，1280×2832；当前安装包 versionCode/versionName 与基线相同但 lastUpdate=KF00 安装时间，**包元数据无法区分 APK，必须以 SHA256 为准**；当前为无窗口软件渲染会话（KF00 排障遗留），R1 需重新核验 GPU 渲染器并显式标记 SwiftShader/软件渲染 |
| AVD | `kf00_r3_api36_365dp`、`kf00_r3_api36_365dp_b`、`LOCAL02_API36_GoogleAPIs_x86_64`；D 盘剩余 47.4 GB |

---

## 1. 总体判断（先于逐项细节）

该代码库**不是“缺少状态机/缺少回执”的空白工程**。相反，`fc74eee` 已存在大量上一轮 Goal 的治理结构：

- 统一能量事件信封 `EnergyEvent`（session/attempt/image/photo/geometry/eventSequence/eventId 幂等键、Mask 路径身份）。
- 27 个 Gate 的截止时间策略表 `RecognitionGateDeadlinePolicyV1`（依赖图、重试分类、SOFT/HARD/EVIDENCE 分类、`degradeOnTimeout`）。
- 13 个视觉阶段枚举 + 阶段事件只能由 Controller 发出的约束（`RecognitionSceneFrame.kt:8-26,394-408`）。
- Result 双 Owner 原子提交器 `RecognitionResultHandoffConsumer`（Controller + SessionStore 同步双提交、失败回滚）。
- Orb 首帧回执 `WaterWorldProductionOrb.onFirstFramePresented`（AtomicBoolean、Surface 身份校验）。
- Glyph 运行时 Mask 工厂、LRU 预热缓存、可视化资源 Manifest、Transition Controller/Renderer/Evidence Exporter 等 24 个源文件。
- 26KF 策略映射（KF10–KF24）与 1847 行 EvidenceRecorder、ZIP 导出器。

因此 R1 的主要工作量**不是从零搭建，而是消除“多套完成定义”之间的结构性裂缝**。静态审计定位到三条主裂缝：

1. **时间/降级推进 vs 真实回执**：几乎所有视觉 Gate 都是 `SOFT_VISUAL + degradeOnTimeout=true + counts=false`。超时会以 `DEGRADED_SATISFY` 让场景继续推进（`RecognitionGateDeadlinePolicy.kt:131-243`），但“降级满足”与“真实渲染成功”在阶段推进侧没有被强制分流到独立的、带宿主清理的降级终态。华为日志中连续 `*_TIMEOUT` 后仍走到 Result 导航，与该策略结构一致 **[STATIC+FIELD 互相印证；运行时推进路径待 R1 埋点确认]**。
2. **Result 数据导航与视觉所有权是两条路径**：业务直达合同 `RecognitionDirectResultDeliveryContract.isSnapshotReady` 只校验数据身份、物种与 `transactionStatus ∈ {RESULT_ATTACHED, HANDOFF_COMPLETED}`，**不要求** `SCENE_OWNER_TRANSFERRED`、`RESIDUE_SETTLE_RENDER`、`resultSceneStable` 或 Glyph 名称稳定（`RecognitionResultRuntime.kt:180-206`）；表单可交互性甚至为 `directResultReady || !legacyHandoffMotionActive || legacyResultSceneStable`（同文件:232-236）。这与华为录屏“ORB_RETURN 阶段 Result 表单/缩小照片/普通文字提前出现、Orb 残留遮挡”在代码结构上吻合 **[STATIC 调用条件已确认；线上 transactionStatus 由谁提前置位需沿 SessionStore 状态机继续追踪，RUNTIME-PENDING]**。
3. **关键固定资产仍在运行时按鱼种实时生产**：Glyph 文字 Mask 由 `OrbGlyphTextMaskFactory` 在设备上 `Bitmap.createBitmap + Canvas.drawText + 裁剪 + SDF/采样`（`OrbGlyphTextMaskFactory.kt:141-218,392-411`），预热缓存是进程内 LRU（默认 15 个鱼种，`OrbGlyphGlyphMaskPrewarmCache.kt:31`、测试 `:175`），并非构建期产物；82 项执行资源另有 Manifest 与“82/82 capture progress”证据要求（`OrbGlyphEvidenceExporter.kt:583-587`）。华为 1.6s 开始预热、16.8s 才 82/82、进入 ORB_TO_NAME 仅 38/82，说明预热触发时机、吞吐或与模型/GPU 的资源竞争存在问题 **[FIELD]；具体是哪 82 项、耗时分布在解码/绘制/SDF/上传哪一段，RUNTIME-PENDING，禁止仅凭 GC 日志猜测**。

另有一个**六秒目标的算术约束**：13 阶段枚举的 `minimumVisibleMs` 之和恰为 **6000ms**（见 `RecognitionSceneFrame.kt:9-21`），而 Photo→FishPath 真机约 3295ms **[FIELD]**。若动画在 FishPath 之后才串行起播，E2E 不可能 ≤6s。六秒达成的必要条件是：Orb 唤醒/释放/抵达/寻鱼等不依赖 Mask 的段落与模型推理**并行重叠**，Mask 就绪后只串行轮廓→金光→回归→凝字的必要尾部，并对最小时长做总预算约束（而非逐阶段固定时长相加）。这是目标架构必须解决的排程问题，不是单纯提速。

---

## 2. 模块清单与规模（fc74eee，不含 build/）

| Gradle 模块 | Kotlin 文件数 | R1 相关性 | 关键文件（行数） |
|---|---:|---|---|
| `app` | 197 | 导航宿主、拍照/选图、CI 装配 | `YujianApp.kt`（DIRECT_RESULT_NAVIGATION 诊断在 :2656） |
| `recognition-ui` | 152 | Compose 场景宿主、Result 交接、Evidence 录制 | `RecognizingScreen.kt`（4181）、`RecognitionSessionEvidenceRecorder.kt`（1847）、`RecognitionResultPhotoEnergyOverlay.kt`（682）、`RecognitionResultHandoffConsumer.kt`（70）、`RecognitionResultRuntime.kt`、`RecognitionVisualStateController.kt`（仅 4 行，疑似空壳/类型转发） |
| `waterlight-renderer` | 136 | GL/Orb/Glyph/水光渲染 | `WaterWorldProductionOrb.kt`（1928）、`OrbGlyphTransitionRenderer.kt`（约 3700+，PREWARM_TIMEOUT 90s :3728）、`OrbGlyphTransitionController.kt`（T0/FINAL 超时各 1s :335-338）、`WaterWorldProductionPreloader.kt`、`OrbGlyphTextMaskFactory.kt`、`OrbGlyphGlyphMaskPrewarmCache.kt`、`OrbGlyphVisualExecutionResources.kt`、`OrbGlyphEvidenceExporter.kt` |
| `recognition-runtime` | 43 | 场景状态机、能量、Gate、时钟 | `RecognitionSceneAnimationController.kt`（3157）、`RecognitionSceneFrame.kt`（467）、`RecognitionGateDeadlinePolicy.kt`（269）、`WaterLightEnergy.kt`（199）、`RecognitionResultDeliveryMode.kt` |
| `recognition-domain` | 11 | 结果快照/领域契约 | `RecognitionResultSnapshot`（被 Result 合同引用） |
| `recognition-result-ui` / `-components` | 2 / 7 | Result 表单与组件 | `RecognitionResultComponents.kt` |
| `magictouch-runtime` | 6 | MagicTouch V2 封装（**已验证，原则上不换模型**） | — |
| 资产 | — | `waterlight-renderer/src/main/assets`：143 文件 / 38.5MB（72 JSON、36 webp、30 png、2 ttf、2 txt）；Glyph 合同 `transition_contracts/orb_glyph_runtime_contract_v2.json`、`glyph_coverage_matrix.json` |

测试资产：`recognition-runtime/src/test` 与 `recognition-ui/src/test` 已含 Stage13 闭合、Gate 截止、能量回执、失败状态、全流程编排等大量 JVM 用例（如 `RecognitionFullFlowOrchestrationIntegrationTest.kt`、`RecognitionP0ClosureUnitTest.kt`、`GateIdentitySnapshotContractTest.kt`）。**R1 必须先跑通这些既有测试作为安全网，再改状态机；不得删除/弱化断言来换取通过。**

---

## 3. 逐项审计（对应合同 P0-01 ~ P1-12）

> 完整机读矩阵见 `DB_R1_ROOT_CAUSE_MATRIX.csv`。本节给出调用链与待验证实验。

### P0-01 82 项 Glyph 资源生产化 —— 状态：结构已定位，瓶颈待 Profile

- **[FIELD]** 1.611s 开始预热；3.218s 0/82；5.241s 19；6.419s 29；7.499s 38；9.557s 46；12.22s 58；14.60s 70；16.788s 82；随后 Atlas 上传；进入 ORB_TO_NAME 仅 38/82；最终降级普通文字。
- **[STATIC]**
  - 鱼种文字 Mask 运行时生成：`OrbGlyphTextMaskFactory.kt:141` 读 TTF、`:149` 建 ARGB_8888 Bitmap、`:192` 逐字 `drawText`、`:218` 裁剪，`:392/:411` 读覆盖矩阵与运行时合同 JSON。
  - 进程内缓存而非离线产物：`OrbGlyphGlyphMaskPrewarmCache.kt:31`，`DEFAULT_MAX_CACHED_MASKS=15`（测试 `OrbGlyphMaskPrewarmCacheTest.kt:175`），淘汰后再次识别同鱼种会重算。
  - 通用可视化资源另有加载/Manifest 校验：`OrbGlyphVisualExecutionResources.kt:108,156`（数量不符抛 `VISUAL_RESOURCE_MANIFEST_COUNT_MISMATCH`）。
  - 预热装配点：`WaterWorldProductionPreloader.kt:255,308-320`（构造 maskCache 并注入）。
  - 超时口径极宽：`OrbGlyphTransitionRenderer.kt:3728 PREWARM_TIMEOUT_MS=90_000`；`OrbGlyphTransitionController.kt:335 DEFAULT_PREPARE_TIMEOUT_MS=30_000`，而 T0/FINAL present 超时仅 1s。
- **[HYPOTHESIS]** ①“82 项”混合了固定通用资源与按鱼种/按字符动态产物，且预热在识鱼会话启动后才被触发（而非应用空闲/拍照入口前）；②逐字 CPU 光栅化 + SDF/骨架采样与模型推理、Mask 后处理、GL 上传争抢 CPU/IO；③Atlas 上传在关键路径同步执行。三者权重未知。
- **[RUNTIME-PENDING]**
  1. 导出 `orb_glyph_runtime_contract_v2.json` 与实际 Manifest，逐行分类：固定字形/Mesh/Shader/Atlas/Texture vs 鱼种动态；确认“82”计数口径（文件数？字符数？资源节点？）。
  2. 模拟器与（后续）华为分段 trace：assets open/解码、drawText、SDF、Mesh 构建、Atlas texImage、首帧；按 `sessionId` 对齐 T0。
  3. 验证 Preloader 触发时机（Application/首页/Tab3/识鱼 T0）。
- **修复方向（设计阶段细化）**：固定层构建期/首次空闲离线生产并哈希版本化；鱼种层在 Classifier 返回后立即并行生成；GL 资源 Context 有效后异步上传；进入 ORB_TO_NAME 前以 `GLYPH_TRANSITION_READY` 为硬依赖，未就绪走**显式干净降级**（先释放 Orb 宿主再呈现原生名称/Result），不得让普通文字与未解体 Orb 同屏。
- **回归范围**：Tab3 原始解体凝字视觉、四鱼/丝带资产、既有 Glyph 契约与 Manifest 测试、鱼种名称完整性。

### P0-02 四鱼 Orb 首帧迟到 —— 状态：回执机制存在，阶段依赖疑似未接

- **[FIELD]** Maleoon 935 / GLES 3.2 / Surface 582×582 / 4 鱼 / 5 Resident / 11 pass；首 Surface 回执 1.791s，而 ORB_WAKE 0.419s、ORB_RELEASE 1.050s、PERIMETER_ARRIVAL 1.217s 已结束。
- **[STATIC]** `WaterWorldProductionOrb.kt:89,114` 暴露 `onFirstFramePresented`；`:225 firstFrameReported=AtomicBoolean`；`:787-794` 在 hostResumed、coreReady、Surface 匹配且首次 present 后回调（带 suppressionPayload）；`:463` 会话重置时复位。
- **[HYPOTHESIS]** Controller 的 `ORB_ANCHOR` Gate（超时 1500ms，`RecognitionGateDeadlinePolicy.kt:126`）等待的是几何锚点而非 `ORB_FIRST_FRAME_PRESENTED`；RELEASE 等 Gate 为 SOFT 降级，故动画时钟在无真实帧时仍推进。需确认 `onFirstFramePresented` 是否被采集为 Gate 回执（全仓搜索回调接线与 `ORB_ANCHOR_READY` 生产点）。
- **[RUNTIME-PENDING]** 模拟器软件渲染下记录 Orb GL 初始化、Shader 编译、Mesh/纹理上传、首帧 present 相对 T0；软件渲染数据不得外推华为 GPU。
- **修复方向**：独立 OrbResourceManager 状态机 `UNINITIALIZED→CPU_READY→GPU_UPLOADING→GPU_READY→FIRST_FRAME_PRESENTED`；ORB_WAKE 的“可见完成/释放”依赖首帧（可保留唤醒氛围，但 RELEASE 不得在首帧前发生）；首页/拍照入口空闲预热。
- **回归范围**：Tab3 四鱼与五条丝带视觉、Orb 释放/回归路径、Surface 重建与后台恢复。

### P0-03 水光寻鱼坐标链与表现 —— 状态：坐标契约已有，双几何风险待验证

- **[STATIC]** `WaterLightEnergy.kt:13-23` 路径几何明确为 `RECOGNITION_VIEWPORT_PX`；`:164-178` RETURN 事件强制要求 3 段连续 cubic、Mask SHA256/version、geometryVersion、归一化接触点，否则不产生 RETURN 事件；`:138-147` 寻鱼/轮廓能量仅在 `trustedMask` 时产生。
- **[HYPOTHESIS]** 照片显示几何、Detector BBox、推理 ROI、Mask 576×768、FishPath、Viewport 之间的 Matrix 链可能在某一跳使用了错误版本（尤其采样解码/EXIF/裁剪后），导致外围矩形（BBox 空间提示）长期压制鱼体、水流不贴轮廓。上一轮 KF00 在首页卡片发现的“规划/解码尺寸与 EXIF 映射”同类问题不能假设已在识鱼链路修复（不同模块）。
- **[RUNTIME-PENDING]** 用真实鳜鱼 + 横/竖/方/偏心/贴边素材导出各层叠加：原图、BBox、ROI、原始 Mask、处理后 Mask、闭合/简化/显示 FishPath、Viewport 路径；计算层间映射误差与 IoU/边界偏差。
- **修复方向**：唯一不可变 `PhotoCoordinateTransform`（Original→DetectorBBox→InferenceROI→Mask→Photo→Display→Orb/WaterLight），每跳带 Matrix 与 geometryVersion；BBox 光框仅短暂提示；FishPath 为主路径，避免过度简化丢鳍。
- **回归范围**：无 Mask 的 orbOnly 降级分支、RETURN 路径身份校验、Stage04 到达逻辑（有专门测试 `Stage04ArrivalPathWithoutMaskTest.kt`）。

### P0-04 Mask→高质量轮廓 —— 状态：MagicTouch 数据可信，轮廓简化/绘制版本待查

- **[FIELD]** 鳜鱼 97.97%，MAGIC_TOUCH_V2，Mask 576×768 GOOD，FishPath READY，闭合 true，Fallback NONE，Prompt `DETECTOR_BBOX_POSITIVE_STROKE`；Mask 后处理 679ms、QualityGate 212ms、FishPath 准备 379ms。
- **[STATIC]** 存在 `MASK_CONTOUR_PSTAR` Gate（2000ms，SOFT，`RecognitionGateDeadlinePolicy.kt:159-166`，注释明确软件渲染下 P* 可超 2s 但结果正确，超时记降级而非硬停）；`PATH_BOUND` 为硬依赖 Gate（:167）。
- **[HYPOTHESIS]** 轮廓质量损失更可能来自简化阈值/二次缩放/金光使用旧 geometryVersion，而非模型本身。`maskCoverage=0.5556` 与 alpha 有效像素 26.66% 分母不同，**不能据此判模型异常**（合同已提示）。
- **[RUNTIME-PENDING]** 保留 Original/Processed Mask 与 Closed/Simplified/Display FishPath 四层产物；量化鱼头/尾/鳍关键点保留率、Hausdorff 边界距离、金光覆盖与 Mask IoU。
- **修复方向**：分层保留与误差指标；生产绘制只消费绑定 geometryVersion 的唯一 FishPath；禁止为动画平滑过度简化。
- **回归范围**：MagicTouch V2 推理与 Prompt 联动、坐标映射 JVM 测试（提交 `7f635b9/806e0a0`）。

### P0-05 FISH_GOLD 真实像素回执 —— 状态：Gate 为降级满足，非像素验证

- **[FIELD]** 6.639s `FISH_GOLD_RENDER_TIMEOUT`。
- **[STATIC]** `FISH_GOLD_RENDER` 1500ms、2 retries、`SOFT_VISUAL + DEGRADED_SATISFY`（`RecognitionGateDeadlinePolicy.kt:191-196`）；Gate 成功事件名为 `FISH_GOLD_RENDERED`，但当前策略表不区分“提交/呈现/像素验证”。
- **[HYPOTHESIS]** 超时可能来自 GL 呈现回执未回传、阶段竞争或软件渲染慢；`DEGRADED_SATISFY` 让阶段继续，但金光可能实际未绘制，形成“日志推进、画面缺失”。
- **[RUNTIME-PENDING]** 模拟器逐帧抓屏 + GL 帧回调，确认 GOLD_GEOMETRY/GPU/DRAW_SUBMITTED/PRESENTED/PIXEL_VALIDATED 各点时间与失败原因；软件渲染标记。
- **修复方向**：五级回执（几何/GPU/提交/呈现/像素），像素验证只对当前 frameId/geometryVersion 生效；超时进入明确视觉降级（如低成本描边或直接进入回归/Result 清理），不得写伪成功。
- **回归范围**：CONTOUR_A/B/C、PATH_BOUND 依赖、Stage045 GLES renderer。

### P0-06 能量事务与 EVENT_STAGE_MISMATCH —— 状态：协议与幂等已存在，迟到事件处理是关键

- **[FIELD]** 7.486s `RETURN_RENDER_TIMEOUT`、`ENERGY_EVENT_REJECTED`、`EVENT_STAGE_MISMATCH`。
- **[STATIC]** `EnergyEvent` 已有 eventId 幂等、session/attempt/geometry/path 身份（`WaterLightEnergy.kt:25-90`）；目标阶段由 `RecognitionSceneEventContract.targetStage` 唯一推导（:98-112）；Controller 在 `RecognitionSceneAnimationController.kt:1661` 以 `EVENT_STAGE_MISMATCH` 拒绝；拒绝事件经 `RecognitionSessionEvidenceRecorder.kt:283` 记录为 `ENERGY_EVENT_REJECTED`。
- **[HYPOTHESIS]** 失配来自 Gate 超时降级推进后，旧阶段的真实渲染/能量回执迟到，被新阶段拒绝；或 RETURN 路径身份校验失败（:168-178）导致 RETURN 事件根本未生成，进而 RETURN Gate 超时。需用 eventSequence + monotonic 时间线对齐“降级推进时刻”与“迟到回执时刻”。
- **修复方向**：统一 Energy Transaction（校验来源/目标/Session/geometry/唯一性→提交→等回执→推进）；迟到回执按 attempt/frame 归档为证据，不回灌当前阶段；降级分支显式取消未完成事务并走宿主清理。
- **回归范围**：`Stage04ArrivalPathWithoutMaskTest`、`WaterLightEnergyTest`、`RecognitionEnergyPathRenderReceiptTest`、`ProductionAutoFixesP0Test`。

### P0-07 Orb 解体凝字未执行 —— 状态：视觉内核与合同齐备，资源就绪依赖未成为硬前置

- **[FIELD]** 未取得 Glyph T0/解体完成/Glyph Path/名称稳定/余辉；最终普通文字。
- **[STATIC]** transition 包具备完整内核：`OrbGlyphLiquidTimeline`、`OrbGlyphObjectDissolveRenderer`、`OrbGlyphStrokeMeshBuilder`、`OrbGlyphParticleRenderer`、`OrbGlyphFinalRenderer`、`OrbGlyphTransitionController/Renderer`、`OrbGlyphReadyBundle`、`OrbGlyphEnergyIdentity/MeshBuilder`；Gate 链为 `RETURN_RENDER + GLYPH_PATH → ORB_TO_GLYPH_RENDER → GLYPH_REVEAL_NAME_STABLE`，全部 SOFT 降级（`RecognitionGateDeadlinePolicy.kt:210-226`）；另有 `NATIVE_NAME_PRESENTATION` 降级 Gate（:227-232）。
- **[HYPOTHESIS]** 资源未齐 + 前置 Gate 超时降级，使 Controller 选择 native-name 兜底分支；兜底分支与 Orb 退出/Result 交接未做严格互斥，导致普通文字与残留 Orb 同屏。
- **修复方向**：保留原始内核；`GLYPH_TRANSITION_READY`（含当前鱼种动态资源）作为凝字硬前置；未就绪时执行**统一降级编排**（停能量→Orb 收束/隐藏→宿主释放→原生名称→Result 所有权交接），而不是各渲染器自行显示文字。
- **回归范围**：Tab3 原始解体凝字六帧参考 `assets/visual_reference/tab3_glyph_six_frames.png`、Glyph 覆盖矩阵、ReadyBundle 测试。

### P0-08 Result 提前切换 / Orb 残留 —— 状态：双路径结构裂缝已静态定位（最高优先级）

- **[FIELD]** 6855ms `DIRECT_RESULT_NAVIGATION_ACCEPTED` 时仍在 ORB_RETURN；Result 表单、缩小照片、普通文字提前；四鱼 Orb 残留并遮挡故事输入与底部按钮。
- **[STATIC]**
  - 直达导航诊断与条件：`YujianApp.kt:2639-2669`，`productionAutoPlayback && RecognitionDirectResultDeliveryContract.isSnapshotReady(...)`，日志 source=`RESULT_ROUTE_ATTACHED_AND_SNAPSHOT_VALIDATED`。
  - 直达合同**不要求视觉所有权/余辉/名称稳定**：`RecognitionResultRuntime.kt:193-205` 仅要求数据、身份、物种与 `transactionStatus ∈ {RESULT_ATTACHED, HANDOFF_COMPLETED}`。
  - 交互使能短路：`RecognitionResultRuntime.kt:232-236` `directResultReady || !legacyHandoffMotionActive || legacyResultSceneStable`。
  - 正规双 Owner 提交器存在且要求 Controller + Store 双接受与回滚：`RecognitionResultHandoffConsumer.kt:20-44`；尾部门禁链 `HANDOFF_ACK→SCENE_OWNER_TRANSFER→RESULT_INFO_ARRIVAL→RESULT_SCENE_STABLE`（`RecognitionGateDeadlinePolicy.kt:235-238`）。
  - Result 照片能量覆盖层独立存在：`RecognitionResultPhotoEnergyOverlay.kt`（682 行），其生命周期与 Orb host/WaterLight/Surface 的清理一致性需审查。
- **[HYPOTHESIS]** 存在“业务直达导航/自动播放”与“视觉 Handoff 状态机”两条提交链；直达链在数据快照与 `RESULT_ATTACHED` 事务状态就绪后即可挂载 Result 路由并绘制表单，而视觉链因 Glyph/Return 超时仍停在 ORB_RETURN；Orb 宿主未随路由切换释放。`RESULT_ATTACHED` 由 Store 哪个动作置位、是否本应等待 `SCENE_OWNER_TRANSFER`，是必须打通的最后一环 **[RUNTIME-PENDING + 调用链追踪]**。
- **修复方向**：单一 `VisualOwnershipManager`（`RECOGNITION_OWNER / RESULT_OWNER` 原子交接）。业务数据可提前提交、Result 可离屏预测量/预组合，但**可见性与可交互性**只能在 `SCENE_OWNER_TRANSFERRED` 或“显式降级清理完成”后开启；任何终态（成功/超时/异常/用户取消）都必须执行 Orb host、WaterLight、过期 Surface、ResultPhotoEnergyOverlay 的清理并验证无残留像素/无残留 View。统一或删除直达短路，禁止第二条可见性裁决。
- **回归范围**：`RecognitionResultHandoffProductionNavigationTest`（androidTest，含 `DIRECT_RESULT_NAVIGATION_ACCEPTED` 断言行 :791）、Result 编辑保存、返回重进、进程重建。

### P0-09 六秒性能 —— 状态：存在结构性排程重叠不足与固定时长下限

- **[FIELD]** `recognitionDurationMs=18380` 且 13 阶段未完成；FishPath 场景时钟约 3295ms；Orb 首帧 1791ms；Glyph 82 项到 16.788s。
- **[STATIC]** 各阶段 `minimumVisibleMs` 合计 **6000ms**（`RecognitionSceneFrame.kt:9-21`），且为逐阶段下限；Gate 预算：活动呈现总预算 `ACTIVE_PRESENTATION_BUDGET_MS=6000`、模型尝试上限 60s、单 Gate 3s、非模型阻塞累计 10s（`RecognitionGateDeadlinePolicy.kt:90-93`）。
- **[HYPOTHESIS]** 动画段在模型/Mask 之后串行播放，未把不依赖 Mask 的 Orb 段与 3.3s 识别链重叠；Glyph/GL 初始化进入关键路径；Evidence PixelCopy（1.5s 超时，:94/:244-249）与 PNG/日志/ZIP 可能产生主线程/IO 竞争（影响权重未量化）。
- **修复方向**：统一单调时钟 Timeline（T0=`photoFirstFrameCommitted`，终点=`resultStable`）；依赖驱动的并行准备图；为 6s 总预算分配阶段时间预算（允许按剩余预算压缩非关键 `minimumVisibleMs`，但保留顺序与关键视觉）；后台编码/IO；模拟器与华为分别出时间线，达不到必须给关键路径证明，**不得改 T0、跳阶段或用后台任务冒充 Result Stable**。
- **回归范围**：所有阶段顺序/超时测试、性能上报（提交 `0f91d1b`）。

### P0-10 GPU/Bitmap 生命周期 —— 状态：风险点已知，分配热点未 Profile

- **[FIELD]** 多次 GC freed 9–18MB，GPU 采样波动大。
- **[STATIC]** 运行时 Bitmap 分配点：`OrbGlyphTextMaskFactory.kt:149,218`（全尺寸 ARGB_8888 + 裁剪副本）；Evidence 截图/PixelCopy、PNG 编码、Mask IntArray 为潜在大对象；Orb GL 资源在 `WaterWorldProductionOrb` 内有 released/reset 逻辑（:463,:707,:826-852,:1704）。
- **[HYPOTHESIS]** 临时 Bitmap/数组未复用、Glyph 缓存与 Evidence 编码叠加导致抖动；**禁止仅凭 GC 日志下结论**。
- **[RUNTIME-PENDING]** `dumpsys meminfo` PSS/Java/Native/Graphics 趋势、GPU 上下文/纹理计数、连续滑动/切换/后台/退出重进压测；LeakCanary/StrictMode 或 Profiler 记录 recycled bitmap 与仍被 Canvas 使用的 Bitmap 引用。
- **修复方向**：不可变 Bitmap 共享 + 引用计数，淘汰只释放引用、不 recycle 在用对象；有界对象池；Mask 用原始二值/压缩形态；编码/SHA/ZIP 全后台；GL Context 丢失后资源版本失效重建。
- **回归范围**：Glyph 缓存测试、Orb Surface 生命周期、Evidence 导出。

### P1-11 26KF Evidence —— 状态：策略映射存在，Gate 耦合与错过窗口是主嫌

- **[FIELD]** 26 点：成功 2 / 缺失 16 / 捕获失败 1 / 未到达或错过窗口 6 / 未请求 1；错误 `SCENE_ADVANCED_BEFORE_MATCHING_FRAME_CAPTURE`、`STAGE_IDENTITY_UNVERIFIED`、`GATE_NOT_ARMABLE`。
- **[STATIC]** KF→Result 子阶段映射在 `RecognitionEvidencePolicies.kt:134-143`（KF20 NAME_STABLE、KF21 PHOTO_SETTLE、KF22 RESULT_SCENE_HANDOFF、KF23 INFO_ARRIVAL、KF24 STABLE）；录制器 `RecognitionSessionEvidenceRecorder.kt`（1847 行，flush 超时 20/30s :1904-1905）；ZIP 导出 `RecognitionEvidenceZipExporter.kt`（logcat 超时 2.5/5s :958-959）；PixelCopy 为 EVIDENCE_ONLY Gate（策略 :244-249）。
- **[HYPOTHESIS]** 捕获请求与短暂阶段/Gate arm 状态耦合：阶段被降级快速推进后，按“进入事件” arm 的一次性捕获窗口已过；身份校验（session/attempt/stage/frame/geometry）在降级跳变时无法匹配；Evidence IO 反向占用主线程。
- **修复方向**：每检查点独立 `CaptureTicket`（请求/匹配帧/像素校验/编码/落盘/SHA/Manifest），订阅帧流而非控制动画；状态四分类 `CAPTURED / FAILED / NOT_REACHED / NOT_REQUESTED`，禁止跨阶段补帧；异步有界队列与背压。
- **回归范围**：Evidence 策略/导出/身份契约测试、26KF 完整性报告。

### P1-12 Result 编辑保存读回 —— 状态：业务闭环未在本轮验证

- **[FIELD]** 上一轮未完成真实编辑→保存→持久源重读→重启再读。
- **[STATIC]** 存在 `RecognitionResultSnapshot` 领域模型、SessionStore 提交与 `recognition-result-*` 模块；具体 DAO/Repository/数据库版本与字段（重量/长度/日期/照片/Mask 引用）需在 Round04 前审计。
- **[RUNTIME-PENDING]** 模拟器完成编辑、保存、杀进程重启、再读，逐字段比较 `SavedRecord == ReadBackRecord`（含照片与 Mask 资产引用）。
- **修复方向**：以 Result 事务 ID 幂等保存；识别场景退出/取消不得回滚已提交鱼获记录；存储迁移与缺重量/长度记录兼容。
- **回归范围**：记录列表/详情、首页卡片数据源（KF00 已验证的种子链路不得回归）。

---

## 4. 必须保留、不得重写的已验证资产

1. MagicTouch V2 INT8 生产接入、Detector BBox Prompt 联动、真实 Mask/FishPath 与坐标映射修复（基线最近 5 个提交主题）。
2. Tab3 四鱼 Orb 视觉内核、5 条 Resident 丝带、原始解体凝字算法与参考帧 `tab3_glyph_six_frames.png`。
3. 既有 JVM 测试与 Gate/能量/Handoff 契约（修改协议时同步演进断言，但不得删断言、不得改阈值造假 PASS）。
4. KF00 首页 Aqua Glass 成果属于另一分支 `codex/kf00-aqua-glass-v22-r3-final-closure`（本地 `dfc0dac`，远端 `52a0ab29`），**R1 不从该分支合入首页改动，除非后续明确要求**；R1 分支从 `fc74eee` 独立生长。

## 5. 第一阶段未决事项（需要后续轮次或用户输入）

- 交接 APK `53bebad6…` 本机缺失：优先从该 commit 对应 CI run 下载 artifact 校验；若 CI artifact 不可得，在 R1 分支首个可构建提交上 clean 构建并明确“非交接原包”。
- 华为 CMS-AL20 不在本机；所有 GPU/Maleoon 结论最终以用户真机验收为准，模拟器软件渲染数据单独标记。
- 基准鳜鱼照片素材未在仓库/设备中确认；Round01 前需定位用户提供素材或经授权从既有 Evidence 目录取回，并补充横/竖/方/贴边/缺字段样本。
- `RecognitionRevealSessionStore` 中 `RESULT_ATTACHED` 置位条件、`WaterWorldProductionPreloader` 触发时机、82 项 Manifest 明细为下一阶段调用链追踪的三个具体入口。
