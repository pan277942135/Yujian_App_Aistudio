# Android 接入资源

本目录只交付 KF00 设计与资源合同，不改 Android 生产页面、模型、数据库、后端或 APK。生产页面应接入真实账户媒体与 FishRecord 数据；静态预览不等于 Android Runtime PASS。

## 图层映射

| 图层 | Android 建议 | 唯一来源与约束 |
|---|---|---|
| L01 背景 | Canvas / drawWithCache | 只读复用冻结背景；按 9-slice 规则仅延展中段 |
| L02 Logo | Image | 复用独立 Logo |
| L03 头像 | ProfileAvatarState + AsyncImage | REAL 优先；DEFAULT / LOADING / FAILURE 使用 NH07；GUEST 使用独立 Guest；不叠第二道白边 |
| L04 统计 | 三列 Row + Text | 生产数据来自 ViewModel |
| L05 最近鱼获标题 | Row + Text + IconButton | 点击区至少 48×48 dp |
| L06 主照片 | AsyncImage | 用户上传原图，读取 FishRecord.photoUri；ContentScale.Fit 保留鱼体 |
| L07 左右侧卡 | Pager + AsyncImage | 读取相邻 FishRecord 的 photoUri；静态占位不作为生产照片 |
| L08 卡片边框 | Surface / drawBehind | 16 dp 圆角、白色半透明描边 |
| L09 渐变 | Brush.verticalGradient | 仅用于文字可读性，不遮挡鱼体 |
| L10 鱼获信息 | Column + Text | 读取真实 FishRecord 字段 |
| L11 拍照识鱼 | Text | 17 sp、Medium |
| L12 Orb | HomeCameraButton | 复用现有 AIOrbCore 和 Primary Capture Button V1.1 |
| L13 相机图标 | 现有拍照组件内部视觉 | 不单独生成生产图标；截图提取图仅作静态参考 |

## NH07 默认头像

- 设计母图：design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png，SHA-256 12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643。
- Android 资源：app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png，SHA-256 b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2。
- NH07 自带圆形透明蒙版和白色细边。保留原始比例及 Alpha，不重复套蒙版或白边。
- Guest 始终使用独立资源。
- 本次仅更新设计合同，不宣称生产页面已切换或完成真机验收。

## Orb 现有实现

- 按钮：app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt
- Orb 渲染器：recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt
- 光栅资源加载：app/src/main/java/com/yujian/ai/ui/home/CaptureButtonRasterAssets.kt
- Primary Capture Button V1.1 设计源：design/system/components/primary_capture_button/assets/capture_button_main_v1.png
- KF00 中截图派生的 Orb 和相机图片为 REFERENCE ONLY，不可作为新的生产组件。

## 媒体与尺寸

- 主照片由用户上传，生产页面读取 FishRecord.photoUri。左右侧卡片读取相邻鱼获记录的原始照片。
- 未提供可公开的审阅照片前，主卡和侧卡均显示明确占位。不得将仓库样例、截图裁切或生成图冒充用户原图。
- 布局单位 dp、字体单位 sp。依据 design/responsive_rules.json 适配设备宽高、字体缩放和安全区。
- 背景可 edge-to-edge；交互内容避开状态栏、导航栏、手势区和 Cutout。卡片不超过 340 dp；平板内容列不超过 480 dp。
- 主图使用 ContentScale.Fit，不非等比拉伸或生成补画。

## 验收边界

资源哈希、SVG 路径和静态响应式预览可由 tools/verify_assets.py 验证。设计资产 PASS 不等于 Android 接入、APK、业务数据或华为真机 PASS。
