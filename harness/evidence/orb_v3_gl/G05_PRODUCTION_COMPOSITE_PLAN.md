# G05｜GLES3 输出与现有 Android 识鱼页面的合成方案

本文件只回答一个问题：**Orb V3 的 ES3 画面，怎么进到现有识鱼页面上**。
它记录已核实的现有架构事实、选定的合成路径、以及该方法**尚未成立的那一步**（alpha）。
不把"方案已定"写成"已经合成"。

## 1. 现有识别页的真实承载方式（已核实代码）

| 事实 | 位置 |
|---|---|
| 识鱼页是 Compose 页面，GL 层通过 `AndroidView` 嵌入 | `recognition-ui/.../screens/RecognizingScreen.kt` L3526 |
| GL 视图不是 `GLSurfaceView`，而是 **`TextureView` 子类** | `recognition-ui/.../recognition/RecognitionPerimeterShaderOverlay.kt` L249 `RecognitionPerimeterTextureView : TextureView` |
| ES2 context 由页面自己建，直接 `eglCreateWindowSurface` 到该 TextureView 的 `SurfaceTexture` | 同文件 L345–348 |
| 照片与 perimeter 水光在**同一个 surface、同一个 ES2 pass** 里合成 | 同文件 L89 注释与 shader |
| 生产 ES2 Host `WaterLightGlSupport` 硬编码 `EGL_CONTEXT_CLIENT_VERSION = 2` | `waterlight-renderer/.../waterlight/renderer/WaterLightGlSupport.kt` L300 |

这条事实链决定了三件事：

1. `TextureView` 是普通 View，参与 View 层级的 alpha 与变换，**不需要 `setZOrderOnTop`**，
   也不会像 `SurfaceView` 那样与 Compose UI 抢 Z 序 —— 这是把 Orb 叠在照片上最省事的前提。
2. 现有 overlay 把「照片 + 水光」锁在同一个 surface 里。若把 Orb 塞进那个 surface，
   必须改生产 overlay 的 shader 与纹理绑定 —— 触碰识鱼渲染链路，违反本轮红线。
3. 因此 Orb 必须是**独立的第二个 TextureView**，与现有 overlay 并列叠加。

## 2. 选定方案 A：独立 ES3 TextureView 叠加（不改任何生产文件）

```
RecognizingScreen (Compose)
├── AndroidView → RecognitionPerimeterTextureView   [ES2, 照片 + perimeter 水光]   ← 不动
└── AndroidView → OrbV3TextureView                  [ES3, Orb 体积, 透明背景]     ← 新增, 后绘制
```

实现要点：

- `OrbV3TextureView : TextureView` + `SurfaceTextureListener`，与现有 overlay 同构：
  自建 ES3 EGL context → `eglCreateWindowSurface(surfaceTexture)` → `AIOrbScene.onSurfaceCreated/onDrawFrame`。
  `OrbV3GlHost`（GLSurfaceView）保留作为独立取证 Host，生产路径另给 TextureView 变体，两者共用同一 `AIOrbScene`。
- 独立 context、独立纹理，**不做纹理共享**：跨 context 共享 `GL_TEXTURE_3D` 需要 `EGL_KHR_shared_context`
  且在 ES3 下对 3D 纹理的共享行为不保证，风险大于收益。
- Orb 只画在它自己的矩形区域（识别页里 Orb 停靠位置），不覆盖整屏，因此不与照片的 perimeter 边框打架。

方案 A 的唯一硬缺口：**alpha**。当前 Orb 输出是不透明的：

| 位置 | 现状 |
|---|---|
| `AIOrbScene.onSurfaceCreated` | `glClearColor(0.002, 0.016, 0.022, 1.0)` (L329) |
| `AIOrbScene.onDrawFrame` | 非 ORB_ONLY 分支 `glClearColor(0.804, 0.933, 0.969, 1.0)` / 深色分支 alpha 均为 `1.0` (L467/469) |
| `AIOrbPostProcessing.beginScenePass` | `glClearColor(0.005*s, 0.024*s, 0.032*s, 1.0)` (L106) |
| `AIOrbPostProcessing` composite | 直接把合成结果写到 framebuffer 0，未输出可用的遮挡 alpha |
| `AIOrbBackground` | Pass 1 必定绘制不透明氛围背景 |

即：直接叠上去会用一个深青色矩形盖住照片。这不是"接线问题"，是渲染输出语义问题，必须显式改造。

## 3. 让 alpha 成立的三个改动点（尚未实施）

1. **背景 pass 可关**：`AIOrbConfig` 增 `compositeOverExternalPhoto: Boolean`，为 true 时跳过
   `AIOrbBackground.draw`，且 `beginScenePass` 用 `glClearColor(0,0,0,0)`。
2. **composite 输出遮挡 alpha**：`AIOrbPostProcessing` 的 composite shader 增 `uTransparentOutput`，
   输出 `alpha = max(核心体积覆盖, 玻璃边缘, 丝带/粒子/星芒亮度键控)`。
   体积遮挡可直接由 core pass 写入的 alpha 或深度重建，丝带/星暴用亮度阈值近似。
3. **图层混合**：`OrbV3TextureView` 设 `holder` 无需改动（TextureView 走 `SurfaceTexture`），
   但需保证 `eglSwapBuffers` 前 `GL_BLEND` 状态不影响 framebuffer 0 的写入（premultiplied alpha 约定）。

风险与代价：第 2 点是**改 shader**，会触碰"已通过视觉验收"的合成 shader。
必须用"新增 uniform 分支、默认值等效于现状"的方式做，且改完要重跑本轮的 ORB_ONLY / TASK_PERIMETER_DEMO
两张基线截图做逐像素回归，否则会静默改变现有 Orb 外观。

## 4. 备选方案 B：Orb 渲染到 FBO，作为纹理喂给现有 overlay（不推荐）

把 OrbV3 的最终画面渲到一张 `GL_TEXTURE_2D`，再让 `RecognitionPerimeterShaderOverlay` 采样它。
优点：只有一个 surface，alpha 由 overlay 自己在 shader 里决定，边缘最好。
缺点：必须修改生产 overlay 的 shader 与纹理单元绑定 → 直接触碰识鱼渲染链路，
与本轮"不得为迁移视觉内核改写识鱼链路"的红线冲突。**仅作为后续可选优化保留。**

## 5. 已具备的合成证据 / 尚缺的证据

已具备（本轮真实截图）：

- `g02_task_perimeter_demo.jpg`：照片 + Orb + 能量流 + Perimeter 水光在**同一个 GL 画布**内正确合成，
  证明内核的绘制顺序、深度测试与折射抓取在照片存在时是对的。
- 现有页面已证明 `TextureView + eglCreateWindowSurface` 这条路径在本工程可跑通（ES2 版）。
- `gl_receipt.json` 证明 ES3 context 与 3D 纹理在同一进程内稳定成立。

尚缺（因此本轮不宣称合成完成）：

- 独立的 `OrbV3TextureView`（生产承载件）不存在。
- 透明背景 + 遮挡 alpha 未实现，叠加会遮住照片。
- 未在 `RecognizingScreen` 里接线，未跑真实识鱼流程的叠加回归。

## 6. 结论

- 合成方式**已定**：独立 ES3 `TextureView` 与现有 ES2 overlay 并列叠加（方案 A），不改生产 ES2 Host、
  不改识别页 shader、不共享纹理。
- 合成**未完成**：卡在"Orb 输出 alpha"这一渲染语义改造上，改动点已列到文件与函数级（第 3 节）。
- 该改造属 G06（生产承载件）范围，需在 Glyph Runtime 之前或并行完成，且必须带逐像素回归。