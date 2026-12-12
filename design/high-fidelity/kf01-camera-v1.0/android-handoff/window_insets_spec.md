# KF01 WindowInsets 与安全区

- 背景允许延伸到 Status Bar、Display Cutout 和 Navigation Bar 后方。
- 标题、返回和底部操作必须受 `WindowInsets.safeDrawing` 约束；状态栏和底部手势安全区作为独立系统几何传入响应式布局。
- 参考预览矩阵使用顶部 24 dp、底部 24 dp 的默认安全区；真机值必须使用实际 WindowInsets，不得把默认值写死成所有设备的运行时值。
- 操作触控区域不得小于 48×48 dp。相册、闪光灯预览热区 80×80 dp；Orb 104×104 dp；返回至少 48×48 dp。
- 底部面板可延伸至系统区域；所有操作标签、图标和 Orb 保持完整可见。
- 手势导航条由 Android System UI 绘制。总览预览中的横条只作为系统覆盖层参考，生产 Compose 不画第二条。
- 兼容 1.0 和 1.15 字体缩放。放大字体时允许标签或顶部排版按 Compose 文本测量扩大，但不得裁切、遮挡交互或压缩触控区。
