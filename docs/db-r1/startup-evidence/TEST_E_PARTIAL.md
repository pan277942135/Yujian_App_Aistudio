# P0 启动合同测试 E（部分）：后台/前台进程与界面恢复

时间：2026-12-17 22:32　设备：emulator-5554 API36 软件渲染
操作：前台首页 → `KEYCODE_HOME` 6s → 最近任务 2s → 重新 LAUNCHER 回前台 10s。

## 实测

- 回前台前后 PID 均为 **5352**（`same_process=True`），进程未被重建。
- 应用维度 `FATAL EXCEPTION` = 0，`ANR in com.yujian.ai.uiv2` = 0。
- 截图 `e_foreground_restored.png`：首页统计、鱼获卡、底部“拍照识鱼”Orb 完整重绘，无黑屏/崩溃对话框。
- 清 logcat 后回前台期间未出现新的 `FishRecognitionPipeline PREWARM_START` / MagicTouch 预热（引擎在清空前已 WARM_READY），与“回前台不重复初始化”一致；但因未在该窗口主动拍照，不能证明识别链路在 resume 后可用。

## 明确未覆盖（不得等同于合同 §08-E 通过）

1. **未模拟真实 EGL Context 丢失**（未用开发者选项“不保留活动”、GPU 模拟重置、`eglDestroyContext` 注入或低内存杀后台）；日志中的 `EGL_BAD_ATTRIBUTE`/`HWUI format` 来自 SystemUI/模拟器，不是本应用 GL 资源重建证据。
2. 未断言 Orb/WaterLight/Glyph 的 GPU Buffer/Texture/FBO 在 surface 重建后被释放并按 GL 线程重建；当前代码也尚未实现统一的 `onSurfaceCreated` 资源重建注册表（见 P0 启动审计 GPU 缺口）。
3. 未做后台被 LMK 杀进程后的冷恢复、相机占用与权限回收。

因此本项结论仅为：**普通 HOME/回前台路径在模拟器上进程与 UI 存活**；合同要求的“GL Context 丢失后安全恢复”仍为 OPEN，需在实现 GPU 生命周期管理器后用注入式测试 + 华为真机验收。
