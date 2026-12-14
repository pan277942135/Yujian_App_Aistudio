# KF00 V2.1 R2.3 — 统一代码审查（B-01～B-06）

审查对象：`codex/kf00-v2.1-visual-quality-b-v1` 最终工作树（相对 `6013c6c`）
审查时机：B-01～B-06 全部修改完成后一次性执行（非增量抽样）

## 1. 架构结论

| 检查项 | 结论 |
| --- | --- |
| 是否只有一套 HomeGeometrySpec | 是。新增 `app/src/main/java/com/yujian/ai/ui/home/GeminiHomeGeometrySpec.kt`，`resolveGeminiHomeGeometry()` 是唯一入口，输出 Viewport/SafeArea/Header(Logo+Avatar)/Statistics/HeroCard/Carousel/Orb/BottomSafe/Vertical/ScrollPolicy |
| 组件是否真正共享几何 | 头像画布、Orb 光学与画布、Carousel 轨道与侧卡全部改为读取该 spec；中间区与轮播的轨道宽度统一为「实测内容容器宽度」`min(safeWidth, contentMaxWidth)`，不再是窗口宽度 |
| 是否存在重复缩放 | 未引入 px/dp 混算：resolver 只接受 dp、density、fontScale 标量，内部不做 ×density；Density 仅作为输入记录与测试项 |
| 是否存在残留硬编码 | 遗留的 V3/ADAPTIVE_V1 比较臂保留原有常量（可复现对照，不参与生产默认路径）；生产默认 ADAPTIVE_V2 全部走 spec |
| 父容器宽度计算 | GeminiMiddleSection / GeminiCatchCarousel 新增 `contentMaxWidth` 参数，轨道 = min(safeWidth, contentMaxWidth) ≤ 560dp |
| 布局抖动 | 几何使用 `remember(safeWidth, safeHeight, layoutSpec, contentMaxWidth, safeInsets, fontScale, density, variant)`，无每帧重算 |
| 额外离屏渲染 | 未新增；HeroCard 仍为原生绘制（KF00_NATIVE），未引入新 bitmap 层 |

## 2. 逐项修改

**B-01 头像光学（`GeminiHomeGeometrySpec.kt` + `GeminiNormalHomeContent.kt`）**

- 新增 `GeminiHomeAvatarOpticalRatio = 148f/192f`（0.7708，冻结资产实测）。
- `geminiHomeAvatarOpticalDp(w,h)`：以高度斜坡 `40dp × h/800` 限制在 36–44dp，360×800 恰好 40dp。
- `geminiHomeAvatarCanvasDp(optical)`：画布 = 光学/0.7708，≥42dp（360×800 下 51.9dp）。
- `geminiHomeAvatarTouchDp(canvas)`：max(48dp, canvas+6dp)。
- 生产调用点由 `geminiHomeAvatarVisualSize(safeWidth)` 改为 `homeGeometry.header.avatar.canvasDp`，Header 高度由 `max(avatarTouch, logoHeight)+2` 决定，避免放大后挤压 Logo/统计区。

**B-02 Orb 光学**

- 沿用已冻结光学比 0.838542；`orb.opticalDp`（目标 98dp，短屏下限逻辑保留）→ `artworkDp = optical / ratio` → `touchDp = max(48, artwork+6)`。
- 生产 `cameraOpticalSize` / `cameraVisualSize` 改为读取 spec，不再各自调用两个函数导致口径漂移。

**B-03 HeroCard 材质**

- 保留 KF00_NATIVE 候选：16dp 圆角裁切、0.34 底部渐变、1dp 边框；三者纳入 `GeminiHomeHeroCardGeometry` 作为**候选参数**，未当作不可变合同；照片 `Fit`、`smartFishPhoto=false`、HOME/DETAIL 隔离未改动。
- 未新增装饰层，故不存在越出圆角容器的色带/直角残留路径。

**B-04 Carousel 侧露**

- 主卡宽度不再取 `0.70 × track`，而是由侧露合同反解：`track = main + 2·spacing + 2·visible`，`visible = 0.12 × neighbor`，`neighbor = 0.86 × main`。
- 主卡被 maxCardWidth 截断时，轨道宽度收紧到合同允许值（letterbox），剩余宽度转为内容 inset，避免“大留白把侧露撑到 21%”。
- `GeminiCatchCarousel` 邻居宽度改用 `geminiHomeNeighborCardWidthForVisibleRatio()`；V3 比较臂保留旧 5% 公式。

**B-05 纵向空间**

- 新增 `geminiHomeWeightedSurplusSplit()`：剩余高度按 0.42（stats→title）/0.58（card→CTA）加权，单侧上限 28dp；替换原 `geminiHomeEqualSurplusGapAddition` 的均分（均分会让 CTA 与 Orb 分离）。
- 空间不足仍走 `ScrollPolicy`（`requiredHeight > usableHeight → SCROLL`），不隐藏业务信息、不整体缩字号。

**B-06 响应式与策略测试**

- `WidthClass(COMPACT/STANDARD/EXPANDED)`、`HeightClass`、`FontScaleClass`、`Orientation` 独立分类；同宽不同高产生不同 surplus 与头像直径。
- 新增 `GeminiHomeGeometrySpecTest`：12 视口 × 4 字号 = 48 组确定性策略用例 + 同宽不同高、密度换算、父容器优先、大字号、横屏共 6 个测试方法（78 个用例随包一起跑）。

## 3. 发现的问题与修复

| 问题 | 根因 | 修复 |
| --- | --- | --- |
| 侧露 21%（M01/M07） | 主卡宽度先定、再按 0.82 上限卡邻居，轨道留白被计入可见区域 | 改为由侧露合同反解主卡宽度 + 轨道 letterbox |
| `GeminiHomeCardAspectRatio` 私有不可见 | 常量定义在 `GeminiNormalHomeContent.kt` 且为 private | 在几何文件内新增 `GeminiHomeCardAspect` |
| 头像放大后 Header 高度冲突 | 头像尺寸与 Header 高度分别计算 | Header 高度 = max(avatarTouch, logoHeight)+2 |

## 4. 未解决 / 需人工确认

- HeroCard 0.34 渐变与 1dp 边框仍是候选值，需真机录屏与 `KF00_HOME_V2_1.svg` 逐帧比对后定稿（B-07，ChatGPT 分析）。
- 生产卡片实际宽度仍由中间区高度反推（`cardHeight × 247/293`），几何 spec 给出的是合同宽度；两者在极端短屏下可能相差数 dp，需真机确认是否统一为 spec 宽度。
- `guest_avatar.png`、旧 Guest 剪影路径保留为历史资源，未在全仓库引用复核前删除。
