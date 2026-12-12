# KF01 Android 交接

此处是 KF01 V2.3 的视觉交接合同，不包含 Android 生产 Kotlin 改动。真实运行入口已审计为 `app/src/main/java/com/yujian/ai/ui/screens/IdentifyScreen.kt`。

- [Integration spec](integration_spec.md)
- [Camera runtime contract](camera_runtime_contract.md)
- [Asset mapping](asset_mapping.json)
- [Dimension tokens](dimension_tokens.json)
- [WindowInsets spec](window_insets_spec.md)

生产视觉对齐时复用现有 `LifecycleCameraController`、`PreviewView`、`CaptureZoomDial`、Photo Picker、Torch 和 `RecognitionImageStore`。实际相机行为与页面导航继续由当前生产实现负责。冻结母版的底部面板为顶部直角，当前资产包不尝试修改应用代码。
