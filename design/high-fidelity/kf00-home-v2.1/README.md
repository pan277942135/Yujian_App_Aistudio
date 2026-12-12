# 渔见 KF00 首页视觉资产 V2.1

本目录交付 KF00 分层视觉源文件、设计样例、多屏幕预览和 Android Compose 设计交接。标准画布为 1080×2400 px，对应 360×800 dp、3×导出。

## 当前状态

KF00_ASSET_AUTHORITY_CLEANUP_PASS

## 唯一资产权威

- 默认头像：NH07 是 KF00 登录用户唯一默认头像来源。REAL 使用真实账户头像；DEFAULT、LOADING、FAILURE 使用 NH07；GUEST 使用独立 Guest 资源。NH07 自带圆形透明蒙版和白色细边，不得再次叠加。
- 背景：只读复用冻结公共背景；响应式预览从同一冻结母图确定性合成。本目录的背景生成选项只校验冻结变体，不会重写它们。
- Logo：复用仓库已登记独立 Logo。
- 主鱼获照片：用户上传的原始媒体，生产读取 FishRecord.photoUri。
- 左右侧卡：生产读取相邻 FishRecord 的真实照片。未提供可公开审阅照时，主卡和侧卡静态预览均用清楚的占位。
- Orb：复用现有 HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets 和 Primary Capture Button V1.1。截图派生 Orb 只作为 REFERENCE ONLY。
- 相机图标：继续包含在既有拍照组件内，不新建另一份生产图标。

## 复现与验证

    python -m pip install -r design/high-fidelity/kf00-home-v2.1/tools/requirements.txt
    python design/high-fidelity/kf00-home-v2.1/tools/render_kf00.py --generate-backgrounds --all-responsive
    python design/high-fidelity/kf00-home-v2.1/tools/verify_assets.py

生成器输出首页主预览和全部八种响应式预览；verify_assets.py 检查 NH07 哈希与透明通道、旧头像引用、SVG 路径、FishRecord/Orb 合同、预览一致性与完整 SHA256SUMS。

## 交付入口

- 可编辑源 SVG、布局、响应式规则和样例数据：design/
- NH07 和其他 KF00 设计素材：assets/ 与 source/source_asset_manifest.json
- 响应式预览：previews/responsive/
- Android 设计交接：android-handoff/
- 审计、缺口、视觉和权威迁移报告：reports/
- 合成、素材清单和验证工具：tools/
- 完整目录哈希：SHA256SUMS.txt

## Android 与生产边界

本目录只交付设计资产与资源合同，不修改 Android 生产 Kotlin、数据库、后端、识鱼模型或 APK。静态预览和资产校验不等于运行时接线、APK 构建或华为真机验收。
