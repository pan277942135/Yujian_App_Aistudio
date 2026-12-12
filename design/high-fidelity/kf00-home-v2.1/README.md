# 渔见 KF00 首页视觉资产 V2.1

本目录交付 KF00 分层视觉源文件、设计样例、多屏幕预览和 Android Compose 接入规范。标准画布为 1080×2400 px，对应 360×800 dp、3×导出。

## 当前状态

KF00_DESIGN_HANDOFF_READY__USER_MEDIA_INPUT_PENDING

### 资产权威

- 鱼获照片：原始照片由用户上传，运行时绑定 FishRecord 媒体；不将个人照片自动复制到公开仓库。用户上传前，公开预览使用“鱼获照片由用户上传”占位。
- 默认头像：使用已存在并登记的 NH07 晨湖垂钓者头像。真实账户头像优先；登录用户缺省/加载/失败使用 NH07；Guest 使用独立 Guest 资源。NH07 已内置圆形透明蒙版和白色细边，不再叠加第二道白边。
- Orb：已有 HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets 和 Primary Capture Button V1.1。KF00 复用现有生产实现，不重复制作；后续再做视觉对比，按需优化。
- 左右侧卡：生产时使用相邻用户鱼获记录的原始照片；当前截图裁切条仅用于静态预览，不作为生产照片。

## 预览刷新状态

本次已更新 NH07 资产映射和渲染器默认头像来源。仓库中已提交的首页 PNG 与八种响应式 PNG 仍是修订前生成版本，必须重新运行渲染命令后才能作为 NH07 fallback 的最新视觉预览：

python -m pip install -r design/high-fidelity/kf00-home-v2.1/tools/requirements.txt

python design/high-fidelity/kf00-home-v2.1/tools/render_kf00.py --generate-backgrounds --all-responsive

python design/high-fidelity/kf00-home-v2.1/tools/verify_assets.py

## 交付入口

- 冻结背景及 5 种纵横比：../../visual-system/backgrounds/
- 设计 Token：../../visual-system/tokens/yujian_design_tokens_v1.json
- 可编辑 SVG：design/KF00_HOME_V2_1.svg
- 布局、响应式规则、样例数据：design/
- 多尺寸预览：previews/responsive/
- Compose 生产交接：android-handoff/
- 素材审计与权威修订：reports/、source/source_asset_manifest.json
- 合成与校验：tools/render_kf00.py、tools/verify_assets.py

## Android / 生产边界

本次只修正设计资产权威与合成规则，不修改 NormalHomeContent、NormalHomeAvatarContract、识鱼模型、数据库、后端或 APK。当前 Android 头像 fallback 仍需单独接线并测试；不得把设计映射更新宣称为 Android Runtime PASS。
