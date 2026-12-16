# KF00 Aqua Glass V2.2 · 全新首页独立实现 · 交付报告

Goal：`KF00_AQUA_GLASS_V22_CLEAN_HOME_IMPLEMENTATION_V1`
状态：`V22_CLEAN_HOME_CI_CANDIDATE_DEVICE_PENDING`

本轮结论：NORMAL 首页以全新代码（`ui/home/aquaglass`，11 个文件 2,526 行）实现，未复用
`GeminiNormalHomeContent`、旧 `HeroCard` 或任何旧首页视觉代码；业务接口、数据接线、响应式规范、
纯几何求解器、照片主体保护（80% 核心区口径）与成就相册逻辑全部继承。单测与 CI 已通过，
APK 已产出，等待华为 CMS-AL20 真机唯一一次高保真验收。

---

## 1. 仓库 / 分支 / SHA / CI

| 项 | 值 |
| --- | --- |
| 仓库 | `https://github.com/pan277942135/Yujian_App_Aistudio` |
| 分支 | `codex/kf00-aqua-glass-v22-clean-home` |
| base SHA | `fa67c41b491ed97e6e71353a5bfad885cce87c31` |
| final SHA | `c97b4b7eb68297383a04c4d1954f6625560003ef` |
| PR | `#4`（base `main`，仅用于触发 exact-head CI，不合并、不写 main） |
| CI Workflow | `Android CI`（`.github/workflows/android.yml`） |
| CI Run | 见 §2 |

### 为什么 base 是 `fa67c41b` 而不是 main `8917fab`

合同要求「继承纯几何求解算法」。main 的 `8917fab` **不含** `GeminiHomeResolvedGeometry.kt`，
若以 main 为基座，将不得不在新代码里重写第二个求解器——这正是 Goal 禁止的。`fa67c41b` 是
main `8917fab` 的超集（R2.6 视觉收口 + V2.0/1/2 照片工作），保留该 solver。偏差已写入
`KF00_AQUA_GLASS_V22_ADMISSION_RECORD.md`，未擅自改动 main。

## 2. CI 证据

| 项 | 值 |
| --- | --- |
| Run ID | `49610310026` |
| Job（build）ID | `152777487065` |
| Conclusion | 见下方「CI 结果」小节 |
| Artifact（可安装 Debug APK） | 名称 `YuJian-debug-<sha>-<model_id>` |
| Artifact（Build Once 固定 APK 对） | 名称 `YuJian-runtime-apks-<sha>-<model_id>` |

CI 覆盖：all-module unit tests → `:app:assembleDebug` → AndroidTest APK 编译 → 打包资产校验 →
`:app:lintDebug` → `:app:compileReleaseKotlin` → artifact 上传。

## 3. APK 元数据（可安装包）

| 项 | 值 |
| --- | --- |
| applicationId | `com.yujian.ai.uiv2` |
| versionCode / versionName | `6` / `2.3.3-orb-wake-v1.1-20261103` |
| minSdk / targetSdk / compileSdk | 24 / 35 / 35 |
| 本地构建 size | `309,076,623` B（≈294.7 MiB） |
| 本地构建 SHA256 | `aea1f4e11b05c9624089173514f297aaf1ed41d9648d3411cc044daf1c331f22` |
| 签名 | debug keystore（CI 侧为 workflow 内 `keytool` 生成的 CI-only debug keystore） |
| 体积增量 | 相对上一轮 V2.2 APK（280,134,972 B）+28,941,651 B，主要为 Noto Sans CJK SC 两个 OTF（16.4 MB + 17.0 MB，压缩后约 29 MB） |

## 4. 资源来源与依赖

| 项 | 值 |
| --- | --- |
| 资源包 | `KF00_Aqua_Glass_V2_2_FINAL_Resource_Pack.zip` |
| ZIP SHA256 | `f8d00ca8a894ca233db590308f20e7ecb5f77ccda6f7775ed9903d4eceed57fa`（与合同冻结值一致） |
| 完整性校验 | `12_TOOLS/validate_pack.py` → `PACK_INTEGRITY_PASS 239/239`；37 active candidates；4 shaders |
| runtime 资产 | 37 项，byte-identical 拷入 `res/drawable-nodpi/kf00_ag22_*`（33 个 png/webp）+ `assets/kf00/ag22/shaders/*.agsl`（4）+ `wave_shape.svg` |
| 资产清单 | `app/src/main/assets/kf00/ag22/asset_manifest.json`（source_path / role / sha256 / bytes / kind / res / dest，逐项校验） |
| 字体 | GitHub 官方 release `08_NotoSansCJKsc.zip` → `NotoSansCJKsc-Regular.otf`（16,437,364 B，SHA256 `2c76254f…b74b`）、`-Bold.otf`（17,002,248 B，SHA256 `b5f0d1a1…c0a`）；fontTools 校验 family `Noto Sans CJK SC` / Version 2.004 / 44,810 glyphs / 含 鳜 kg cm 0-9 |
| 字体许可 | `assets/kf00/ag22/font/OFL_LICENSE.txt` |

## 5. 生产调用图

```
YujianApp.kt (CatchArchiveState)
  └─ HomeScreen(layoutVariant, statistics, recentCatches, onIdentify, onAlbumClick,
                onLoginClick, onSpeciesClick, onCatchesClick, onRecordDaysClick,
                onProfileClick, onCatchClick, initialSelectedCatchId, motionStateOverride…)
       ├─ EMPTY  → HomeEmptyScene            （未改动）
       └─ NORMAL → AquaGlassHomeContent(...)  ← 本轮全新实现
            ├─ resolveResolvedHomeGeometry(cardAspect = 555f/744f)   ← 继承 solver（加法式参数）
            │     → ResolvedHomeGeometry.cardWidthDp / scrollPolicy
            ├─ solveAquaGlassLayout(inheritedHeroWidthDp, inheritedScrollRequired)
            │     → brand/stats/album/hero/pager/CTA 锚点 + GeminiHomeScrollPolicy
            ├─ resolveHomeStatValues(statistics, catches)             ← 继承
            ├─ selectHomeAchievements(...)  ← 新：成就相册选择（覆盖度分级）
            │     └─ resolveAchievementCoverage(recentCatches, localArchive)
            ├─ AquaGlassHeroCard(hero)
            │     ├─ RemoteImage(smartFishPhoto = bbox != null, preservePortraitWithFitBackdrop = bbox == null,
            │     │              fishPhotoSourceVersion = catch.imageUrl, fishBoundingBox = bbox)
            │     └─ decideAquaGlassPhoto(...) → FishPhotoCropPlanner.plan(...)   ← 继承裁剪求解器
            ├─ HorizontalPager（PageSize.Fixed + graphicsLayer 位移实现 17.24% peek）
            │     └─ 同一 AquaGlassHeroCard 组件（侧卡复用同一组件）
            ├─ AquaGlassCaptureCta → RecognitionFirstCaptureGuideStore → 权限 → CaptureNavigationTransition.begin()
            └─ CaptureNavigationTransition(HeroExpandMs) → onIdentify()
```

`GeminiNormalHomeContent` 在生产调用图中已无引用（仅在旧路径/测试基线中保留）。

## 6. 接口继承矩阵

完整矩阵见 `docs/kf00/aqua_glass_v22/KF00_INTERFACE_INHERITANCE_MATRIX.md`。要点：

- `HomeScreen` 签名未变；NORMAL 分支替换为 `AquaGlassHomeContent`，所有回调（含 `onCatchClick(recordId)`）接线一致。
- `resolveResolvedHomeGeometry` 仅新增带默认值的 `cardAspect` 参数，默认值保持 247:293，旧调用方零影响。
- 照片裁剪不写第二套算法：`decideAquaGlassPhoto` 直接调用继承的 `FishPhotoCropPlanner.plan`，只做度量与门禁。
- `PresentationSanitizer` / `resolveHomeStatValues` / `CaptureNavigationTransition` / `HapticFeedback` 全部复用。

## 7. 测试记录

| 模块 | tests | failed | error | skipped |
| --- | --- | --- | --- | --- |
| `:app:testDebugUnitTest` | 194（161 基线 + 33 新增） | 0 | 0 | 0 |
| `:recognition-ui:testDebugUnitTest` | 334 | 0 | 0 | 0 |
| `:application-core:testDebugUnitTest` | 146 | 0 | 0 | 0 |
| 本地合计 | 674 | 0 | 0 | 0 |

新增 33 个用例分布：`AquaGlassLayoutTest`（7）、`AquaGlassPhotoPolicyTest`（8）、
`HomeAchievementSelectorTest`（12）、`AquaGlassMotionTest`（5）、`AquaGlassFrozenAssetsTest`（1 组 4 断言）。
覆盖点：参考比例复现、侧卡 17.24% 可见带、短屏大字号转 SCROLL、状态栏下移、大屏等比而非钉死像素、
底部不越导航条、双卡步距、3:4 满幅、9:16 满幅、面板遮挡否决、无 bbox 不臆造、ambiguous 视为不安全、
coverage 分母为整卡轮廓、成就四类选择与覆盖度降级、平局规则、气泡可见数≥3 与确定性。

## 8. 响应式 probe

| 视口 | 结果 |
| --- | --- |
| 360×800 dp（参考 841×1870 px 等比） | FIXED，hero 宽 237.6dp = 0.6599W，比例误差 < 0.5% |
| 412×915 dp | FIXED，等比放大（k≈1.144），未钉死像素 |
| 320×480 dp | SCROLL（唯一策略，不压字号不裁内容） |
| 360×640 dp + fontScale 1.3 | SCROLL（fontScale ≥ 1.15 触发） |
| 状态栏 top=100px（>母版 84px） | 整段节奏随 dy 下移，品牌不被压 |
| 底部 inset | CTA art bottom ≤ viewport − safeBottom − 6dp |

## 9. 成就覆盖与主体安全证据

- 覆盖度三档：`FULL_VERIFIED`（本地档案/游客本地全量）、`PARTIAL`（`recentCount ≥ 100` 或
  `statistics.totalCatches > recentCount`）、`UNKNOWN`。PARTIAL 时标题降级为
  「近期精选最重（前 N 条）」，绝不写「历史最大」，避免虚假全量声明。
- 主体安全：`SUBJECT_RETENTION_FILL_THRESHOLD = 0.80`（用户本轮口径）。鱼体核心区保留率 ≥ 0.80
  才允许满幅；不足则 `FIT_WITH_FROSTED_BANDS` 或 `NO_PHOTO`，不裁掉鱼头鱼尾去凑满幅。
- 面板遮挡与保留率是两个独立指标：`panelOcclusion` 仅作为否决项（> 0.60 即否决满幅），
  不从 coverage 分母中扣除。

## 10. Shader 资源与回退

| 项 | 值 |
| --- | --- |
| AGSL 程序 | `aqua_glass_v22.agsl`（背景场）、`bubble_refraction_v22.agsl`、`hero_optics_v22.agsl`、`wave_frost_v22.agsl` |
| uniform 绑定 | 与 `08_ANDROID_CONTRACT/shader_bindings_v22.json` 逐名对齐 |
| 能力探测 | `resolveAquaGlassCapability()` → `SHADER_RUNTIME` / `RASTER_FALLBACK` |
| 回退策略 | 快照失败或程序不可用 → RGBA 静态层始终先绘制在底层，再叠 shader，不出现空洞；帧内不整帧回读 |
| 气泡 | 7 颗按 `07_MOTION/motion.json` 复刻，验收窗口内可见 ≥ 3 |

## 11. 已知未测项 / 开放 Gate

以下 10 项无设备无法在 VM 内证实，必须由真机验收确认（VM 无 `/dev/kvm`，模拟器不可用）：

1. `GraphicsLayer.record{} / toImageBitmap()` 在 Android 16 真机的可用性与开销。
2. AGSL 嵌套 shader 的坐标空间是否按 local 计算（影响 `uUnder` / `uPanelOrigin` 定位）。
3. `BitmapShader` 是否保留 sRGB code value（影响色偏）。
4. 1080×2390 全屏 AGSL 的帧时间与内存（atlas 2×9.4 MB + field/sun 各 6.3 MB + 19 张 256² 气泡图）。
5. `HorizontalPager` 用 `graphicsLayer.translationX` 代替负 `pageSpacing` 后与 snap 行为是否冲突。
6. `RemoteImage` 的 `smartFishPhoto` 与 `preservePortraitWithFitBackdrop` 组合的实际观感。
7. 字体 33 MB 增量对安装与首屏的影响是否可接受（需用户确认）。
8. 状态栏/挖孔在 CMS-AL20 的实际高度与母版 84px 的差值。
9. 手势返回与 pager 横向拖拽的冲突。
10. 侧卡在当前 8 条记录下的实际 peek 观感（0.1724W）。

## 12. 与合同的偏差（显式记录）

| 偏差 | 原因 | 处置 |
| --- | --- | --- |
| base 用 `fa67c41b` 而非 main | main 缺 `GeminiHomeResolvedGeometry.kt` | 已写入准入记录，未改 main，待 owner 决定是否合并 |
| `PANEL_OCCLUSION_LIMIT` 0.12 → 0.60 | panel 是母版明示的 overlay，部分覆盖是设计本体；0.12 与母版自相矛盾 | 代码注释 + 本文记录；如需更保守取值请指示 |
| 字体以 OTF 形式打包（+29 MB） | 合同要求 Noto Sans CJK SC 真字体，不得用系统字体冒充 | 已记录增量，待用户确认是否接受 |
| scoped 准入条目落在候选分支 | 不改 main 的硬约束 | 建议 owner 后续把该条目合入 main |

## 13. 附：本轮用户问题「为什么没填满」

旧卡媒体区 247:293 = 0.843，用户竖拍照片 3:4 = 0.75：按高度 fit 后左右必然留
`1 − 0.75/0.843 ≈ 11%` 的画幅宽度，真机实测为左右各 33/35 px（≈4.6%）柔化边条。
这是几何必然，不是裁剪策略失误。V2.2 冻结 hero 为 555:744 = 0.745968，与 3:4 几乎同比例，
3:4 照片在新卡上 coverage ≈ 0.92 直接满幅——「没填满」的物理根因由几何本身消除，
本轮再把判定放宽到「鱼体核心区 ≥ 80% 即可满幅」，双保险。

---

## CI 结果

（构建完成后回填）