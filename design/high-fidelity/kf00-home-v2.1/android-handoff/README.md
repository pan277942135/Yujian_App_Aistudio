# Android 接入资源

项目源码已核实为 Jetpack Compose：`app/src/main/java/com/yujian/ai/ui/home/NormalHomeContent.kt` 使用 `BoxWithConstraints` 和 `SafeDrawingInsetsDp` 参数；Compose 依赖由 `app/build.gradle.kts` 中的 Compose BOM 管理。本次只交付设计资源，不改动该生产页面。该源码的当前 CTA 仍为旧文案“记录下一条鱼”；KF00 新稿使用“拍照识鱼”，两者尚未在生产 UI 合并。

## 逻辑映射

| KF00 图层 | Compose 建议组件 | 资源/规则 |
|---|---|---|
| L01 背景 | `Canvas` / 自定义 `Modifier.drawWithCache` | 读取公共背景母版及 `background_slices.json`，顶/底按宽度等比绘制，仅中段纵向拉伸 |
| L02 Logo | `Image` | `assets/logo/yujian_logo.png`，`ContentScale.Fit` |
| L03 头像 | `AsyncImage` + `CircleShape` | 用户头像来自业务数据；缺省资源为通用头像，不用参考图人像替代 |
| L04 统计 | 三列 `Row` + `Text` | 从业务 ViewModel 读取；JSON 数值只用于预览 |
| L05 最近鱼获标题 | `Row` + `Text` + `IconButton` | 入口点击区至少 48×48 dp |
| L06/L07 照片 | `AsyncImage` | 主鱼获图片用 `ContentScale.Fit` 保留鱼头、鱼尾；侧卡按裁切策略单独确认 |
| L08 卡片边框 | `Surface` / `drawBehind` | 16 dp 圆角，白色半透明描边 |
| L09 渐变 | `Brush.verticalGradient` | 只放在文字可读区域，检查不得遮住鱼体 |
| L10 鱼获信息 | `Column` + `Text` | 原生真实字体；长地点名可换行，不能裁切 |
| L11 拍照识鱼 | `Text` | 17 sp、Medium |
| L12/L13 Orb 与图标 | `Image` / `Icon` | 1:1；点击 target 至少 48×48 dp；当前 Orb 仅为截图裁切稿 |

## 响应式与安全区

- 使用 `BoxWithConstraints` 或工程现有自适应策略，根据可用宽度选择 Compact / Standard / Expanded / Large / Tablet。
- 布局尺寸始终使用 dp，文字使用 sp；1080×2400 只作为 3×导出画布。
- 页面背景可 edge-to-edge 绘制。Logo、统计、照片信息、CTA 需基于 `WindowInsets.safeDrawing` 避开状态栏、手势区、导航栏和 Cutout。
- 480 dp 及以上主体最大 440 dp；600 dp 及以上平板主体最大 480 dp；卡片最大 340 dp，不随平板等比例放大。
- 短屏优先压缩空隙和卡片高度；若系统字体缩放导致空间不足，允许内容滚动，不能截断信息或挡住 CTA。
- 主照片使用 `ContentScale.Fit` 显示完整源图。若设计选择使用 `Crop`，需保存可复核的裁切焦点，并先确认鱼头和鱼尾仍完整。

## 背景切片实现

源图 934×1685 px。以设备像素宽度除以 934 得到统一横向比例；原图 y=0–500 与 y=1150–1685 作为顶部、底部等比绘制，中间低纹理水体填满剩余高度。实现可在 Compose `Canvas` 中绘制 3 个目标矩形，或按密度生成同一算法的缓存位图。不要将整张背景直接 `FillBounds` 拉伸。

图片加载建议：缓存解码后的背景切片与 Orb；照片异步加载并提供占位；关键交互设置语义描述和稳定点击区。Figma 可导入 `design/KF00_HOME_V2_1.svg` 继续编辑文字、卡片、渐变和布局，图像资源仍以本目录相对链接引用。
