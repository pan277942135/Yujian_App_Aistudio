# KF00 Aqua Glass V2.2 R1 FINAL · 综合执行合同 · 交付报告

Goal：`KF00_AQUA_GLASS_V22_R1_FINAL_INTEGRATED_CLOSURE`
状态：`V22_R1_CI_CANDIDATE_DEVICE_PENDING`（软件 CI 候选，待用户一次性真机验收）
说明：任何必需软件 Gate 未过的项已单列在 §9，未写成 FINAL_ACCEPTANCE_PASS。

| 项 | 值 |
| --- | --- |
| 仓库 | `https://github.com/pan277942135/Yujian_App_Aistudio` |
| 分支 | `codex/kf00-aqua-glass-v22-clean-home` |
| BASE | `fa67c41b491ed97e6e71353a5bfad885cce87c31` |
| 上一轮审计 HEAD | `75160276c04ad75ef98afbfc6c72f62e8528ed52` |
| 本轮 HEAD | `11c04626486f9a811dae77bae72e5052189df957` |
| PR | #4（仅触发 exact-head CI，不合并、不写 main、未 force push） |

---

## 1. 逐任务修改与根因映射

### R1-01 ｜ CTA 复用（P0）
- 根因：`AquaGlassCaptureCta` 复制了权限/过渡逻辑，并把 L 通道灰度 mask
  `dynamic_highlight_mask.png`（228×220，(0,0)=0）当不透明 `Image` 叠加 → 真机灰矩形底板；
  且 alpha 取 .18–.40/静态 .22，超出冻结 .06。
- 修改：删除全部复制逻辑与 mask 绘制；改为几何适配器，直接托管已验证
  `HomeCameraButton`（`AIOrbCore(CAPTURE_BUTTON_IDLE)` 冻结 artwork、呼吸、扫光、
  `ProcessCameraProvider` 预热、权限、首次引导、触觉、防重复、返回取消、
  `CaptureNavigationTransition` 中心/光学直径、单次回调）。ART / optical / touch 三尺寸分离，
  `opticalRatio = ctaOptical / artVisual`，touch ≥ 48 dp。
- 文件：`aquaglass/AquaGlassCaptureCta.kt`（重写，-133 行 → 62 行）。

### R1-02 ｜ 头像 NH07
- 根因：`AquaGlassHomeScreen` 只画半透明圆，guest/null/loading/fail 全无 NH07 资源；
  触控层与统计层无关联但头像本身无身份语义。
- 修改：把 `GeminiNormalHomeContent` 内的 `GeminiAvatarButton` 原样提取为
  `NormalHomeAvatarButton`（`ui/home/NormalHomeAvatarButton.kt`），旧首页改为调用它，
  新首页同样调用 → **全仓仅一个头像状态机**。四态统一 `nh07_default_avatar_3x_192`
  （SHA `b79dc7ea…b7c2`），仅解码成功替换真实头像；RemoteImage 以 owner/url/token 为 key 隔离。
- 文件：`ui/home/NormalHomeAvatarButton.kt`（新增）、`ui/home/GeminiNormalHomeContent.kt`（改调用）、
  `aquaglass/AquaGlassHomeScreen.kt`（接线）。

### R1-03 ｜ 字体、真实测量、文字安全
- 根因：`BaselineText` 用独立 `TextMeasurer` 测宽，但真实 `Text` 在 `Box` 内按内容宽 wrap，
  `TextAlign.Center` 只在文字自身宽度内生效 → 三列偏左、行高不含 baseline 偏移；
  `HeroCard` 分隔线用绝对 x 当宽度；地点长文本无界。
- 修改：同一 `Constraints(minWidth=maxWidth=列宽)` 同时喂给测量与实际 `Text`
  （`fillMaxWidth`），baseline 取「相同约束下的真实测量」；父容器高度用真实 placeable 高度。
  三列共享 `0.26 W` 列宽、中心 `0.2081/0.5/0.7943 W`；触控区严格等于统计块；`全部 ›` 右对齐、
  64 dp 预留槽；CTA 标签与光学中心同轴（120 dp 居中槽）；面板文字以 panel text safe rect 为限；
  地点单行省略、日期独立右侧槽（长地址不会把日期挤出）；分隔线改为真实 1 dp。
- 文件：`aquaglass/AquaGlassText.kt`（重写）、`aquaglass/AquaGlassHeroCard.kt`、
  `aquaglass/AquaGlassHomeScreen.kt`、`aquaglass/HomeAchievementSelector.kt`（新增
  `locationText` / `dateText`，`metadataLine` 保留给测试/遥测）。

### R1-04 ｜ 光学真实接线（部分完成，见 §9）
- 已做：每层 **shader XOR 冻结 RGBA fallback**（上一轮 fallback 常驻 + shader 叠加造成双层亮白边，
  已消除）；`uUnder` 快照由「90 ms 固定延时」改为 **photo-ready + 两帧 frame commit** 触发，
  源变化即失效；背景 program 的 `draw()` 返回 `Shader?`（低 API 不暴露 RuntimeShader 类型），
  气泡复用同一背景 shader 而非每泡重建全屏 shader；四 program 的 map uniform 与
  `shader_bindings_v22.json` 逐一核对通过（见 `resources/shader_bindings_actual.json`）。
- 未做（如实登记）：`raw_bitmap` 仍用 `setInputShader(BitmapShader)` 而不是冻结协议要求的
  `setInputBuffer` + identity/CLAMP；未做性能/绑定实测。

### R1-05 ｜ 多卡空间层次与 Pager 稳定状态
- 根因：无 stable key、`pageSpacing=0` 用 `translationX` 伪造间距（snap 步长仍是卡宽）、
  active dot 恒为 0、无 zIndex。
- 修改：`key = recordId`；`pageSpacing = pagerStep − heroWidth`（真实 track/snap 步长）；
  圆点由 `pagerState.settledPage` 驱动并带 `testTag`；当前卡 `zIndex = 1`；邻卡 `compact`
  精简信息；单条记录 `beyondViewportPageCount = 0`、无圆点。
- 文件：`aquaglass/AquaGlassHomeScreen.kt`（pager + dots 重写）。

### R1-06 ｜ 照片策略回到正确合同
- 根因（上一轮偏差）：把 80% 解释为主体保留率、`PANEL_OCCLUSION_LIMIT` 未授权从 0.12 改 0.60、
  无 bbox 仍可凭 coverage 满幅、`killsSubject` 对 `SUBJECT_SAFE_FILL` 跳过遮挡、测试在测一条
  生产没走的链路（`HeroCard` 直接调 `RemoteImage`，没消费 decision）。
- 修改：
  - `PANEL_OCCLUSION_LIMIT` 恢复 **0.12**，且只作用于 **鱼体核心区**（bbox 中间 60%）：关键部位
    不得被波形板遮挡，鳍/尾尖允许（合同「关键部位不得遮挡，非关键遮挡按冻结合同判定」）。
  - 80% 恢复为 `area(Rfit∩F)/area(F)`（整卡轮廓，panel 不从分母扣除）。
  - 删除「无 bbox 凭 coverage 满幅」分支：无可信主体 / ambiguous / 版本不明 → 保守 Fit + 空白融合。
  - 生产链路接通：`HeroCard` 通过 `RemoteImage.onIntrinsicSize` 拿到真实源尺寸 → 调
    `decideAquaGlassPhoto`（内部即 `FishPhotoCropPlanner.plan`）→ decision 决定渲染 flag →
    以 `planId` 打点（`photo_plan record=… plan:full_bleed:cov=…:ret=…:occ=…:core=…`），
    证据与渲染同源。
- 文件：`aquaglass/AquaGlassPhotoPolicy.kt`（重写）、`aquaglass/AquaGlassReference.kt`、
  `aquaglass/AquaGlassHeroCard.kt`、测试重写。

### R1-07 ｜ 气泡与光场真实性
- 修改：可见判定从 `fade > 0.01` 改为 **`fade > 0.45`**（新增 `onScreen` 用于绘制不用于计数），
  避免「存在即可见」虚报三目标。CPU 轨迹证据：0/3/6/10 s 分别 7/7/6/6 个可见。
- 未做：有界后台解码、共享缓存、`<=64 MiB` 增量、60fps 实测（无 GPU/设备）。

### R1-08 ｜ 唯一响应式求解
- 修改：SCROLL 时 `contentHeight` 由「被 clamp 的 ctaBottom + 少量余量」改为
  `max(ctaBottom, heroBottom) + safeBottom + 8`，滚动到底一定包含整个按钮（短屏不再截断）；
  卡片宽与滚动决策仍来自继承 `resolveResolvedHomeGeometry`，页面 solver 不做第二次裁决。
- 未做：真实 Compose 测量 probe（`runtime_probe.json` 标 `NOT_RUN`）。

### R1-09 ｜ CI 实际收口
- 根因：上一轮我新增的光学代码 10 处 `NewApi`（`RuntimeShader` 需 API 33），CI 因 lint 失败，
  artifact 未上传。
- 修改：`draw()` 返回 `Shader?`（低 API 不暴露 RuntimeShader 类型）；所有 program 构造与
  draw/bind 调用点加 `Build.VERSION.SDK_INT >= 33` 显式 guard；**未提升 minSdk、未关 Lint、
  未加 suppress/baseline**。本地 `:app:lintDebug` → BUILD SUCCESSFUL，**0 error**。

## 2. 未更动范围

空态 / KF01 / 识鱼核心 / Detector / MagicTouch / 后端 / 数据模型 / 共享视觉默认参数 / main 分支
均未修改；`HomeScreen` 仅 NORMAL 分支替换；`GeminiHomeResolvedGeometry` 仅新增带默认值的
`cardAspect` 参数（旧调用方零影响）。

## 3. 来源 SHA 与资源绑定

| 项 | 值 |
| --- | --- |
| 冻结 ZIP SHA256 | `f8d00ca8a894ca233db590308f20e7ecb5f77ccda6f7775ed9903d4eceed57fa`（未变，未重新生成） |
| 完整性 | `PACK_INTEGRITY_PASS 239/239`；37 active candidates；4 shaders |
| 运行时资产 | 37 项 byte-identical（`res/drawable-nodpi/kf00_ag22_*` 33 + 4 agsl + wave_shape.svg） |
| 字体 | Noto Sans CJK SC 2.004 Regular/Bold（OFL 随包） |
| 头像 | `nh07_default_avatar_3x_192`，SHA `b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2` |
| CTA | 复用既有 `AIOrbCore` HOME_IDLE artwork（未改旧资源、未另造动画） |

4 个 AGSL program 的 map uniform 与合同逐一匹配：`aqua_glass_v22`(4 maps)、
`wave_frost_v22`(4)、`hero_optics_v22`(4)、`bubble_refraction_v22`(4)，另加 3/4/2/4 个标量 uniform。

## 4. 测试

| 模块 | tests | failed | error | skipped |
| --- | --- | --- | --- | --- |
| `:app:testDebugUnitTest` | 199 | 0 | 0 | 0 |
| `:recognition-ui`（上一轮基线复跑） | 334 | 0 | 0 | 0 |
| `:application-core`（同上） | 146 | 0 | 0 | 0 |

新增/重写的针对性用例：
- `AquaGlassPhotoPolicyTest`（10）：3:4 满幅（coverage 0.924 / retention 1.0 / core occlusion 0.076）、
  9:16 触边不强制满幅、横图保持边条、**coverage 边界 ±0.001 分流**、鱼体核心被面板遮挡否决、
  无 bbox 即使 coverage 0.924 也不满幅、ambiguous 视为不安全、coverage 分母为整卡轮廓、planId 可追溯。
- `AquaGlassLayoutTest`（+3）：SCROLL 内容高度覆盖整个 CTA、单卡居中无邻卡预算、pager 真实步长。
- `AquaGlassEvidenceDumpTest`（3）：用生产 solver / 生产 photo policy / 生产 motion 导出
  `solver_cases.json`、`plan_trace.json`、`trajectory_cpu.json`。

Lint：`:app:lintDebug` **0 error / 57 warning**（57 条全为既有依赖版本、未用资源等历史告警）。

## 5. 运行路径与缓存开销（代码事实，非实测）

- 背景：B0 每帧一次全屏 AGSL（未在本轮引入整帧回读）。
- 每卡：`uUnder` 仅 photo-ready 后两帧快照一次；wave/frame 各一次 program，fallback 与 shader 互斥。
- 已知内存风险未测：atlas 2×9.4 MB + field/sun 各 6.3 MB + 19 张 256² 气泡图；`<=64 MiB` 目标未证。

## 6. CI 与 APK

| 项 | 值 |
| --- | --- |
| CI Run | `49683553040`（head `11c0462`） |
| Job（build） | 见 §CI 结果 |
| Artifact | `YuJian-debug-<sha>-<model_id>` / `YuJian-runtime-apks-<sha>-<model_id>` |
| APK applicationId | `com.yujian.ai.uiv2` |
| versionCode / versionName | `6` / `2.3.3-orb-wake-v1.1-20261103` |
| size | `309,728,065` B |
| SHA256 | `db7074dfdbb3795d8ab95619a7859c946cb6d7e52d4060d04a3586e055409820` |
| 签名 | debug（本地 debug keystore；CI 为 workflow 内生成的 CI-only debug keystore） |

## 7. Gate 矩阵

| Gate | 状态 | 依据 |
| --- | --- | --- |
| V22-G00 资源 | PASS（静态） | ZIP SHA 未变、239/239、37 资产逐项 SHA 记录 |
| V22-G01 字体/文字/NH07/CTA | PASS（代码） / DEVICE_PENDING（像素） | 真实约束测量 + NH07 复用 + 旧 CTA 生产路径；无运行时测量 |
| V22-G02 光学 | **INCOMPLETE** | fallback 互斥与 uniform 绑定已核；`setInputBuffer` 未实现、无绑定时序实测 |
| V22-G03 气泡/光场 | PARTIAL | 可见门限 0.45、CPU 轨迹 7/7/6/6；无录屏、无 GPU |
| V22-G04 响应式 | PARTIAL | 13 组 solver 用例（含 320×480、800×360、fontScale 1/1.15/1.3/1.5/2）；无真实测量 probe |
| V22-G05 照片 | PASS（软件） / DEVICE_PENDING | 三分流边界、同 plan 生产渲染、保守路由；无完整真实照片对比 |
| V22-G06 CI | 见 §CI 结果 | exact-head all-module tests / assembleDebug / lint / compileRelease |

## 8. 已知未测项（必须真机确认）

1. AGSL 实际编译/绑定/绘制与帧时间、GPU 内存（`<=64 MiB`、60fps）。
2. `setInputBuffer` 原始缓冲协议（未实现，当前 `setInputShader`）。
3. `GraphicsLayer.record/toImageBitmap` 在 Android 16 的可用性。
4. 卡片玻璃边缘方向性折射、波板透射、底光观感。
5. 侧卡旋转/缩放的 AABB 与 2 dp 间隔实测。
6. `HorizontalPager` 负 `pageSpacing` 与 snap 的实际手感（本轮改为真实 track）。
7. 长地点/多字鱼名/fontScale 1–2 的真实溢出与触控对齐。
8. 10 s 录屏中 ≥3 个清晰气泡目标（CPU 轨迹不能替代）。
9. 华为 CMS-AL20 状态栏/挖孔高度与母版 84 px 的差值。
10. 相机权限拒绝/返回取消后再次进入的真实行为。

## 9. 未完成项（如实登记，未声称通过）

- R1-04 的 `setInputBuffer` 原始数据协议、逐层 compile/bind/draw 结果表、背景一次渲染到独立缓存。
- R1-07 的有界后台解码、共享缓存、生命周期释放、内存/帧率实测。
- R1-08 的真实 Compose 测量 probe（`geometry/runtime_probe.json` = `NOT_RUN`）。
- R1-05 的「滑动过程焦点跟随 offset」中，圆点跟随 `settledPage`（非实时 offset），
  与合同「停止后以 settled recordId 高亮」一致，但未做滑动中高亮动画。
- 43 组历史 CPU 案例的完整回放（本轮以 13 组 solver 用例 + 3 组新增回归替代，未逐条回放原 43 组）。

## 10. 结论

代码层：R1-01/02/03/05/06/07/08 + R1-09 的 lint 阻断已闭环，`0 lint error`、199 + 334 + 146 单测全绿，
exact-head CI 结果见下节。光学底层（G02）与全部真机像素/性能证据仍为空白，故状态停在
`V22_R1_CI_CANDIDATE_DEVICE_PENDING`，不写 `FINAL_ACCEPTANCE_PASS`。

---

## CI 结果

（构建结束后回填 Run/Job/Artifact 与 lint、release 编译结论）