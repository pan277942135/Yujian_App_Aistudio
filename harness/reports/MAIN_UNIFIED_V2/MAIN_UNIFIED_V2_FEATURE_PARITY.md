# MAIN_UNIFIED_V2 · 功能对等表

状态取值：`PRESENT`（代码与测试均在）、`PRESENT_UNTESTED`（代码在、无自动测试）、`DEFERRED`（本轮明确不做）、`NOT_EXECUTED`（需真机/模拟器才能验证）。

## A. 识鱼生产链路（Orb V2.1）

| 能力 | 代码位置 | 状态 |
| --- | --- | --- |
| 唯一识鱼 Orb（四鱼几何/材质/解体凝字） | `waterlight-renderer/src/main/java/com/example/waterworld/host/WaterWorldProductionOrb.kt` | PRESENT |
| 13 阶段连续演化 | `OrbGlyphLiquidTimeline` / `OrbGlyphFinalRenderer` / `OrbGlyphObjectDissolveRenderer` | PRESENT |
| Glyph 预热 | `OrbGlyphGlyphMaskPrewarmCache` | PRESENT |
| 真实渲染回执 | 绘制回执由 R3 F03 保证（`AquaGlass` 侧 draw receipt） | PRESENT |
| Result 原子交付 | `recognition-result-ui` / `RecognitionResultRuntime` | PRESENT |
| Evidence ZIP 导出 | `RecognitionEvidenceZipExporter` + `OrbGlyphEvidenceExporter` | PRESENT |
| 六秒闭环性能目标 | 需真机 | NOT_EXECUTED |
| 旧双 Orb 已移除 | `find AIOrbCore.kt / ProcessingWaterOrb.kt / OrbV3PhotoCompositeOverlay.kt` 无结果 | PRESENT |

## B. MagicTouch 生产链路

| 能力 | 代码位置 | 状态 |
| --- | --- | --- |
| Detector → BBox Prompt → 真 Mask | `YujianApp.kt` + `magictouch-runtime`（5 个源文件） | PRESENT |
| `MagicTouchProductionSegmenter` 唯一分割器 | `app/src/main/java/com/yujian/ai/YujianApp.kt:224` | PRESENT |
| 无固定 Mask / 固定 BBox / 固定鱼种文字 | `grep FIXED_MASK\|fixedMask\|mockMask\|fakeBBox` 无命中 | PRESENT |
| 无 SlimSAM 隐藏回退 | 仅 `harness/.../R24FailureReproductionTest.kt`、`RecognitionSubjectAttemptRoutingTest.kt` 历史提及 | PRESENT |

## C. 首页（KF00 R3 / R3 FIX2）

| 能力 | 代码位置 | 状态 |
| --- | --- | --- |
| Bitmap 生命周期管理 | `AquaGlassAssets` / `AquaGlassCardLayerCache` / `AquaGlassLayerCache` + `AquaGlassBitmapOwnershipRegressionTest` | PRESENT |
| HeroCard 完整性 | `AquaGlassHeroCard.kt`（无徽章两行信息区 + 矢量图标） | PRESENT_UNTESTED（视觉需真机） |
| 最大主体安全填充 / 80% 覆盖率阈值 | `AquaGlassPhotoMapping.kt` / `AquaGlassPhotoPolicy.kt` | PRESENT |
| 照片映射与渲染同源 | `AquaGlassRenderPlan` + `AquaGlassRenderPlanExecutor` | PRESENT |
| C0/C1/C2 光学效果 | `AquaGlassOptics.kt` + 冻结 `aqua_glass_v22.agsl` | PRESENT_UNTESTED（需真机） |
| 响应式布局 | `AquaGlassLayout` / `AquaGlassMetrics` / `GeminiHomeAdaptiveLayoutPolicy` | PRESENT |
| 默认 NH07 头像 | 资源与 `AquaGlass` 引用 | PRESENT |
| 真实鱼获数据卡片 | `HomeCardSequence.buildHomeCardSelection()` | PRESENT |
| 首页拍照 CTA 独立入口 | `AquaGlassCaptureCta.kt` | PRESENT |

## D. Visual Diagnostics

| 能力 | 状态 |
| --- | --- |
| AGSL 执行状态 / 背景图层探测 / 色彩采样统计 / 设备与 GPU 信息 / 帧性能 / Evidence ZIP | PRESENT（4 个测试类 12 用例） |
| Release 不显示入口 | PRESENT（`BuildConfig.DEBUG` 编译期守卫 + 运行时 `enabled=false`） |
| Release 不启动采集 | PRESENT（`init` 不再建会话；`armed` 才采集） |
| Debug 默认不改变首页视觉 | PRESENT（无自动会话、无自动采样；FAB 为唯一入口） |
| 只有主动开启才采集 | PRESENT（FAB 首次点击 `arm()`，再次点击导出） |
| 分层对比 841×1870 母版 | NOT_EXECUTED（母版仍缺失） |

## E. 明确不做 / 延后

| 项 | 状态 |
| --- | --- |
| V6「Frosted Aqua × Liquid Glass」母版重制与生产接入 | DEFERRED（未重制、未宣称已高保真） |
| 华为真机视觉验收（水体/焦散/阳光/多层水流/气泡） | NOT_EXECUTED（用户侧执行） |
| 模拟器 / API36 运行时 Gate | NOT_EXECUTED（VM 无 `/dev/kvm`、无 GPU） |
| 历史分支删除 | DEFERRED（仅登记归档候选，不删除） |
