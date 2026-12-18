# P0-GPU 资源生命周期 × GL 线程完成回执（局部增量，未达合同终态）

- 日期：2026-12-18
- 分支：`db/yujian-r1-production-closure`
- 代码提交：`97f4c990c576e6dda2d034dafea49577371bdf80`
- Tree：`9ea2d39457a0c84b25836c317e7712f8dec6e887`
- 基线：`01d9899ea748716e821617e43c496f0991cb9208`

> 结论边界：本次只落地 **GPU 生命周期状态机、GL 线程/代际校验、EGL 丢失失效与重建回执通道**，并通过 JVM 单测与一次模拟器冷启动无崩溃验证。**尚未在真实识别 Result GL Surface 上观测到 ORB/WATERLIGHT_GPU_READY，未注入真实 EGL_CONTEXT_LOST 重建，未接入 GLYPH_GPU 实际上传信号，也未实现 Application 启动期 Headless EGL 预上传。** 因此不得表述为 P0 补充合同 GPU 部分整体 PASS。

## 1. 本次真实改动

| 文件 | 改动 |
|---|---|
| `waterlight-renderer/.../host/ProductionGpuReadiness.kt` | 新增进程级 GPU 回执中心（无 Android/EGL 类型，纯状态机）。按 `contextGeneration` 管理 ORB/WATERLIGHT/GLYPH；记录 GL 所属线程；只有真实 composite 帧（11 pass、4 鱼、5 resident、`eglSwapBuffers` 成功后的帧序号）才把 ORB/WATERLIGHT 置 READY；`onContextReleased` 将本代际 READY 置 LOST，旧代际释放不得覆盖新 context；错误线程/旧代际只记 protocol violation，不覆盖有效 READY。 |
| `waterlight-renderer/.../host/WaterWorldProductionOrb.kt` | 在生产 `WaterWorldProductionTextureView` 的三个真实点挂钩：`eglMakeCurrent`+GL 字符串读取后 `onContextCreated`；首帧 11 pass 渲染并 swap 成功的 `if (!orbGlReady)` 块 `onCompositeFramePresented`；`releaseEgl()` 在仍持有 EGLContext 时 `onContextReleased("EGL_RELEASE_OR_CONTEXT_LOST")`。 |
| `application-core/.../startup/EngineStartupRegistry.kt` | 新增 `invalidate(gate, reason)`：允许 READY/LOADING/QUEUED 在 EGL 丢失后迁移到 DEGRADED；恢复需新一轮 `begin`+`succeed` 并携带新 contextGeneration。原 `degrade()` 仍拒绝覆盖 READY。 |
| `app/.../YujianApplication.kt` | onCreate 立即将 `ORB_GPU_READY/WATERLIGHT_GPU_READY/GLYPH_GPU_READY` `queue(waiting-for-production-gl-context)`；新增 250ms 有界签名去重轮询，把 GPU 中心 READY/LOST/新 context 映射到注册表。**GLYPH_GPU 不使用 Orb composite 帧冒充**，在 glyph 上传属主接入前保持 QUEUED。 |
| 测试 | 新增 `ProductionGpuReadinessTest` 4 例；`EngineStartupRegistryTest` 新增 READY→invalidate(EGL_LOST)→新代际重新 READY 1 例。 |

## 2. 测试与构建（本机实测）

- `:application-core:test`：XML 27，tests 92，failures 0，errors 0。
- `:waterlight-renderer:test`：XML 15，tests 59，failures 0，errors 0（含新增 4 例）。
- `:app:testDebugUnitTest`：XML 45，tests 263，failures 0，errors 0。
- `:app:installDebug` 成功安装到 `emulator-5554`（API 36，软件渲染 `-gpu off`，不能外推华为 Maleoon）。
- APK：`app-debug.apk`，298,808,546 B；SHA256 `81713EE96B3520E8C8E613729B771DFD668D227E62AAC0106AA05C656A53A55F`（见 `APK_PROVENANCE_97f4c99.json`）。

## 3. 模拟器冷启动冒烟（测试 A/B 的 GPU 门观察）

清进程后 launcher 冷启动，PID `8166`，35s 后首页完整渲染（`gpu_home_after_35s.png`），日志统计：

- `FATAL EXCEPTION = 0`
- `ANR in com.yujian = 0`
- `TAB3_ORB_GL_READY / TAB3_GL_CONTEXT_READY = 0`

最终一轮注册表关键状态（完整行见 `gpu-lifecycle-key-lines.txt`）：

```
APP_READY=READY elapsed_ms=241
DETECTOR_READY=READY elapsed_ms=7801
CLASSIFIER_READY=READY elapsed_ms=9100
MAGICTOUCH_READY=READY elapsed_ms=8892 runtimeInstancesCreated=1
ORB_CPU_READY=READY elapsed_ms=1419
WATERLIGHT_CPU_READY=READY elapsed_ms=1426 sharedCpuStage=ORB_CPU
GLYPH_CPU_READY=READY elapsed_ms=8321
ORB_GPU_READY=QUEUED version=waiting-for-production-gl-context
WATERLIGHT_GPU_READY=QUEUED version=waiting-for-production-gl-context
GLYPH_GPU_READY=QUEUED version=waiting-for-production-gl-context
YUJIAN_ENGINE_READY=false
```

解释：当前生产架构中 `WaterWorldProductionTextureView` 只在识别 Result 视觉场景挂载；首页“拍照识鱼”Orb 是 Compose 静态/动画入口，不创建该 EGL Surface。因此首页等待期间 GPU 门没有可证明的真实上传，保持 QUEUED 是**符合“不得伪造 READY”的预期行为**，而不是 GPU 已预热。

## 4. 仍未证明 / 下一步（按优先级）

1. **Result GL 首帧回执设备证据**：用可复现的识别 Session（仪器测试注入固定照片/Result 路由，或人工拍照）进入生产 WaterWorld Surface，抓取 `TAB3_ORB_GL_READY` 与注册表 `ORB_GPU_READY/WATERLIGHT_GPU_READY=READY`，核对 proof 中 `contextGeneration/frameSequence/renderPassCount=11/glRenderer`。
2. **测试 E 真实 EGL 丢失**：注入 Surface 销毁/`EGL_CONTEXT_LOST`（或开发者选项销毁后台 Activity Surface），验证注册表 READY→DEGRADED(`EGL_RELEASE_OR_CONTEXT_LOST`)→`recoverGlAfterFailure` 新 generation→重新 READY，且无重复 context/资源泄漏。当前 `releaseEgl()` 挂钩与单测只证明状态机，未做设备注入。
3. **GLYPH_GPU 真实属主**：在 glyph transition/atlas 上传完成回调（`setOrbGlyphPrewarmStateChangedListener` / Glyph Atlas 纹理上传）接入独立 `ProductionGpuReadiness.Engine.GLYPH` 完成信号；不能用 Orb 场景首帧替代。
4. **启动即 GPU 预热的架构决策**：合同 §01/§02 要求 Application 启动即准备 GPU 资源，但 Application 无 GL Context，且现有 Orb 资源与 Result Surface/尺寸/照片纹理绑定。两条可落地方向需二选一验证：
   - 进程级共享 EGL Context + 专用 GL 线程 + PBuffer 预热（shader/program/VBO/通用纹理/Atlas），Result Surface 复用共享对象；
   - 或在最早可创建 Surface 的首页挂载不可见/1px 预热 GL 宿主并真实编译上传通用资源。
   二者都涉及 EGL 共享与生命周期改造，不能仅靠把初始化提前到主线程。
5. 华为 CMS-AL20 真机 GL 线程、内存与前后台恢复仍由用户验收；软件模拟器数据不得替代。
