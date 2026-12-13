# SLIMSAM P1 性能专项 — 基线（BASELINE）

Task: `YUJIAN_SLIMSAM_P1_PERFORMANCE_OPTIMIZATION_V1`
基线产品 SHA：`4511b712f373dba0f1e57e7c49d26019640aed83`（= origin/main，admission PASS）
控制面切换：静态权威 `7b058b0`，state-only `c99b011`

## 1. 冻结身份

| 项 | 值 |
| --- | --- |
| Detector | DET_FISH_v0.1（YOLOX-Nano，416×416，FLOAT32 NCHW，BGR 0..255） |
| Encoder | `slimsam/vision_encoder_quantized.onnx`，SHA256 `cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971` |
| Decoder | `slimsam/prompt_encoder_mask_decoder_quantized.onnx`，SHA256 `cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2` |
| ONNX Runtime | `com.microsoft.onnxruntime:onnxruntime-android:1.29.0` |
| 输入尺寸 | 1024×1024，FLOAT32 NCHW，padding 规则不变 |
| Mask 候选 | Decoder 三候选，IoU / 面积 / 连通区域质量门不变 |

## 2. 基线链路（实测代码路径，非文档推断）

选择照片 → `RecognizingScreen` 提交 PhotoSession →
`FishRecognitionPipeline.recognize()` →
Detector `OrtSession.run` → `FishDetectionQualityGate` →
Classifier TFLite → `SlimSamRuntimeManager.generate()` →
`SlimSamSegmenter.segment()`：Vision Encoder run → Mask Decoder run →
`SlimSamMaskPostProcessor.postProcess()`（三候选 + LCC + boundary trace + 质量门）→
Mask PNG 落盘 + SHA256 → `FishSubjectResult` →
`RecognizingScreen`：PNG 解码 → SHA 复核 → 轮廓提取（LCC + trace 独立重算）→
Mask Trust Gate → `RecognitionSubjectGeometrySnapshot` → FishPath / KF 视觉链 → Result 交付。

## 3. 本轮识别到的三个真实问题（代码定位）

1. **模型冷启动**：`FishDetectorEngine.sessionLazy` 首次 `detect` 才建 ORT Session（含 asset 校验）；
   `RecognitionTfliteSessionSlot.current()` 首次分类才建 Classifier Interpreter；
   只有 SlimSAM 有 Application 级 `startPreload()`。
2. **推理与审计混计**：`VISION_ENCODER_NATIVE` 已严格限制在 `session.run` 边界内，
   但 Encoder 输出读回（`OnnxTensor.floatBuffer`）没有独立计时，混入后续阶段。
3. **Mask 交接冗余**：Mask PNG 在 `RecognizingScreen` 被读 3 次（decode / SHA / Evidence），
   Alpha 平面被遍历 2 次（轮廓提取 / Evidence 直方图）；
   `RecognitionMaskContourExtractor.extract(bitmap)` 逐行 `getPixels`，1024 行 = 1024 次 JNI 调用。

## 4. 设备现实（关键限制）

| 项 | 值 |
| --- | --- |
| 当前可用运行时 | `emulator-5554`，x86_64，SwiftShader 软渲染 |
| 宿主 | 16 GB RAM，4 物理核 / 8 线程 |
| ARM64 真机 | **不可用**（华为 CMS-AL20 / Android 16 由用户验收） |

结论约束：P1-02（ORT 版本）、P1-03（XNNPACK）、P1-04（Encoder 线程）
三组 A/B 的结论**不得**由模拟器数据得出，统一标记 `DEVICE_AB_REQUIRED`。
模拟器只用于验证"实现可编译、可运行、链路不退化"，不用于宣称加速。