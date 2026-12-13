# G02｜独立 GLES3 Host + GL_TEXTURE_3D 32 层上传 —— 设备证据

> 里程碑：G02（独立 ES3 Host，未改动生产 ES2 Host）
> 设备：`emulator-5554`（Google `sdk_gphone64_x86_64`，API 36，4 vCPU + SwiftShader 软渲染）
> APK：`app-debug.apk` 202,227,053 B / `036EE4638DCEC72C3BBDD78502A6FCAACF615C54269D8116E904AE4B9121B6BE`（2026-12-13 14:55:53）
> 取证入口：`com.yujian.ai.uiv2/com.yujian.ai.orbv3probe.OrbV3ProbeActivity`，action `com.yujian.ai.DEBUG_ORB_V3_PROBE`

## 1. 真实 GL 环境（驱动返回原文，未经改写）

```
GL_VENDOR   = Google (Google Inc.)
GL_RENDERER = Android Emulator OpenGL ES Translator (Google SwiftShader)
GL_VERSION  = OpenGL ES 3.0 (OpenGL ES 3.0 SwiftShader 4.0.0.1)
GLSL        = OpenGL ES GLSL ES 3.00
EGL         = 1.4 Android META-EGL
MAX_3D_TEX  = 8192
MAX_2D_TEX  = 8192
SOFTWARE    = true
```

必须说明的边界：**这是 SwiftShader 软件实现的 GLES3 驱动栈，不是硬件 GPU**。
当前无华为真机接入，因此本证据只能证明「ES3 context + GL_TEXTURE_3D 路径在真实 Android GL 栈上成立」，
不能用于任何性能口径（fps / 帧耗时 / 6 秒合同）的结论。

原始日志：`logcat_gl_env_tex3d.txt`

## 2. GL_TEXTURE_3D 创建与 32 层上传

Host 在 `onSurfaceCreated` 内（context 已就绪）对内核真实使用的纹理对象做对象级校验：

```
GL_TEX3D id=5 slices=32 dims=256x256x32 bound=true isTexture=true glError=0x0
```

内核自身写出的上传回执 `core_volume_upload_report.json`：

| 字段 | 值 |
|---|---|
| stage | `GL_TEXTURE_UPLOAD` |
| volumeTarget | `GL_TEXTURE_3D` |
| volumeDimensions | `256x256x32` |
| volumeSliceCount | `32` |
| mapCount | `3`（emerald detail / caustics / glass env） |
| textureHandleCount | `4` |
| uploadAttemptCount | `1` |
| gpuMemoryBytes | `9,437,184`（8 MiB volume + 3×0.25 MiB 光学图） |
| decodeTimeMs | `397.72` |
| uploadTimeMs | `8.37` |
| glError | `0x0` |
| uploadGlStatus | `GL_NO_ERROR` |
| status | `PASS` |

证据强度与诚实边界：

- 已证明：`glTexImage3D` 调用无 GL 错误；纹理对象有效（`glIsTexture=true`）、可绑定为
  `GL_TEXTURE_3D`（`GL_TEXTURE_BINDING_3D` 回读等于该 handle）；深度的 32 层来自同一个
  `upload` 调用内部的解码结果（32 张 WebP 切片，SHA256 已与 manifest 逐项比对通过，见 G01）。
- **未**证明：无法从驱动侧反查 immutable storage 的 depth。Android 的 `GLES30` 绑定不导出
  `glGetTexLevelParameteriv`，`GL_TEXTURE_DEPTH` 在该绑定上不可查。因此 `slices=32` 的来源被显式
  标注为 `slicesFromUploadTelemetry`，不冒充 driver 查询结果。若需要 driver 级证明，唯一途径是
  在真机上用 native EGL/GLES 头文件调用（`GLES3/gl3.h` 的 `glGetTexLevelParameteriv`），本轮未做。

## 3. 实际渲染画面

| 文件 | 场景 | 说明 |
|---|---|---|
| `g02_orb_only.jpg` / `.png` | `OrbSceneMode.ORB_ONLY` | 纯 Orb：双壁水晶玻璃壳、256×256×32 体积液核、C01/G01/G02/A01/A02 五条 Resident 丝带、粒子气泡、HDR Bloom + ACES 后处理 |
| `g02_task_perimeter_demo.jpg` / `.png` | `OrbSceneMode.TASK_PERIMETER_DEMO` | Tab3 完整场景：照片 + Orb + 能量流 + Perimeter 水光在同一 GL 画布内合成 |

面板叠印的实时遥测（截图内可见）：`frames`、`fps`、`GL_*`、`MAX_3D_TEX`、
`VOLUME LOADED loaded=true 256x256x32`、`DECODE/UPLOAD`、`TEX3D id=… slices=32 bound=true isTex=true err=0x0`。

## 4. 首次崩溃与根因（已修复，留档）

首版在 `GLThread` 上 `Fatal signal 11 (SIGSEGV) ... fault addr 0xdd0`，栈顶
`OrbV3GlHost.captureEnvironment`（`logcat_pre_fix_sigsegv.txt`）。

根因：构造函数里 `queueEvent { captureEnvironment() }` 早于 ES3 context 建立，在无 current context
的 GL 线程上调用 `GLES30.glGetIntegerv` → native 空指针。

修复：改为内联 `GLSurfaceView.Renderer` 包装器，`onSurfaceCreated` 内先转发
`scene.onSurfaceCreated(...)`，再 `captureEnvironment()`；3D 纹理校验放在首次 `onDrawFrame`
之后（此时上传已完成）。

## 5. 与生产 ES2 Host 的隔离证明

- 生产 ES2 Host：`waterlight-renderer/src/main/java/com/yujian/ai/ui/waterlight/renderer/WaterLightGlSupport.kt`
  仍为 `EGL_CONTEXT_CLIENT_VERSION = 2`，本轮**零改动**（该文件不在本次改动清单内）。
- 识别页 ES2 overlay：`recognition-ui/src/main/java/com/yujian/ai/ui/recognition/RecognitionPerimeterShaderOverlay.kt`
  仍为 ES2，本轮**零改动**。
- 全仓唯一的 `setEGLContextClientVersion(3)` 位于 `OrbV3GlHost`。

## 6. 编译与测试

- `:waterlight-renderer:compileDebugKotlin` → 0 error；`:app:assembleDebug` → `BUILD SUCCESSFUL`。
- `:waterlight-renderer:testDebugUnitTest` → 通过。
- `:recognition-ui:testDebugUnitTest` → 299 tests / 1 failed：
  `RecognitionEvidenceZipExporterTest.boundedCommandCaptureDegradesGracefullyOnTimeoutTruncationAndMissingBinary`。
  该用例以 `sh -c` 构造超时场景，而本机 `Get-Command sh` 为 `False`（Windows 无 POSIX shell），
  属**环境不兼容的既有失败**，与本轮改动无关（本轮未修改 `recognition-ui` 任何文件）。

## 7. 本轮未完成（不得计入完成）

- 无真机 GPU 证据；全部设备证据来自 SwiftShader 软渲染。
- 未做逐层像素回读比对（32 层 → 源 WebP 中心像素），因此 32 层内容是"上传无错 + 尺寸/显存分配一致"级别的证明，而非逐字节证明。
- 未接生产识鱼页面（见 `G05_PRODUCTION_COMPOSITE_PLAN.md`），未触发任何真实识鱼流程。