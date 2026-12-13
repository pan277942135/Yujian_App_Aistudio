# P1 设备验证：模拟器路线实测记录

状态：**BLOCKED**（模拟器不能作为预热可安全启用的证据；真机 ARM64 读数待用户执行）

本文件记录两轮 `emulator-5554` 实测的原始结论，以及由此产生的一处实现修正。
它不是性能数据，因为在拿到第一条 `PREWARM_END status=READY` 之前不存在可用的性能数据。

## 1. 环境

| 项 | 值 |
| --- | --- |
| 设备 | `emulator-5554`，Google `sdk_gphone64_x86_64` |
| ABI | `x86_64`（**非 ARM64**） |
| Android | 16 / SDK 36 |
| 包 | `com.yujian.ai.uiv2`，主入口 `com.yujian.ai.MainActivity` |
| APK | `app-debug.apk` SHA256 `2F38BD88F08578D3E3877707330C236A0D97E5E89991552730EFE2F3C6F9CE31`（202,719,597 B） |

该模拟器承载渔见完整链路的能力此前已被记录为不足：SlimSAM Encoder 单次 `durationMs=120452`、
`SLIMSAM_PREWARM_DEADLINE attempt_timeout_ms=60000`、本轮之前已崩溃 5 次。

## 2. 第一轮：无门控预热 → 启动期 ANR

实现方式：`LaunchedEffect(recognitionPipeline) { recognitionPipeline.startPrewarm(scope) }`，
首页首帧即启动 Detector Session 与 Classifier Interpreter，与 `onCreate` 里已启动的 SlimSAM 预载并发。

结果：`am start -W` 返回 `WaitTime: 43126`ms，随后进程消失，`pidof` 为空。

```
ActivityManager: Extending process start timeout by 2132ms for ProcessRecord{...}
ActivityManager: ANR in com.yujian.ai.uiv2
ActivityManager: Reason: Process ProcessRecord{...5321:com.yujian.ai.uiv2/u0a217} failed to complete startup
ActivityManager:   88% 5321/com.yujian.ai.uiv2: 5.2% user + 83% kernel / faults: 2947 minor 9 major
ActivityManager: Killing 5321:com.yujian.ai.uiv2/u0a217 (adj 0): bg anr
```

判读依据（为什么这不是 Kotlin 层死锁）：

- CPU 分布为 `5.2% user + 83% kernel`。线程死锁或锁争用会表现为 user 态空转或 CPU 接近 0。
- `83% kernel` 配合 `2947 minor / 9 major` fault，是缺页与 mmap 密集型原生内存压力，
  与"三个模型的 Session / Interpreter 同时建立、原生堆同时增长"一致。
- 全程未产生任何 `PREWARM_START` 日志，说明进程在预热写第一行日志之前就被判定启动失败。

据此对实现做了一处修正（详见 `P1_01_PREWARM.md` 第 6 节）：Detector 与 Classifier 的预热
改为在 SlimSAM 预载进入终态（`READY / DEGRADED / DEGRADED_POISONED / CLOSED`）之后才启动，
不再三方抢 CPU。这是一处真实的资源竞争修正，不是为了让日志好看。

## 3. 第二轮：门控后 → 进程存活，但 UI 层不可用

同一 APK 路径重新构建（`p1_build7.log`，`BUILD SUCCESSFUL in 1m 34s`），APK SHA256 更新为
`2F38BD88F0...F9CE31`，`adb install -r` → `Success`，`pm clear` → `Success`，`logcat -c`。

结果：

- 等待 55 秒后 `pidof com.yujian.ai.uiv2` = `5574`，**进程未被 kill**，启动期 ANR 不再出现。
- `SlimSamTiming: event=SLIMSAM_RUNTIME_READY stage=RUNTIME_INITIALIZATION ... ortVersion=1.29.0 ... result=READY` 正常产出，
  说明 SlimSAM 侧门控条件在本机可以达成。
- 但界面停在应用自带的「启动诊断」页（"上次运行发生异常。请导出日志发回分析"），未进入主界面，
  因此 `YujianApp` 的根组合未建立，`FishRecognitionPipeline` 从未被创建，**依旧没有任何 `PREWARM_*` 日志**。
- 同一时间系统层自身 ANR：`Pixel Launcher isn't responding`，`CriticalEventLog` 记录
  `half_watchdog: Blocked in monitor com.android.server.input.InputManagerService ... for 15s, Blocked in handler on display thread (android.display) for 15s`。

尝试关闭弹窗并点击「重试打开渔见」：`input tap` 与 `keyevent 4` 后界面退到桌面，
「Pixel Launcher isn't responding」再次弹出，重试按钮未生效。

## 4. 结论

- 门控修正有效：启动期 `failed to complete startup` 的 ANR 在第二轮未复现。
- 但**预热是否真的执行、是否降低首次识别耗时，本轮完全没有证据**。连 `PREWARM_START` 都没有，
  不存在任何可以宣称的收益。
- 系统 Launcher 与 InputManagerService 同时 ANR，说明该模拟器整机算力已不足以支撑本应用的启动负载。
  这是环境能力上限，与 P1 改动无关；也意味着**模拟器不能作为"预热可安全启用"的验收环境**。
- 按红线要求，不以模拟器渲染或数据冒充华为真机验收。因此：

| 验收项 | 状态 |
| --- | --- |
| 冷启动初始化耗时 | BLOCKED（无数据） |
| 首次识别耗时 / 第二次识别耗时 | BLOCKED（无数据） |
| Session 创建次数 | BLOCKED（未触发预热） |
| 初始化失败与恢复次数 | BLOCKED（未触发预热） |
| 预热期间内存峰值 | BLOCKED（无数据） |
| 启动不再 ANR（门控回归） | PASS（单轮，非统计有效样本） |

## 5. 真机执行清单（待用户执行）

1. 安装 `app-debug.apk`（SHA256 见第 1 节），`pm clear` 后冷启动。
2. 抓 `adb logcat -s FishRecognitionPipeline FishDetectorEngine SlimSamTiming`，
   确认 `PREWARM_START` → `DETECTOR_PREWARM status=READY duration_ms=` → `PREWARM_END status=READY`。
3. 记录 `total_ms`、`detector_ms`、`classifier_ms`，与不加预热时的首次识别耗时对比。
4. 采集预热期间内存峰值（`dumpsys meminfo com.yujian.ai.uiv2` 的 `TOTAL PSS` 与 `Native Heap`）。
5. 连续两次识别，确认第二次不再新建 Session（日志中 `session_id` 不变）。