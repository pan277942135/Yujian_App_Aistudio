# 《DB｜MagicTouch V2 × SlimSAM 生产分割引擎替代 × Detector Prompt 联动 × 六秒识鱼闭环 Goal V1.1》

**SlimSAM 替代 × 真实鱼体 Mask × 分离式 Encoder/Decoder 调度 × 生产 Detector 联动 × 六秒识鱼 × 零功能回归**

---

# 0. 任务定义与执行约束

## 0.1 项目身份

- 执行环境：AI Studio
- 生产仓库：`pan277942135/Yujian_App_Aistudio`
- 模型验证仓库：`pan277942135/Fish-Segmentation-Benchmark-Demo`
- 生产基线审计 SHA：`ffdc2a24ed1f14fd5f2942196aed8ed60ced0eca`
- 模型验证基线：`31353b716d344d316e1a25371cac418b7a719c4d`
- 任务 ID：`YUJIAN_AISTUDIO_MAGICTOUCH_V2_PRODUCTION_MIGRATION_V1_1`
- 目标状态：`MAGICTOUCH_V2_PRODUCTION_INTEGRATION_PENDING_DEVICE_ACCEPTANCE`

## 0.2 最终目标

将独立 Benchmark 已验证的 MagicTouch V2 INT8 正式接入渔见 AI Android 生产项目。

生产默认使用 MagicTouch V2 替代 SlimSAM。

必须保留：
1. YOLOX Nano Detector。
2. 15 类鱼种 Classifier。
3. 现有识别质量门。
4. Recognition Session / Attempt 身份隔离。
5. 真实 Mask 与 FishPath。
6. AI Orb、水光、鱼体边框、解体凝字。
7. Result 表单、记录编辑、保存和读回。
8. Evidence 导出。
9. 13 阶段视觉时钟和状态机。

不重新训练模型，不引入第四个模型，不将 Benchmark Demo 整体迁移进生产。

## 0.3 最重要的实施原则

**只替换分割引擎，不推翻现有识鱼系统。**

生产项目已经具有：
- FishRecognitionPipeline
- SlimSamRuntimeManager
- SlimSamSegmenter
- SlimSamMaskQualityGate
- RecognitionSubjectAttemptRunner 及其现有调用链
- RecognizingScreen
- RecognitionAttemptDeadline
- RecognitionSession / Attempt 身份校验
- FishPath 和 Renderer 交接机制

必须先阅读当前 Main 中的真实代码，确认这些组件的当前职责和实际路径。

优先复用稳定实现，不得为了接入 MagicTouch 重新实现已经存在的调度、质量验证、身份隔离和视觉交接功能。

---

# 一、P0：生产准入与控制面保护

修改代码前，严格按照仓库 AGENTS.md 执行。

必须完成：

1. 检查远端 Main HEAD。
2. 检查工作区、未提交修改和当前活动分支。
3. 读取 CONTROL_PLANE_REGISTRY.yaml。
4. 读取注册的六层控制面。
5. 读取 WORK_EXECUTION_STATE.json。
6. 读取 Goal Registry、Admission 和历史任务状态。
7. 执行：

`python scripts/validate_control_plane_admission.py`

8. 确认当前 Goal、Main Admission、工作状态及任务依赖。
9. 生成本次任务独立执行记录。

特别注意：

生产基线 SHA 是任务审计基准，不代表可以忽略当前 Main。

如果当前 Main 已经发生变化：
- 先检查变化内容。
- 确认是否存在后续有效提交。
- 按仓库控制面规则同步 source_sha 和 exact_head。
- 保留历史基线和原始任务记录。
- 不得将旧代码强行覆盖到新 Main。

如果旧 Goal 仍处于 RUNNING：
- 不得清空或覆盖。
- 不得擅自终止。
- 先核对是否存在代码和资源冲突。
- 按控制面规则完成依赖登记或串行准入。

只有 Phase 0 Admission PASS 才能开始 Round 01。

---

# 二、P0-01：MagicTouch 模型资产及真实接口合同

## 2.1 模型来源

从：

`pan277942135/Fish-Segmentation-Benchmark-Demo`

指定基线：

`31353b716d344d316e1a25371cac418b7a719c4d`

提取：

`app/src/main/assets/models/magic_touch_v2_int8.task`

参考实现：

`app/src/main/java/com/example/models/magictouch/MagicTouchV2Model.kt`

模型注册：

`app/src/main/java/com/example/benchmark/core/ModelRegistry.kt`

不得只根据 ModelRegistry 的声明判断模型资产正确。

必须重新计算实际模型 SHA256 和文件大小。

Benchmark 声明的参考值：

- 文件大小：30,525,312 bytes
- SHA256：`38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03`
- 模型：MagicTouch V2 INT8
- MediaPipe Tasks Vision：Benchmark 使用版本 1.3.0

以上是待核验的参考值，不能代替实际文件验收。

## 2.2 模型合同

必须从实际模型及 Benchmark 源码核验：

- 输入图像规格。
- 输入尺寸及色彩格式。
- 输出 Mask 规格。
- 输出 Buffer 数据类型。
- 通道数量。
- 正向 Stroke / Keypoint 合同。
- 负向 Stroke / Keypoint 合同。
- 坐标归一化规则。
- ROI 能力。
- setImage() 的实际计算行为。
- segment(strokes) 的实际计算行为。
- close() 的资源释放行为。
- MediaPipe Tasks 真实版本。
- CPU / GPU 实际执行能力。
- ARM64 Native 依赖。

不得凭模型名称推断其输入输出合同。

## 2.3 许可证

核验精确模型 SHA 对应的 LICENSE 和官方授权证据。

必须提供：
- 模型许可证。
- 第三方库许可证。
- NOTICE / Attribution。
- 商业使用限制核验。
- APK 分发许可核验。

如果已获得针对精确模型 SHA 的官方 Apache 2.0 确认，必须保存可审计的原始依据及标准归属声明。

不能仅凭其他版本或相似模型的许可证推断当前模型可以商业分发。

存在未解决的授权问题时，暂停模型生产入库。

## 2.4 生产资产目录

建议：

`app/src/main/assets/magictouch/`

包含：

- `magic_touch_v2_int8.task`
- `magictouch_model_manifest.json`
- `magictouch_tensor_contract.json`
- `magictouch_license_report.md`

Manifest 至少记录：

- 实际 SHA256。
- 字节数。
- 来源仓库。
- 来源 Commit。
- 模型版本。
- 输入输出规格。
- Prompt 合同。
- 运行库版本。
- 许可证。
- 资产验证结果。

---

# 三、P0-02：统一分割引擎抽象与模型选择

不允许将 MagicTouch 代码直接塞进 SlimSamSegmenter。

建立统一接口：

`FishSegmentationEngine`

建议接口：

```kotlin
interface FishSegmentationEngine {
    suspend fun initialize(): EngineInitializationResult

    suspend fun prewarm(): EnginePrewarmResult

    suspend fun preparePhoto(
        request: PhotoPreparationRequest
    ): PhotoPreparationResult

    suspend fun segment(
        request: FishSegmentationRequest
    ): FishSegmentationResult

    suspend fun releasePhoto(
        photoIdentity: PhotoIdentity
    )

    suspend fun release()

    fun runtimeStatus(): SegmentationRuntimeStatus

    fun diagnostics(): SegmentationDiagnostics
}
```

实际 DTO 必须按照生产现有类型设计，避免重复创建同义数据结构。

实现：

- MagicTouchSegmentationEngine
- SlimSamSegmentationEngine

SlimSAM 现有代码保持独立，不得直接删除或破坏。

模型选择配置：

`SEGMENTATION_ENGINE = MAGICTOUCH_V2 | SLIMSAM`

要求：

1. 生产默认 MAGICTOUCH_V2。
2. SlimSAM 只作为显式诊断或回退实现。
3. 同一 PhotoSession 同时只能有一个有效分割 Attempt。
4. 默认禁止两个模型同时执行。
5. 不允许多个布尔开关造成双模型重复推理。
6. 模型初始化、照片准备、推理和释放均有明确状态。
7. 异常和取消必须有真实诊断。
8. 旧照片迟到结果不能覆盖新照片。

---

# 四、P0-03：分离式 Encoder / Decoder 调度（最高优先级优化）

本轮必须重点解决 MagicTouch 的照片预处理和 Detector 串行等待问题。

## 4.1 目标架构

必须首先检查 Benchmark 中 setImage() 的真实实现。

只有确认 setImage() 实际完成了可复用的图像特征计算，才允许将其作为照片预热阶段。

不得将简单设置 Bitmap 或创建 MPImage 描述成 Encoder 已经完成。

目标架构：

```text
T0：照片稳定
       │
       ├────────────────────────────┐
       │                            │
       ▼                            ▼
MagicTouch Runtime              YOLOX Detector
       │                            │
Initialize                         │
       │                            │
PreparePhoto / setImage()           │
       │                            │
Photo Features READY               │
       │                            │
       └──────────────┬─────────────┘
                      │
               Detector READY
                      │
              Detection Quality Gate
                      │
               Primary Fish BBox
                      │
              MagicTouch Prompt
                      │
             ┌────────┴────────┐
             │                 │
             ▼                 ▼
         Classifier        MagicTouch
             │              segment()
             │                 │
             ▼                 ▼
        Fish Species       Real Mask
             │                 │
             │           Mask Quality Gate
             │                 │
             │             FishPath
             │                 │
             └────────┬────────┘
                      │
                Production Join
                      │
              AI Orb / WaterLight
                      │
                Fish Reveal
                      │
                   Result
```

## 4.2 新增接口职责

`initialize()`：

创建 MediaPipe Runtime、加载模型和验证依赖。

`preparePhoto()`：

对当前真实照片执行图像准备。

必须确认是否真正完成模型所需的图像特征计算。

`segment()`：

消费当前照片已经准备好的模型状态和 Detector 真实 Prompt，生成 Mask。

`releasePhoto()`：

释放当前照片的特征和临时对象。

`release()`：

关闭 Runtime、Native 资源和模型 Session。

## 4.3 首次推理共享预热

首次照片到来时：

如果模型尚未 READY，初始化和预热必须共享同一个进行中的任务。

不得发生：

- initialize 重复执行。
- setImage 重复执行。
- 同一照片重复 Encoder。
- 首次请求与预热互相抢占模型。
- 伪造 READY。

如果实际 API 不支持将昂贵计算从 segment() 中分离，必须如实报告。

不能为了满足设计图而伪造 Encoder 已经预热。

此时由 DB 给出替代优化方案，记录实际串行部分和耗时，不得将尚未实现的并行能力标记 PASS。

## 4.4 预热时序

进入识鱼页面后，尽可能完成：

- Runtime 初始化。
- 模型加载。
- 运行环境检查。
- 资源准备。

真实照片稳定后，再启动该照片专属特征准备。

用户冻结的点击前准备目标仍然是 5 秒。

5 秒内 READY 必须以真实运行状态为准。

---

# 五、P0-04：生产 Detector → MagicTouch Prompt 映射

生产 Detector：

`application-core/src/main/java/com/yujian/ai/ai/FishDetectorEngine.kt`

现有合同：

- YOLOX Nano。
- 416×416 输入。
- NMS IoU 0.45。
- 原图坐标恢复。
- Detection Quality Gate。
- Crop Expand Ratio 0.15。

以上全部保留。

不得重复运行 Detector。

## 5.1 Prompt Adapter

建立：

`MagicTouchPromptMapper`

输入：

- 生产真实 Detection。
- Detector Confidence。
- 当前原图尺寸。
- EXIF 归一化结果。
- MagicTouch 输入规格。
- 当前 PhotoSession / Attempt。

输出：

- 正向 Prompt。
- 可选负向 Prompt。
- 可选 ROI。
- Prompt 坐标空间。
- Prompt 映射诊断。

## 5.2 禁止固定中心点成为唯一方案

Benchmark 当前采用 BBox 中心点生成正向 Prompt。

该算法只能作为候选基准。

不得假设 BBox 中心永远落在鱼体内部。

必须建立 Prompt 策略评估：

- 单点 Prompt。
- 多点正向 Prompt。
- 根据鱼体长轴确定的候选点。
- 必要时经过验证的负向 Prompt。
- 模型实际支持时的 ROI。

通过真实鱼体样本确定最终策略。

重点覆盖：

- 鱼头和鱼尾。
- 鱼体细长。
- 鱼体斜向。
- 鱼体接近图像边缘。
- 鱼体部分遮挡。
- 鱼体与人手接触。
- 多个物体相邻。

负向点不能随意放在鱼鳍和鱼尾可能所在的位置。

## 5.3 坐标合同

统一坐标空间：

- SOURCE_IMAGE
- DETECTOR_INPUT
- DETECTOR_NORMALIZED
- MODEL_INPUT
- MASK_OUTPUT

所有转换必须经过独立函数。

生产照片必须先完成 EXIF 归一化。

MagicTouch Prompt 必须对应实际送入 MagicTouch 的图像。

不得：
- 重复旋转照片。
- 直接使用 416×416 Detector 坐标。
- 忽略 Letterbox / Crop / Resize。
- 直接把原图坐标当成归一化坐标。
- 使用未经验证的固定坐标。

建立独立坐标测试，覆盖横向、纵向、EXIF 旋转、非正方形、贴边及斜向鱼体。

---

# 六、P0-05：MagicTouch Mask Adapter 与生产质量门

建立：

`MagicTouchMaskAdapter`

MagicTouch 输出必须经过独立适配，不得伪装成 SlimSAM Decoder 输出。

## 6.1 输出验证

必须验证：

- Mask Width。
- Mask Height。
- Buffer 实际元素数量。
- 输出类型。
- 通道数量。
- 概率值有限性。
- 空 Mask。
- 非法像素。
- Mask 坐标映射。
- 原图尺寸一致性。
- Mask SHA256。

当前 Benchmark 实现中，如果 Buffer 元素数量不足而生成全零数组，或者通过猜测通道数量继续执行的逻辑，不得直接进入生产。

任何输出合同不匹配均明确失败。

不得生成一个看似 READY 的空 Mask。

## 6.2 生产质量门

优先复用：

`SlimSamMaskQualityGate`

现有标准必须保留作为初始生产基线：

| 指标 | 现有标准 |
|---|---:|
| Detector Confidence | ≥0.45 |
| 最小 Mask 像素 | 60 |
| Mask Coverage | 0.18–0.85 |
| Major Span | ≥0.48 |
| BBox 几何 IoU | ≥0.60 |
| 闭合轮廓点数 | ≥20 |

注意：

现有 BBox IoU 是生产候选几何评价指标，不能将其误称为真实标注数据上的分割 IoU。

必须增加独立金标准评估，至少测量：

- Fish Mask IoU。
- Dice。
- 鱼体区域 Recall。
- 鱼头保留率。
- 鱼尾保留率。
- 主要鱼鳍保留情况。
- 背景误分割比例。
- 人手误分割比例。
- 轮廓完整度。

如果 MagicTouch 与 SlimSAM 的输出特性不同，导致某个既有质量门不适用，必须提交数据证明、误判分析和明确变更记录。

不得单纯降低门槛以提高通过率。

## 6.3 FishPath

必须接入现有：

- FishPath。
- Recognition Result Geometry。
- Recognition Mask Integrity。
- FishPath Snapshot Binding。
- Renderer 真实轮廓交接。

最终：

`MagicTouch Mask → Quality Gate → Closed Contour → FishPath → Renderer`

没有可信 Mask 时：

- 不生成伪造 FishPath。
- 不使用固定 BBox 替代。
- 不使用椭圆或固定中文冒充成功。
- 根据现有状态机进入合法失败或 ORB_ONLY 降级。

---

# 七、P0-06：MagicTouch 状态化 Runtime 与资源生命周期

MagicTouch 必须重点处理状态化图像输入风险。

例如：

```text
setImage(Photo A)
setImage(Photo B)
segment(Photo A Prompt)
```

如果 Runtime 仍保留 Photo B 的特征，就可能造成错误 Mask。

## 7.1 原子操作

必须保证：

同一 Runtime 中：

`preparePhoto(Photo A) + segment(Photo A)`

具有明确的原子性和身份约束。

建议复用现有：

- SlimSamRuntimeManager 的 operationMutex。
- Runtime Generation。
- Active Operation 计数。
- Session 生命周期。
- Attempt 取消机制。

具体锁策略根据 MagicTouch API 的真实线程安全合同实现。

不能假设 InteractiveSegmenter 可以安全并发调用。

## 7.2 身份隔离

每次请求必须携带：

- PhotoSession ID。
- Attempt ID。
- Photo ID。
- Photo SHA256。
- Model SHA256。
- Runtime Generation。

只有当前有效 Attempt 可以提交结果。

新照片进入后，旧 Attempt 必须失效。

旧 Native 推理即使迟到返回，也不得更新新照片的 Mask、FishPath 或 Result。

## 7.3 Bitmap 生命周期

明确所有权：

| 对象 | 所有权 |
|---|---|
| 原始照片 Bitmap | 调用方 |
| 规范化照片 Bitmap | 按明确的生命周期策略管理 |
| MagicTouch 输入对象 | Runtime / Adapter |
| MPImage | 创建方负责关闭 |
| Mask Bitmap | Mask 结果管理方 |
| Overlay Bitmap | UI / Renderer 生命周期管理 |

必须保证：

- MagicTouch 不关闭调用方原始 Bitmap。
- 不重复释放。
- 不对 recycled Bitmap 继续推理。
- 取消时释放临时对象。
- 迟到结果不会持有失效页面资源。
- releasePhoto 不误关闭全局 Runtime。
- release 真正关闭模型和 Native 资源。

重点回归：

`Can't copy a recycled bitmap`

禁止使用 System.gc() 掩盖内存问题。

---

# 八、P0-07：并行识别调度与六秒性能合同

## 8.1 复用现有生产调度

生产：

`FishRecognitionPipeline`

现有主要业务链路：

`Detector → Detection Quality Gate → Crop → Classifier`

必须保留。

分割任务应复用当前 Recognition Subject Runtime 和 Attempt Runner 接入。

不允许为了 MagicTouch 重新建立第二套识别 Pipeline。

## 8.2 并行要求

Detector 得到可信鱼体 Detection 后：

- Classifier 继续识别鱼种。
- MagicTouch 使用真实 Prompt 分割。
- 两个任务尽可能并行。
- 两者共享同一 PhotoSession / Attempt。
- 互不阻塞。
- 独立记录耗时和失败。
- 结果由现有 Production Join 汇合。

Classifier READY 不代表 Mask READY。

MagicTouch READY 不代表 Mask TRUSTED。

Mask TRUSTED 不代表 FishPath READY。

必须保留这四种不同状态。

## 8.3 时间测量

唯一时钟仍然是：

`RECOGNITION_13_STAGE_TIMING_CONTRACT_V1_0`

T0 定义：

照片稳定第一帧。

新增以下性能指标：

| 指标 | 时间范围 |
|---|---|
| T1 | T0 → Detector READY |
| T2 | T0 → Classifier READY |
| T3 | T0 → MagicTouch Photo Features READY |
| T4 | T0 → MagicTouch Mask READY |
| T5 | T0 → MASK_TRUSTED_ACCEPT |
| T6 | T0 → FISHPATH_READY |
| T7 | T0 → Result 首帧 |
| T8 | T0 → 完整视觉流程结束 |

必须独立记录各阶段的开始、结束和耗时。

## 8.4 六秒目标的定义

本项目的识鱼性能目标：

**T0 到 MASK_TRUSTED_ACCEPT、FISHPATH_READY，目标均为 6000ms 以内。**

不能只统计模型推理耗时。

必须包含：

- Detector。
- Prompt Mapping。
- MagicTouch 图像准备。
- MagicTouch 推理。
- Mask 后处理。
- Quality Gate。
- 轮廓生成。
- FishPath 准备。

同时必须报告：

- P50。
- P95。
- 最大耗时。
- 失败率。
- 超时率。

分别测量：

1. 冷启动首次识别。
2. Runtime 已 READY 的首次识别。
3. 连续第二次识别。
4. 多张照片连续切换。
5. 取消和重新识别。

模拟器数据不能代替华为真机数据。

## 8.5 视觉六秒合同独立保留

原有视觉合同不修改：

- 6000ms 名义最短视觉时长。
- 唯一 SceneClock。
- T0 照片稳定第一帧。
- 60 秒模型安全看门狗。
- FULL / ORB_ONLY。
- 13 阶段视觉顺序。

注意：

识鱼性能目标 6000ms 与视觉最短播放时长 6000ms 是两个不同合同。

不得将视觉播放满 6000ms 描述成识鱼性能通过。

不得为了追求模型速度压缩高光阶段。

不得为了完成动画伪造模型 READY。

不得在未获得可信 Mask 时执行依赖真实鱼体轮廓的阶段。

60 秒是安全看门狗，不是六秒性能验收标准。

---

# 九、P0-08：模型后端与真实性能核验

Benchmark 的 CPU / GPU 结果不能直接作为生产设备结论。

必须建立真实后端验证。

## 9.1 默认策略

CPU 作为第一条性能基准路径。

GPU 作为独立 A/B 候选。

NNAPI 如果请求后实际回退 CPU，必须记录实际 CPU。

不得把请求的 Delegate 当成实际执行后端。

## 9.2 Evidence 必须记录

- requested_backend。
- actual_backend。
- delegate_initialization_status。
- delegate_fallback_reason。
- runtime_version。
- device_model。
- Android API。
- ARM64 ABI。
- inference_ms。
- preprocess_ms。
- postprocess_ms。

最终默认后端由真实设备测试确定。

不得根据 Pixel 10 或其他设备的性能数据推断 HUAWEI CMS-AL20 的性能。

---

# 十、P0-09：生产依赖与第四模型防护

当前生产项目需要核对 MediaPipe Tasks Vision 是否已经接入。

指定生产基线的依赖检查不能只看 ML Kit Subject Segmentation。

必须明确：

- `com.google.mediapipe:tasks-vision` 是否实际存在。
- 使用的准确版本。
- 与 Benchmark 1.3.0 的一致性。
- Android Gradle Plugin 兼容性。
- Kotlin / Java 版本兼容性。
- ARM64 Native 依赖。
- APK 体积变化。
- 许可证及 NOTICE。

不得使用：

`latest.release`

必须固定版本。

ML Kit Subject Segmentation 不等于 MagicTouch InteractiveSegmenter，不得混淆。

同时检查生产现有 `fastSubjectSegmenter`。

当前基线中的 FAST_PATH_DISABLED_NON_MODEL / fastPathEnabled=false 等状态必须保留原意。

不得在本轮意外激活未准入的额外分割模型。

**本项目模型数量约束：原 Detector + 原 Classifier + 一个当前选定的分割模型。**

---

# 十一、P0-10：Evidence 与可审计性

必须兼容现有 Recognition Runtime Evidence V1.2。

不得另建与生产 Evidence 身份无法关联的独立记录体系。

新增字段：

```text
segmentation_engine_id
segmentation_engine_version
model_sha256
model_load_ms
runtime_initialize_ms
photo_prepare_ms
photo_features_ready_ms
detector_ms
prompt_mapping_ms
preprocess_ms
inference_ms
mask_postprocess_ms
quality_gate_ms
contour_ms
mask_ready_ms
mask_trusted_accept_ms
fishpath_ready_ms
result_first_frame_ms
requested_backend
actual_backend
fallback_reason
bitmap_lifecycle_status
mask_quality_status
mask_geometry_status
native_heap_before
native_heap_peak
java_heap_before
java_heap_peak
pss_peak
runtime_generation
```

每次运行关联：

- PhotoSession ID。
- Attempt ID。
- Photo ID。
- Photo SHA256。
- Git Commit SHA。
- APK SHA256。
- Model SHA256。
- Device Identity。
- Android API。

Evidence 必须记录真实运行结果。

不得把 Benchmark 历史数据混入生产 Runtime Evidence。

---

# 十二、Round 01–05 分轮执行合同

严格按顺序执行。

不允许一次性大规模重构。

每轮完成后先审核本轮代码、测试和控制面，再决定进入下一轮。

## Round 01：生产准入与模型资产迁移

范围：

1. Phase 0 Admission。
2. 当前生产架构走查。
3. Benchmark MagicTouch 源码走查。
4. 模型资产提取。
5. SHA256 核验。
6. 输入输出合同确认。
7. License 核验。
8. MediaPipe 依赖核验。
9. 生产模型目录规划。
10. 技术风险报告。

必须提交：

- 模型真实 SHA。
- 模型真实字节数。
- 模型合同。
- License Report。
- 依赖报告。
- 生产现有架构图。
- Encoder / Decoder 分离可行性证明。
- 风险清单。

本轮禁止修改生产识别逻辑。

G01–G03 PASS 后才能进入 Round 02。

## Round 02：独立 MagicTouch Runtime

完成：

- FishSegmentationEngine。
- MagicTouchSegmentationEngine。
- SlimSamSegmentationEngine。
- Runtime 初始化。
- 模型加载。
- 照片准备。
- 真实 Mask 推理。
- 输出 Buffer 严格校验。
- Bitmap / MPImage 生命周期。
- Native 资源释放。
- Session 原子操作。
- Runtime Generation。
- 取消及迟到结果处理。
- 独立单元测试。

必须证明：

1. 真实照片能够进入 MagicTouch。
2. 真实模型能够输出 Mask。
3. 模型 READY 不是伪造。
4. 资源可以完整释放。
5. 两张不同照片不会串用特征。
6. 异常和取消不会泄漏资源。

SlimSAM 不动。

G04–G05 PASS 后进入 Round 03。

## Round 03：Detector Prompt 与 Mask 生产适配

完成：

- MagicTouchPromptMapper。
- 生产 YOLOX BBox 接入。
- Prompt 策略。
- 坐标映射。
- EXIF 归一化。
- MagicTouchMaskAdapter。
- Mask Quality Gate。
- 连通域过滤。
- 轮廓闭合。
- FishPath 接入。
- 离线金标准回归。

必须验证：

- 横向照片。
- 纵向照片。
- EXIF 旋转。
- 非正方形照片。
- 鱼体贴边。
- 鱼体斜向。
- 鱼头和鱼尾。
- 主要鱼鳍。
- 人手接触鱼体。
- 多物体相邻。

不得使用固定 BBox 或固定 Prompt 冒充真实检测。

G06–G07 PASS 后进入 Round 04。

## Round 04：生产并行调度与完整视觉闭环

完成：

1. MagicTouch 接入现有 Subject Runtime。
2. Classifier / MagicTouch 并行。
3. 复用唯一 Recognition Session。
4. 复用唯一 Attempt。
5. 复用唯一 SceneClock。
6. 复用现有 RecognitionAttemptDeadline。
7. FULL / ORB_ONLY。
8. 真实 Mask 驱动轮廓。
9. FishPath Snapshot Binding。
10. AI Orb 保留。
11. WaterLight 保留。
12. 鱼体边框保留。
13. Orb 解体保留。
14. 中文鱼种凝字保留。
15. Result 数据交接保留。
16. Evidence 完整接通。

禁止修改无关视觉资源和已验收 Renderer。

重点验证：

Classifier READY + Mask READY → Quality Gate → FishPath READY → Production Join。

必须证明所有结果使用同一照片、同一 Session、同一 Attempt。

G08–G11 PASS 后进入 Round 05。

## Round 05：软件验收与最终 APK 交付

完成：

- Unit Test。
- Robolectric。
- API36 测试。
- AndroidTest 编译。
- MagicTouch 模型资产校验。
- Mask 质量回归。
- Bitmap 生命周期回归。
- Session 并发回归。
- Attempt 取消回归。
- 旧照片迟到结果回归。
- 13 阶段视觉合同回归。
- Result 功能回归。
- Evidence 导出回归。
- APK 构建。
- APK SHA256。
- 模型 SHA256。
- ARM64 依赖核验。

必须提供完整测试报告。

Round 01–05 全部完成并通过代码审核后，才向用户交付一份最终候选 APK。

用户负责华为真机验收。

AI Studio 不得宣称已完成华为真机验收。

---

# 十三、G01–G14 正式验收 Gate

| Gate | 验收内容 |
|---|---|
| G01 | Control Plane Admission PASS |
| G02 | MagicTouch 模型 SHA 和输入输出合同 PASS |
| G03 | License、NOTICE、依赖核验完成 |
| G04 | 独立 MagicTouch Runtime 真实推理 PASS |
| G05 | Bitmap / MPImage 生命周期 PASS |
| G06 | 生产 Detector Prompt 映射 PASS |
| G07 | Mask 坐标、质量、轮廓、FishPath PASS |
| G08 | Classifier / MagicTouch 并行调度 PASS |
| G09 | 唯一 SceneClock 与 13 阶段合同零回归 |
| G10 | AI Orb、WaterLight、Result 零功能回归 |
| G11 | Production Evidence 完整 |
| G12 | Unit / Robolectric / AndroidTest 编译 PASS |
| G13 | Debug APK 构建成功 |
| G14 | APK SHA 和模型 SHA 核验一致 |

全部通过后，软件状态：

`MAGICTOUCH_V2_SOFTWARE_INTEGRATION_PASS_REAL_DEVICE_ACCEPTANCE_PENDING`

额外要求：

六秒性能必须单独提供测量报告。

G01–G14 通过不能自动代表华为真机六秒性能通过。

如果尚未在 HUAWEI CMS-AL20 上实测，必须保留：

`REAL_DEVICE_ACCEPTANCE_PENDING`

---

# 十四、功能零回归合同

以下功能不得因替换分割引擎而退化：

1. Detector 原模型和质量门。
2. 15 类 Classifier。
3. 原照片身份。
4. PhotoSession。
5. Recognition Attempt。
6. Mask 真实几何。
7. FishPath。
8. AI Orb 激活。
9. 图片四周水光。
10. 鱼体边框绘制。
11. Orb 解体。
12. 中文凝字。
13. Result 表单。
14. 记录编辑。
15. 记录保存。
16. 记录读回。
17. Evidence 导出。
18. 现有失败降级路径。
19. FULL / ORB_ONLY。
20. 13 阶段视觉时钟。

不得以某一项新功能通过为由忽略其他功能回归。

---

# 十五、最终交付清单

必须提供：

1. 生产 Main HEAD。
2. 每轮 Commit SHA。
3. 每轮修改文件列表。
4. 新增架构说明。
5. 模型 SHA256。
6. 模型真实字节数。
7. License 报告。
8. MediaPipe 依赖及 NOTICE。
9. MagicTouch 实际推理接口说明。
10. Detector Prompt 映射说明。
11. Mask 质量报告。
12. FishPath 真实交接证据。
13. Encoder / Decoder 时间分解。
14. Classifier / MagicTouch 并行时间线。
15. 六秒性能统计。
16. Bitmap / Native 内存报告。
17. Unit Test 报告。
18. API36 测试结果。
19. AndroidTest 编译结果。
20. Evidence ZIP 下载地址。
21. APK 下载地址。
22. APK SHA256。
23. APK 中模型 SHA256。
24. 尚未解决的问题。
25. 华为真机待验收清单。

最终明确标记：

- SOFTWARE PASS / FAIL。
- EMULATOR PASS / FAIL / NOT RUN。
- SIX_SECOND_TARGET PASS / FAIL / NOT PROVEN。
- REAL_DEVICE PENDING / PASS / FAIL。

---

# 十六、最终决策与停止条件

本项目的核心不是证明 MagicTouch 能运行，而是证明它能够真正替代生产 SlimSAM。

必须满足：

**真实照片 → 生产 Detector → 可靠 Prompt → MagicTouch V2 → 可信 Mask → FishPath → 原有高保真视觉 → Result。**

任何一环缺失，都不能宣称生产替代完成。

禁止：

- 使用固定 BBox。
- 使用固定 Prompt 冒充真实 Detector 联动。
- 使用空 Mask 冒充真实 Mask。
- 使用模型 READY 冒充 Mask TRUSTED。
- 使用 Mask READY 冒充 FishPath READY。
- 使用模拟器速度冒充华为真机速度。
- 使用单次最好成绩冒充 P50 / P95。
- 自动启动第二个模型掩盖 MagicTouch 失败。
- 删除 SlimSAM 原实现。
- 修改冻结的视觉合同。
- 覆盖历史控制面。
- 在 Round 05 之前反复要求用户安装 APK。

如果发现模型 API 不支持预期的 Encoder / Decoder 分离，或模型输出无法满足鱼体完整性要求，必须停在当前轮，给出真实证据和替代方案，不得带病进入下一轮。

**最终目标：MagicTouch V2 成为渔见 AI 默认生产分割引擎，使用生产 Detector 的真实鱼体目标，稳定生成可信鱼体 Mask 和 FishPath，使完整识鱼链路达到六秒性能目标，同时保持现有产品功能和高保真视觉零回归。**

任务状态最终只能由真实 Gate 结果决定，不得预先标记完成。