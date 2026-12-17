# DB_R1 冷启动并行初始化实测（合同测试 A/B，软件模拟器）

时间：2026-12-17 21:41–21:42（主机）　设备：emulator-5554，API 36，`-gpu off -memory 3072`（**软件渲染/x86，无 NNAPI/GPU 外推性**）
APK：本轮 `:app:assembleDebug` 增量包，298,808,546 B，SHA256 前缀 `27A815FFC40C694F`（完整值见构建输出；非最终 clean APK）
代码：`YujianApplication.kt` 并行派发 + `EngineStartupRegistry`；提交见 git。

## 1. 测试 A：清进程冷启动时间线（真实 logcat）

`am force-stop` → `logcat -c` → launcher 启动。关键行存 `cold-start-key-lines.txt`，全量 `cold-start-logcat.txt`。

| 墙钟 | 事件 | 数值/证据 |
|---|---|---|
| 21:41:55.963 | `FishRecognitionPipeline PREWARM_START` | 日志打印点在 `startPrewarm` 调用线程（main），实际任务在 `DefaultDispatcher-worker-4`（见 END 行），调用不阻塞 |
| 21:41:56.025 | `APP_READY=READY` | elapsed **166ms**，proof=`APPLICATION_ON_CREATE_COMPLETED, mainThreadBlockingWork=dispatch-only`，version=`2.3.3-orb-wake-v1.1-20261103` |
| 21:41:56.025–026 | DETECTOR/CLASSIFIER/MAGICTOUCH/ORB_CPU/WATERLIGHT_CPU/GLYPH_CPU 进入 `LOADING`；三个 GPU 门禁与 SCENE_ENGINE 为 `NOT_REQUESTED`；`YUJIAN_ENGINE_READY=false` | 注册表如实反映，未把建对象当 READY |
| 21:42:06.616 | Pipeline `PREWARM_END WARM_READY` | `detector_ms=6214`（会话构建）、`classifier_ms=100`、`total_ms=10653`，worker-4 |
| 21:42:06.853 | DETECTOR/CLASSIFIER `READY` | 注册表 elapsed 9625/10890ms（含 warmUpInference 与 250ms 轮询量化），proof 来源 `modelPrewarmStates=WARM_READY` |
| 21:42:08.436 | MagicTouch `WARM_READY` | elapsed **12507ms**，`warmUpMs=8889`，`runtimeInstancesCreated=1`、`runtimeGeneration=1`，modelSha256=`38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03` |
| 21:42:08.45 | ORB/WATERLIGHT/GLYPH CPU 仍 `LOADING` | Preloader 无完成回调，本轮不标 READY（已知缺口） |

**并行结论**：旧实现中 Detector/Classifier 必须等 MagicTouch 终态才启动；本轮 Pipeline 与 MagicTouch 在同一冷启动窗口内并发（Pipeline 21:42:06 完成、MT 21:42:08 完成），且 MagicTouch 仅 1 个运行实例。Application `onCreate` 派发耗时 166ms，未在主线程做模型推理。

## 2. 测试 B：首页是否与初始化同时可用

启动约 35s 截图 `r1_cold_start_35s.png`：渔见首页（3 鱼种/3 鱼获/1 天、草鱼 1.3kg 卡、拍照识鱼 Orb CTA）已完成绘制，应用进程 pid 2343 存活，`topResumedActivity=MainActivity`，`FATAL EXCEPTION=0`，`ANR in com.yujian=0`。

**但必须记录的负面现象**：截图时前台存在系统对话框 **“System UI isn't responding”**；logcat 在 21:42:16.741 记录 `DropBoxManagerService add tag=system_app_anr`。即系统 UI（非渔见进程）在软件模拟器三路原生模型并发预热 + JIT/CPU 饱和期间发生 ANR。

- 不能据此判定渔见主线程 ANR（无 `ANR in com.yujian`、首页已渲染、进程存活）；
- 也不能忽略：**无界并发模型预热在低 CPU/无硬件加速环境会造成系统级卡顿**。这与合同 §05“有界、不得造成首页卡顿/ANR”仍有差距。
- 模拟器为 `-gpu off`、3GB、x86 软件推理，数值与 SystemUI ANR **不能外推华为 CMS-AL20**；但它是有界并发策略的真实预警。

## 3. 尚未满足（不得标记达标）

- 未做有界原生模型许可池/错峰：当前为验证“真并行”直接移除跨引擎等待；下一步应按设备内存/CPU 设定并发上限（建议 2）并把排队记为 `QUEUED` 等待耗时，而不是恢复“等 MagicTouch 完成”的无依赖串行。
- ORB/WATERLIGHT/GLYPH CPU 缺完成回调；GPU 三门禁、SCENE_ENGINE、Result/Evidence 未接真实回执；`YUJIAN_ENGINE_READY` 仍为 false 是预期。
- 测试 C 首次拍照无重复初始化、D 连续识别复用/Session 隔离、E 后台与 GL 丢失恢复、F PSS/Native Heap/GPU/GC 与首页首帧，均未执行。
- 华为 CMS-AL20 冷启动并发峰值、NNAPI/GPU 代理、发热与 SystemUI 表现需真机实测。

## 4. 复跑

```powershell
adb shell am force-stop com.yujian.ai.uiv2
adb logcat -c
adb shell monkey -p com.yujian.ai.uiv2 -c android.intent.category.LAUNCHER 1
# 35s 后：
adb logcat -d | Select-String "YujianEngineStartup|PREWARM_START|PREWARM_END|system_app_anr|FATAL"
```
