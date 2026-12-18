# DB_R1 Round01 资产与“82 项”专项发现（静态）

日期：2026-12-17　基线：`fc74eee`　分支提交：`870d08c`

> 证据级别：**[STATIC]** 源码/资产直接证据；与华为字段日志 **[FIELD]** 吻合；运行时占比仍需模拟器/真机 trace **[RUNTIME-PENDING]**。

## 1. “82”计数口径已定位

- 合同：`waterlight-renderer/src/main/assets/transition_contracts/orb_glyph_runtime_contract_v2.json:42`
  `sourcePartition.totalGpuSourceCountIncludingCoreVolumeSlices = 82`。
- 构成（同文件 :6-43，存在口径重叠，不能简单相加）：
  - `orbCoreBindingMasks = 29`
  - `fishBindings = 4`，每绑定 `SOURCE_ALPHA_MASK` + `PROJECTED_COVERAGE_MASK`，`fishMaskCount = 8`
  - `residentSegments = 13` / `residentGroups = 5`
  - `coreVolume`：256×256×32 的 `GL_TEXTURE_3D`，`GPU_DENSITY_SPATIAL_Z_SLICES`，`sliceCount = 32`
  - `regularGpuMaskCount = 50`
- 捕获策略（:45-56）：`when=ONCE_PER_SCENE_BINDING_FINGERPRINT_RESOURCE_VERSION_AND_GL_CONTEXT_GENERATION`，
  池化 target（full-res=1、core-slice=1），`perFrameReadback=false`，缓存键含
  `sceneGeneration/liveBindingFingerprintSha256/resourceVersion/glContextGeneration`。
- Evidence 导出器把 82 当作 COMPLETE 硬证据：
  `OrbGlyphEvidenceExporter.kt:583-607` 要求
  `transition_capture_progress.json completedCaptureCount==82 failed==0`、
  mask capture manifest `captureCount==82` 且 `masks.length==82`、
  异步 PNG evidence manifest 82/82 且 0 失败；另有 `drawBindingCount==56`（:589）。

## 2. 与华为 16.8s 预热的关系（假设，待 trace 证实）

**[FIELD]** 1.611s 开始预热，3.218s=0/82，5.241s=19，…，16.788s=82，随后 Atlas 上传；进入 ORB_TO_NAME 仅 38/82。

**[HYPOTHESIS]** 真机“82 项”主要不是 82 个静态文件，而是 PREPARING 阶段对 82 个 GPU 源
（Mask 离屏渲染/回读、32 个 3D 密度切片、粒子采样源）的**一次性捕获/烘焙**，并可能伴随 PNG 证据编码。
其耗时来自 GPU 命令串行 + 回读同步 + （证据模式下的）PNG/IO，而非单纯字体 drawText。
缓存键含 `glContextGeneration`：Surface/Context 重建或进入识别页才初始化 GL，会使该烘焙在 T0 后发生。

**必须区分的两种运行模式 [RUNTIME-PENDING]**：
1. 生产模式：`capture.when` 的 GPU 源捕获是否在用户识鱼关键路径执行、结果是否跨 session 复用；
2. Evidence/QA 模式：`OrbGlyphEvidenceExporter` 的 82 张 PNG 编码是否仅测试/导出触发。
若华为包开启了 evidence 落盘，P0-01 与 P1-11/P0-10 会共享同一 IO/回读热点；若未开启，则 16.8s 主要是 GPU 烘焙。
两者修复优先级不同，禁止在未抓 trace 前合并结论。

## 3. 资产盘点（自动生成：`glyph_audit/GLYPH_ASSET_AUDIT.*`）

- 143 文件 / 40.3 MB：字体 2（23.6 MB，含 MaShanZheng、NotoSansSC，合同 :89-92 带 SHA）、
  固定纹理/Atlas 41（6.9 MB）、材质 8、合同/清单 JSON 72、参考与其他 20。
- 运行时动态层（G2）不在 assets：`OrbGlyphTextMaskFactory` 逐字光栅 + SDF/骨架/填充采样，
  `OrbGlyphGlyphMaskPrewarmCache` 为进程内 LRU（默认 15 鱼种）。
- 静态 JSON 中另一处“82”是 `GLYPH_STROKES.json` 第 23 条笔画的 `widthProfilePx` 采样长度=82，与计数无关。

## 4. Round01 修复方向（尚未改生产代码，待实现轮）

1. 把“可离线/空闲烘焙”的 GPU 源与鱼种文字 Mask 移出 T0 关键路径：
   - G0/G1 资产构建期校验+首次空闲加载；G2 在 Classifier 返回后并行；
   - Orb GL/Surface 与通用捕获在拍照入口/首页预热（受 Surface 生命周期约束，至少完成 shader/CPU 与可共享资源）。
2. 32 个 core-volume Z 切片与 50 常规 Mask 捕获改为分帧/异步、池化 target（合同已池化），
   禁止单次同步回读阻塞；缓存命中条件增加“鱼种/绑定指纹”粒度，避免换鱼全量失效。
3. Evidence PNG 编码严格限定 QA/导出开关，生产包默认关闭同步落盘，仅保留内存 ticket/计数。
4. 进入 ORB_TO_NAME 以 `GLYPH_TRANSITION_READY`（或显式降级 teardown）为硬前置；
   不得用普通文字与未退出 Orb 同屏。
5. 验收埋点：对 82 源逐项记录 `queued/gpuSubmitted/readback/encoded/cached/presented` 单调时间与
   `glContextGeneration/fingerprint/resourceVersion`，在模拟器与华为分别出时间线。

## 5. 复跑审计

```powershell
py -3 D:\DB\DB_R1_PRODUCTION_CLOSURE\tools\glyph_audit.py
```

输出 `glyph_audit/GLYPH_ASSET_AUDIT.csv|json|md`。
