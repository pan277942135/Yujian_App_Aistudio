# CameraX Runtime 合同与现状审计

## 当前 Main 中观察到的实现

- 页面入口：`app/src/main/java/com/yujian/ai/ui/screens/IdentifyScreen.kt`。
- 控制器：`LifecycleCameraController`，选用后置相机；通过 `DisposableEffect` 绑定 `LifecycleOwner` 并在 dispose 时 `unbind()`。
- Preview：`PreviewView.ScaleType.FILL_CENTER`、`ImplementationMode.COMPATIBLE`，使用 controller；观察 `previewStreamState`，首帧就绪后更新状态。
- 快门：检查 Camera 权限、绑定、首帧流和 ImageCapture readiness；快门调用 `cameraController.takePicture(ImageCapture.OutputFileOptions, ...)`，成功后对 app-private 文件执行相机图像归一化。
- 图库：`ActivityResultContracts.PickVisualMedia()` 限定图片；取消时保留当前页面，选择后由 `RecognitionImageStore.normalize(..., "gallery")` 处理。没有为此申请全量媒体权限。
- 相册缩略图：来自当前选择图或 app 私有 `recognition_inputs` 中最近一次归一化图；为空时显示 Collections 图标。KF01 静态的山水缩略图只用于视觉预览。
- 变焦：观察 `cameraController.zoomState` 的当前/最小/最大倍率；`CaptureZoomDial` 把操作传给 `setZoomRatio()`。当前 controller 启用了 pinch-to-zoom；视觉任务不得改变这类既有操作。
- 闪光灯：仅在设备有 flash unit 时启用点击；调用 `enableTorch()` 并读回真实 `TorchState`。
- 方向与裁切：`RecognitionImageStore.kt` 注释说明相机预览的 `FILL_CENTER` 可视矩形在 EXIF 归一化后应用；相册输入走各自处理路径。
- Session/识别：选择/拍摄结果通过现有 `onImageReady` 交接到识别页面流程；本资产包不模拟识别成功，不更改 PhotoSession 或 `PHOTO_STABLE`。

## 必须保留的行为

1. 首次相机授权、拒绝及再次请求逻辑。
2. Camera Provider、生命周期绑定和释放。
3. 相机不可用、初始化失败、拍摄失败和图片解码错误状态。
4. 系统 Photo Picker、取消行为和图片归一化。
5. CameraX ImageCapture 原图和 EXIF 方向处理。
6. ZoomState、变焦区间、预设与 pinch 手势。
7. 设备不支持 flash 时的禁用态及 Torch 实际状态反馈。
8. PhotoSession 隔离、KF02 接续与原导航回调。

## 验收状态

本轮没有修改生产代码，也没有运行 APK 或设备。CameraX Preview/快门/PHOTO_STABLE 的真机链路仍标记 `NOT_PROVEN_BY_ASSET_DELIVERY`。静态预览留空的 Camera Preview Slot 不是运行时验收证据。Preview 与拍摄图的视场一致性应在后续视觉对齐的真实设备/生产截图验收中确认，不能由静态布局推断。
