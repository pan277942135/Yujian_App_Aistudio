# P1-05 输入 SHA / 输出 Receipt 耗时量化

状态：**实现完成（边界已分离），真机采样 PENDING**

## 1. 结论先行

推理计时与审计计时在**原有代码里已经分离**：
`VISION_ENCODER_NATIVE` 的 `executionBoundary = "OrtSession.run"`，计时区间严格包住 `session.run(...)` 一行；
Receipt / SHA / Evidence 在其后单独计时（`INPUT_TENSOR_SHA256`、`OUTPUT_VALIDATE_AND_SHA256`、`MASK_PNG_WRITE`、`MASK_SHA_VERIFY`）。

本轮真正补的是**一个混在 encoder 区间外的读回成本**，以及把下游重复读改成单次读取。

## 2. 14 阶段 → 实际事件映射

| 任务书阶段 | 生产事件名 | 位置 | 本轮动作 |
| --- | --- | --- | --- |
| PHOTO_DECODE | `PHOTO_DECODE` | `RecognizingScreen` | 已存在 |
| PHOTO_CANONICALIZE | — （EXIF 归一化在 `SelectedImage` 构建期完成） | — | 未新增独立事件，报告如实标注 |
| PHOTO_SHA256 | `PHOTO_SHA256` | `RecognitionAttemptDiagnostics` / `WaterLightHost` | 已存在 |
| PHOTO_PREPROCESS | `PHOTO_PREPROCESS` | `SlimSamSegmenter` | 已存在 |
| INPUT_TENSOR_SHA256 | `INPUT_TENSOR_SHA256` | `SlimSamSegmenter.timeEncoderStage` | 已存在 |
| ENCODER_SESSION_RUN | `VISION_ENCODER_NATIVE`（boundary=`OrtSession.run`） | `SlimSamSegmenter` | 已存在，边界已正确 |
| ENCODER_OUTPUT_READBACK | **`ENCODER_OUTPUT_READBACK`** | `SlimSamSegmenter` | **本轮新增** |
| OUTPUT_TENSOR_SHA256 | `OUTPUT_VALIDATE_AND_SHA256` | `SlimSamSegmenter.timeEncoderStage` | 已存在 |
| DECODER_SESSION_RUN | `MASK_DECODER_NATIVE`（boundary=`OrtSession.run`） | `SlimSamSegmenter` | 已存在 |
| MASK_POSTPROCESS | `MASK_POSTPROCESS` | `SlimSamSegmenter` | 已存在 |
| MASK_PNG_ENCODE | `MASK_PNG_WRITE` | `SlimSamSegmenter` | 已存在（命名不同，语义一致） |
| MASK_SHA256 | `MASK_SHA_VERIFY` | `SlimSamSegmenter` + `RecognizingScreen` | 已存在（命名不同） |
| CONTOUR_EXTRACTION | `CONTOUR_EXTRACT` / `CONTOUR_EXTRACTION` | `RecognizingScreen` | 已存在 |
| FISHPATH_HANDOFF | — | `WaterLightHost` FishPath 绑定链 | 未新增独立事件，报告中如实标注 |

## 3. 每条事件携带的字段

`SlimSamRuntimeEvent` 已包含：`recognitionSessionId`、`recognitionAttemptId`、`imageId`、
`photoSha256`、`modelSha256`、`ortVersion`、`runOptionsId`、`activeNativeRunCount`、
`nodeName`、`executionBoundary`、`knownTensorInputBytes`、Native Heap 三元组、PSS、
`startUptimeNs` / `endUptimeNs` / `durationMs`、`result`、`threadName`。

即任务书要求的 startUptimeNs / endUptimeNs / durationMs / sessionId / attemptId / photoId /
modelSha256 / tensorShape / result / threadName 全部具备，
`tensorShape` 由 `tensorMetadata` 与 `knownTensorInputBytes` 共同承载。

## 4. 无意义重复 SHA 的消除

| 位置 | 改动前 | 改动后 |
| --- | --- | --- |
| `RecognizingScreen` Mask PNG | 读文件 3 次（decode / SHA / Evidence） | 读 1 次，同一份字节做 decode、SHA、Evidence 写盘 |
| `RecognizingScreen` Alpha 平面 | 遍历 2 次（轮廓 + 直方图） | 遍历 1 次，结果同时给两者 |
| `RecognitionSubjectAttemptRunner`（Result-only 路径） | 读文件 2 次（SHA / decode） | 读 1 次 |

不可用"缓存旧哈希"的边界：Mask SHA 仍是**从落盘 PNG 字节现算**，
且必须同时等于 `result.maskSha256` 与 `geometry.maskSha256` 才通过
（`RecognitionMaskIntegrity.matches`），Session / Attempt / Photo 身份断言未放宽。

## 5. 结论

P1-05 = **实现 PASS / 真机采样 PENDING**。

`PHOTO_CANONICALIZE` 与 `FISHPATH_HANDOFF` 两个阶段名未在生产链路上新增独立事件的真实原因：
前者发生在 `SelectedImage` 构建期（EXIF 旋转与 canonical 像素生成），后者由 FishPath 绑定状态机导出，
两者已有各自的事件族，但**不与任务书命名一一对应**。这里如实标注，不用近似命名冒充。