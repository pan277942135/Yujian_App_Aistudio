# 《CodeX｜渔见 AI 识鱼生产架构重整 Goal V2.1 FINAL》

## 唯一 Tab3 四鱼 Orb × 双旧 Orb 全量删除 × Main 控制面最小重构 × 独立功能分支开发 × 单一生产状态机 × 单场景13阶段连续演化 × Glyph 预热生产化 × 真实渲染回执 × Result 原子交付 × 六秒完整闭环

**任务性质：Android 生产架构重整专项。**

**执行模式：一次正式授权、一次连续开发、完整基础测试、GitHub CI、唯一 APK 交付。**

**本合同为完整独立执行指令。此前所有 V1.2、V1.4、V1.5、V2.1 授权补充、续执行及控制面草案均不作为本任务的独立执行依据。**

---

# 00｜正式目标与执行授权

## 00.1 最终目标

彻底重整渔见 AI Android 生产识鱼架构，解决以下五类根本问题：

1. 三套不同 Orb 实现并存，造成生产视觉身份混乱。
2. 多个 Controller、Coordinator、UI Effect 同时决定生产流程，造成阶段推进及回执竞争。
3. Processing、Orb、Glyph、Result 视觉场景割裂，导致照片、轮廓、能量及结果表单无法连续演化。
4. Glyph GPU 资源在识鱼过程中才开始准备，造成 Stage11 长时间等待。
5. Result 表单、Orb 退出和业务提交不属于同一事务，造成视觉覆盖、重复导航和状态不一致。

最终形成：

- 一个 Orb 视觉内核；
- 一个生产流程所有者；
- 一个连续视觉场景；
- 一套真实阶段回执账本；
- 一套正常及降级处理机制；
- 一个 Result 原子交付事务；
- 一套可复用的模型及 GPU 资源准备机制。

## 00.2 仓库与来源

Android 主仓：

`pan277942135/Yujian_App_Aistudio`

唯一视觉资产来源：

`pan277942135/AI-Orb-Demo`

指定视觉来源：

`AI-Orb-Demo → Tab3 → 四鱼 Water World Orb → 解体凝字`

已知 Main 检查点：

`5f01f0ee94c611ccc83e037f6f0e2a8ea7c3e756`

现有候选工作树：

`Yujian_Orb_V21_Candidate`

现有审计目录：

`Yujian_Orb_V21_Audit`

指定功能分支：

`codex/yujian-orb-v21-final`

任务标识：

`YUJIAN_ORB_V21`

上述 SHA 只是已知检查点，执行前必须重新核实远端实际状态。

## 00.3 用户正式授权

用户已经授权：

- V2.1 全量生产架构重整；
- 必要的 Main 控制面最小范围调整；
- 指定任务的独立功能分支开发；
- Admission、交付守卫及相关 CI 修改；
- 正常代码提交和功能分支推送；
- GitHub CI 与 APK 构建；
- 最终人工审核后合并生产代码。

不允许：

- 自动合并生产代码到 Main；
- Force Push；
- 直接删除或覆盖其他任务成果；
- 关闭全局 Admission；
- 为了通过测试删除真实业务合同；
- 启动或等待 Emulator；
- 要求用户逐轮安装 APK。

---

# 01｜控制面治理：先解除结构性阻断

## 01.1 已确认的现有问题

当前 Main 的 `CONTROL_PLANE_REGISTRY.yaml` 规定：

`main is the only writable Aistudio product-development line`

Admission 规定：

`MAIN_ONLY + STATIC_CONTROL_PLANE + PROJECT_STATE + WORK_STATE`

因此，指定功能分支无法通过现有产品开发准入。

这与本任务的隔离开发授权冲突。

此前已经完成：

- 控制面最小变更草案；
- 14项临时 Git 仓库测试；
- 55项已跟踪变更保全；
- 2个未跟踪文件保全；
- Orb 归属矩阵初稿；
- 82项 Glyph 捕获清单；
- Admission 与 Main Writer 核查。

这些成果必须保留，不得重复制作。

## 01.2 唯一允许的控制面修改目标

允许将原本全局 Main-only 调整为：

**默认 Main-only，指定授权任务例外。**

例外仅限：

`YUJIAN_ORB_V21`

例外仅限：

`codex/yujian-orb-v21-final`

例外仅限本次正式授权的产品开发、测试、提交、推送和 CI 出包。

其他任务继续遵守原有 Main-only 规则。

禁止借本次机会把所有功能分支都改为可写。

## 01.3 控制面修改范围

根据实际依赖关系，仅修改必要文件：

- `CONTROL_PLANE_REGISTRY.yaml`
- `scripts/validate_control_plane_admission.py`
- `scripts/validate_control_plane_sync.py`
- `tools/work_execution_v2/delivery_guard.py`
- `tools/work_execution_v2/work_control.py`
- 相关控制面测试；
- 必要的 GitHub Actions Admission Workflow；
- 必要的任务授权记录。

必须实现：

1. 默认任务依旧只能在 Main 进行产品开发。
2. 指定任务允许指定功能分支开发。
3. 分支必须绑定来源 Main SHA。
4. 必须绑定任务标识和授权范围。
5. 不允许自动合并 Main。
6. 禁止 Force Push。
7. 不允许其他分支借用本次授权。
8. 保留最终人工审核。
9. 必须有 Exact HEAD 校验。
10. 功能分支不得自行修改校验器后伪造可信 PASS。

## 01.4 Main 写入安全机制

Main 的控制面修改与 V2.1 生产代码开发必须分离。

控制面修改：

- 在干净 Main 工作树进行；
- 确认远端 Main 精确 SHA；
- 核对当前 Main Work 记录；
- 核实写入者协调情况；
- 执行必要的 Admission；
- 仅提交控制面最小变更；
- 重新 Fetch；
- 验证远端 Main 与本地提交一致；
- 验证正式控制面 Admission。

不得把生产重构代码一起写入此次 Main 控制面提交。

### 关于跨机器 Writer

本机 flock、CI 空闲、GitHub API 403 均不能证明跨机器唯一写入者。

必须采用可核验的协调方式：

- 确认当前 Main Work 的实际执行负责人；
- 协调 Main 写入窗口；
- 对 Main 提交实施精确 HEAD 比对；
- 通过远端提交 CAS/非强制快进规则防止覆盖并发更新；
- 记录写入任务、提交 SHA、时间及操作结果。

若仓库已有中心租约，复用现有机制。

若没有，不要为了本任务引入庞大的全局锁系统。先使用仓库允许的正式写入协调流程和远端提交保护。

不得把无法查询的 GitHub 分支保护状态描述成已经通过。

### GitHub 权限不足

如果当前 GitHub 集成无法读取 Branch Protection：

1. 保留 API 403 真实记录；
2. 不推测规则是否存在；
3. 由仓库维护者通过网页核验；
4. 需要管理权限时只请求最小必要操作；
5. 不索取用户密码、Token 或其他凭据。

仓库页面：

https://github.com/pan277942135/Yujian_App_Aistudio/settings/rules

https://github.com/pan277942135/Yujian_App_Aistudio/settings/branches

如果维护者需要手动完成一项管理操作，必须一次性给出具体页面、具体配置和验证方法，不得重复要求用户进行同类授权。

## 01.5 控制面最终准入

必须在真实仓库执行，而不是仅在临时副本中测试。

至少验证：

- 指定任务及指定分支通过；
- 非授权任务仍被拒绝；
- 非授权分支仍被拒绝；
- 错误来源 SHA 被拒绝；
- Main 前进后能检测并要求重新同步；
- 未提交变更能被正确识别；
- 功能分支不能覆盖可信校验器；
- 自动合并保持关闭；
- Main 最终产品代码合入需要人工审核。

正式状态：

`V2_1_CONTROL_PLANE_ADMISSION_PASS`

在此状态之前不允许推送未经准入的生产代码。

但允许继续完成不写入产品仓库的架构设计、文件归属分析和审计整理。

控制面通过后，不再等待新的用户授权，直接进入生产重构。

---

# 02｜源码基线及成果保全

## 02.1 基线确认

以执行时最新的：

`origin/main`

为唯一来源。

必须核对：

- 本地 Main；
- 远端 Main；
- 原候选工作树；
- 原审计目录；
- 当前 RUNNING Work；
- 其他相关分支；
- 未提交修改；
- 最近提交历史。

不得直接假设历史 SHA 仍然有效。

## 02.2 必须保留的成果

至少保留：

- 原候选工作树55项已跟踪修改；
- 2个未跟踪文件；
- `preservation/manifest.json`；
- 差异补丁；
- 文件 SHA256；
- `ORB_IMPLEMENTATION_OWNERSHIP_MATRIX.json` 初稿；
- `GLYPH_PREWARM_82_ITEM_PRODUCTION_MATRIX.json` 初稿；
- Admission Writer 核查；
- 109项渲染模块测试和编译结果。

迁移前后必须比对文件哈希及差异。

禁止：

`git reset --hard`

禁止未经确认的：

`git clean -fd`

禁止使用强制覆盖手段恢复工作树。

## 02.3 开发工作树

控制面正式通过后：

以最新获准 Main 为基线创建：

`codex/yujian-orb-v21-final`

在该分支进行全部 V2.1 产品开发。

开发分支必须记录：

- Base Main SHA；
- 当前 Exact HEAD；
- Task ID；
- Admission 结果；
- 所有提交 SHA。

Main 后续发生变化时，不得悄悄继续使用过期基线。必须进行差异核对和必要的同步。

---

# 03｜冻结现有产品能力

本轮属于架构重整，不是模型重选型。

必须保留：

### AI 识别

- Detector DET_FISH v0.3；
- Classifier MODEL_CROP_M1 v0.2；
- MagicTouch V2 INT8；
- 真实 Detector BBox Prompt；
- 真实 Float32 Mask；
- Mask 质量判定；
- 可信闭合轮廓；
- FishPath 几何复用；
- FishPath Controller × SessionStore 双端提交事务；
- 15类鱼种映射；
- 真实分类结果。

冻结模型资产：

`magic_touch_v2_int8.task`

SHA256：

`38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03`

必须检查最终 APK 内实际资产。

禁止修改模型、替换模型或通过更改 Manifest 哈希掩盖资源不一致。

### 现有业务

保留：

- 首页拍照；
- 相册识鱼；
- 游客识鱼；
- 登录用户识鱼；
- 鱼种修改；
- 结果编辑；
- 鱼获保存；
- 鱼获列表；
- 历史记录读回；
- Evidence ZIP 导出。

### 已通过视觉

禁止无关修改：

- KF00；
- KF01；
- Avatar；
- HeroCard；
- Aqua Glass 首页背景；
- 其他已验收页面。

本轮只调整 Orb 归属、识鱼流程、相关渲染及必要的 Result 交接。

---

# P0-00｜唯一 Tab3 四鱼 Orb 与双旧 Orb 全量删除

## 04.1 唯一保留实现

全工程唯一生产 Orb：

`WaterWorldProductionOrb`

源码：

`waterlight-renderer/.../host/WaterWorldProductionOrb.kt`

唯一视觉来源：

AI-Orb-Demo Tab3 四鱼 Water World。

冻结内容：

- 四条真实鱼体 Mesh；
- 每条鱼119顶点；
- 每条鱼576索引；
- 五组 Resident；
- WaterWorldStaticRenderer；
- 当前11个 Render Pass；
- 原始玻璃球壳；
- 水膜和水流；
- 能量运动；
- 四鱼场景；
- 自动解体凝字内核。

不得重新制作一个相似但不同的 Orb。

## 04.2 删除两套旧实现

第一套：

`AIOrbCore`

包括：

`recognition-ui/.../designsystem/components/aiorb/AIOrbCore.kt`

第二套：

`OrbV3PhotoCompositeOverlay`

包括：

`recognition-ui/.../recognition/OrbV3PhotoCompositeOverlay.kt`

同时清除其专属：

- Composable；
- Renderer；
- 旧适配器；
- Shader；
- 专属 Runtime；
- 独占纹理；
- 专属资源；
- 旧生产入口；
- Feature Flag；
- Legacy Fallback。

`ProcessingWaterOrb` 若仅为旧 AIOrbCore 的兼容适配器，也必须删除。

## 04.3 依赖审计

不得仅凭文本搜索结果删除文件。

必须建立：

`ORB_IMPLEMENTATION_OWNERSHIP_MATRIX.json`

每个文件记录：

- 路径；
- 类型；
- 直接调用者；
- 传递调用者；
- 资源引用；
- Gradle 归属；
- 是否旧 Orb 独占；
- 是否 Water World 共享；
- 最终删除或保留理由。

Water World 可能复用旧 Orb 包中的 GLES、Volume、矩阵和纹理上传基础能力。

这些共享能力必须保留并解除对旧场景入口的依赖。

不能整包删除共享渲染基础模块。

## 04.4 首页迁移

首页原拍照按钮如引用 AIOrbCore：

必须迁移至同一 Tab3 四鱼视觉内核的轻量待机模式。

保持：

- 原尺寸；
- 原位置；
- 原点击区域；
- 原拍照行为；
- 原相册行为；
- 原权限逻辑；
- 原无障碍语义。

允许同一内核拥有不同显示尺寸、姿态和资源调度模式。

禁止另行保留一套独立 Orb 视觉实现。

## 04.5 禁止旧 Orb 回退

旧回退标识：

`TAB3_ORB_LEGACY_RESTORED`

必须从生产路径中移除。

唯一合法处理：

- 当前四鱼 Runtime 有界恢复；
- 同源资源等待；
- 当前视觉阶段降级；
- 无 Orb 模式继续识鱼；
- 使用真实鱼种名称完成合法业务交付。

禁止四鱼 Orb 失败后重新挂载旧 Orb。

## 04.6 P0-00 验收

| 项目 | 标准 |
|---|---:|
| 独立生产 Orb 内核 | 1 |
| AIOrbCore 活跃实现 | 0 |
| OrbV3PhotoCompositeOverlay 活跃实现 | 0 |
| ProcessingWaterOrb 旧适配器 | 0 |
| 旧 Orb 生产入口 | 0 |
| Legacy Fallback | 0 |
| 旧 Orb 独占打包资源 | 0 |
| 四鱼 Mesh | 4 |
| Resident | 5 |

必须通过源码、依赖、资源引用及 APK 解包核验。

---

# P0-01｜四鱼 Orb Shader、UV 与完整合成修复

## 05.1 已知问题

在：

`ProductionShaderSource.kt`

发现全屏三角形 UV 可能被额外缩小。

原实现：

```glsl
vec2 p = vec2(
    (gl_VertexID << 1) & 2,
    gl_VertexID & 2
);

vUv = p * 0.5;
gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
```

当顶点坐标采用上述超屏全屏三角形时，UV 应覆盖完整0～1。

应修复为：

```glsl
vec2 p = vec2(
    (gl_VertexID << 1) & 2,
    gl_VertexID & 2
);

vUv = p;
gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
```

如果采用其他实现，必须通过数学测试证明可见屏幕采样完整纹理。

## 05.2 必须核查

- 全屏三角形 UV；
- Framebuffer；
- Surface 尺寸；
- Scene 尺寸；
- 纹理 Y 轴；
- 球心；
- 球体半径；
- Premultiplied Alpha；
- 球外透明区域；
- 五组 Resident；
- 能量脱离范围；
- Glyph 超出球体后的绘制区域。

禁止使用固定圆形 Mask 错误裁掉笔画、Resident 和能量轨迹。

## 05.3 Shader 生命周期

保留已通过的 Shader 源码规范化能力。

必须区分：

- Shader 编译失败；
- EGL Context Lost；
- Surface Destroyed；
- GPU 资源错误；
- 当前 Attempt 取消。

不能使用无限 EGL 重建掩盖确定性 Shader 错误。

## 05.4 验收

建立：

- UV 数学合同测试；
- 全屏四角及中心采样测试；
- Alpha 合成测试；
- Surface 坐标转换测试；
- Glyph 超边界绘制测试；
- Shader 版本及哈希测试。

真机视觉最终必须证明：

四鱼完整、球体完整、透明正确、无方块、无局部放大、无旧 Orb。

---

# P0-02｜Glyph 82项预热生产化

## 06.1 当前问题

最新真机中：

- GPU 捕获82项耗时约13.716秒；
- Glyph GPU Runtime READY 未取得；
- Stage11 受到阻塞；
- Stage12 未完成。

禁止每次识鱼都重新执行完整82项捕获作为前置条件。

禁止 Stage11 才开始准备通用 Glyph 资源。

禁止 CPU READY 冒充 GPU READY。

## 06.2 逐项审计82项资源

审计对象：

- `WaterWorldProductionPreloader.kt`
- `WaterWorldProductionOrb.kt`
- `WaterWorldStaticRenderer`
- `OrbGlyphTransitionRenderer`
- `OrbGlyphTransitionController`
- `OrbGlyphVisualExecutionResources`
- `OrbGlyphGlyphMaskPrewarmCache`
- `startTransitionPrewarm()`
- `serviceTransitionPrewarm()`
- `queueGlyphAttemptPreparation()`

生成：

`GLYPH_PREWARM_82_ITEM_PRODUCTION_MATRIX.json`

必须逐项记录：

- Capture ID；
- 内容；
- 视觉用途；
- 依赖；
- 静态或动态属性；
- 是否依赖鱼种；
- 是否依赖姿态；
- 是否依赖 Context；
- 是否依赖 GPU；
- 原耗时；
- 可否离线准备；
- 缓存键；
- 失效条件；
- 新生产路径；
- 验证方法。

禁止只给82项的概括性报告。

## 06.3 分层预热

L0：构建期静态资源。

L1：App 进程级 CPU 缓存。

L2：合法 GPU 资源上传及 Shader 初始化。

L3：当前 Attempt 专属资源。

L4：真正需要当前帧计算的实时工作。

必须考虑 EGL Context 的合法生命周期。

禁止跨 Context 直接使用失效 GL Object ID。

## 06.4 App 启动预热

App 启动后，后台准备：

- Detector；
- Classifier；
- MagicTouch；
- Water World CPU 资源；
- Glyph 通用资源。

在合法 GL Context 存在时准备可复用 GPU 资源。

禁止阻塞首屏、主线程或引发 ANR。

相机预览或其他合法时机可提前完成 GPU 初始化。

当前鱼种确认后，仅准备 Top1 对应的专项 Glyph 资源。

## 06.5 READY 状态

至少区分：

- CPU_ASSETS_READY；
- ORB_GPU_READY；
- GLYPH_GENERIC_GPU_READY；
- GLYPH_SPECIES_READY；
- GLYPH_ATTEMPT_READY；
- GLYPH_TRANSITION_ACTIVE；
- GLYPH_TRANSITION_COMPLETED。

READY 必须对应真实资源状态及 Renderer Generation。

支持：

- 首次识鱼；
- 第二次识鱼；
- 第三次识鱼；
- 新照片；
- 用户取消；
- Context Lost；
- 预热失败重试。

## 06.6 性能目标

- 通用资源尽可能在 App 启动后约5秒完成准备。
- 正常识鱼不再重复执行82项完整实时捕获。
- Stage11 前完成当前鱼种专项准备。
- 预热不足时有界等待，不产生死锁。
- 不允许无限增长 GPU 和 Native 资源。

5秒和六秒均为待真机验证的目标，不得在软件层虚报 PASS。

---

# P0-03｜唯一生产流程所有者

## 07.1 架构收敛

重点审计：

- SceneMotionCoordinator；
- RecognitionSceneAnimationController；
- RecognitionGateDeadlineTracker；
- RecognitionRevealSessionStore；
- YujianApp；
- RecognitionResultRevealCoordinator；
- WaterWorldProductionOrb。

最终只允许一个 Production Flow Owner 负责：

- Attempt；
- SceneClock；
- Stage；
- Gate；
- 回执接受；
- 降级；
- 导航授权；
- Result Commit。

允许保留其他模块，但它们只能提供数据、执行命令或显示 UI。

## 07.2 正交状态

ModelState：

PREPARING、RUNNING、READY、FAILED、CANCELLED。

VisualState：

PREPARING、STAGE_ACTIVE、EXITING、COMPLETED、DEGRADED、CANCELLED。

BusinessState：

NOT_READY、READY、PREMOUNTED、COMMITTING、COMMITTED、FAILED。

另需记录：

- Attempt Identity；
- Stage Execution Token；
- Renderer Generation；
- Scene Ownership；
- Result Transaction ID；
- 真实阶段终态。

禁止多个组件各自保存一份生产真值。

## 07.3 必须保持的状态不变量

1. 一个当前 Attempt。
2. 一个权威 SceneClock。
3. 一个当前 Stage。
4. 一个可见 Orb 所有者。
5. 一个 Stage 只正式关闭一次。
6. 旧 Attempt 不能污染新 Attempt。
7. 旧回执不能推进新 Stage。
8. Business COMMITTED 时不存在旧 Orb 可见层。
9. Result 只能提交一次。
10. 取消、失败、正常完成、降级完成必须明确区分。

## 07.4 重复决策清理

重点走查：

- `retryReadyRecognitionHandoff()`
- `deliverRecognitionAttempt()`
- `deliverVisualGateStaticFallback()`
- `lastVisualGateFailure`
- `setStageAdvanceAuthorizer()`
- `canAdvance()`
- `resultHostMountReady()`
- `recoveryFormReady`
- `resultInteractionsEnabled`
- `externalGlyphRuntimeOwnsName`
- `externalGlyphRuntimeVisible`
- `waterWorldGlyphStage`
- `renderOrbScene`
- `renderingActive`

禁止继续增加大量全局 Boolean 进行局部修补。

---

# P0-04｜单场景13阶段连续演化

## 08.1 唯一 Recognition Scene Host

统一管理：

- 照片；
- Canonical Photo Identity；
- Mask；
- FishPath；
- 四鱼 Orb；
- 水光；
- 鱼体轮廓；
- 金光；
- 能量返航；
- Glyph；
- Result Hero；
- SceneClock。

允许复用现有 Processing 和 Result 页面，不要求重写成熟业务表单。

但必须统一视觉所有权。

## 08.2 统一几何

明确：

- Source Photo Coordinate；
- Scene Coordinate；
- Processing Viewport；
- Result Hero Viewport；
- Geometry Version；
- 转换矩阵。

FishPath 只从唯一可信几何源产生。

Result 页面可以拥有独立布局几何，但必须通过合法变换映射，不能重新生成一个不一致的鱼体 BBox。

## 08.3 冻结13阶段

| 阶段 | 名称 | 核心动作 |
|---|---|---|
| 01 | PHOTO_STABLE | 照片稳定 |
| 02 | ORB_WAKE | 四鱼 Orb 唤醒 |
| 03 | ORB_RELEASE | 能量释放 |
| 04 | PERIMETER_ARRIVAL | 寻鱼 |
| 05 | PATH_TO_FISH | 真实 Mask/FishPath 就绪 |
| 06 | CONTOUR_A | 轮廓第一阶段 |
| 07 | CONTOUR_B | 轮廓第二阶段 |
| 08 | CONTOUR_C | 轮廓第三阶段 |
| 09 | FISH_GOLD_PEAK | 金光呈现 |
| 10 | ORB_RETURN | 能量返航 |
| 11 | ORB_TO_NAME | Orb 解体凝字 |
| 12 | SPECIES_NAME_REVEAL | 鱼种揭晓 |
| 13 | RESIDUE_SETTLE | 余辉退出 |

Stage13.1–13.5 必须按仓库现有冻结合同映射，不得删除或重新编号。

## 08.4 Stage10–13 连续演化

禁止 Stage10 提前交接导致 Processing 突然消失。

Result 可以提前准备布局、数据及 Hero 几何。

但 PREMOUNTED 不等于 COMMITTED。

Stage10：

能量必须返回同一四鱼 Orb。

Stage11：

四鱼 Orb 必须沿用指定 Tab3 解体凝字视觉内核。

Stage12：

真实鱼种名称必须来自 Classifier Top1。

Stage13：

余辉完成，场景退出。

Result：

在统一流程所有者授权下完成原子交付。

不得出现两个 Orb、两个 SceneClock 或两个互相覆盖的照片。

---

# P0-05｜真实 Stage Execution Token 与回执账本

## 09.1 已知问题

当前存在：

`failedFields=[stage]`

`contractAccepted=true`

Contour A/B/C 和 Gold/Return 回执存在约14～32ms迟到。

不能简单放宽 Stage 检查，也不能无限延长超时。

## 09.2 统一 Token

在现有身份合同上复用或扩展：

```kotlin
StageExecutionToken(
    sessionId,
    attemptId,
    photoId,
    photoSha256,
    stageId,
    stageSequence,
    geometryVersion,
    viewportIdentity,
    maskSha256,
    fishPathId,
    fishPathHash,
    rendererGeneration,
    startedAtMonotonicMs
)
```

每条 Renderer 命令、绘制提交及回执必须携带同一 Token。

不得在回执到达时从全局当前 Stage 重新构造身份。

## 09.3 回执类型

- COMMAND_ISSUED；
- DRAW_SUBMITTED；
- DRAW_COMPLETED；
- SURFACE_PRESENTED；
- RECEIPT_ACCEPTED；
- STAGE_CLOSED。

不同阶段可以有不同的合法证明，但不能将 Submit 冒充可见呈现。

不能用定时器伪造真实 Render Receipt。

## 09.4 迟到回执

身份正确、Stage 仍有效：

按照真实序列及合同接受。

Stage 已关闭：

只记录历史回执，不得推进新 Stage。

Attempt 已取消或 Generation 不匹配：

拒绝。

禁止将降级关闭事后改写为 FULL_RENDER_SUCCESS。

## 09.5 Deadline

每个 Stage 独立记录：

- Arm 时间；
- 开始时间；
- Deadline；
- 终态；
- 超时原因。

重点处理：

- CONTOUR_A_RENDER；
- CONTOUR_B_RENDER；
- CONTOUR_C_RENDER；
- FISH_GOLD_RENDER；
- ORB_RETURN_RENDER；
- GLYPH_PATH。

Glyph Gate 必须在实际请求发起时 Arm。

禁止依赖一个可能永远不回调的父 Gate。

---

# P0-06｜阶段超时非终止及完整降级

## 10.1 错误分类

HARD_DATA_FAILURE：

模型真实失败、数据身份错误、无合法结果。

SOFT_VISUAL_FAILURE：

渲染超时、GPU 资源不可用、视觉回执缺失。

EVIDENCE_ONLY_FAILURE：

截图、ZIP、日志写入失败。

USER_CANCELLED：

用户取消或新照片替换旧 Attempt。

只有真正不可继续的硬失败和用户取消允许终止整个 Attempt。

## 10.2 每阶段合法终态

- COMPLETED；
- DEGRADED_TIMEOUT；
- DEGRADED_RESOURCE_UNAVAILABLE；
- NOT_APPLICABLE；
- FAILED；
- CANCELLED。

NOT_APPLICABLE 必须有真实业务原因，不能用来批量跳过未执行阶段。

## 10.3 超时后续执行

| 超时阶段 | 必须继续 |
|---|---|
| Stage03 | 04–13 |
| Stage06 | 07–13 |
| Stage07 | 08–13 |
| Stage08 | 09–13 |
| Stage09 | 10–13 |
| Stage10 | 11–13 |
| Stage11 | 12–13 |
| Stage12 | 13及Result |
| Stage13 | 合法退出及Result |

后续阶段资源不可用时，也必须执行有界资源判定及降级处理。

不能只批量写入阶段完成状态。

## 10.4 Stage12 循环等待修复

重点检查：

`RecognitionSceneAnimationController.canAdvance()`

解决 Glyph 失败后仍无限等待：

- acceptedNativeNameRenderReceipt；
- NAME_STABLE。

正确处理：

1. Glyph 成功使用真实 Glyph。
2. Glyph 失败，撤销其名称呈现独占权。
3. 发起真实 Native Name 呈现。
4. 使用真实 Classifier Top1。
5. 取得合法回执后关闭降级阶段。
6. Native Name 仍超时，记录真实失败并有界关闭该视觉等待。
7. 继续 Stage13。
8. Result 重新核验真实鱼种名称及业务呈现。

禁止伪造 `glyphAvailable=true`、`nameStable=true` 等成功状态。

---

# P0-07｜Result 原子交付

## 11.1 唯一事务

收敛为：

PREPARE → VISUAL_EXIT → PRESENT → VERIFY → COMMIT。

PREPARE：

核验 Photo Identity、真实分类、Mask、业务快照。

VISUAL_EXIT：

完成余辉或合法降级退出，撤销旧 Orb 所有权。

PRESENT：

由唯一生产流程所有者授权显示最终 Result。

VERIFY：

核验真实鱼名、Hero、表单及必要交互。

COMMIT：

只提交一次，开放业务操作。

## 11.2 删除旁路

重点清理：

`recoveryFormReady`

及其他绕过唯一交付流程直接开放表单的逻辑。

Result 不得自行决定流程完成。

Renderer 不得自行决定导航。

Evidence 不得阻断正常交付。

## 11.3 Result 必须满足

- 真实鱼种；
- 正确照片；
- 正确 Hero；
- Orb 已退出；
- 不存在旧 Attempt 绘制；
- 表单真实可操作；
- 保存操作正常；
- 保存后可以读回。

即使 Renderer 未返回正常退出 ACK，也必须有界撤销 UI 可见所有权，再安全处理底层资源。

不得把资源尚未释放宣称为完全释放。

## 11.4 最终状态

`FULL_REVEAL_PASS`

完整正常视觉流程真实成功。

`DEGRADED_COMPLETED`

视觉存在真实降级，但合法 Result 已交付。

`BUSINESS_FAILED`

业务结果无法交付。

`CANCELLED_BY_USER`

用户取消。

不得将降级成功冒充正常视觉成功。

---

# P0-08｜Evidence 非阻塞与资源生命周期

## 12.1 保留异步 Evidence

生产 Mask、FishPath 不得依赖 Evidence 文件写入完成。

Evidence 队列满、PNG 写入失败、ZIP 导出失败不能阻断正常识鱼。

但真实渲染证明仍须满足其数据真实性合同。

允许先在内存中取得必要证明，再异步保存同一份不可变数据。

## 12.2 生命周期

统一核查：

- Bitmap；
- MPImage；
- Mask Buffer；
- Native Buffer；
- GL Texture；
- EGL Context；
- Renderer；
- 后台任务；
- Evidence 队列。

必须防止：

- 使用已 recycle Bitmap；
- MPImage 关闭误回收仍在使用的 Bitmap；
- Texture 重复释放；
- 旧 Context 回调操作新 Context；
- 旧 Attempt 污染新 Attempt；
- 无界后台队列；
- Result 完成后继续无意义绘制。

## 12.3 Evidence

最终导出：

- Source SHA；
- Attempt ID；
- 模型耗时；
- Mask SHA；
- FishPath Commit；
- Stage Token Ledger；
- 13阶段终态；
- Glyph 预热时间轴；
- Renderer Generation；
- Orb 退出；
- Result Transaction；
- 资源统计。

缺失证据必须明确标注，禁止伪造。

---

# P0-09｜六秒性能闭环

## 13.1 优化顺序

第一：消除每次识鱼重新执行82项完整 GPU 捕获。

第二：消除跨页面重复初始化。

第三：消除回执迟到及状态机等待。

第四：合法复用 GPU 资源。

第五：减少无意义绘制。

第六：只有在真实证据支持时才优化模型后处理。

不重新选型 Detector、Classifier、MagicTouch。

## 13.2 统一时间

T0 为照片稳定第一帧。

记录：

- Detector READY；
- Classifier READY；
- MagicTouch READY；
- Mask READY；
- FishPath COMMITTED；
- Orb FIRST FRAME；
- Glyph ATTEMPT READY；
- Glyph COMPLETE；
- NAME PRESENTED；
- VISUAL EXIT；
- RESULT COMMITTED。

## 13.3 时间目标

| 项目 | 目标 |
|---|---:|
| MagicTouch | 约1–2秒 |
| FishPath 交接 | 约100ms |
| T0 → FishPath | 目标3秒以内，上限6秒 |
| 完整正常识鱼 | 约6秒 |
| 通用预热 | App启动后尽可能约5秒完成 |

必须同时报告 P50、P90、P95，样本数量不足时如实说明。

六秒是完整正常视觉交付目标，不允许靠跳阶段、固定中文、假回执和静态结果达标。

如冻结动画的最短真实呈现时间与六秒冲突，明确报告冲突及可行优化，不得自行缩短视觉合同。

---

# 14｜强制基础测试

必须覆盖真实生产入口。

### T01 唯一 Orb

源码、依赖、资源及 APK 扫描。

### T02 Shader 与合成

UV、Alpha、球体、Resident、Glyph 边界。

### T03 预热重入

并发初始化、失败重试、Context Lost、第二次识鱼。

### T04 Mask 与 FishPath

真实 Mask、哈希、质量门、双端事务。

### T05 正常13阶段

从真实生产 Coordinator 入口完成全链路编排。

### T06 回执竞态

迟到、重复、错误 Attempt、错误 Geometry、Generation 变化。

### T07 超时降级

Stage06、09、10、11、12、13 超时后继续适用阶段并完成合法交付。

### T08 Result 原子交付

正常、降级、重复提交、提前 PREMOUNT、旧 Orb 退出失败。

### T09 资源生命周期

连续三次 Attempt，不出现已释放资源被使用、重复释放或明显泄漏。

### T10 功能零回归

拍照、相册、识别、鱼种修改、结果编辑、保存、读回、Evidence。

禁止删除已有有效测试来换取 CI 成功。

测试模拟 Renderer 回执必须明确属于测试证据，不能冒充真机运行证据。

---

# 15｜执行顺序

严格按顺序：

1. 控制面最小治理调整；
2. 正式 Admission；
3. 成果迁移与功能分支建立；
4. P0-00 Orb 唯一化；
5. P0-01 Shader 修复；
6. P0-02 Glyph 预热；
7. P0-03 唯一状态机；
8. P0-04 单场景；
9. P0-05 真实回执；
10. P0-06 完整降级；
11. P0-07 Result 原子交付；
12. P0-08 Evidence 与生命周期；
13. P0-09 性能优化；
14. 全量基础测试；
15. GitHub CI；
16. 唯一 APK 交付。

允许内部多个 Commit。

禁止每个 P0 都要求用户安装 APK。

## 15.1 不允许无限期停留在治理阶段

控制面修改完成后必须实际运行 Admission。

若因真实 GitHub 管理权限不足需要用户操作：

一次性提供明确的页面和具体设置。

若存在实际 Main 写入冲突：

明确列出冲突任务、写入窗口和解除方式。

不能反复要求用户重新授权。

不能把 API 403、CI 空闲或本机锁状态当成完整的跨机器证明。

控制面正式通过后必须自动进入生产开发，不得再要求同类确认。

---

# 16｜CI 与 APK

只构建唯一最终候选 APK。

必须完成：

- 受影响模块全量单测；
- Lint；
- AndroidTest 编译；
- Debug APK；
- 模型资产 SHA；
- Glyph 资源 SHA；
- Water World 资源 SHA；
- ARM64 ABI；
- Manifest；
- 包名；
- VersionName；
- VersionCode；
- 签名；
- 旧 Orb 源码及依赖扫描；
- 旧 Orb APK 资源扫描；
- SlimSAM 残留扫描；
- Exact HEAD；
- Source Provenance。

必须由 CI 生成 APK 本体：

- 文件字节数；
- SHA256；
- Source SHA；
- Artifact 链接；
- Build Run ID。

不能只提供 ZIP 工件哈希代替 APK 本体哈希。

若下载代理返回403，必须区分：

- CI 内部构建成功；
- 远端 Artifact 已上传；
- 本地无法下载；
- APK 本体哈希是否可独立复验。

禁止启动或等待：

- API24 Emulator；
- API28 Emulator；
- API36 Emulator；
- KVM；
- AVD；
- 其他模拟器。

AndroidTest 仅编译，不执行模拟器任务。

---

# 17｜最终验收 Gate

| Gate | 验收内容 |
|---|---|
| G00 | 控制面正式准入 |
| G01 | 唯一四鱼 Orb |
| G02 | 双旧 Orb 全量删除 |
| G03 | Shader、UV、Alpha |
| G04 | 82项 Glyph 资源生产化 |
| G05 | 唯一生产状态机 |
| G06 | 单场景13阶段 |
| G07 | 真实回执账本 |
| G08 | 正常流程完整执行 |
| G09 | 超时降级完整执行 |
| G10 | Result 原子交付 |
| G11 | Evidence 非阻塞 |
| G12 | 预热及资源生命周期 |
| G13 | 功能零回归 |
| G14 | CI 与唯一 APK |
| G15 | 华为真机验收 |

状态必须区分：

- PASS；
- FAIL；
- NOT_RUN；
- BLOCKED；
- DEVICE_QA_PENDING。

G00–G14 全部适用门槛通过后：

`V2_1_SOFTWARE_CLOSURE_PASS_DEVICE_QA_PENDING`

否则：

`V2_1_INCOMPLETE`

或：

`V2_1_BLOCKED`

不能把代码编译成功等同于真实 GPU 视觉通过。

---

# 18｜华为真机最终验收

设备：

HUAWEI CMS-AL20。

Android 16，API36，ARM64。

用户仅安装最终候选 APK。

一次最终验收：

1. App 冷启动后首次识鱼。
2. 第二次识别同一照片。
3. 更换鱼种和构图再次识别。
4. App 启动后快速拍照，检查预热不足处理。
5. 识鱼过程中返回，再次进入，检查旧 Attempt 清理。

最终正常路径：

- 唯一四鱼 Orb；
- 四鱼清晰；
- 五组 Resident；
- 正确透明合成；
- 真实 Mask；
- 连续轮廓；
- 金光；
- 能量返航；
- 自动解体凝字；
- 真实鱼名；
- 余辉；
- Result 完整交付；
- 无 Orb 覆盖表单；
- 保存及读回正常；
- 正常完整流程目标约6秒。

异常路径：

- 后续适用阶段继续执行；
- 所有等待有界；
- 真实业务结果合法；
- 旧视觉资源退出；
- 不伪造成功证据。

异常降级不能替代正常高保真验收。

---

# 19｜最终交付清单

必须提供：

### A. 源码身份

- Initial Main SHA；
- Control Plane Commit；
- Base Main SHA；
- Feature Branch；
- Final HEAD；
- 提交记录；
- 变更文件清单。

### B. 架构成果

- 修改前后架构图；
- Orb Ownership Matrix；
- 双旧 Orb 删除清单；
- 唯一状态机；
- Scene Host；
- Stage Receipt Ledger；
- Result Commit；
- Glyph 82项资源台账。

### C. 测试结果

- 测试总数；
- 通过数量；
- 失败数量；
- 跳过数量；
- 测试 XML；
- 故障注入结果；
- 资源生命周期结果；
- 旧 Orb 残留扫描。

### D. APK

- CI Run ID；
- CI 链接；
- 唯一 APK 下载链接；
- APK 本体 SHA256；
- 文件字节数；
- 包名；
- 版本；
- ABI；
- 签名；
- Source Provenance。

### E. 未完成事项

逐项列明：

- 未完成内容；
- 原因；
- 是否阻断；
- 下一步需要的动作；
- 是否需要用户真机验证。

---

# 20｜最终执行纪律

本轮是生产架构减法，不是继续叠加补丁。

必须实现：

三套 Orb → 一套。

多个生产决策者 → 一个。

多个割裂视觉场景 → 一个。

多个局部完成判断 → 一套阶段账本。

识鱼时重复 GPU 捕获 → App 启动及可复用资源准备。

Result 提前出现 → 唯一原子交付。

禁止：

- 恢复 AIOrbCore；
- 恢复 OrbV3PhotoCompositeOverlay；
- 恢复 ProcessingWaterOrb 旧适配器；
- 新增第四套 Orb；
- Legacy Fallback；
- 新增第二套生产状态机；
- 删除有效模型能力；
- 固定中文；
- 假 Mask；
- 假 FishPath；
- 假 Render Receipt；
- 超时直接终止后续阶段；
- 为追求六秒伪造完成；
- 运行模拟器；
- 要求用户逐轮验收。

**现在从最新远端 Main 开始执行控制面最小治理，正式 Admission 通过后，连续完成 P0-00 至 P0-09，完成基础测试、提交、CI 和唯一 APK 交付。**

最终软件完成后停止开发，等待用户提供华为真机录屏及 Evidence ZIP。

不自动合并生产代码至 Main。

本任务最终以真实源码、测试、CI、APK 和用户真机证据作为唯一完成依据。