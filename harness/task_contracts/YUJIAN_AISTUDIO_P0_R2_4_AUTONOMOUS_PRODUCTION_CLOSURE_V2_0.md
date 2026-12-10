# CodeX｜Yujian_App_Aistudio P0 R2.4 完整生产交付 Goal V2.0

**失败复现先行 × Result 独立终态 × Timing 终局修复 × Native 内存治理 × SlimSAM 自主性能优化 × 量化验收合同 × 自动修测循环 × 独立验收 × 最优版本保护 × APK 交付**

---

## 0. Goal 身份与执行授权

| 项目 | 冻结定义 |
|---|---|
| Goal ID | `YUJIAN_AISTUDIO_P0_R2_4_AUTONOMOUS_PRODUCTION_CLOSURE_V2_0` |
| Repository | `pan277942135/Yujian_App_Aistudio` |
| Target Branch | `main` |
| 开发环境 | Codex Cloud · Yujian_App_Aistudio |
| 执行模式 | Goal-Driven Autonomous Development |
| 开发方式 | 自主开发、测试、修复、优化及持续验收 |
| 历史失败基线 | `86ba5a89327c615932ba575184a2ab11aba789fe` |
| 最终物理验收设备 | HUAWEI CMS-AL20 / Android 16 / API36 |
| 物理设备验收责任 | 用户 |
| 软件开发与工程验收责任 | Codex |

本 Goal 替代此前 WorkBuddy 普通 R2.4 执行指令。

继承 R2.1、R2.2、R2.3 已经验证有效的产品代码、工程资产、测试及故障证据，不从零重建工程。

本 Goal 不是单轮代码修改任务，而是具有明确产品终点和验收条件的持续自主开发任务。

### 0.1 Codex 自主权限

在本 Goal 边界内，授权 Codex：

- 自主走查完整生产调用链。
- 自主验证及修正此前的根因判断。
- 自主决定技术架构和实现方式。
- 自主重构必要的生产模块。
- 自主设计并实施测试。
- 自主进行性能和内存优化。
- 自主分析测试失败并实施修复。
- 自主比较多个技术方案。
- 自主淘汰无效或发生回归的方案。
- 自主保护最优有效版本。
- 按仓库现行治理规则提交 Main。
- 自主完成 APK 构建、验证和交付。

不需要针对每个函数、文件、锁、线程参数或测试实现向用户申请确认。

但不得擅自改变本 Goal 冻结的产品体验、模型权威、质量标准、安全约束及交付条件。

### 0.2 Goal 持续执行原则

只要仍存在可独立解决的软件缺陷、未完成的必要测试或未闭环的生产链路，就继续执行当前 Goal。

不得因为完成一次代码修改、一次 Commit、一次构建或一次测试而结束 Goal。

不得将本轮能够解决的问题拆成新的 R2.5、R2.6 等补丁任务。

---

# 1. 唯一产品目标

完成一个真正可使用、稳定、快速、可诊断的 AI 鱼获识别产品。

最终用户体验：

**拍照或选图 → AI Orb 激活 → 水光释放 → 图片四周动态水光 → 真实鱼体定位及绘制 → 金光完成 → 进入完整 Result → 编辑及保存鱼获。**

必须同时解决：

1. Result 完整表单不显示。
2. SlimSAM 识别耗时过长。
3. 真实 Timing 数据无法进入最终 Evidence ZIP。
4. Native 内存占用过高及潜在并发安全风险。
5. 单元测试通过但实际产品仍失败的验收脱节问题。

最终目标不是生成更多日志、报告、文档和测试，而是通过这些工程能力实现真实产品交付。

---

# 2. 产品与技术边界冻结

## 2.1 必须完整保留的产品视觉

以下能力必须保留，不允许发生功能或视觉回归：

- 照片入场与稳定展示。
- AI Orb 激活。
- Orb 原有材质、内部能量、自转、呼吸及发光。
- Orb 向照片释放的水光。
- 水体焦散和动态水体光学效果。
- 图片四周有机动态水光。
- 水光向鱼体传播。
- 基于真实 Mask 的鱼体轮廓。
- PStar 与 FishPath。
- CONTOUR_A/B/C 真实鱼体绘制。
- FISH_GOLD_PEAK 金光。
- 鱼体稳定展示及必要的水光收尾。

不允许为了缩短识别时间而删除上述效果、降低视觉质量、使用静态图片替代或缩短冻结的必要展示时间。

## 2.2 唯一暂缓集成的功能

继续暂停：

**AI Orb → 鱼种名称揭晓转场。**

具体包括：

- Orb 球体解体。
- Orb 解体粒子向中文字形汇聚。
- 中文粒子凝字。
- 专属于上述动画的 Glyph 揭晓与完成门禁。

等待 AI-Orb-Demo 独立开发及用户高保真验收完成后，再进行集成。

保留原有代码、资源、Renderer 接口、Glyph 资产及历史合同。

不得破坏未来集成能力。

当前 Result 正常显示鱼种名称，不依赖上述动画。

## 2.3 真实模型及 Mask 合同

保留现有：

- Detector 模型。
- Classifier 模型及15类鱼种合同。
- SlimSAM 模型权威。
- 模型输入输出规格。
- Photo / Session / Attempt 身份合同。
- Mask Quality Gate。
- Geometry Trust。
- Mask SHA256 校验。
- Contour 闭合验证。
- FishPath 真实绑定。

允许优化执行调度、线程、内存、缓存、推理配置及等价后处理实现。

未经用户批准及独立模型准入，不得更换生产模型权重或改变模型输入规格。

禁止：

- BBox 超椭圆伪 Mask。
- 固定鱼体轮廓。
- 固定中文鱼名。
- 使用旧照片 Mask 或 Embedding 冒充本次识别。
- 降低 Mask 质量门槛。
- 将模拟推理标记为真实模型推理。

## 2.4 既有埋点资产保护

不重新开发已有 SlimSAM Timing 系统。

继承 R2.2/R2.3：

- SlimSAM Runtime Event。
- Evidence Recorder。
- Timing Provider。
- 六份性能分析报告。
- PHOTO_GEOMETRY_TRANSITION。
- PhotoGeometryFingerprint。
- Namespace 几何身份区分。
- Native Memory Telemetry。
- 已有测试及完整性校验能力。

本轮负责修复真实生产接线、统一数据权威、补齐必要缺口并验证实际导出。

不得创建另一套平行埋点系统来掩盖旧系统未闭环的问题。

---

# 3. Phase 0｜环境准入与 SOURCE LOCK

## 3.1 云环境准入

使用已经配置的 Yujian_App_Aistudio Codex 云环境。

开始前必须核实：

- Aistudio 独立控制面整改状态。
- 云环境实际发布及可用状态。
- GitHub 仓库读取和授权写入能力。
- JDK、Gradle、Android SDK、Build-Tools。
- 必要模型与资源完整性。
- 本地工作区与远端 Main 的一致性。
- Control Plane Admission。

继承仓库现有控制面，不重建新的治理体系。

若独立控制面整改尚未完成，按既有授权完成或接续其准入工作。

不得将 Yujian_App 仓库的动态 Work 状态直接覆盖到 Aistudio。

不得合并无关 Git 历史。

不得绕过 Admission。

如果其他 Codex 或 WorkBuddy 任务正在修改 Main，先解决写入协调问题，避免并行修改产生覆盖。

## 3.2 历史失败基线

历史失败源码：

`86ba5a89327c615932ba575184a2ab11aba789fe`

历史失败 APK：

`77079437ce2cbafba2dc1e9e5e23985190e8fa43fbe45667bf20513867d49bae`

APK 字节数：

`172977911`

历史故障证据：

`YuJian_Recognition_Evidence_4bd0118341ca.zip`

历史关键观测：

| 指标 | R2.3 失败基线 |
|---|---:|
| 鱼种 | 鳜鱼 |
| 分类置信度 | 82.88% |
| Mask 处理耗时 | 11.291s |
| SlimSAM 内部 RESULT_READY | 10.625s |
| PATH_TO_FISH 等待 | 10.675s |
| 可信 Mask | GOOD |
| 闭合轮廓 | 149点 |
| Native Heap Allocated | 约3.36GB |
| Process PSS | 约2.30GB |
| Result 表单 | 未显示 |
| Result 状态 | 未完成 |
| slimsam_timing.jsonl | 缺失 |
| 性能报告 | NO_DATA |
| 埋点性能目标 | NOT_MEASURED |

以上属于历史观测，不得直接当成本轮测量结果。

Native Heap 数据不是已经证明的整个运行周期峰值，也不代表已确认发生内存泄漏。

Evidence 导出时的19.549秒不是正常完成的端到端识别耗时。

## 3.3 最新源码权威

必须拉取实际最新 Main。

如果 Main 已经包含后续独立控制面整改，则以最新有效 Main 为开发起点。

不得将历史失败基线误当成强制回退目标。

保留：

- 历史失败源码。
- 历史 APK 身份。
- 原始 Evidence。
- 当前有效生产代码。
- 当前控制面版本。

若原始 Evidence 在 Codex 环境不可读取，必须明确记录缺失范围，并使用已有可验证的源码和测试输入开展能够独立完成的工作。

不得伪造原始附件或其内容。

---

# 4. Phase 1｜失败复现先行

这是 Goal V2.0 的强制前置阶段。

此前多轮失败的原因之一，是开发完成后只验证局部组件，而没有验证用户实际操作经过的完整生产调用链。

本轮必须先建立能够发现历史故障的验收测试，再实施修复。

## 4.1 必须覆盖的历史故障

### F01｜Result 表单隐藏

复现条件：

- DIRECT_RESULT_MODE_V1。
- 真实有效的识别结果快照。
- 不执行 Orb 解体及 Glyph 凝字。
- 旧 ORB_RETURN 或 Reveal Stage 未完成。
- Result Host Present Fence 不可用。

必须捕获：

- 鱼名可显示。
- 表单仍不可见或不可交互。
- Result 未完成真实业务终态。

### F02｜Result 导出 Timing 丢失

复现条件：

- SlimSAM Timing 生产者已产生事件。
- Processing 页面正常进入 Result。
- 用户从 Result 页面导出 Evidence。

必须捕获：

- 模型事件存在。
- 最终 ZIP 无 slimsam_timing.jsonl，或缺少当前 Attempt 有效事件。
- 性能报告无法根据真实数据计算。

### F03｜Native 并发竞争

覆盖：

- prepare 和 generate 交叉执行。
- 同键 Embedding 请求合并。
- 不同身份请求争用 Native Gate。
- Native BUSY。
- 取消、超时、Session 关闭和内存回收。

验证 R2.3 拆锁后是否存在合法请求被错误拒绝、资源竞争、迟到回执或生命周期失效。

该项是待验证风险，不能预先宣称已复现真实设备故障。

### F04｜性能不可观测及高内存

建立能够独立测量：

- Encoder。
- Decoder。
- Embedding Cache。
- Native Admission。
- 后处理。
- Native 资源生命周期。

使用历史11.291秒和3.36GB采样值作为调查参考。

没有同环境真实基准，不得宣称已经复现这些精确数值。

## 4.2 失败复现验收合同

对每个故障明确记录：

- 旧版本实际行为。
- 触发条件。
- 生产调用路径。
- 对应断言。
- 旧版本失败证据。
- 修复后通过证据。

优先使用历史源码运行 RED 测试。

如当前云环境不能执行历史 APK 或 Android Runtime，必须说明实际复现层级，使用生产组件集成测试验证能够复现的故障。

不得将纯静态分析写成真实运行复现。

修复测试不能仅针对最终实现编写一组永远通过的断言。

必须证明测试能够识别历史故障或在故障重新注入时失败。

---

# 5. Phase 2｜Result 独立终态与完整表单恢复

## 5.1 产品目标

完整恢复真实 Result 页面。

当前 DIRECT 模式必须具有独立、合法、可终止的结果交付路径。

不能再停留在 ORB_RETURN 并依赖旧 Glyph 动画继续推进。

## 5.2 已知代码入口

以下为重点调查入口，不是限制实现方式：

- RecognitionSceneAnimationController。
- RecognitionResultDeliveryMode。
- RecognitionResultRevealCoordinator。
- RecognitionResultScreen。
- RecognitionResultComponents。
- RecognitionResultHandoffMilestoneEffects。
- RecognitionResultHandoffConsumer。
- RecognitionRevealSessionStore。
- YujianApp。

已知历史缺陷：

1. Controller 将 DIRECT 模式停留在 ORB_RETURN。
2. Coordinator 表单可见性及交互仍依赖旧动画阶段。
3. Screen 的 directStaticResult 未成为完整业务交付权威。
4. RESULT_HANDOFF_SKIPPED_BY_DELIVERY_MODE 只记录跳过旧动画，没有证明完整 Result 交付。
5. Present Fence 失败可能干扰普通 Result 展示。

Codex 自主选择必要重构方式。

不强制必须新增某个指定类、枚举或布尔变量。

## 5.3 独立交付合同

DIRECT 模式必须具备等价于以下状态的真实业务过程：

```text
真实鱼体绘制及金光完成
          ↓
识别场景合法结束
          ↓
有效 Result Snapshot
          ↓
Result 交接
          ↓
完整 Result 内容绘制
          ↓
表单交互可用
          ↓
Result 正常终态
```

不允许使用 ORB_RETURN 自循环充当正常终态。

不允许为了显示表单而跳过结果身份及业务事务校验。

不允许仅修改 Alpha、Visibility 或 InteractionsEnabled 掩盖状态机问题。

## 5.4 完整 Result 功能

保持原有产品设计及表单字段。

正常成功路径必须满足：

- 页面标题为「识别结果」。
- 显示正确原始照片。
- 显示真实 Classifier 对应的中文鱼名。
- 显示修改鱼种入口。
- 显示原有完整鱼获表单。
- 长度、重量、地点、备注等既有字段正常呈现。
- 表单可滚动、输入和编辑。
- 原有保存操作可用。
- 修改鱼种功能正常。
- 返回、取消及异常恢复正常。
- 保存后能够实际回读持久化鱼获记录。

未点击保存不应阻止识别 Result 正常完成。

但必须在独立保存测试中真实执行保存和回读，不能只检查按钮存在。

## 5.5 动画与业务解耦

在 DIRECT 模式下：

- 不启动 Orb 解体。
- 不启动 Glyph 凝字。
- 不等待旧 Glyph Render Receipt。
- 不等待仅属于旧揭晓动画的 RESIDUE_SETTLE。
- 不等待旧 Orb→Glyph Reveal Clock。
- 不因 Present Fence 不可用而隐藏完整表单。

需要保留的独立水光收尾必须正常执行。

旧动画合同作为 LEGACY 模式保留。

未执行的动画阶段明确标记为不适用或按 DIRECT 模式跳过，不得伪造完成回执。

## 5.6 Result 完成证据

Evidence 必须证明以下业务事实真实发生：

- Result Snapshot 身份验证通过。
- Result 导航接受。
- Result 完整内容已绘制。
- 表单真实可见。
- 表单已具备交互能力。
- DIRECT Result 正常结束。
- 保存事务成功及回读结果（实际执行保存时）。

事件名称由 Codex 按现有 Schema 自主选择。

事件必须由实际行为的生产者产生。

不能由上游根据预计状态提前声明完成。

必须区分：

- 导航成功。
- Compose 内容挂载。
- Frame Commit。
- PixelCopy Verified。
- SurfaceFlinger Presented。
- 真实业务交互完成。

任何一种呈现证据均不得冒充另一种。

### Phase 2 完成门

只有生产路径测试证明完整 Result 可见、可编辑、可保存，并且在 Present Fence 失败条件下仍能正常交付，才允许标记：

`DIRECT_RESULT_SOFTWARE_CLOSURE_PASS`

---

# 6. Phase 3｜Timing 导出终局修复

本阶段是不可遗留的强制任务。

不重新开发已有埋点，而是修复实际生产数据链。

## 6.1 已确认的历史断点

R2.3：

- SlimSamRuntimeManager 已经能够产生真实 Timing Event。
- Processing 导出入口传递了 Timing Provider。
- Result 导出入口未传递对应 Timing 数据。
- Recorder 镜像依赖识别页导出操作。
- 页面切换后实际导出的性能数据为空。

历史结果：

- slimsam_timing.jsonl 缺失。
- 六份性能报告无有效数据。
- acceptance_targets.json 无法计算真实性能结果。

必须以最新代码重新核查上述断点。

## 6.2 数据权威合同

所有模型性能数据必须具备贯穿完整识别 Attempt 的统一数据来源。

要求：

1. 模型运行产生真实事件时即建立身份关联。
2. 不依赖用户点击导出才开始采集。
3. Processing → Result 不丢失。
4. 页面重组或销毁不丢失。
5. 重复导出不重复计算事件。
6. 不混入其他 Session 或 Attempt。
7. 关键事件不会因普通缓冲区清理而提前消失。
8. 导出能够获得一致性数据快照。

允许复用 Recorder 镜像、Runtime Event Store 或其他等价方案。

Codex 自主决定如何实现。

## 6.3 全部实际导出入口

全仓审查 Evidence Exporter 的所有生产调用者。

至少覆盖：

- Processing 导出。
- Result 导出。
- Recognition Issue 导出。
- Mask 失败后导出。
- 超时或取消后导出。
- 连续识别后的导出。
- 同一 Attempt 重复导出。

所有入口必须使用一致的真实 Attempt 数据。

不能只修复当前发现的一个 Result 调用点，而遗漏其他入口。

## 6.4 必须取得的性能数据

至少能够独立分析：

- Model Session 初始化。
- PREWARM。
- IMAGE_PREPROCESS。
- VISION_ENCODER。
- EMBEDDING_CACHE。
- SINGLE_FLIGHT。
- Native Admission Wait。
- MASK_DECODER。
- MASK_POSTPROCESS。
- LCC。
- CONTOUR。
- MASK_PNG_WRITE。
- MASK_SHA_VERIFY。
- MASK_TRUST_GATE。
- TRUSTED_MASK_READY。
- Result 交付及实际可交互时间。

真实执行的阶段必须有可配对的事件及独立耗时。

缓存命中时允许 Encoder 未重新运行，但必须有真实 Cache HIT 证据。

区分不同时间基准。

不得简单累加相互嵌套或并行执行的阶段耗时。

## 6.5 Evidence 完整性硬门

正常完成 SlimSAM 实际推理的 Attempt：

`logs/slimsam_timing.jsonl`

必须真实存在且包含当前 Attempt 的有效事件。

R2.3 已有六份性能报告必须能够从原始事件独立复算。

正常成功运行不得出现：

- NO_EVENTS_RECORDED。
- SLIMSAM_TIMING_EMPTY。
- 所有性能报告 NO_DATA。
- 本来已执行的模型阶段全部 NOT_MEASURED。

未执行的测试或确实不适用的阶段必须诚实标记。

P50/P95 样本不足时允许 NOT_MEASURED，但不能因此忽略单次真实耗时。

失败包允许导出，必须明确标记 Evidence 不完整及实际缺失原因。

不能为了强制完整性而禁止用户导出故障证据。

## 6.6 终局验收

测试必须实际覆盖：

生产 Timing Producer → Attempt 数据持有者 → Processing/Result 页面切换 → 用户实际导出入口 → ZIP → 独立解析器。

不能仅验证 Exporter 的工具函数。

不能只使用手工注入的 Timing Event 宣称真实模型埋点通过。

当前环境具备实际模型运行条件时，必须执行真实模型并验证导出。

否则必须明确区分生产接线的软件验收与物理设备真实采集验收。

### Phase 3 完成门

只有全部生产导出入口通过集成测试，真实可运行路径的 Evidence 已独立验证，且没有已知数据接线缺陷，才允许标记：

`TIMING_EXPORT_SOFTWARE_CLOSURE_PASS`

**发现任何现有埋点问题，必须在当前 Goal 内修复、回归并重新构建。不得另行遗留一个埋点修复 Work。**

---

# 7. Phase 4｜Native 安全、内存与 SlimSAM 自主性能优化

本阶段不预先冻结具体实现方案。

由 Codex 基于真实数据进行技术选择。

## 7.1 并发安全目标

R2.3 移除了 generationMutex 和 prepare/generate 外层 operationMutex。

此前报告认为 Native Gate 已经能够保证串行，因此外层锁完全冗余。

该推论尚未得到完整生产并发验证。

已知 Native Gate 在 BUSY 情况下可能拒绝准入，而不是自动排队。

本轮必须建立可验证的生产并发与生命周期安全合同：

- 正常同一 Attempt 的 Embedding 计算不重复。
- 合法请求不因短暂 Native BUSY 而无意义失败。
- 请求能够安全等待、取消或按 Deadline 结束。
- 不使用已关闭的 Session。
- 不发生重复释放。
- 不发生非法 Native 并发。
- 不发生旧 Attempt 回执污染。
- 不发生 Session Generation 错误复用。
- 内存回收、Runtime 恢复及推理能够安全协调。

Codex 可以选择保留、恢复或重构必要的锁、队列、Lease、SingleFlight 及资源仲裁机制。

**目标是正确、安全、快速，而不是必须拆锁。**

不能用两个与生产 Runtime 无关的模拟 Coroutine 证明真实并发安全。

测试必须经过真实生产调度逻辑，必要时使用可控 Native Executor 测试替身；真实 ORT Runtime 测试单独标记。

## 7.2 Native 内存治理目标

历史真机观测：

- Native Heap Allocated：约3.36GB。
- PSS：约2.30GB。
- 观测位置：SlimSAM RESULT_READY 附近。

必须调查实际资源归属与生命周期。

重点包括：

- Vision / Decoder Session。
- ORT Arena 或其他执行内存。
- 输入输出 Tensor。
- DirectByteBuffer。
- Embedding Cache。
- Bitmap。
- Mask Candidate。
- LCC / Contour 临时数组。
- Native RunOptions。
- 取消、超时、回收及 Runtime Recovery。

根据实际结果实施内存整改。

不得预先认定 ONNX Arena 是唯一根因。

不得根据进程总 Native Heap 直接推算未测量的分配归属。

必须分别观察：

模型加载前、Session Ready、Encoder 运行期间及完成后、Decoder 完成后、Mask Ready、Result Complete、Attempt Released、下一轮识别。

区分：

- 推理期间的必要峰值。
- 合法的 Session 驻留。
- 可释放但尚未释放的资源。
- 真正的持续内存增长。
- 已确认的泄漏。

## 7.3 性能根因定位

以实际端到端关键路径为性能优化依据。

必须回答：

1. Encoder 实际执行时间。
2. Decoder 实际执行时间。
3. Session 初始化成本。
4. 图片预处理及 Tensor 构造成本。
5. Embedding 预热是否有效。
6. Cache 是否真实复用。
7. Native Admission 及锁等待成本。
8. 三候选 Mask 后处理成本。
9. UI 消费验证成本。
10. 内存压力及热状态是否影响性能。

不得继续将11秒全部归因于锁或 Vision Encoder。

必要的模型计算时间与可消除的工程开销必须分别统计。

## 7.4 自主优化权限

Codex 可以自主调查、实施和比较：

- Session 初始化及合理预加载。
- Embedding 预热时机。
- SingleFlight 与缓存复用。
- CPU 线程统一预算。
- Encoder / Decoder 独立线程策略。
- Detector / Classifier 与 SlimSAM 的资源调度。
- ONNX Runtime 可用执行配置。
- Native 内存和 Buffer 复用。
- Mask 候选提前筛选。
- LCC 与 Contour 等价优化。
- PNG、SHA 与可信几何结果复用。
- 经实际验证可用的硬件执行 Provider。

上述仅为调查方向，不是要求逐项机械修改的实现清单。

Codex 应优先选择真实数据证明收益最大的方案。

不得盲目改写所有模块。

不得凭虚拟机最快成绩确定华为设备的最优配置。

如果当前模型的真实计算成本已经成为主要硬件瓶颈，应如实提供证据，并提出独立 FishSeg-Lite 模型路线。

FishSeg-Lite 模型训练与生产替换需要独立批准，不得为完成本 Goal 擅自替换当前模型。

## 7.5 最优版本保护

每个有效性能候选都必须保留可追溯记录。

至少记录：

- Candidate ID。
- Source Revision。
- 采用的方案。
- 测试环境。
- 模型身份。
- 缓存工况。
- 性能指标。
- 内存指标。
- Mask 质量。
- 功能及视觉回归结果。

接受新版本的前提：

- 不破坏已通过的产品功能。
- 不降低 Mask 质量。
- 不引入并发安全风险。
- 不造成不可接受的内存回归。
- 在可比条件下取得性能收益或消除明确的正确性缺陷。

如果新方案更慢、内存更高或质量退化，自动撤回该方案的无效部分，并保留已验证成果。

采用正常版本控制方式保护最优版本，不 Force Push，不覆盖并行任务成果。

不能为了证明开发量而保留没有实际价值的优化。

---

# 8. 量化验收合同

所有量化指标必须明确测量环境、样本数、计时口径、设备状态、模型版本及证据来源。

不允许使用单次最佳值冒充稳定性能。

## 8.1 产品功能硬门

| 验收指标 | 必须达到 |
|---|---|
| 真实 Detector / Classifier | 正常 |
| 真实 SlimSAM Mask | 正常 |
| Mask 质量 | 不低于既有合同 |
| Orb 激活与水光 | 无回归 |
| 图片四周动态水光 | 无回归 |
| 真实鱼体绘制 | 无回归 |
| 中文鱼名显示 | 正常 |
| Result 完整表单 | 正常 |
| Result 编辑与修改鱼种 | 正常 |
| 实际保存及回读 | 正常 |
| DIRECT Result 永久阻塞 | 0次 |
| 旧 Glyph 专属门阻塞 DIRECT | 0次 |
| 假 Mask 或固定轮廓 | 0次 |

任何功能硬门未通过，均不得以性能改善为理由接受该版本。

## 8.2 短期性能目标

| 指标 | R2.4 真实设备目标 |
|---|---:|
| Detector / Classifier READY | 不低于现有基线表现 |
| SlimSAM Mask 处理 P50 | ≤10秒 |
| SlimSAM Mask 处理 P95 | ≤12秒 |
| 照片稳定至完整 Result 可交互 P50 | ≤14秒 |
| 有效 Result 交付至表单可交互 P95 | ≤1秒 |
| 正常同一 Attempt 重复 Encoder | 0次 |
| 错误身份缓存命中 | 0次 |
| 无法解释的额外 Native 等待 | 0次 |
| 已执行模型的必要 Timing 缺失 | 0次 |
| 正常识别 Result 重复导航 | 0次 |

以上是本 Goal 的真实设备性能验收目标。

未达到时必须继续执行有证据支持的优化，或者记录真实硬件、模型或基础设施阻断。

不得擅自降低目标获得 PASS。

## 8.3 统一计时口径

T0：照片稳定第一帧。

T1：Detector READY。

T2：Classifier READY。

T3：Embedding READY。

T4：SlimSAM RESULT_READY。

T5：Trusted Mask READY。

T6：FishPath READY。

T7：真实鱼体绘制及必要金光效果完成。

T8：有效 Result 导航接受。

T9：完整 Result 内容实际绘制。

T10：Result 表单交互可用。

端到端完成时间：

`max(T9, T10) - T0`

Mask 处理耗时必须同时提供：

- 分割任务开始至 Trusted Mask READY。
- T0 至 Trusted Mask READY。
- 真实 Encoder / Decoder 及相关关键路径分解。

避免通过推迟分割任务开始时间人为缩短报告中的 Mask 耗时。

不得将点击 Evidence 导出的时间当作正常识别完成时间。

## 8.4 内存及稳定性目标

| 指标 | 验收目标 |
|---|---|
| 连续真实识别 | 至少5轮 |
| OOM | 0次 |
| LMK | 0次 |
| Native Crash | 0次 |
| Session 生命周期竞争 | 0次 |
| 未释放 Native Lease | 0个 |
| 错误照片缓存复用 | 0次 |
| 无界缓存增长 | 0 |
| 不可解释的持续内存增长 | 0 |

Native Heap 优先争取降低到2GB以下。

2GB 作为高优先级内存调查线，不直接等同于已证明的设备安全上限。

高于该值时必须具备：

- 真实内存分布证据。
- 驻留资源解释。
- 连续运行稳定性。
- 已实施的内存治理。
- 可证明的优化限制。

未经验证的高内存风险不得标记为已解决。

## 8.5 性能基准协议

在相同环境下执行可比测试：

- 历史基线。
- 当前有效版本。
- 优化候选版本。
- 最终交付版本。

冷启动、暖 Session 新照片 Cache MISS、合法 Cache HIT 分开统计。

每种需计算 P50/P95 的主要工况至少10次有效运行，优先20次及以上。

记录全部失败样本，不得删除慢样本以制造性能改善。

当前云环境无法取得物理设备数据时，不得声称完成华为性能验收。

## 8.6 长期产品方向

以下仅为后续产品目标，不作为本轮擅自修改模型的授权：

- Trusted Mask 约3秒。
- 完整识别体验约8秒以内。
- Result 表单交付约500ms。
- Native Heap 争取控制在1.5GB以内。
- 连续20轮识别稳定。

如果现有 SlimSAM 无法支撑长期产品性能目标，应通过真实轻量模型开发实现，而不是降低分割质量。

---

# 9. Phase 5｜完整生产端到端验收

必须改变以往只通过独立组件测试的验收模式。

## 9.1 真实用户路径

```text
真实照片输入
    ↓
生产识别入口
    ↓
Detector / Classifier / SlimSAM
    ↓
真实 Mask / Contour / FishPath
    ↓
Orb 水光及真实鱼体绘制
    ↓
DIRECT Result
    ↓
完整表单可见
    ↓
编辑及保存
    ↓
持久化回读
    ↓
Result 页面导出 Evidence
    ↓
独立读取和验证 ZIP
```

不能通过拼接多个互不关联的组件 PASS 宣称端到端通过。

## 9.2 强制回归矩阵

| ID | 验收场景 |
|---|---|
| E01 | 原鳜鱼照片真实识别 |
| E02 | 同图重复识别 |
| E03 | 不同鱼种及不同照片 |
| E04 | Result 完整表单展示 |
| E05 | 修改鱼种、编辑及保存回读 |
| E06 | Present Fence 失败 |
| E07 | Result Timing Evidence 导出 |
| E08 | Processing Evidence 导出 |
| E09 | 连续五轮识别 |
| E10 | 快速取消并切换照片 |
| E11 | Native Admission BUSY |
| E12 | Mask 超时及失败 |
| E13 | 低置信度确认 |
| E14 | 内存回收及 Session Recovery |
| E15 | Geometry / FishPath 身份稳定 |
| E16 | Legacy Glyph 模式保留 |
| E17 | Evidence 重复导出及身份隔离 |

允许 Codex 自主扩展测试矩阵。

不得删除已有有效测试。

777项历史单元测试是回归基线，不是最终验收目标。

新增测试的价值由其能够识别的真实故障决定，而不是测试数量。

## 9.3 视觉验收

保留历史26KF合同。

针对 DIRECT 模式建立当前适用的关键帧验收关系。

原有 Orb 激活、水光、外围传播、鱼体绘制及金光必须有实际画面证据。

暂缓集成的 Glyph 专属关键帧明确标记 NOT_APPLICABLE。

不得用相同截图填充没有实际发生的阶段。

最终 Result 必须取得完整内容和表单的真实画面证据。

## 9.4 测试层级

明确区分：

- L0：静态代码、资源及模型合同。
- L1：单元测试。
- L2：生产组件集成测试。
- L3：真实 Android Runtime、实际模型及实际 UI 路径。
- L4：用户华为物理设备测试。

L0、L1、L2通过不能冒充L3或L4通过。

Robolectric、测试替身、桌面 ORT 等结果必须明确环境和适用范围。

---

# 10. Codex 云环境的执行策略

本项目当前以云端开发、软件测试、APK 交付和用户物理设备验收为主要工作方式。

## 10.1 当前无 KVM 的处理

若当前云环境没有 `/dev/kvm`：

- 不反复尝试长时间启动不可用的 API36 Emulator。
- 不将缺少 KVM 误判为 Android 源码错误。
- 完成全部可独立执行的软件测试。
- 完成实际可用的模型及性能验证。
- 完成 Debug APK、AndroidTest APK 编译。
- 完成真实生产接线及 Evidence 导出集成测试。
- 提供明确的物理设备待测清单。

如果实际环境存在可用 Android Runtime，则优先执行 L3 测试。

不得在环境阻断情况下伪造 Android Native 推理和画面呈现证据。

## 10.2 真机验收责任

Codex 不需要代替用户完成华为物理设备视觉验收。

但必须交付一个：

- 无需手工补代码。
- 无需重新接入埋点。
- 无需重新配置日志。
- 安装后可以直接识别。
- 能正常进入完整 Result。
- 能直接导出完整 Evidence。

的有效 APK。

真机测试用于确认真实设备表现，不应该再成为发现明显软件接线遗漏的唯一手段。

---

# 11. 独立验收机制

本 Goal 必须将开发完成与验收通过区分开。

## 11.1 开发职责

负责：

- 根因分析。
- 技术方案。
- 生产代码。
- 自动测试。
- 性能及内存整改。
- APK 构建。
- Evidence 生成。

## 11.2 独立验收职责

如果当前 Codex 环境支持独立审查 Agent，则使用独立 Agent 完成交付审查。

否则在同一任务中执行独立验证流程。

验收流程必须以最终候选源码、实际构建 APK、原始测试结果及 ZIP 为依据，不依赖开发阶段的完成声明。

至少检查：

1. 真实旧故障是否被测试捕获。
2. DIRECT Result 是否真正具备终态。
3. 是否仍有旧动画门影响完整表单。
4. 保存是否真实执行及回读。
5. 全部 Evidence 导出入口是否经过验证。
6. ZIP 中 Timing 是否真实非空。
7. 性能报告是否可复算。
8. Native BUSY、取消和资源释放是否安全。
9. 是否存在伪 Mask。
10. 是否降低了原有视觉效果。
11. 测试是否仅使用模拟中间状态。
12. 是否存在未解释的性能及质量回归。
13. APK 是否对应实际最终源码。
14. Admission 和 CI 是否真实通过。

必须从实际 ZIP 解压后验证内容和身份。

不能只检查文件列表存在。

## 11.3 验收拒绝规则

发现任何已知软件缺陷，拒绝当前候选版本。

自动返回相应开发阶段。

重新修改、测试、构建和验收。

不允许将独立验收阶段发现的问题简单列为下一轮待办，然后宣布当前 Goal 完成。

---

# 12. Goal 自主执行循环

执行顺序：

```text
Phase 0 环境准入与 SOURCE LOCK
               ↓
Phase 1 历史失败复现
               ↓
Phase 2 完整 Result 恢复
               ↓
Phase 3 Timing 终局闭环
               ↓
Phase 4 Native 安全与真实性能优化
               ↓
Phase 5 生产端到端回归
               ↓
          独立验收
          ↓      ↓
        失败     通过
          ↓      ↓
    自主定位修复   最优 APK
          ↓      ↓
      重新验收   用户真机 QA
```

每个开发阶段内部：

`定位 → 实施 → 针对性测试 → 回归 → Evidence → 评估 → 自动修复`

一个方案无效时，允许选择新的技术方案。

允许在符合业务依赖和安全条件时并行执行互不冲突的工作。

不得将所有阶段同时无序展开。

## 12.1 失败恢复规则

每次失败必须记录：

- 稳定 Failure ID。
- 实际失败证据。
- 当前 Source SHA。
- 已尝试方案。
- 新方案与旧方案的差异。
- 剩余阻断。

遵守仓库现行失败预算和恢复协议。

不因开启新任务或创建新 Commit 而清空既有失败记录。

如果现有恢复协议允许继续尝试不同根因方案，则自主继续。

达到恢复预算、连续无实质进展或出现真实外部阻断时，明确记录原因，不进行无限无效循环。

## 12.2 持久化执行状态

复用 Aistudio 现有控制面。

每个关键检查点必须保存：

- Goal 状态。
- 当前 Phase。
- 已通过 Gate。
- 未通过 Gate。
- 当前有效源码。
- 最优候选版本。
- 失败历史。
- 下一步可直接执行的动作。

环境中断、上下文压缩或执行预算耗尽后，应能够从当前真实检查点恢复，而不是从零重新分析全部项目。

---

# 13. 禁止虚假完成

以下情况一律不允许宣布 Goal 软件闭环通过：

1. 只恢复鱼名，没有恢复完整表单。
2. 只调整表单 Alpha，没有修复结果事务。
3. 只记录 RESULT_HANDOFF_SKIPPED。
4. 已知 Timing 导出入口仍然缺失数据接线。
5. 实际模型已经运行，但性能报告全部 NO_DATA。
6. 只增加日志，没有执行生产导出验证。
7. 只拆锁，没有验证 Native BUSY 和生命周期。
8. 只分析内存，没有实施必要资源治理。
9. 只增加测试数量，没有实际业务回归。
10. 使用假 Mask 提速。
11. 删除水光或真实鱼体绘制以提速。
12. 使用缓存命中冒充 Encoder 性能提升。
13. 使用虚拟机成绩冒充华为真机成绩。
14. APK 与最终源码不一致。
15. 有未解决的已知 P0 软件缺陷。
16. 通过删除、跳过或降低测试阈值制造 PASS。
17. 将尚未验证的功能描述为已完成。

---

# 14. Main、CI、APK 与 Evidence 最终交付

## 14.1 源码及治理

必须提供：

- 实际起始 Main SHA。
- Goal 最终 Main SHA。
- 最优有效候选 Source Revision。
- 主要修改 Commit。
- 生产变更清单。
- Control Plane Admission。
- Exact-head Android CI。
- 所有历史及新增失败项的处置结果。

遵守当前仓库 Mainline 规则。

不 Force Push。

不重写历史。

不擅自创建 Release 或修改仓库管理权限。

如果最终 Main 包含合法的状态检查点提交，必须明确区分产品构建 Source SHA 和最终状态 HEAD，证明其符合仓库现行身份规则。

## 14.2 APK

必须交付：

- 最终 Debug APK。
- AndroidTest APK（工程支持时）。
- APK 字节数。
- APK SHA256。
- Source Revision。
- Build Timestamp。
- 模型 SHA256。
- APK 签名验证结果。
- 实际可用下载链接。

必须核验：

- APK 内嵌源码身份。
- 测试所使用的 APK 身份。
- 独立 APK 与交付 ZIP 中的 APK 哈希。
- 上传后制品的真实可下载性。

不能只提供 GitHub Actions 首页。

不得提供过期制品链接或未经核验的下载地址。

## 14.3 Evidence

至少保留：

- build_info.json。
- device_info.json。
- manifest.json。
- recognition_events.jsonl。
- model_inference.jsonl。
- mask_runtime.jsonl。
- slimsam_timing.jsonl。
- result_handoff.jsonl。
- stage_timeline.jsonl。
- Native 生命周期及内存证据。
- Geometry Transition 记录。
- 六份已有性能报告。
- Native 内存分析报告。
- Result 完整交付证据。
- 原始 Mask 及身份元数据。
- 当前适用的真实关键帧。
- 完整性校验结果。

允许按照现有 Schema 调整文件组织。

不得减少必要的真实证据内容。

实际未运行的项目必须明确标记 NOT_RUN 或 NOT_MEASURED。

不得创建虚假运行数据来满足文件清单。

## 14.4 最终报告

最终报告只需要清晰回答：

| 事项 | 必须报告 |
|---|---|
| Result 表单为什么曾经缺失 | 已证实根因及修复 |
| Result 是否完整交付 | 真实测试和回执 |
| Timing 为什么曾经缺失 | 已证实断点及修复 |
| ZIP 是否真正有性能数据 | 实际导出及独立校验 |
| Native 并发是否安全 | 测试结果及限制 |
| 3.36GB 内存问题 | 实际归因及治理结果 |
| SlimSAM 优化 | 实测耗时及候选对比 |
| 原视觉是否回归 | 实际证据 |
| 还有什么未完成 | 精确列出 |
| 最终 APK | 可下载链接及 SHA256 |

不要输出大量重复的开发过程描述。

重点呈现产品达成情况、实际量化结果、未完成问题和下一步动作。

---

# 15. Goal 完成状态及终止条件

## 15.1 软件闭环完成，等待用户真机 QA

状态：

`R2_4_GOAL_SOFTWARE_CLOSURE_PASS_DEVICE_QA_PENDING`

仅在以下条件同时成立时允许使用：

- Phase 0 准入通过。
- 已知故障已建立有效回归测试。
- Result 完整生产业务逻辑通过。
- 表单、编辑、修改鱼种、保存及回读测试通过。
- 全部 Timing 导出入口集成验收通过。
- Native 调度及生命周期软件测试通过。
- 已实施实际性能及内存整改。
- 原有 Mask 质量和视觉合同没有已知回归。
- 独立软件验收通过。
- Exact-head Admission / CI 通过。
- 最终 APK 已交付并完成身份核验。
- 不存在已知未解决的 P0 软件缺陷。

真实设备尚未测量的项目必须明确保留。

Goal 不得标记为最终完成。

## 15.2 真机完整生产闭环完成

状态：

`R2_4_GOAL_FULL_PRODUCTION_CLOSURE_PASS`

仅在收到最终 APK 对应的华为真实 Evidence，并证明以下全部成立后允许使用：

1. 真实 AI 识鱼正常。
2. Orb 激活及完整水光正常。
3. 图片四周动态水光无回归。
4. 真实鱼体绘制及金光正常。
5. Result 完整表单正常。
6. 编辑、修改鱼种及保存正常。
7. Timing 数据完整且可复算。
8. Native 内存与连续识别稳定性通过。
9. 性能达到本 Goal 冻结的真实设备目标。
10. APK、源码、CI 与 Evidence 身份一致。

用户真实设备仍有故障时，继续当前 Goal。

不得要求用户重新制定一个同类 Work 才开始修复。

## 15.3 部分完成或阻断

允许：

`PARTIAL`

`INFRA_BLOCKED`

`USER_DEVICE_QA_PENDING`

`USER_DECISION_REQUIRED`

必须提供具体原因及解除条件。

以下情况才允许结束当前执行或等待外部输入：

- 所有目标已经达到。
- 所有独立软件任务已完成，只剩用户物理设备验收。
- 真实外部阻断，且不存在可继续执行的独立工作。
- 需要用户批准修改模型、产品目标、质量合同或其他冻结边界。
- 达到既有失败恢复预算或执行资源上限，并已保存可恢复检查点。

不得以普通技术实现选择作为需要用户决策的理由。

---

# 16. 最终启动指令

现在开始执行：

`YUJIAN_AISTUDIO_P0_R2_4_AUTONOMOUS_PRODUCTION_CLOSURE_V2_0`

以实际最新 Main 为唯一开发起点。

先完成环境准入和失败复现，再持续推进开发、测试、修复、性能优化及独立验收。

不要只生成开发计划或 Goal 文档。

不要只完成一轮修改。

不要因为单元测试数量增加而宣布产品完成。

不要把完整表单恢复、Timing 导出修复或能够独立完成的 Native 安全问题留给下一轮。

在不改变本 Goal 冻结产品目标和验收合同的前提下，允许你自主选择最佳技术路线。

**保留完整 Orb、水光、图片外围动态效果及真实鱼体绘制；继续暂缓 Orb 解体及中文凝字；恢复完整 Result；实现可靠 Evidence；优化 SlimSAM；治理 Native 内存；交付最优、可直接进入真实设备验收的 APK。**

只有实际验收证据决定 Goal 是否完成。