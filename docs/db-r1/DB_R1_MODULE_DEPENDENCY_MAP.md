# DB_R1 模块依赖与生产调用链地图

基线：`fc74eee` / Tree `30df3d10`。仅静态阅读 + 全仓符号检索；行号可能随后续提交漂移，以符号名为准。

## 1. Gradle 模块依赖（源码可见的分层意图）

```mermaid
flowchart TD
    APP[app<br/>导航宿主/YujianApp/拍照选图/CI]
    UI[recognition-ui<br/>RecognizingScreen 4181行<br/>Result Handoff/Evidence/Overlay]
    RUNTIME[recognition-runtime<br/>Scene Controller 3157行<br/>GatePolicy/Energy/Frame]
    RENDER[waterlight-renderer<br/>Orb 1928行/Glyph transition 24文件<br/>WaterLight GL/Preloader]
    DOMAIN[recognition-domain<br/>Result Snapshot/领域模型]
    RCOMP[recognition-result-components]
    RUI[recognition-result-ui]
    MT[magictouch-runtime<br/>MagicTouch V2]
    CORE[application-core]

    APP --> UI
    APP --> RCOMP
    APP --> RUI
    UI --> RUNTIME
    UI --> RENDER
    UI --> DOMAIN
    RCOMP --> DOMAIN
    RUI --> DOMAIN
    RUNTIME --> DOMAIN
    RENDER --> CORE
    MT --> CORE
    APP --> MT
```

> 依赖方向以 `build.gradle*` 实际声明为准（Round01 实施前需用 `gradlew :app:dependencies` 复核）；上图为包引用与文件分布推断，**[RUNTIME-PENDING] 构建期依赖核对**。

## 2. 识鱼主数据流（当前生产路径）

```mermaid
sequenceDiagram
    participant Cam as 拍照/选图 (app)
    participant Repo as 图片/识别仓库
    participant Cls as Classifier
    participant MT as MagicTouch V2
    participant FP as FishPath/P*
    participant Store as RevealSessionStore
    participant Ctrl as RecognitionSceneAnimationController
    participant WL as WaterLightEnergy
    participant GL as Stage045/Orb/Glyph GL
    participant Handoff as ResultHandoffConsumer
    participant Nav as YujianApp NavHost
    participant Ev as EvidenceRecorder

    Cam->>Repo: 照片稳定 T0 / photoIdentity
    Repo->>Cls: 分类请求
    Repo->>MT: SetImage/Segment
    MT-->>FP: Mask 576x768 + 后处理
    FP-->>Store: FishPath/几何/P* 身份
    Cls-->>Store: species snapshot(committedPayload)
    Store->>Ctrl: frame/modelGates/geometryVersion
    Ctrl->>WL: WaterLightEnergy.at(frame,trustedMask,...)
    WL-->>Ctrl: EnergyEvent(eventId,targetStage,pathMaskSha)
    Ctrl->>GL: 阶段渲染请求(KF gate start)
    GL-->>Ctrl: 渲染回执/超时(DEGRADED_SATISFY)
    Ctrl->>Store: stage/eventSequence 推进
    Note over Ctrl,Handoff: 正规视觉交接链(尾部门禁)<br/>HANDOFF_ACK→SCENE_OWNER_TRANSFER→<br/>RESULT_INFO_ARRIVAL→RESULT_SCENE_STABLE
    Store->>Handoff: RecognitionResultHandoffEvent
    Handoff->>Ctrl: canAccept/accept + Store 双提交
    Nav->>Store: 读 snapshot/transactionStatus
    Nav-->>Nav: isSnapshotReady 且 RESULT_ATTACHED<br/>即记录 DIRECT_RESULT_NAVIGATION_ACCEPTED
    Ctrl-->>Ev: gate/event/reject 诊断
    GL-->>Ev: PixelCopy/帧证据(异步)
```

## 3. 关键符号索引（按 R1 问题域）

### 3.1 身份 / 时钟 / 阶段

- `RecognitionSceneIdentity`、`RecognitionSceneFrame`：`recognition-runtime/.../waterlight/core/RecognitionSceneFrame.kt`
  - 阶段枚举 `RecognitionSceneStage`：`:8-26`（PHOTO_STABLE + 12 个动画阶段；RESULT_HANDOFF 不在枚举内，由 Result 子状态机表达）。
  - 阶段事件只能由 Controller 发出：`RecognitionSceneStageEvent` `:394-408`（含 sessionId/attemptId/geometryVersion/eventSequence）。
  - `opticalReferenceElapsedMs` 注释明确“仅环境动效采样，不选择/完成阶段”：`:413-414`。
- Controller：`recognition-runtime/.../core/RecognitionSceneAnimationController.kt`（3157 行；阶段名出现 165 次；`EVENT_STAGE_MISMATCH` 拒绝点 `:1661`；失败状态/降级枚举 `:45-75`）。

### 3.2 能量事务

- `EnergyEvent` / `EnergyAnchor` / `EnergyFeedback`：`WaterLightEnergy.kt:6-91`。
  - `eventId` 幂等键：`:54-58`；`matches(frame)` 身份匹配：`:70-73`；路径内容哈希：`:75-90`。
  - 目标阶段唯一映射 `RecognitionSceneEventContract.targetStage`：`:98-112`。
  - 各阶段事件生产条件（trustedMask / successfulRevealAllowed / RETURN 路径强校验）：`WaterLightEnergy.at` `:117-206`。

### 3.3 Gate / 超时 / 降级

- `RecognitionGateId`（27 项）：`RecognitionGateDeadlinePolicy.kt:4-32`。
- 失败动作/类别/失败种类：`:34-49`；Spec 与 init 校验（依赖图无环、degrade 必须配 DEGRADED_SATISFY）：`:51-83`。
- 冻结数值：`:87-94`（6000ms 活动预算、60s 模型、单 Gate 3s、累计阻塞 10s、PixelCopy 1.5s）。
- 策略表：`:123-250`。**视觉 Gate 几乎全部 `counts=false + SOFT_VISUAL + DEGRADED_SATISFY + degradeOnTimeout=true`**；硬阻塞主要是 PHOTO_FIRST_FRAME、PROCESSING_GEOMETRY、ORB_ANCHOR、REVEAL_DECISION、PATH_BOUND、RESULT_HOST_GEOMETRY、PHOTO_SETTLE、HANDOFF_ACK、SCENE_OWNER_TRANSFER、RESULT_INFO_ARRIVAL、RESULT_SCENE_STABLE。
- 重试原因分类：`:38-49,276-280`。
- 截止追踪：`RecognitionGateDeadlineTracker`（同包，测试 `RecognitionGateDeadlineTrackerTest.kt`）。

### 3.4 Orb / Glyph / 水光渲染

- Orb 生产宿主：`waterlight-renderer/.../host/WaterWorldProductionOrb.kt`
  - 首帧回调 API：`:89,:114`；Compose 接线 `:136-147`；GL 渲染器内 `firstFrameReported` `:225`；会话复位 `:463`；呈现+Surface 身份校验后回调 `:787-794`；生命周期/重绘抑制 `:707,:826-852,:1704`。
- 预热装配：`waterlight-renderer/.../host/WaterWorldProductionPreloader.kt:255,308-320`（Glyph mask LRU 注入）。
- Glyph 动态文字：`transition/OrbGlyphTextMaskFactory.kt`（字体 `:141`、Bitmap `:149`、drawText `:192`、裁剪 `:218`、合同 JSON `:392,:411`）。
- Glyph 缓存：`transition/OrbGlyphGlyphMaskPrewarmCache.kt:31`，默认容量 15（测试 `:175`）。
- Glyph 资源 Manifest：`transition/OrbGlyphVisualExecutionResources.kt:108,156`。
- Glyph 编排：`transition/OrbGlyphTransitionController.kt`（prepare 30s/T0 1s/FINAL 1s `:335-338`）、`OrbGlyphTransitionRenderer.kt`（PREWARM 90s `:3728`）、`OrbGlyphReadyBundle.kt`、`OrbGlyphLiquidTimeline.kt`、`OrbGlyphObjectDissolveRenderer.kt`、`OrbGlyphStrokeMeshBuilder.kt`、`OrbGlyphParticle*`、`OrbGlyphFinalRenderer.kt`、`OrbGlyphEnergyStreamRenderer.kt`。
- Glyph 证据：`transition/OrbGlyphEvidenceExporter.kt`（82/82 进度校验 `:583-587`）、`OrbGlyphEvidenceSafTransfer.kt`。
- 水光路径渲染：`waterlight-renderer/.../renderer/WaterLightEnergyPathRenderer.kt`（151 行）；Stage045 GL 覆盖层 `Stage045EnergyStreamGlOverlay`（符号检索 28 处命中，文件路径 Round02 前定位）。

### 3.5 Result 交接 / 直达导航 / 残留覆盖层

- 双 Owner 原子提交：`recognition-ui/.../reveal/RecognitionResultHandoffConsumer.kt:11-53`（主线程校验→Store 接受性→Controller 接受性→Controller 提交→Store 提交→失败回滚）。
- 直达业务合同：`recognition-ui/.../reveal/RecognitionResultRuntime.kt:180-237`
  - `isSnapshotReady`：数据/身份/物种 + transactionStatus ∈ {RESULT_ATTACHED, HANDOFF_COMPLETED}，**无视觉所有权条件**。
  - `isFormDrawComplete`：表单真实绘制回执（contentDrawn/formVisible/formInteractive/drawPassSequence）。
  - `formInteractionsEnabled`：directResultReady 短路。
- 导航诊断点：`app/.../YujianApp.kt:2638-2674`（`DIRECT_RESULT_NAVIGATION_ACCEPTED` / `RESULT_ROUTE_ATTACHED`，条件含 `productionAutoPlayback`）。
- Result 照片能量覆盖：`recognition-ui/.../reveal/RecognitionResultPhotoEnergyOverlay.kt`（682 行）。
- Handoff 子阶段与 KF 映射：`recognition-ui/.../diagnostics/RecognitionEvidencePolicies.kt:134-143`（NAME_STABLE→KF20、PHOTO_SETTLE→KF21、RESULT_SCENE_HANDOFF→KF22、INFO_ARRIVAL→KF23、STABLE→KF24）。
- 其他 reveal 文件：`RecognitionRevealGeometry.kt`、`RecognitionRevealSessionStore`（同包，状态机/transaction 定义，**Round01 必须精读 `RESULT_ATTACHED` 置位**）。
- 生产导航 androidTest：`app/src/androidTest/.../RecognitionResultHandoffProductionNavigationTest.kt:791`。

### 3.6 Evidence

- `recognition-ui/.../diagnostics/RecognitionSessionEvidenceRecorder.kt`（1847 行；ENERGY_EVENT_REJECTED 落盘 `:283`；handoff 记录 `:319-342`；flush 20/30s `:1904-1905`）。
- `RecognitionEvidenceZipExporter.kt`（ZIP/logcat 超时 `:958-959`）、`RecognitionEvidenceEventSink.kt`（flush 2/5s `:253-254`）。
- Gate 快照/身份：`recognition-runtime/.../core/RecognitionSceneFrame.kt`、GateIdentity 相关测试。

### 3.7 模型与鱼体数据

- MagicTouch 模块：`magictouch-runtime/`（6 个 Kotlin 文件 + native/模型资产，具体 AAR/so/模型路径 Round02 列出）。
- 坐标映射：基线最近提交 `7f635b9 test: map Mask geometry through actual ROI`、`9168410 fix v21 mask mapping`、`806e0a0 Fix real mask mapping JVM test compilation`。
- 性能上报：`0f91d1b perf(android): report sample-aware recognition timing`。

## 4. 已识别的“多套完成定义”冲突点（架构设计必须裁决）

1. **Gate 降级满足 ≠ 视觉真实完成**：策略允许 SOFT 超时 `DEGRADED_SATISFY` 推进，但阶段枚举/动画仍可能等待真实回执；Controller 内“推进时钟、动画播放、回执到达”三者关系需在目标状态机中显式化。
2. **业务 Result 可导航 ≠ 视觉所有权已交接**：NavHost 路由挂载、Result 表单绘制、`SCENE_OWNER_TRANSFER`、`RESIDUE_SETTLE` 是四件事，当前直达合同只约束前两者中的数据部分。
3. **资源 CPU 完成 ≠ GPU 上传完成 ≠ Surface 呈现 ≠ 像素验证**：Orb/Glyph/Gold 各有部分回执，但没有统一 `RenderReceipt` 协议与 frameId 绑定。
4. **最小时长串行下限（合计 6000ms）≠ 6s E2E 预算**：未与模型 3.3s 并行重叠建模。
5. **Evidence 捕获请求 ≠ 帧真实呈现**：Gate arm 与阶段推进耦合，错过窗口即不可补。
6. **Glyph 动态名称资源 ≠ 固定视觉资产**：进程内 LRU 与构建期 Manifest 两套资源生命周期未统一。

## 5. 建议的调用链改造切面（仅地图，不是最终代码 diff）

- 在 `recognition-runtime` 增加/收敛：`RecognitionSession`、`SceneStateMachine`（唯一提交者）、`RenderReceiptBus`、`EnergyTransactionCoordinator`、`VisualOwnership` 接口（由 ui 层实现）。
- 在 `waterlight-renderer` 增加：`OrbResourceManager`、`GlyphResourcePipeline`（固定/动态分层 + 版本哈希）、统一 GL 资源状态。
- 在 `recognition-ui` 收敛：`YujianApp` 直达导航条件、`RecognitionResultHandoffConsumer`、`RecognitionResultPhotoEnergyOverlay` 宿主清理、Evidence `CaptureTicket` 调度器。
- `app` 层只做装配、导航与 IO（ZIP/日志/持久化），不做视觉阶段裁决。
