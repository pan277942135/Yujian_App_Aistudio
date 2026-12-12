# KF01 V2.3 源素材审计

**审计基线:** Main `273c4baa5b64784e75f1325b79136febec7c0aaf`；KF01 本地 exact-head Admission `PASS`；控制面基线 `f8ee2811f3e8981b07149f86cd93163fd2be334d`。GitHub Actions 在该 Admission checkpoint 上未返回工作流记录，本报告不宣称 Hosted CI。

| 资产 | 来源与 SHA256 | 状态 / 用法 |
|---|---|---|
| KF01 V2.3 冻结母版 | Library `libfile_fd22bb9a24788191876bcf0b0cf23021`；841×1870 RGBA；`ed53faec1441e63fc417695eb8a6813e3b8cc7ec67dff47dfdb425828328cd8c` | `DESIGN_SOURCE`；原图已保存在 `source/`，仅用于视觉坐标和审计 |
| Camera Runtime 旧版参考 | Library `libfile_61449b50d99c8191a884416f4692666d`；942×1670；`4d10908b2215a24b1bf3098a67576e223e6891a37705c7d95840c58332b809a9` | `REFERENCE_ONLY`；原始名称中的水平制表符保留在文件名中，不进入最终 UI |
| 原始拍照 Orb | Library `00 拍照按钮.png`，ID `libfile_7f8a5c6570ac8191a305ca384788b077`；1254×1254 RGBA；`9c24d789078a83e9cf3eb16aa7e558eac8f23e4fd8de14ea0ab3116e427dbe13` | `DESIGN_SOURCE`；透明晶体外壳、白色中心及金色相机图标与冻结页一致，直接复用 |
| 公共背景 | `global_water_background_v2_1_master.png` 934×1685 RGB；`96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea`；9:20 变体 `d249ba5be781394e357446191b5ff96fe9b22200d86cd26d9904ef6eaa0cd6cb` | `FROZEN_SHARED_ASSET`；只读复用，不复制 |
| 公共 Token 与字体 | `design/visual-system/tokens/yujian_design_tokens_v1.json`；KF00 Noto Sans CJK SC / OFL-1.1 | `FROZEN_SHARED_SOURCE`；KF01 新 Token 单独扩展，不改全局 |
| 相册缩略图 | 从冻结母版 crop `[87,1522,197,1627]`，应用 14 px 圆角 alpha mask | `DERIVED_FROM_FROZEN_SCREENSHOT`；仅供静态预览，运行时由动态媒体或 Collections fallback 供图 |
| 返回、四角、变焦、闪光灯 | 页面母版中的对应矢量视觉；同时核对 IdentifyScreen 的 Compose 图标/Canvas | 已导出独立 SVG；均明确标记由冻结参考描摹，不称为原始独立素材 |
| Primary Capture Button V1.1 | `capture_button_main_v1.png` SHA `501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327` | `REFERENCE_ONLY`；银白面与深色图标，与 KF01 水晶 Orb 不一致，不能替换 |
| 当前 App Orb drawable | `app/src/main/res/drawable-nodpi/normal_home_camera_primary_v1.png` SHA `fb6417e372d08328ac8559d004d1c6f5b03fc17551646be46031df641660e8f2` | `RUNTIME_ASSET_CURRENT`；外观与 V2.3 不一致；生产接线留待后续授权的视觉对齐 Goal |

审计同时读取了 Library 中的历史 `26KF_HIGHRES_SOURCE_MAPPING_PROPOSAL_V1.xlsx`（版本 1，SHA `c956157f6e3eb01f32e26e8738f829bd453a21934060e873cb497436bbd129c4`）。该表只把 KF01 记为 26KF 总览缩略帧；本次映射更新单独成文，没有覆盖历史表。

## 当前页面 CameraX 代码审计摘要

`IdentifyScreen.kt` 使用 `LifecycleCameraController`、`PreviewView`（`FILL_CENTER` / `COMPATIBLE`）、`ImageCapture`、系统 Photo Picker、真实 `ZoomState` / `setZoomRatio`、`enableTorch` 和生命周期绑定。相册预览使用最近归一化私有图或 Collections fallback。`RecognitionImageStore.kt` 说明相机图在 EXIF 归一化后按可见 FILL_CENTER 区域处理。当前设备视场一致性没有在本轮静态资产工作中验证。
