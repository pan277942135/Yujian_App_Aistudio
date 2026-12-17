# DB_R1 P0-STARTUP 冷启动并行初始化审计与落地（Round01 补充合同）

更新：2026-12-17　分支 `db/yujian-r1-production-closure`
基线：fc74eee　本轮代码：见文末提交（EngineStartupRegistry + YujianApplication 并行调度）

> 证据分级：[STATIC] 代码直接可读；[UNIT] JVM 单测；[BUILD] 编译/打包；[DEVICE-PENDING] 需模拟器/华为实跑。
> 本轮**不**把“已派发预加载”表述为“全部 READY”。GPU 门禁、GL 丢失恢复、A–F 设备数据未完成前，`YUJIAN_ENGINE_READY` 不会为真。

## 1. 改动前真实启动链路 [STATIC]

入口 `app/src/main/AndroidManifest.xml:16` → `.YujianApplication`（`YujianApplication.kt`）。

| 资源 | 改动前触发点 | 线程/单飞 | 结论 |
|---|---|---|---|
| MagicTouch V2 分割 | `YujianApplication.kt:32` `magicTouchRuntimeManager.startPreload()` | 管理器自有 `Dispatchers.IO` scope + `initMutex`/`preloadJob`，重复调用不重建（`MagicTouchRuntimeManager.kt:76-116`），真实 `initialize()`+`warmUp()` 后才 `WARM_READY`（:89-93,212） | 已启动即预热，READY 有真实推理回执与 `warmUpMs/modelSha256` |
| Orb / Glyph CPU | `YujianApplication.kt:36` `WaterWorldProductionPreloader.startPreload(this)` | orb/glyph 独立 daemon 单线程池 + 2 线程 mask 池 + `ProcessPreloadSlot` 单飞（`WaterWorldProductionPreloader.kt:26-77`） | 已启动即并行；但**无进程级完成 StateFlow/回调**，Application 无法记录 ORB_CPU/GLYPH_CPU 完成耗时 |
| Detector + Classifier | `YujianApplication.kt:37-53`：协程先 `await` MagicTouch 进入 `WARM_READY/FAILED/RELEASED`，**之后**才 `recognitionPipeline.startPrewarm()` | pipeline 内 Detector→Classifier 串行且共用 `modelUseMutex`（`FishRecognitionPipeline.kt:81-153`），`WARM_READY` 需私有推理（:38 注释、:106,:114） | **存在跨引擎串行门**：Detector/Classifier 被 MagicTouch 终态阻塞；pipeline 内部两模型也串行 |
| GPU（Shader/Texture/FBO/Mesh/Atlas） | 无 Application 级 EGL 上下文；随真实 GL Surface/渲染器生命周期创建（`WaterWorldProductionOrb.kt` Surface 回调、`WaterWorldRenderTargetPool` 等） | 必须在 GL 线程 | 合同要求“GPU Context 建立后立即上传”，当前进程启动阶段**没有 headless EGL 预热**，ORB_GPU/WATERLIGHT_GPU/GLYPH_GPU 无启动回执 |
| 状态机/阶段控制器 | 识别会话/ViewModel 进入时创建（非 Application 单例） | — | SCENE_ENGINE_READY 尚无进程级启动回执 |
| Evidence 写入 | 识别 run/导出时创建目录与 writer；Application 注释明确“启动期不需要 attempt 目录”（旧 :33-35） | 后台线程 | EVIDENCE_WRITER_READY 非启动常驻，属按需；与“后台写入模块提前加载”不冲突但需定义常驻 writer 边界 |

`by lazy` 全仓 21 处/7 文件（[STATIC] 计数）：`FishRecognitionEngine.kt`(2)、`FishDetectorEngine.kt`(2)、`WaterWorldRenderTargetPool.kt`(13)、`OrbGlyphReadyBundle.kt`(1) 及测试。模型 lazy 的“首次识别才建会话”已被 `startPrewarm` 提前；RenderTarget 类 lazy 依赖真实 GL Surface，**不能**在无 GL 上下文的 Application 线程提前创建，强行提前会违反 §03（GL 必须在所属线程）。这些需逐个标注“可提前的 CPU 初始化”与“必须等 GL 上下文的 GPU 资源”，不能一刀切改启动触发。

## 2. 本轮落地（可验证）

### 2.1 全局 READY 注册表 [UNIT]

新增 `application-core/.../ai/startup/EngineStartupRegistry.kt`：

- 合同 §06 的 11 个门禁枚举（`APP/DETECTOR/CLASSIFIER/MAGICTOUCH/ORB_CPU/ORB_GPU/WATERLIGHT_CPU/WATERLIGHT_GPU/GLYPH_CPU/GLYPH_GPU/SCENE_ENGINE`）+ 可选 `RESULT_RESOURCES/EVIDENCE_WRITER`。
- 每个回执含 `phase/resourceVersion/startedAt/completedAt/elapsedMs/error/proof`，单调时钟（nanoTime），线程安全。
- **反伪造**：未 `begin` 或无 version/proof 的 `succeed` 被拒绝并记录 `READY_REJECTED` 协议违规；`FAILED/DEGRADED` 不计入 `YUJIAN_ENGINE_READY`；READY 为终态，迟到 fail 不覆盖；失败后允许重试并重置开始时间。
- `blockingGates()`/`toLogLines()` 直接供 logcat 与 Evidence 文本。

测试 `EngineStartupRegistryTest.kt` 8 例：未开始拒绝 READY、缺 proof 拒绝、单飞不重置计时、失败/降级阻断聚合、READY 终态、重试恢复、可选门禁不参与聚合、日志含全部门禁。`:application-core:testDebugUnitTest` 通过。

### 2.2 Application 并行调度与真实状态接入 [BUILD]

重写 `YujianApplication.kt`：

- `onCreate` 仅做轻量派发：APP_READY begin/succeed（proof=`APPLICATION_ON_CREATE_COMPLETED`，表示主线程初始化派发完成，**不等于首页首帧**）。
- MagicTouch、WaterWorld CPU、Detector/Classifier **同时立即派发**；删除“等 MagicTouch 终态再 startPrewarm”的串行协程门。各 owner 原有单飞锁保留，因此不会产生重复模型实例。
- MagicTouch 经 `state.collect` 映射真实 `WARM_READY/FAILED/RELEASED`，proof 带 `warmUpMs/modelSha256/runtimeInstancesCreated/runtimeGeneration`。
- Detector/Classifier 经 `modelPrewarmStates()` 有界轮询（250ms，终态退出）映射，proof 标明来源是真实 `WARM_READY` 状态而非对象创建。
- ORB_CPU/WATERLIGHT_CPU/GLYPH_CPU 仅记录“已派发 LOADING”；因 Preloader 尚无完成回调，**不标记 READY**。
- GPU/SCENE_ENGINE/RESULT/EVIDENCE 保持 `NOT_REQUESTED`，直到对应 GL/状态机/writer owner 接入回执。

`:app:compileDebugKotlin` BUILD SUCCESSFUL；`:app:assembleDebug` 产出 298,808,546 B、2026-12-17 21:31 的 APK（完整 SHA 以提交后/最终 clean 构建为准，本轮为增量构建）。

## 3. 尚未完成且不得虚报

1. **GPU 启动预热（§03 硬要求）**：需在 GL 所属线程（或 headless EGL 共享上下文）实现 Shader 编译/Texture/Mesh/FBO/Atlas 上传与一次预热绘制，并把 `ORB_GPU/WATERLIGHT_GPU/GLYPH_GPU_READY` 接到真实上传/呈现回执；Application 主线程不得直接调 GL。当前未实现，`YUJIAN_ENGINE_READY=false` 是真实状态而非缺陷掩盖。
2. **WaterWorld CPU 完成回调**：需给 `ProcessPreloadSlot`/Preloader 增加完成/失败监听并接入注册表，消除只 LOADING。
3. **SCENE_ENGINE/Result/Evidence 启动边界**：确认状态机是否可进程级预建；Result 必要资源与 Evidence 后台 writer 的常驻/按需策略。
4. **并行的内存权衡需设备数据**：删除 MT→Pipeline 串行门后，冷启动并发模型加载峰值 PSS/Native Heap 必须在测试 F 实测；若低端机峰值过高，应使用“有界原生模型许可池（如并发 2）+ QUEUED 等待耗时记录”，而不是恢复无依赖的串行等待。模拟器软件渲染数据不能外推 CMS-AL20。
5. **A–F 设备验收未完成**：A 冷启动时间线、B 首页等待预加载、C 首次拍照无重复初始化、D 连续识别复用/Session 隔离、E 后台恢复与 GL 丢失、F 内存/首帧/GC。本轮尝试 emulator-5554 时 adb 重启、设备掉线，未取得新代码冷启动 logcat；不得用旧基线冒烟冒充。
6. §04 lazy 审计需逐文件出“可提前 CPU / 必须等 GL / 可保留按需”三分类表与改动，避免为提前而在主线程初始化或在无 GL 上下文创建 RenderTarget。

## 4. 复跑入口

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :application-core:testDebugUnitTest --tests "*EngineStartupRegistryTest"
.\gradlew.bat :app:assembleDebug
# 装机后：
adb shell am force-stop com.yujian.ai.uiv2
adb logcat -c
adb shell monkey -p com.yujian.ai.uiv2 -c android.intent.category.LAUNCHER 1
adb logcat -d -s YujianEngineStartup:* FishRecognitionPipeline:*
```

预期：启动即同时出现 MagicTouch/WaterWorld 派发与 `PREWARM_START`（不再等待 MT 终态）；各 READY 行带 elapsed/proof；未接入的 GPU 门禁保持非 READY。
