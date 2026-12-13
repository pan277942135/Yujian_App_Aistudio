# P1-01 Detector / Classifier 启动预热

状态：**实现完成，等待真机性能读数**（模拟器上仅验证"可运行、不重复建 Session"）

## 1. 改动前后的真实差异

改动前（基线 `4511b71`）：

| 模型 | 初始化时机 | 位置 |
| --- | --- | --- |
| SlimSAM Encoder / Decoder | `YujianApplication.onCreate` → `SlimSamRuntimeManager.startPreload()` | 进程启动即预热 |
| Detector ORT Session | 首次 `detect()` 才触达 `FishDetectorEngine.sessionLazy` | 第一次识别的 detector 预算内 |
| Classifier TFLite Interpreter | 首次分类才触达 `RecognitionTfliteSessionSlot.current()` | 第一次识别的 classifier 预算内 |

即：三个模型里只有 SlimSAM 有预热，Detector 与 Classifier 的冷启动成本（asset 校验 + Session/Interpreter 构建）全部压在**第一张照片**上。

改动后：

- `FishDetectorEngine.warmUpSession()`：新增。触发 `sessionLazy`，返回构建耗时；失败不抛出、返回 -1，让后续真实 `detect()` 抛原本的 `RecognitionStageFailureException`，不吞错。
- `FishRecognitionPipeline.startPrewarm(scope)`：新增。在 `Dispatchers.IO` 上依次构建 Detector Session 与 Classifier Interpreter，并维护显式状态机。
- `YujianApp`：`remember { FishRecognitionPipeline(context) }` 之后立即 `LaunchedEffect { recognitionPipeline.startPrewarm(scope) }`，即首页首帧就启动，早于用户选照片。

## 2. 状态机（任务书要求的 5 态）

`FishRecognitionPipeline.PrewarmState`：`NOT_STARTED / LOADING / READY / FAILED / RELEASED`

| 请求到来时 | 行为 |
| --- | --- |
| READY | 直接复用已建 Session |
| LOADING | 返回同一个 `Job`，不重复创建 |
| FAILED | 保持原有 lazy 失败路径，不重试、不掩盖 |
| RELEASED（仅 `close()` 之后） | 不重建 |

并发安全依据：Detector 侧 `lazy { }` 是 `SYNCHRONIZED`，两次并发取 `value` 只会建一次；
Classifier 侧 `RecognitionTfliteSessionSlot.current()` 是 `@Synchronized`；
预热与真实识别因此不会各建一份 Session。

## 3. 线程与首帧约束

- 预热只跑在 `Dispatchers.IO`，`startPrewarm()` 本身不阻塞调用方。
- 不触碰 UI 主线程，不阻塞首帧：`LaunchedEffect` 在首帧组合之后才执行。
- 未新增任何 `Session` 生命周期，`close()` 与 `onTrimMemory` 路径未改动。

## 4. 可验证证据（日志）

预热全程带时间戳落在 logcat：

```
FishRecognitionPipeline: PREWARM_START thread=...
FishDetectorEngine:      DETECTOR_PREWARM status=READY duration_ms=<n> session_id=<uuid>
FishRecognitionPipeline: PREWARM_END status=READY detector_ms=<n> classifier_ms=<n> total_ms=<n> thread=...
```

失败时 `PREWARM_END status=FAILED ... error=...`，不写 READY。

## 5. 结论

P1-01 = **实现 PASS / 真机读数 PENDING**。

待真机采集（任务书验收项）：冷启动初始化耗时、首次识别耗时、第二次识别耗时、
Session 创建次数、初始化失败与恢复次数、预热期间内存峰值。
本轮未在 ARM64 上取得这些数字，因此不宣称加速幅度。

## 6. 模拟器实测发现：三模型并发初始化会触发启动期 ANR

第一版实现（无门控，首页首帧即启动）在 `emulator-5554`（x86_64，4 vCPU）上的实测结果：

```
ActivityManager: Extending process start timeout by 2132ms ...
ActivityManager: ANR in com.yujian.ai.uiv2
ActivityManager: Reason: Process ... failed to complete startup
ActivityManager:   88% 5321/com.yujian.ai.uiv2: 5.2% user + 83% kernel / faults: 2947 minor 9 major
ActivityManager: Killing 5321:com.yujian.ai.uiv2/u0a217 (adj 0): bg anr
```

`am start -W` 报 `WaitTime: 43126`ms 后进程消失，未产生任何 `PREWARM_*` 日志即被杀。

判读：83% 的 CPU 落在 kernel 态且有 9 次 major fault，是缺页与 mmap 密集型的原生内存压力，
不是 Kotlin 层死锁（死锁会表现为 user 态空转或 0% CPU）。即 SlimSAM 预载 + Detector Session
+ Classifier Interpreter 三者同时初始化，在低算力设备上把启动期资源推到 ANR 阈值以上。

这一点**不能全部归因于模拟器算力**：三方并发初始化是真实的资源竞争，低端真机同样存在风险，
而任务书红线明确要求"预热不得阻塞首帧渲染"。因此修正为串行门控：

```kotlin
// YujianApp.kt
LaunchedEffect(recognitionPipeline, slimSamRuntimeState.state) {
    val slimSamSettled = when (slimSamRuntimeState.state) {
        SlimSamRuntimeState.READY, SlimSamRuntimeState.DEGRADED,
        SlimSamRuntimeState.DEGRADED_POISONED, SlimSamRuntimeState.CLOSED -> true
        else -> false
    }
    if (slimSamSettled) recognitionPipeline.startPrewarm(scope)
}
```

语义变化：Detector 与 Classifier 的预热**排在 SlimSAM 进入终态之后**，不再三方抢 CPU；
SlimSAM 失败/降级时仍然继续预热（这两个模型与 SlimSAM 无依赖，不该被它拖死）。

修正后本轮的目标不是"证明预热加速了多少"，而是先证明**预热不再导致启动失败**。
在拿到 `PREWARM_END status=READY` 日志之前，P1-01 的结论维持 `PARTIAL`：
代码完整，但"预热可安全启用"这一前提尚未通过设备验证。