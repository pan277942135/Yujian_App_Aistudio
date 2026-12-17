# MAIN_UNIFIED_V2 · 语义冲突矩阵

- 基线：`origin/main` = `d6c7a79e117805e680fc9483c9612f1dfd281437`
- 合入源 1：`codex/yujian-orb-v21-final` = `fc74eeeff2a796e16512ca4a41b0c3f7039c5af9`
- 合入源 2：`codex/kf00-visual-diagnostics-v1` = `37b0b0502a4a196043317bbe2c3ad11e8433d5a6`（已含 `52a0ab29a6d11091ca73f3d569fbfbc372310bec` 全部 8 个 R3 提交）
- 整合分支：`integration/main-unified-v2-20261217`

## 1. 文本冲突结果

| 阶段 | 命令 | 文本冲突数 |
| --- | --- | --- |
| Orb V2.1 | `git merge --no-ff --no-commit fc74eee` | 0 |
| R3 + Diagnostics | `git merge --no-ff --no-commit 37b0b05` | 0 |

两次合并均无文本冲突，且**未使用** `-X ours` / `-X theirs` / 整仓覆盖策略。零文本冲突不等于零语义冲突，以下为逐模块语义判定。

## 2. 逐模块权威判定

| 模块 | 权威来源 | 合入后实测 |
| --- | --- | --- |
| 识鱼状态机 | Orb V2.1 | `scripts/verify_v21_production_orb_ownership.py` → `V21_PRODUCTION_OWNERSHIP=PASS tab3-four-fish stages=13 shared-gl=neutral capture-cta=frozen` |
| 识鱼 Orb Renderer | Orb V2.1 | 唯一生产内核 `WaterWorldProductionOrb`；旧 `AIOrbCore.kt` / `OrbV3PhotoCompositeOverlay.kt` / `ProcessingWaterOrb.kt` 在仓库中不存在（`find` 无命中） |
| Glyph 与解体凝字 | Orb V2.1 | `OrbGlyph*` 系列（Final/ObjectDissolve/Stroke/Particle/GlyphMaskPrewarm）保留，13 阶段时序未改 |
| MagicTouch 推理 | 最新有效生产实现 | `MagicTouchProductionSegmenter` 为唯一生产分割器；无固定 Mask/BBox/鱼种文字；无 SlimSAM 生产回退（仅历史测试夹具与文档提及） |
| Result 交接 | Orb V2.1 | `RecognitionResultRuntime` / `Result 原子交付` 路径保留 |
| 首页布局 | KF00 R3 | `AquaGlassLayout/AquaGlassMetrics/AquaGlassRenderPlan*` 取 R3 版本 |
| HeroCard 照片映射 | KF00 R3 | `AquaGlassPhotoMapping.kt` 存在；`AquaGlassPhotoPolicy` 为 R3 FIX2（完整 BBox 遮挡判断 + contain 避免） |
| 首页卡片集合 | KF00 R3 FIX2 | `HomeCardSequence.buildHomeCardSelection()` 以真实记录直建、recordId 去重、时间倒序 + id 稳定排序 |
| Bitmap 生命周期 | 联合审计 | `AquaGlassBitmapOwnershipRegressionTest` 保留并通过；未见借用 Bitmap 被 recycle |
| 首页拍照 CTA | 独立入口 | `AquaGlassCaptureCta.kt` 保留；未回退到旧 AIOrbCore |
| AGSL 背景诊断 | Visual Diagnostics（Debug 隔离） | `VisualDiagnostics` 不再自动建会话；`enabled`（入口可用）与 `armed`（显式采集）分离；两个调用点由 `BuildConfig.DEBUG` 编译期常量守卫 |
| Application 初始化 | 合并有效逻辑 | `YujianApplication.onCreate` 仅在有 `BuildConfig.DEBUG` 时调用 `VisualDiagnostics.init`，无重复模型初始化 |
| 导航与权限 | Main + Orb | Main 导航协议保留，未被 R3 覆盖 |
| Gradle 与依赖 | 联合去重 | 8 个模块单测全绿，无重复依赖声明冲突 |
| CI Workflow | 正式构建合同 | `android.yml` 为唯一验收构建；`kf00-r3-fix2-build.yml`、`kf00-visual-diagnostics-build.yml` 仅在其自身分支名触发，不影响 Main |
| 控制面 | 当前合法 Main 状态 | 两次合并均未改动 `CONTROL_PLANE_REGISTRY.yaml` / `PROJECT_MASTER_STATE.yaml` / `WORK_EXECUTION_STATE.json` / `AGENTS.md`（`git diff --cached --name-only` 校验为空） |

## 3. 专项检查结论

- 首页拍照按钮未恢复旧 `AIOrbCore`；CTA 与识鱼 Orb 职责分离。
- R3 首页改动未覆盖 Orb 分支导航协议（导航文件不在 R3 变更集内）。
- `Application` 未重复初始化模型或诊断模块。
- Visual Diagnostics 不改变正常 AGSL 渲染：探针只读拷贝 B0，冻结 shader `aqua_glass_v22.agsl` 未修改（SHA256 `074983e5ba3cb3e80c9d30353106ce0142c61e86dfb5d791d3919fa41b5c3cd8`）。
- 删除旧 Orb 后无悬空 import：`compileDebugKotlin` / `compileReleaseKotlin` 均通过。
- Result 仍由唯一生产状态机提交；Evidence ZIP 仍包含真实 Mask、时序与源码身份（`SOURCE_REVISION` / `BUILD_TIMESTAMP_UTC`）。
- 未发现重复模型、重复字体、重复 Shader。

## 4. 整合过程中修掉的真实缺陷

### 4.1 `ProcessPreloadSlot` 单飞失效（阻断门禁）
`waterlight-renderer` 的 `ProcessPreloadSlotTest.concurrentConsumersShareOneLoadAndReadyValueSurvivesNewCycles` 在整合后**确定性失败**。核查：`ProcessPreloadSlot.kt` 与 `origin/main` 完全一致（`git diff` 为空），属 Main 上已存在的潜在竞态——`executor.submit` 返回前 loader 可能已完成并把 `activeFuture` 置空，第二个消费者因此拿到新 future。
处置：改为先发布共享 `CompletableFuture` 句柄再派发，失败/拒绝路径完整清理 `activeFuture/lastFuture`。未改动测试、未放宽断言。

### 4.2 诊断功能默认自动采集（违反 P0-05 D）
原实现 `VisualDiagnostics.init()` 在 Debug 下直接建会话，等于默认采集。处置：拆分为 `enabled`（入口可见）与 `armed`（显式采集），FAB 首次点击才开启采集并写盘；`event/onHomeFirstDisplay/export` 全部改为 `armed` 守卫。

## 5. 未纳入项

- 三个任务分支之外没有任何新增提交被纳入；14 个远端分支中 11 个 `ahead=0`（已全部在 Main 历史），见 `MAIN_UNIFIED_V2_BRANCH_LEDGER.json`。
- 冻结的 V6「Frosted Aqua × Liquid Glass」母版未在本轮重制或接入，登记为后续任务。
- `not merged / not executed` 的项（真机视觉、模拟器运行、841×1870 母版比对）在最终报告中逐条标注。
