# G06 — ES3 透明合成生产集成 · 证据

基线 Main：`b7578970ad8a11071e1e719d6efe0bfbba3f385d`
里程碑：G06（P0 Alpha 合成生产集成）

## 1. 交付内容

| # | 内容 | 文件 |
|---|---|---|
| 1 | 独立 ES3 `TextureView` 承载件（不触碰生产 ES2 Host） | `orbv3/host/OrbV3TextureView.kt`（新增） |
| 2 | Compose 包装 + 生命周期门控 | `recognition/OrbV3PhotoCompositeOverlay.kt`（新增） |
| 3 | 预乘 alpha 透明输出 + 覆盖率驱动 `uCompositeOverPhoto` | `orbv3/gl/RibbonOpticsShaders.kt` |
| 4 | 透明 clear + uniform 上传 | `orbv3/scene/AIOrbPostProcessing.kt` |
| 5 | 跳过背景 Pass、外部照片作折射源、三态首帧 clear | `orbv3/scene/AIOrbScene.kt` |
| 6 | 配置开关（默认 false，保持历史输出逐位一致） | `orbv3/config/AIOrbConfig.kt` |
| 7 | 生产页接入 + 推理期停渲 kill-switch | `ui/screens/RecognizingScreen.kt` |
| 8 | probe `photo_composite` 模式 | `app/src/debug/.../OrbV3ProbeActivity.kt` |

## 2. EGL 配置（实测）

```
EGL_CONTEXT_CLIENT_VERSION = 3
EGL_OPENGL_ES3_BIT_KHR     = 0x40   （EGL14 未导出，手写常量）
EGL_ALPHA_SIZE             = 8
isOpaque                   = false
```

`GLSurfaceView` 无法表达上述组合（且其 EGL 选择由 IGL 内部接管，无法保证 alpha 位），因此改为自建 `HandlerThread` + `EGL14` + `eglCreateWindowSurface(SurfaceTexture)`，与生产 ES2 overlay 完全并列、互不共享 context。

## 3. 合成链路（不修改生产 ES2 overlay）

```
ImageView（真实照片，原生 View 层）
  ├─ RecognitionPerimeterTextureView（ES2，既有 WaterLight 水光外框）  ← 未改动
  └─ OrbV3TextureView（ES3，本里程碑新增）
       glClearColor(0,0,0,0)
       跳过 background Pass（不画水草背景，背景由页面供给）
       Pass 6 refractionTexId = externalPhotoTextureId（真实照片参与玻璃折射）
       COMPOSITE: out = vec4(srgb * a, a)   // 预乘 alpha
       a = clamp(max(coverage, smoothstep(0.06,0.55,lum)*0.85), 0, 1)
```

## 4. 设备实测（emulator-5554 / SwiftShader，非华为真机）

```
ORBV3_TEXTURE_VIEW=ES3 compositeOverPhoto=true
ORBV3_SURFACE_AVAILABLE 788x788 epoch=1
ORBV3_RENDER_LOOP=START
ORBV3_PHOTO_TEXTURE_UPLOADED id=1 640x427
ORBV3_GL_INIT=PASS vendor=Google (Google Inc.)
    renderer=Android Emulator OpenGL ES Translator (Google SwiftShader)
    version=OpenGL ES 3.0 (OpenGL ES 3.0 SwiftShader 4.0.0.1) max3d=8192
ORBV3_RENDER_LOOP=STOP frames=10
ORBV3_SURFACE_DESTROYED
ORBV3_RELEASE=DONE
```

probe 侧合成读数（`probe_photo_composite.png`，300dp 之外的全屏 probe）：
`drawn=25 / p50=8.31ms / p95=48.81ms / TEX3D id=6 slices=32 gpu=9.0MiB / ALPHA_MODE compositeOverExternalPhoto=true opaque=false`

## 5. 同屏验收

`prod_recognizing_orb3d.png` — 生产识鱼页同时可见：
1. 真实照片（黄颡鱼）
2. ES2 WaterLight 外框水光（既有能力）
3. ES3 Orb：玻璃球 + 体积液核 + 双层壁折射 + 五条 Resident 丝带 + 星芒 + 液滴

`prod_result_zero_regression.png` — Result 页「黄骨鱼」正常交付，字段与按钮完整，V3 层未影响业务页面。

## 6. 生产链路日志（同一 attempt）

```
REVEAL_DECISION  classifier=READY slimsam=FAILED decision=ORB_ONLY_READY
delivering RESULT_READY at monotonic=355924
RESULT_HANDOFF_ACCEPTED reason=NONE stage=ORB_RETURN
visual loop ended active=true delivered=true
```

即：Result 正常交付；但因 `SLIMSAM_PREWARM_DEADLINE attempt_timeout_ms=60000`（累计 `durationMs=101359`）导致 mask 不可信，镜头走 `ORB_ONLY` 分支，无鱼体轮廓 → 未进入 KF10–KF13 与凝字阶段。

## 7. 未通过 / 未完成（事实）

| 项 | 状态 | 原因 |
|---|---|---|
| 逐像素回归 | 未做 | 模拟器仅 SwiftShader 软渲染，无参考 GPU 基线，像素级比对无意义 |
| 双 Orb 重叠 | **缺陷** | 页面既有 V2 Orb 仍在渲染，与 V3 层叠加出现两个球（见 `prod_recognizing_orb3d.png` 上半小球 + 下方大球）；属 P1 完整迁移的替换范围 |
| 真实 Mask → Glyph | 阻塞 | SlimSAM 在模拟器 101s 超时，`mask_trusted=false`，无 mask 可用 |
| 华为真机 | 缺失 | 全部证据来自模拟器，不构成真机验收 |

## 8. 结论

G06 的**渲染层**（ES3 透明输出、EGL alpha、跳过背景、预乘 alpha 合成、与 ES2 overlay 并列、生产页接入）已在真实设备路径上成立，具备可复现证据。

G06 的**业务层**（真实 mask 驱动的凝字）依赖 SlimSAM 在本机成功，属 P0-06 独立课题，不由渲染里程碑代偿。