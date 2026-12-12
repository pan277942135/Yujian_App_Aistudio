# KF01 V2.3 Compose 接入规范

## 目标几何

参考画布 360×800 dp / 1080×2400 px（3×）。所有生产尺寸使用 dp、文字使用 sp；禁止把 PNG 像素当作 Android 固定尺寸。页面专属坐标与断点见 `../design/kf01_layout.json` 和 `../design/responsive_rules.json`。

| 区域 | 复用或映射 | 视觉合同 |
|---|---|---|
| 背景 | `design/visual-system/backgrounds/` 冻结背景 | 共享同一背景版本，按批准变体等比覆盖裁切，不使用 FillBounds |
| Camera Preview | 现有 `PreviewView` / CameraX controller | 动态运行时层；静态预览不得填入模拟鱼照 |
| 返回 | `Icons.AutoMirrored.Filled.ArrowBack` 或对应 traced SVG | 48×48 dp 点击区域；图标中心按 KF01 几何 |
| 标题和说明 | Compose `Text` + 已许可 Noto 字体 | 文案固定：拍照识鱼；请将整条鱼放在取景框中央 |
| 四角取景框 | 现有 `Canvas` 逻辑或 `assets/icons/viewfinder_corners.svg` | 四角独立、对称、无额外 HUD；Camera Preview 位于其下 |
| 变焦入口 | `CaptureZoomDial` | 显示 `ZoomState.zoomRatio`，保留现有点击、拖动及 pinch 交互 |
| 底部面板 | 页面内纯视觉 Compose 面板 | 全宽浅青蓝玻璃，顶部两个角半径 0 dp；不改变触摸/业务回调 |
| 相册 | 现有 Photo Picker 与 `albumThumbnail` 状态 | 运行时动态显示媒体或 Collections；静态派生缩略图不可进入生产 |
| 拍照 Orb | 独立母图 `assets/orb/capture_orb_v2_3_master.png` | 生产映射需在视觉对齐阶段接入；当前设计阶段不改资源或 Kotlin |
| 闪光灯 | 现有 Torch 操作与 `Icons.Default.FlashOn` | 控件外观按冻结几何；点击仍调用真实 Torch |
| 手势条 | Android System UI | 只在设计预览中画参考标记；生产不重复绘制 |

## 页面布局规则

顶部背景延伸到系统区域。交互组件按 `WindowInsets.safeDrawing` 保护。Camera Preview Slot 与取景框同坐标；保留 CameraX 当前裁切实现，由实际设备确认视场和拍摄文件映射。短屏优先压缩预览槽的可用高度，不缩小触控热区到 48×48 dp 以下。宽屏最大内容宽度：手机 440 dp、平板 480 dp。

## 视觉与行为边界

本合同只描述视觉几何和接入点。业务操作必须继续委托当前 `IdentifyScreen` 回调、CameraX 控制器和照片会话；不新建相机管理器，不以静态图替代真实 Preview，也不更改 KF02 交接。
