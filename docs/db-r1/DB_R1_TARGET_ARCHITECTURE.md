# DB_R1 目标架构与统一生产协议（设计冻结稿 v1）

- 基线：`fc74eee` / Tree `30df3d10`
- 分支（实施阶段创建）：`db/yujian-r1-production-closure`
- 状态：**先设计、后改码**。本文档解决审计发现的架构冲突；代码实现必须以本文协议为准，若实现中发现协议冲突，先修订本文并记录，不得用局部补丁各自为政。
- 设计原则：复用已验证的 MagicTouch V2、四鱼 Orb、丝带、Glyph 内核与既有 Gate/Energy/Handoff 数据结构；**替换的是“推进裁决、资源排程、所有权交接、证据采集”四条骨架，不重写视觉资产与模型。**

---

## 1. 架构总览（六层 + 两条总线）

```mermaid
flowchart TB
    subgraph L1[Layer1 Recognition Session]
      SES[RecognitionSessionRegistry<br/>sessionId/attemptId/Token/时钟]
    end
    subgraph L2[Layer2 Parallel Preparation]
      PREP[PreparationGraph<br/>通用模型/Orb/Glyph/照片/鱼种/Mask]
    end
    subgraph L3[Layer3 Recognition Data]
      DATA[不可变识别数据包<br/>Detector/Classifier/Mask/FishPath/坐标链]
    end
    subgraph L4[Layer4 Visual Scene Engine]
      FSM[SceneStateMachine 唯一阶段提交者]
      ENE[EnergyTransactionCoordinator]
      OWN[VisualOwnershipManager]
    end
    subgraph L5[Layer5 Rendering & Receipt]
      ORB[OrbResourceManager]
      GLY[GlyphResourcePipeline]
      REND[Stage045/WaterLight/Gold/Glyph Renderers]
      RCPT[RenderReceiptBus 帧级回执]
    end
    subgraph L6[Layer6 Result & Evidence]
      RES[Result 原子交接/表单/持久化]
      EVI[Evidence TicketBus 异步订阅]
    end

    SES --> PREP & DATA & FSM
    PREP --> DATA & ORB & GLY
    DATA --> FSM
    FSM --> ENE --> REND
    REND --> RCPT --> FSM
    FSM --> OWN --> RES
    FSM -.事件流.-> EVI
    RCPT -.帧事实.-> EVI
    DATA -.业务数据.-> RES
```

两条总线：

1. **RenderReceiptBus**：渲染器只发布事实（提交/呈现/像素验证），不推进业务阶段。
2. **SceneEventBus（单调、带序号）**：Session/FSM 发布阶段与能量事件；Evidence、日志、性能时间线都是只读订阅者，**不得反向控制动画**。

唯一合法的阶段提交者是 `SceneStateMachine`（延续现有“Controller 唯一发阶段事件”约束，`RecognitionSceneFrame.kt:394`）。

---

## 2. 统一身份与时钟协议

### 2.1 身份字段（所有事件/回执/票据/缓存键强制携带）

```
sessionId, attemptId, stageId, frameId, geometryVersion, resourceVersion
```

- `sessionId`：一次“照片稳定→终态（Result 或失败退出）”唯一；重新选图/重拍/重试新建 `attemptId`（同照片可同 session 多 attempt，新照片必须新 session）。
- `geometryVersion`：照片显示几何/坐标链版本；`resourceVersion`：Orb/Glyph/Mask/FishPath 资源内容哈希版本。
- 业务侧追加：`photoId/photoSha256`、`modelRequestId`、`resultTransactionId`、`eventSequence`。
- 现有 `EnergyEvent` 已具备其中大部分（`WaterLightEnergy.kt:25-58`），缺的 `frameId/resourceVersion` 以扩展字段或 envelope 包装补齐，不破坏既有 SHA 校验字段。

### 2.2 单调时钟（统一相对 T0，禁止 wall clock 混用）

`T0 = photoFirstFrameCommittedTimestamp`（最终 RenderPlan 照片真实绘制提交，沿用 KF00 已验证的“绘制回执而非固定帧数”思路，但在 R1 模块内独立实现）。

必须落盘的时间点（缺失记 `null` + 原因，不得补造）：

```
photoFirstFrameCommitted(T0)
orbCpuReady / orbGpuReady / orbFirstFramePresented
detectorReady / classifierReady / magicTouchStart/End
maskReady / maskPostProcessed / fishPathReady
glyphGenericReady / glyphSpeciesReady / glyphTransitionReady
goldGeometryReady / goldFramePresented
orbReturnPresented
orbDissolveStarted/Completed / glyphPathReady / glyphStable / nameStable
residueSettled
orbHostReleased / resultOwnershipAcquired / resultFirstFrameDrawn / resultStable
```

- 所有耗时 = 该时间点 − T0，使用 `SystemClock.uptimeMillis()`/Choreographer 帧时钟；日志写入时间不得作为呈现时间。
- 性能报告区分：**T0 前预热时长（不计入 E2E，但单列）** 与 T0 后关键路径。

---

## 3. Session 生命周期与过期任务防护

```mermaid
stateDiagram-v2
    [*] --> ARMED: 选图/拍照预览稳定
    ARMED --> ACTIVE: T0 创建 Session+Attempt
    ACTIVE --> RECOGNIZING: 模型/资源并行
    RECOGNIZING --> VISUAL_FULL: 数据+回执满足
    RECOGNIZING --> VISUAL_DEGRADED: 超时/资源不可用(显式降级)
    VISUAL_FULL --> HANDING_OFF: 名称稳定+余辉结束
    VISUAL_DEGRADED --> TEARDOWN: 取消能量/释放视觉宿主
    TEARDOWN --> HANDING_OFF
    HANDING_OFF --> RESULT_OWNED: 所有权原子转移+Result首帧
    RESULT_OWNED --> [*]: resultStable
    ACTIVE --> CANCELLED: 重选/退出/新Session
    CANCELLED --> TEARDOWN
```

- `SessionRegistry.activate(newToken)`：旧 token 的模型回调、GL 回执、Glyph 生成、Evidence 编码、Result 提交一律 `STALE_SESSION_REJECTED`，不得写缓存/导航/覆盖当前卡片。
- Bitmap/GL 资源按 session 引用计数；淘汰仅释放引用，禁止 recycle 仍被 Canvas/Shader 使用的对象（见 §11）。
- 异常三分类沿用合同：`RETRYABLE / RECOVERABLE / TERMINAL`；重试绑定原 session/新 attempt；任何终态都必须经过 `TEARDOWN → RESULT_OWNED`（或退出页面），不允许停在半动画。

---

## 4. 13 阶段状态机：保留名称，拆分“时长”和“依赖”

阶段名与顺序保留（`RecognitionSceneFrame.kt:8-21`）：

```
ORB_WAKE, ORB_RELEASE, PERIMETER_ARRIVAL, PATH_TO_FISH,
CONTOUR_A, CONTOUR_B, CONTOUR_C, FISH_GOLD_PEAK,
ORB_RETURN, ORB_TO_NAME, SPECIES_NAME_REVEAL, RESIDUE_SETTLE, RESULT_HANDOFF
```

> `RESULT_HANDOFF` 在现有代码中是 Result 子状态机（`ResultHandoffSubstage`），R1 将其显式承认为第 13 阶段的所有权交接段，而不是导航旁路。

### 4.1 推进条件模型

每个迁移由三元组决定：

```
advance(stage) = minAnimElapsedSatisfied(stageBudget)
               AND requiredDataGates(stage)
               AND requiredReceipts(stage)   // 真实呈现 或 显式降级裁决
               AND sessionCurrent()
```

- **最小时长是“动画预算”不是“完成证据”**：现有逐阶段下限合计 6000ms（已核算），R1 改为总预算约束（§10），允许在总预算内压缩非关键下限；顺序不跳过。
- Gate 三分类重新明确（在现有 `RecognitionGateCategory` 上落地，不新造并行枚举）：
  - `HARD_DATA`：PHOTO_FIRST_FRAME、PROCESSING_GEOMETRY、MASK/FISHPATH（或可信的无 Mask 分支裁决）、RESULT 持久快照。未满足不得进入依赖它的鱼体阶段。
  - `PRESENTATION`：Orb/轮廓/金光/回归/Glyph/余辉等渲染回执。**超时不允许 `DEGRADED_SATISFY` 后假装该视觉成功并继续播放后续“成功动画”**；只能进入下面两条显式路径之一：
    1. `PRESENTATION_RETRY`（预算内，绑定同一 frame/geometry）；
    2. `DEGRADED_TERMINAL`：记录 `degraded=true/reason/failedGate/lastFrameId`，**取消未完成能量事务 → 视觉宿主清理 → 干净 Result 交接**（§9）。
  - `EVIDENCE_ONLY`：PixelCopy/截图/日志，任何结果都不阻塞推进（现状已基本如此，保持）。
- 现有策略表中 `RETURN_RENDER` 注释已声明“超时不会伪造 path draw receipt 与 RETURN EnergyEvent”（`RecognitionGateDeadlinePolicy.kt:197-209`）；R1 把这一原则推广到 GOLD/GLYPH/NAME/RESIDUE：**超时可以结束等待，但不能伪造成功帧，也不能让状态机带着“视觉仍在运行”的假设进入 Result。**

### 4.2 无 Mask / 低质 Mask 分支

保留并统一现有 `orbOnlyRevealAllowed` 路径（`WaterLightEnergy.kt:150-152`）：质量门失败时走“外围光→回归→名称（或降级名称）→清理→Result”，不得伪造鱼体轮廓；该分支同样必须释放 Orb 宿主。

---

## 5. 并行资源准备时序（T0 前后）

```mermaid
sequenceDiagram
    participant Idle as 首页/拍照入口(空闲)
    participant T0 as 照片稳定 T0
    participant Model as Detector/Classifier/MT
    participant Orb as OrbResourceManager
    participant Gly as GlyphResourcePipeline
    participant FP as Mask/FishPath
    participant FSM as SceneStateMachine

    Idle->>Model: 运行时/模型 mmap 预热(不占识别结果)
    Idle->>Gly: 固定 Atlas/Mesh/SDF/Shader/字体 就绪(resourceVersion)
    Idle->>Orb: CPU 资源/Shader 预编译(可无 Surface 的部分)
    T0->>FSM: create Session; 几何链建立
    par 并行
        T0->>Model: Detector→Classifier
        T0->>Orb: Surface 创建+GPU 上传(只更新照片/位置 uniform)
        T0->>Gly: 通用资源确认
    end
    Model-->>FP: Mask→后处理→FishPath(不可变数据直传,不PNG往返)
    Model-->>Gly: speciesKey → 鱼种动态 Glyph 节点
    Orb-->>FSM: ORB_FIRST_FRAME_PRESENTED(frameId)
    FP-->>FSM: maskReady/fishPathReady(geometryVersion)
    Gly-->>FSM: glyphSpeciesReady/glyphTransitionReady
    FSM->>FSM: 依赖满足才释放/寻鱼/轮廓/金光/回归/凝字
```

- PreparationGraph 节点状态统一：`UNREQUESTED→QUEUED→CPU_READY→GPU_UPLOADING→READY`，失败 `FAILED(retryable)`；每个节点带 `resourceVersion` 与耗时。
- **禁止把 T0 后的识别工作偷移到 T0 前**：预热只允许通用运行时/资产；当前照片的分类、分割、几何必须在 T0 后。
- 鱼种专属 Glyph 只能在 Classifier 成功后生成；Classifier 失败走通用名称/手动选择降级。

---

## 6. Glyph 生产资源架构（P0-01/P0-07）

### 6.1 资产分层与“82 项”审计口径

Round01 第一件事是导出真实 Manifest（`OrbGlyphVisualExecutionResources` 与 `orb_glyph_runtime_contract_v2.json`、`glyph_coverage_matrix.json`），把每个条目归入：

| 层 | 内容 | 生产时机 | 缓存/产物 |
|---|---|---|---|
| G0 固定字体与 Shader | TTF、AGSL/GLSL、通用材质（glyph_sdf/normal/height/bevel/fill） | 构建期校验 + 首次空闲加载 | 只读资产，版本哈希 |
| G1 固定 Mesh/Atlas | 通用笔画/粒子/丝带网格、通用 Atlas | **构建期离线生成**（新增 `tools/glyph-offline` 任务），APK 内产物 + manifest SHA | 禁止运行时逐字重复光栅化通用字 |
| G2 鱼种名称目标 | 具体鱼名/别名的文字 Mask、SDF、骨架、笔画 Mesh | Classifier 返回后并行；进程内 LRU（保留现有 15 上限）+ 磁盘缓存（按 字体哈希+文字+coverage 版本） | key 含 `speciesKey/name/locale/fontScale/resourceVersion` |
| G3 会话实例资源 | 当前名称顶点缓冲、uniform、RenderTarget | GL Context 有效后上传，session 结束释放 | 不跨 Context 复用 |

- 现有 `OrbGlyphTextMaskFactory` 的 `createBitmap/drawText/裁剪`（`:141-218`）保留为**离线生成器与运行时兜底**，但生产路径优先读 G1/G2 产物；运行时未命中时在后台线程生成且不得阻塞 GL 线程。
- 建立 `GLYPH_ASSET_AUDIT.csv` 与 `GLYPH_ASSET_MANIFEST.json`（每项：id、层、来源、尺寸、SHA、生成方式、首次使用阶段、是否运行时生成）。
- 进入 `ORB_TO_NAME` 的硬条件：`GLYPH_TRANSITION_READY = G0/G1 READY && G2(当前鱼种) READY && G3 上传完成`。未就绪且预算耗尽 → §4.1 `DEGRADED_TERMINAL`，**不得把普通 TextView 淡入记为 Glyph 成功**；降级名称只允许出现在 Orb 宿主开始释放之后。

### 6.2 凝字连续性

保留 `OrbGlyphLiquidTimeline/ObjectDissolve/StrokeMesh/Particle/FinalRenderer` 原始内核；FSM 以真实回执串联：

```
ORB_RETURN_PRESENTED → ORB_DISSOLVE_STARTED → ORB_DISSOLVE_COMPLETED
→ GLYPH_PATH_READY → GLYPH_FRAME_PRESENTED → NAME_PIXEL_STABLE
→ RESIDUE_SETTLED
```

`NAME_PIXEL_STABLE` 必须来自 Glyph 渲染器帧稳定回执（连续 N 帧像素差低于阈值且 frameId 匹配），不能由 Compose Text 出现代替。

---

## 7. Orb / GPU 资源生命周期（P0-02/P0-10）

```mermaid
stateDiagram-v2
    [*] --> UNINITIALIZED
    UNINITIALIZED --> CPU_READY: 资产解码/Mesh 构建
    CPU_READY --> GPU_UPLOADING: Surface/Context 有效
    GPU_UPLOADING --> GPU_READY: 上传完成+fence
    GPU_READY --> IN_USE: 绑定 session/frame
    IN_USE --> GPU_READY: 帧完成
    GPU_READY --> RELEASING: session终态/Context丢失
    GPU_UPLOADING --> RELEASING: 取消
    RELEASING --> RELEASED: delete textures/buffers/FBO
    RELEASED --> CPU_READY: Context重建(resourceVersion失效)
```

- `OrbResourceManager` 统一管理 Shader、四鱼 Mesh、5 条丝带、Texture、FBO、RenderBuffer；对外只暴露 `orbFirstFrame: Flow<RenderReceipt>`。
- FSM 的 ORB_RELEASE/PERIMETER 迁移必须以 `ORB_FIRST_FRAME_PRESENTED`（当前 session、Surface 匹配，延续 `WaterWorldProductionOrb.kt:787-794` 校验）为前置；首帧未到时允许 ORB_WAKE 氛围，但不得释放能量。
- Context 丢失（后台/Surface 销毁）后所有 GPU 资源版本作废，禁止复用旧 texture id；重建期间旧回执一律忽略。

---

## 8. 坐标链与真实鱼体几何（P0-03/P0-04）

唯一不可变变换链，每跳一个 Matrix + `geometryVersion`：

```
OriginalPhoto → DetectorBBox → InferenceROI → MaskCoordinates(576x768)
→ ProcessedMask → PhotoCoordinates(EXIF/采样/裁剪映射)
→ DisplayGeometry(ContentScale/裁剪) → Viewport/Orb/WaterLight/FishPath
```

- 新增 `PhotoCoordinateTransform`（纯 JVM 可测）：原图尺寸、采样尺寸、EXIF orientation、规划裁剪、显示矩形一次性建模；禁止执行器二次独立裁剪（与 KF00 F02 同类教训，但在 R1 模块独立落地）。
- 分层产物全部可导出：原始/处理 Mask、闭合/简化/显示 FishPath、BBox、ROI、接触点；能量事件继续携带 `pathMaskSha256/pathGeometryVersion/contactPoint`（`WaterLightEnergy.kt:164-178`）。
- 覆盖率三个分母分列：`maskCoverageOfPhoto / OfDetectorBBox / OfInferenceROI`，避免 0.5556 vs 26.66% 式口径混淆。
- 轮廓简化设上限（Hausdorff/面积误差阈值），鱼鳍关键点保留率纳入视觉指标；金光/水光只消费当前 `geometryVersion` 的路径。

---

## 9. 能量事务与 Result 视觉所有权（P0-06/P0-08 核心裁决）

### 9.1 Energy Transaction

每个能量事件以现有 `eventId` 为幂等键，事务状态：

```
VALIDATED(session/attempt/stage/geometry/sequence/path身份)
→ COMMITTED(状态机+能量状态原子应用)
→ RENDER_SUBMITTED(frameId)
→ RENDER_PRESENTED(pixelReceipt)
→ STAGE_ADVANCED
```

- 校验顺序固定：Session → Attempt → 来源阶段 → 目标阶段（`RecognitionSceneEventContract.targetStage`）→ geometry/resource 版本 → eventSequence/幂等 → 路径身份。
- 任一失败：`REJECTED(reason)` 落 Evidence，**不推进、不部分应用**；迟到回执（旧 frame/stage）归档为 `STALE_RECEIPT`，不回灌。
- 超时降级时由 FSM 发出 `TRANSACTION_CANCELLED`，渲染层停止对应动画并进入清理，避免“超时后真实 RETURN 又到达新阶段”的竞争。

### 9.2 单一视觉所有权（解决 Result 提前与 Orb 残留）

```mermaid
stateDiagram-v2
    [*] --> RECOGNITION_OWNER
    RECOGNITION_OWNER --> TEARDOWN: 名称稳定+余辉 / 显式降级 / 异常 / 用户退出
    TEARDOWN --> HOSTS_RELEASED: Orb/WaterLight/Gold/Glyph/ResultOverlay 释放并验证
    HOSTS_RELEASED --> RESULT_OWNER: SCENE_OWNER_TRANSFER 原子提交
    RESULT_OWNER --> RESULT_INTERACTIVE: Result首帧绘制回执
    RESULT_INTERACTIVE --> [*]
```

- `VisualOwnershipManager` 任一时刻唯一 owner；租约集合：`OrbHost、WaterLightHost、GlyphHost、GoldLayer、ResultPhotoOverlay`。
- **数据与可见性分离（对 `RecognitionDirectResultDeliveryContract` 的修正）**：
  - 识别成功后允许：结果快照持久化、Result 表单在隐藏层预组合/预测量、导航图提前创建目的地（route attach）。
  - 但 Result 表面**可见、可交互、可获取输入焦点**的条件统一为：
    `visualOwner == RESULT && hostsReleased == true && (residueSettledReceipt 或 degradedTeardownReceipt)`。
  - `isSnapshotReady`（`RecognitionResultRuntime.kt:180-206`）保留为“数据可提交/路由可预挂载”判定；新增 `isResultVisibilityAllowed(handoffState, ownership, teardown)` 作为唯一 UI 可见性裁决；删除/收敛 `formInteractionsEnabled` 的 `directResultReady` 短路（`:232-236`），不允许数据就绪单独使能覆盖层。
  - `RESULT_ATTACHED` 事务状态的置位必须后置于（或在同一原子事务内绑定）`SCENE_OWNER_TRANSFER`；`RecognitionResultHandoffConsumer` 的双提交+回滚机制（`:20-44`）扩展为包含 ownership/host-release 条件。
- 降级/异常/取消也必须产出 `teardownReceipt`：取消动画 → 移除 Orb GL host 与 WaterLight → 清理过期 Surface/覆盖层 → 视图树无对应节点 + 采样区域残留像素低于阈值 → 才允许 Result。`RecognitionResultPhotoEnergyOverlay` 的生命周期绑定 RESULT_OWNER，识别取消时立即移除。
- 验收不得只看日志：需要 View 层级检查 + Result 区域无 Orb 像素残留的自动截图比对。

---

## 10. 六秒性能关键路径（P0-09）

### 10.1 并行重叠后的预算模型

真机字段证据：Photo→FishPath ≈ 3295ms（模型/后处理，起点口径不同，仅作量级）；Orb 首帧 1791ms；Glyph 82 项 16.8s（异常路径，生产化后消除）。

```mermaid
gantt
    title T0 后关键路径(目标排程, 非承诺值; 以实测为准)
    dateFormat X
    axisFormat %Lms
    section 数据链
    几何/Detector/Classifier/MagicTouch/Mask/FishPath :0,3300
    section Orb(与模型并行)
    Surface+GPU上传+首帧 :0,900
    WAKE/RELEASE/PERIMETER(首帧后) :900,700
    寻鱼(可先到BBox) :1200,500
    section 鱼体尾部(Mask后流式)
    轮廓A/B/C流式+金光 :3000,900
    回归+解体 :3900,500
    凝字+名称稳定+余辉 :4400,900
    section 交接
    宿主释放/所有权/Result首帧稳定 :5300,700
```

- 现有阶段最小时长串行合计 6000ms 且位于 FishPath 之后是**结构性不可达**的根因之一。R1 改为：
  1. Orb 段、BBox 寻鱼段与模型链并行；
  2. CONTOUR_A/B/C 随 Mask/轮廓流式产出推进，不各自固定 450ms 空等；
  3. 金光/回归/解体/凝字在 6s 总预算内分配压缩预算（预算表在 Round04 用实测校准，冻结后写入合同，不允许为达标删阶段）；
  4. Result 表单在动画期间隐藏预组合，交接即首帧，消除 Result 测量/ inflate 串行。
- **终点严格定义**：`resultStableTimestamp` = RESULT_OWNER 取得、Orb 等宿主释放验证通过、Result 首帧绘制且表单可交互。后台保存/Evidence ZIP/日志上传不算 Result Stable 之后的用户阻塞，但保存读回是独立验收项。
- 模拟器（尤其软件渲染）达不到 6s 是预期内：必须输出完整时间线、关键路径与瓶颈分类（模型/GPU/CPU 光栅/IO/锁等待），状态记 `SOFTWARE_PERF_NOT_REPRESENTATIVE`；华为 CMS-AL20 真机数据由用户最后验收，**不得宣称真机 PASS**。

---

## 11. Bitmap / GPU / IO 生命周期（P0-10）

- 不可变数据（Mask 字节、FishPath、照片 Bitmap）跨模块共享同一引用 + 引用计数；缓存有界（条数/字节双上限），淘汰只释放引用。
- 禁止 `recycle()` 仍可能被 Compose/Canvas/Shader/HardwareBuffer 使用的 Bitmap；绘制层使用 `asImageBitmap()`/硬件位图时所有权移交明确。
- 临时数组（Mask IntArray、像素统计）使用有界对象池；Mask 不做 PNG 编码→解码往返，直接传递紧凑字节/RunLength。
- PNG 编码、SHA256、Evidence ZIP、logcat 抓取全部在 IO 调度器；Evidence 队列满时丢弃/降级**证据**并计数，不得阻塞动画或增加识别延迟。
- 每轮压测：连续滑动/快切/后台/低内存/退出重进；采集 PSS、Java/Native Heap、Graphics、GL 纹理与 Buffer 数、崩溃/ANR/recycled bitmap 日志。

---

## 12. Evidence Capture 协议（P1-11）

- 26 个检查点每个在 Session 创建时生成独立 `CaptureTicket(checkpointId, expectedStage, expectedGeometry/resourceVersion)`，状态机进入匹配帧且 RenderReceipt 呈现后，由 TicketBus 异步抓帧（PixelCopy/帧回调），**不 arm 一次性 Gate、不阻塞阶段、不要求阶段等待截图**。
- Ticket 终态：`CAPTURED`（含 pixelHash/fileSha256/frameId）、`CAPTURE_FAILED`（原因）、`NOT_REACHED`（阶段未进入）、`NOT_REQUESTED`；禁止用其他阶段帧补 KF。
- 身份不匹配的帧记 `WRONG_FRAME_IDENTITY` 并继续等待该检查点的下一匹配帧，直到该阶段窗口关闭后 `NOT_REACHED`。
- Manifest 逐 ticket 记录 `sessionId/attemptId/stageId/frameId/geometryVersion/captureRequestTs/presentedTs/savedTs/filePath/sha256/status`。
- 保留现有 `RecognitionSessionEvidenceRecorder/ZipExporter` 作为落盘实现，替换其“Gate arm 才能截图”的耦合调度。

---

## 13. Result 编辑/保存/读回（P1-12）

- 以 `resultTransactionId` 幂等 `upsert`；字段至少：鱼种、照片引用、Mask/FishPath 资产引用、重量、长度、日期、地点、备注、置信度、引擎版本、创建/更新时间。
- 保存后从单一持久源（Room/Repository，以实际实现为准）同步重读比对；杀进程重启后再读；比较字段值与照片/Mask 文件 SHA。
- 识别页取消、超时降级、进程重建均不得回滚已 COMMITTED 的鱼获记录；缺重量/长度记录允许空值并在 UI 明确占位。

---

## 14. 模块修改清单（实施时按此开提交，禁止跨层大爆炸）

| 模块 | 新增（建议） | 修改 | 禁止事项 |
|---|---|---|---|
| recognition-runtime | `RecognitionSession.kt`、`RecognitionTimeline.kt`、`CoordinateTransform.kt`、`VisualOwnership.kt`（接口/状态）、`CaptureTicketBus.kt`（纯逻辑）、`PreparationGraph.kt` | `RecognitionSceneAnimationController`（推进条件/降级终态/事务取消）、`RecognitionGateDeadlinePolicy`（PRESENTATION 超时语义与预算）、`WaterLightEnergy`（frameId/resourceVersion envelope） | 不得让 Renderer/模型直接导航 Result |
| waterlight-renderer | `OrbResourceManager.kt`、`GlyphResourcePipeline.kt`、`GlyphOfflineManifest` 读取、`RenderReceipt` 统一类型 | `WaterWorldProductionOrb`（资源状态/首帧）、`OrbGlyphTransitionController/Renderer`（ready 硬前置/降级回调）、`WaterWorldProductionPreloader`（空闲触发）、TextMaskFactory（缓存/磁盘产物） | 不改四鱼/丝带/Glyph 原始视觉设计参数与参考资产 |
| recognition-ui | `VisualOwnershipManager.kt`、`ResultVisibilityPolicy.kt`、`DegradedTeardownCoordinator.kt`、`ResultReadbackVerifier.kt` | `YujianApp`（直达合同拆分为数据就绪 vs 可见）、`RecognitionResultRuntime`、`RecognitionResultHandoffConsumer`（ownership 条件）、`RecognizingScreen`（宿主释放/残留校验）、`RecognitionResultPhotoEnergyOverlay`（生命周期）、EvidenceRecorder/Policies（Ticket 化） | 不得用固定延时/帧数冒充绘制完成；不得针对鱼名硬编码 |
| app | 基准素材/设备测试、CI 装配、版本号 | 导航接线、androidTest | 不在未提交工作树出正式 APK |
| tools（或 buildSrc） | `glyph-offline` 生成/校验任务（如确认需要构建期产物） | — | 不把 38MB 资产无校验重复打包 |

每个行为变更配 JVM 合同测试；视觉/生命周期配 androidTest；测试断言只能加强，不能删除既有 Gate/能量/Handoff 测试来“转绿”。

## 15. 测试与验收计划

1. **JVM/Robolectric**：Session 过期隔离、状态机迁移与降级终态、能量幂等/乱序/迟到、所有权互斥与 teardown 条件、坐标映射（EXIF/采样/等比）、Glyph Manifest 分层哈希、26 ticket 状态机、保存读回模型。
2. **模拟器 androidTest（真实 APK + 真实鳜鱼素材）**：
   - 完整成功路径：T0→Mask/FishPath→Orb 首帧→寻鱼→轮廓→金光→回归→解体→凝字→名称稳定→余辉→宿主释放→Result。
   - 降级路径：模拟 Glyph 未就绪/GL 超时/无 Mask/慢解码/快切/后台/低内存，验证无 Orb 残留、无串卡、无 recycled bitmap、Result 可交互。
   - Result 保存→重读→重启再读。
   - 26KF 全 ticket 报告（不要求全 CAPTURED，但状态真实、NOT_REACHED 有原因）。
3. **视觉量化**：Orb 占屏比/首帧、轮廓 IoU 与边界偏差、光效覆盖、Glyph 笔画完整度、帧间亮度突变、阶段时长、Result 几何跳变、交接后残留像素；逐帧人工复核对照 `tab3_glyph_six_frames.png` 与真机录屏。
4. **性能**：统一 timeline JSON + 关键路径；PSS/Graphics 曲线；软件渲染显式标记。
5. **CI/交付**：clean HEAD、Commit/Tree、APK SHA256、CI run、Evidence ZIP、`GLYPH_ASSET_AUDIT.*`、四轮报告、6s 时间线、26KF 报告、Result 读回报告、华为待验清单。

## 16. 四轮执行与退出标准（与用户合同对齐）

- **Round01 资源与首帧**：82 项审计/Manifest 哈希；固定资源生产化方案落地；Orb 空闲/并行预热与首帧前置；时间线 + 录屏。未达“首帧先于 RELEASE”不进入 Round02。
- **Round02 几何与能量**：坐标链统一、FishPath 校准、水光/轮廓/金光真实回执、能量事务无 mismatch 污染；对照素材证据。
- **Round03 凝字与 Result**：解体凝字连续或干净降级；所有权原子交接；Orb/Overlay 零残留；Result 首帧与可交互回执。
- **Round04 性能/Evidence/持久化/交付**：关键路径优化、内存、26KF、保存读回、全量测试、CI、唯一 APK 与 Evidence ZIP。未通过项继续 R5/R6，不因轮次结束而放行。

## 17. 已裁决的架构冲突（防止回潮）

1. “SOFT 超时降级推进” ≠ “视觉成功”：降级必须走 teardown→Result，不得继续播放并记录成功。
2. “数据/路由就绪” ≠ “Result 可见”：隐藏预组合允许，可见性必须等所有权与宿主释放。
3. “CPU 资源完成” ≠ “GPU 上传” ≠ “Surface 呈现” ≠ “像素稳定”：统一 Receipt，禁止合并状态。
4. “逐阶段固定时长” ≠ “6s 总预算”：并行重叠 + 总预算压缩，不跳阶段、不改 T0。
5. “Evidence 完整” 不能以阻塞动画为代价：Ticket 异步订阅，缺失如实标记。
6. “缓存命中/进程内 LRU” 不能替代固定资产生产化：通用层离线化，动态层有磁盘/内存两级与版本哈希。
