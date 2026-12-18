# P0 启动合同：Orb/WaterLight/Glyph CPU 阶段真实完成回执

时间：2026-12-18 06:13（设备日志时区）　设备：emulator-5554 API36 软件渲染，debug 包
APK SHA256：`A5EE90E05EDAB9593F71030F8F146EF5ADD230F156021593EF5F7AAE1CF94E94`（298,808,546 B，本地 `LOCAL_UNVERIFIED` 版本号，非 CI/release 包）

## 本轮代码增量

- `WaterWorldProductionPreloader.cpuStageStatuses()`：跨模块只读 CPU 阶段状态（ready/loading/failed/version/attempts/failure/sharedCpuOwner），不代表 GPU 上传。
- `YujianApplication.observeWaterWorldCpuReadiness()`：单条 250ms 有界轮询协程，把 ORB_CPU / WATERLIGHT_CPU / GLYPH_CPU 接到注册表真实槽位；READY 必须有版本+proof，失败走 `fail`，不把对象创建当 READY。
- 新增 `CpuStageStatusTest` 2 例（成功三态 + 终态失败），通过；`:app:testDebugUnitTest` 与 `:app:assembleDebug` 成功。

## 冷启动实测关键行（清进程后 LAUNCHER）

```
06:13:57.470 APPLICATION onCreate dispatched all CPU/model preloads
06:13:58.782 ORB_CPU_READY=READY elapsed_ms=1364 version=...:LOCAL_UNVERIFIED
   proof=source=cpuStageStatuses,attempts=1,cpuOnly=true,gpuUploadPending=true,
   includes=scene_graph,mesh_bindings,optical_config,motion_profile
06:13:58.802 WATERLIGHT_CPU_READY=READY elapsed_ms=1386
   proof=...,sharedCpuStage=ORB_CPU,includes=scene_graph,mesh_bindings,optical_config,motion_profile
06:14:07.601 GLYPH_CPU_READY=READY elapsed_ms=10175
   proof=...,includes=glyph_resources,species_map_15,mask_prewarm
06:14:06.677 MagicTouch warm ready
06:14:09.280 pipeline terminal aggregate=WARM_READY
```

进程 PID 7734 存活，日志窗口无 `FATAL EXCEPTION`。原始：`cold-cpu-logcat.txt`。

## 口径与未完成（不得外推）

1. ORB_CPU 与 WATERLIGHT_CPU 共享 `WaterWorldAssetStaging.stageAndLoad` 这一 CPU 阶段（场景图/mesh 绑定/optical 配置/运动 profile 的解析与文件暂存）；proof 中显式标 `sharedCpuStage=ORB_CPU`，不是两个独立加载器，也**不是** Orb 五条丝带 Mesh 已上传 GPU。
2. GLYPH_CPU 仅表示字形运行时资源、15 项鱼种映射与 mask 预热缓存的 CPU 加载；**不是** Glyph Atlas 纹理上传，也不是 82 GPU 源在生产 GL 捕获链路的验收。
3. 因此 `YUJIAN_ENGINE_READY` 仍为 **false**：`ORB_GPU_READY / WATERLIGHT_GPU_READY / GLYPH_GPU_READY / SCENE_ENGINE_READY` 以及 RESULT/EVIDENCE 边界尚未接入真实 GL 线程/状态机回执。这是如实状态，不是回归。
4. 软件模拟器绝对耗时（GLYPH 约 10.2s）受 x86/软件 I/O 影响，不能作为华为 CMS-AL20 指标；未做启动峰值 PSS/GC/首帧序列。
5. 未覆盖测试 E 的真实 EGL context 丢失重建、相机/选图 UI、Session 身份隔离、Orb/WaterLight/Glyph 首次拍照不重建的 UI 级断言。
