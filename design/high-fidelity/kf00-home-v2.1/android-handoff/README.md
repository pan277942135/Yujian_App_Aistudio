# Android 接入资源

项目源码已核实为 Jetpack Compose：NormalHomeContent.kt 使用 BoxWithConstraints 和 SafeDrawingInsetsDp。本次只更新 KF00 设计交接，不修改生产页面。当前生产 CTA 仍需另行将旧文案“记录下一条鱼”接入已冻结的 KF00 文案“拍照识鱼”。

## 逻辑映射

| KF00 图层 | Compose 建议组件 | 资源/规则 |
|---|---|---|
| L01 背景 | Canvas / drawWithCache | 公共背景母版及 3-slice；只延展中段 |
| L02 Logo | Image | 复用 brand_title_primary.png |
| L03 头像 | ProfileAvatarState + AsyncImage | REAL 用真实账户头像；DEFAULT/LOADING/FAILURE 用 NH07；GUEST 用独立 Guest；NH07 自带白边，不再叠加 |
| L04 统计 | 三列 Row + Text | 生产数据来自 ViewModel |
| L05 最近鱼获标题 | Row + Text + IconButton | 点击区至少 48×48 dp |
| L06/L07 照片 | AsyncImage | 主图及相邻卡片都来自用户上传的 FishRecord 照片；完整鱼体优先 Fit |
| L08 卡片边框 | Surface / drawBehind | 16 dp 圆角、白色半透明描边 |
| L09 渐变 | Brush.verticalGradient | 仅用于文字可读性，不遮挡鱼体 |
| L10 鱼获信息 | Column + Text | 原生字体和真实数据 |
| L11 拍照识鱼 | Text | 17 sp、Medium |
| L12 Orb | HomeCameraButton | 复用现有 AIOrbCore 和 Primary Capture Button V1.1；不新建第二套 Orb |
| L13 相机图标 | 现有拍照组件内部视觉 | 不单独生成生产图标；截图提取图仅作静态参考 |

## NH07 来源

- 高清母图：design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png
- Android 192px 资源：app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png
- NH07 包含预合成圆形透明蒙版和白色细边；不要再次套第二道白圈。
- 当前 NormalHomeAvatarContract.kt 仍使用旧 V2 fallback，本交接文件不宣称生产代码已切换。

## 响应式与安全区

- 使用 BoxWithConstraints 和现有自适应策略，布局使用 dp、文字使用 sp。
- 背景可以 edge-to-edge；交互内容避开状态栏、手势区、导航栏和 Cutout。
- 480 dp 以上主体最大 440 dp；600 dp 以上平板主体最大 480 dp；卡片最大 340 dp。
- 短屏优先压缩间距和卡片高度；必要时滚动，不能截断数据或挡住 CTA。
- 主鱼获照片使用 ContentScale.Fit 保留鱼头和鱼尾；不允许非等比拉伸或生成式补画。

## 背景切片

源图 934×1685 px。按设备宽度等比缩放；顶部 y=0–500 与底部 y=1150–1685 保持比例，仅中间低纹理水体填充剩余高度。

## 验收边界

设计资产复用、Compose 接入、运行时状态、业务数据、APK 构建和华为真机验收分别记录。浏览器预览或静态合成不能冒充 Android Runtime PASS。
