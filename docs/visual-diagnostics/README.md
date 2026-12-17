# VisualDiagnostics 真机视觉诊断系统

独立于 Aqua Glass 业务渲染的只读诊断模块。诊断代码不控制生产 Shader、不修改 uniform、
不回收生产 Bitmap；所有生产侧接入仅为状态事件、弱引用与像素拷贝。

## 启用口径

- `VisualDiagnostics.init(this)` 在 `YujianApplication.onCreate` 调用。
- 仅 `BuildConfig.DEBUG` 或 `FLAG_DEBUGGABLE` 包启用；release 正式包所有入口与事件均为 no-op。
- 首页右下角 `Visual Diagnostics` 悬浮按钮（仅诊断构建可见），overlay 实现，不参与首页布局。
- Application 启动即自动创建 Session；首页首次组合标记 T1 并启动 10 秒 Choreographer 采样（T2）；
  点击导出为 T3。

## 模块组成

包：`com.yujian.ai.visualdiagnostics`

| 文件 | 职责 |
| --- | --- |
| `VisualDiagnostics` | 进程门面：开关、Session、事件、探针注册、导出/分享 |
| `DiagnosticSession` | `cacheDir/diagnostics/sessions/<时间戳>/YUJIAN_AGSL_EVIDENCE` 十类目录 |
| `EventRecorder` | 分通道 JSONL（启动/shader/纹理/B0/回退/渲染/uniform/性能/异常），敏感字段脱敏 |
| `BackgroundDiagnosticProbe` | 生产背景只读探针接口；SHADER_CREATED→PRESENTED 六态模型 |
| `AssetProbe` | field/sun/flow_normal/flow_residual 的哈希、尺寸、Config、色彩空间、ARGB 采样网格 |
| `DeviceInfoCollector` | 机型/API/EGL GPU Vendor/Renderer/GL 版本/内存（导出时后台采集） |
| `PerformanceCollector` | Choreographer 帧间隔 CSV、FPS、P50/P95/P99、掉帧估计 |
| `ColorMetrics` | sRGB→Lab、CIEDE2000、中心裁剪对齐、上/中/下与阳光/水体/底部水流区域统计、差异图 |
| `EvidenceExporter` | 截图/B0/L0-L3/颜色/性能/报告汇总、SHA256SUMS、ZIP 打包与完整性校验、FileProvider 分享 |
| `DiagnosticsFab` | 右下角轻量 Aqua 风格入口与 loading/success/error 状态 |

Aqua Glass 侧仅有增量适配：

- `AquaBackgroundDiagnostics.kt`：探针实现 + 独立诊断分层 AGSL 渲染器。
- `AquaGlassOptics.kt`：创建/绑定/uniform/首帧绘制/B0 失败等状态事件，以及 B0 像素拷贝。
- `AquaGlassHomeScreen.kt`：注册探针、首页首帧事件、clean-plate/渐变回退事件、FAB。
- `assets/diagnostics/shaders/diag_background_layers_v1.agsl`：L0/L1/L2 诊断重建 shader。

冻结生产 shader `kf00/ag22/shaders/aqua_glass_v22.agsl` 与 37 项冻结资产 SHA 未改动。
L3 与 `B0_OUTPUT.png` 来自真实生产 B0；L0–L2 来自独立诊断 shader 的分阶段输出，
报告中明确标注为 `DIAGNOSTIC_RECONSTRUCTION`。无法取得的证据写 `NOT_EXECUTED` 与原因，
绝不标记 PASS，也不用普通 Canvas 示意图冒充 GPU 输出。

## 母版对照

841×1870 母版按以下顺序查找：

1. `filesDir/visual_diagnostics/MASTER_REFERENCE.png`
2. `assets/diagnostics/MASTER_REFERENCE.png`

母版缺失时 `MASTER_COMPARISON = NOT_EXECUTED`，不伪造参考图。设备背景优先使用 B0，
其次 PixelCopy 窗口截图；统一中心裁剪 + 双线性缩放至 841×1870 后计算 ΔE00。

## 导出物

`YUJIAN_AGSL_EVIDENCE_YYYYMMDD_HHMMSS.zip`，根目录 `YUJIAN_AGSL_EVIDENCE/`：

```
00_MANIFEST/  manifest.json device_info.json app_build_info.json
              source_revision.json SHA256SUMS.txt collection_status.json
01_RUNTIME_LOGS/  9 个 JSONL 通道日志
02_SHADER/    production_shader.agsl shader_sha256.txt runtime/inputs/uniforms JSON
03_ASSETS/    四资产 info JSON + asset_integrity.json
04_RENDER_LAYERS/ L0-L3、B0_OUTPUT、FINAL_SCREENSHOT（缺失阶段为 NOT_EXECUTED.txt）
05_GPU_DIAGNOSTICS/ gpu/canvas/shader_probe/texture_sampling/rendering_path
06_COLOR_ANALYSIS/ source/decoded/output pixels、colorspace pipeline
07_MASTER_COMPARISON/ 母版、设备背景、并排、50% 叠加、RGB/Lab 差异、区域报告
08_PERFORMANCE/ frame_timing.csv fps/memory/runtime JSON
09_FINAL_REPORT/ audit_summary.md failure_classification.json
              evidence_index.json recommended_next_actions.md
```

ZIP 经系统分享面板保存（FileProvider authority `${applicationId}.fileprovider`，
复用已有 `cache-path diagnostics/`）。默认不含用户鱼获原图、Token 或身份信息。

## 测试

- `ColorMetricsTest`：ΔE00、对称性、裁剪缩放、分区统计、差异图。
- `EvidenceZipperTest`：SHA256SUMS、ZIP 条目与完整性校验。
- `EventRecorderTest`：JSONL、相对时间、敏感字段脱敏。
- `PerformanceMathTest`：FPS/P50/P95/P99。

真机状态口径：代码与 CI 通过仅代表 `DIAGNOSTICS_IMPLEMENTATION_PASS`；
华为 CMS-AL20 导出完整 ZIP 前为 `DEVICE_EVIDENCE_PENDING`；
无真实生产 Shader 链路与视觉证据不得使用 `AGSL_FULL_PIPELINE_PASS`。
