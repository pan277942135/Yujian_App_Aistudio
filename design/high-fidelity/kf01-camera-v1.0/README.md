# 渔见 AI KF01 拍照识鱼 V1.0 视觉资产

**Task ID:** `YUJIAN_KF01_CAMERA_LAYERED_ASSET_RESPONSIVE_DELIVERY_V1`  
**Visual authority:** KF01 V2.3 frozen master  
**Status:** `KF01_ASSET_PIPELINE_PASS`  
**Runtime status:** `NOT_PROVEN_BY_ASSET_DELIVERY`

本目录把冻结 KF01 页面拆成可编辑 SVG、JSON 几何、独立素材、重复合成脚本和 Android 交接合同。标准预览为 1080×2400 px（360×800 dp，3×）。KF01 V2.3 母版只用于视觉坐标和素材来源审计，不作为整页背景。

## 交付入口

- 高清预览：[KF01_CAMERA_V1_0_1080x2400.png](previews/KF01_CAMERA_V1_0_1080x2400.png)
- 可编辑组合：[KF01_CAMERA_V1_0.svg](design/KF01_CAMERA_V1_0.svg)
- 页面几何：[kf01_layout.json](design/kf01_layout.json)
- 图层合同：[kf01_layer_manifest.json](design/kf01_layer_manifest.json)
- 相机预览槽位：[camera_preview_slot.json](design/camera_preview_slot.json)
- 响应式规则：[responsive_rules.json](design/responsive_rules.json)
- 八尺寸总览：[responsive_overview.png](previews/responsive_overview.png)
- 资产来源：[source_asset_manifest.json](source/source_asset_manifest.json)
- Android 交接：[android-handoff/README.md](android-handoff/README.md)
- 合成及验证：[tools/render_kf01.py](tools/render_kf01.py)、[tools/verify_assets.py](tools/verify_assets.py)
- 审计报告：[reports/source_asset_audit.md](reports/source_asset_audit.md)、[reports/visual_fidelity_report.md](reports/visual_fidelity_report.md)

## 复现

```bash
python -m pip install -r design/high-fidelity/kf01-camera-v1.0/tools/requirements.txt
python design/high-fidelity/kf01-camera-v1.0/tools/render_kf01.py --all-responsive
python design/high-fidelity/kf01-camera-v1.0/tools/verify_assets.py
```

静态预览不会伪造 CameraX 图像；相机画面区域保留为空运行时槽位，因而能看到共享背景。生产中该区域由现有 CameraX `PreviewView` 覆盖。左侧相册缩略图只用于静态复现冻结设计，生产必须继续展示动态媒体或现有图库图标。

## 资产权威

- 背景只读复用 `design/visual-system/backgrounds/` 中的已冻结共享资产，不在 KF01 包内重复存储。
- 字体复用 KF00 已许可的 Noto Sans CJK SC；不复制字体文件。
- 拍照 Orb 使用 Library 中找到的独立透明源 `00 拍照按钮.png`，原始 SHA256 为 `9c24d789078a83e9cf3eb16aa7e558eac8f23e4fd8de14ea0ab3116e427dbe13`。`capture_button_main_v1.png` 与该冻结 Orb 外观不同，不作为替代。
- 返回、取景框、变焦、闪光灯 SVG 均标明由冻结母版和现有 Compose 矢量实现导出/描摹，未冒充独立原始素材。

本轮只完成 KF01 设计资产和运行时交接，不改 Android 生产代码、不改 CameraX、不构建 APK，也不把预览验收称作真机验收。
