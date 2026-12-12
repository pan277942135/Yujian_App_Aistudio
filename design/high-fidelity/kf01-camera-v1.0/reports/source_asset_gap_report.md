# KF01 素材缺口与边界

## 结论

`KF01_ASSET_PIPELINE_PASS`。主要冻结视觉母版、共享背景、字体/Token 和原始透明拍照 Orb 均已取得、SHA 已复核并纳入映射。没有阻断本次独立视觉资产交付的缺口。

## 已知来源限制

- 没有找到单独导出的 KF01 返回箭头、取景框四角、变焦和闪光灯 SVG/PNG。现有 IdentifyScreen 中有 Compose ArrowBack、ZoomIn、FlashOn 矢量和 Canvas 取景框实现；本目录从冻结 V2.3 图对齐建立可编辑 SVG，并在 manifest 标成 `DERIVED_FROM_FROZEN_SCREENSHOT`。它们是本次设计源，不被描述为早期原始导出件。
- 相册照片缩略图没有独立设计源。本静态预览保留冻结母版中的山水卡片像素并记录 crop、尺寸和 alpha mask；生产永远使用动态媒体或现有 Collections fallback，不使用这张派生图。
- Library 的 `00 拍照按钮.png` 找到独立 1254×1254 RGBA 源，其外观与 KF01 V2.3 匹配。它与旧版银白 Primary Capture Button 候选不同，不能把候选误认为同一 Orb。
- 旧 26KF 映射表保留历史状态；新增的 `kf01_source_mapping_update.md` 提供当前覆盖关系。

以上来源限制已通过独立 SVG、透明 PNG、精确来源记录和 Android 映射闭环。静态交付不证明 App 已接入该 Orb，也不证明 CameraX 真机运行。
