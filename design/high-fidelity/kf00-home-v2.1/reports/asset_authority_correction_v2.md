# KF00 资产权威修订 V2

- Task ID：KF00_ASSET_AUTHORITY_CLEANUP_NH07_V1
- Repository：pan277942135/Yujian_App_Aistudio
- Admission 要求基线：e8b05e5bf2bd95bdae74bba3d816eb68aefeaf0c
- Admission 后 KF00 设计执行基线：9b803e59dfc107c1da6f676346386dbe48b01dc1
- 受控执行顺序：先 KF00 完整验收，再注册和 Admission KF01。
- Android 生产代码、数据库、后端、识鱼模型、APK 和 KF01 设计资源均不在 KF00 变更范围。

## 退役的 KF00 头像副本

退役路径：design/high-fidelity/kf00-home-v2.1/assets/avatar/default_avatar_fallback.png

该 KF00 文件 SHA-256 为 fe94b11ba9f6c0635cd230bcc786fd2ea9a64d1a6f512dc6078556379676f528。只删除 KF00 目录中的副本及其活动登记和引用。仓库其他页面仍保留并使用的 app/src/main/res/drawable-nodpi/normal_home_default_avatar_v2.png 未删除、未修改；不得将其他页面的历史资源误认成 KF00 默认头像来源。

## 唯一默认头像权威

| 状态 | 唯一映射 |
|---|---|
| REAL | 成功加载的用户账户头像；优先于默认头像 |
| DEFAULT | NH07 |
| LOADING | NH07 加轻量加载状态 |
| FAILURE | NH07 |
| GUEST | 独立 Guest 资源，不回退到 NH07 |

NH07 母图：design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png，1254×1254 RGBA，SHA-256 12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643。

NH07 Android 资源：app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png，192×192，保留索引透明通道，SHA-256 b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2。

NH07 自带圆形透明蒙版和白色细边；所有生成链路保留原比例和 Alpha，不叠加第二道白圈。真实头像预览单独处理，不覆盖或改写 NH07。

## 资产角色合同

- 背景：DESIGN SOURCE；只读复用冻结公共母图。
- Logo：DESIGN SOURCE；复用已登记独立 Logo。
- NH07 母图：DESIGN SOURCE；NH07 192px 导出：DESIGN PREVIEW / RUNTIME ASSET。
- Guest：独立 RUNTIME ASSET。
- 主鱼获照片：USER MEDIA；用户上传原始图片，生产读取 FishRecord.photoUri。
- 左右侧卡：USER MEDIA；生产读取相邻 FishRecord 照片。无用户审阅照片时预览用明确占位。
- Orb：RUNTIME ASSET；复用 HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets 和 Primary Capture Button V1.1。
- 相机图标：包含在既有拍照组件中，不新建独立生产组件。
- 截图派生的 Orb、相机和侧卡裁切：REFERENCE ONLY；不得标记成生产资源。
- 所有包内文件按合同归入 DESIGN SOURCE、DESIGN PREVIEW、RUNTIME ASSET、USER MEDIA、REFERENCE ONLY 五类。

## 生成与验证链路

- tools/build_asset_docs.py 只更新 KF00 素材合同，不读入或复制仓库历史照片，不写公共背景或全局设计 Token。
- tools/render_kf00.py 的 Python 默认头像和 SVG 模板都直接引用 NH07 母图。
- --generate-backgrounds 是兼容原命令的冻结背景校验选项，只核对五种既有版本的尺寸和哈希，不写入、不替换背景文件。
- 公开主预览、八种响应式预览、SVG 和资源映射均使用 NH07；没有授权原图时鱼获卡片显示占位。
- tools/verify_assets.py 检查冻结哈希、透明通道、头像状态、旧引用、鱼获照片和 Orb 合同、SVG 路径、预览尺寸与像素一致性、完整 SHA256SUMS。
- SHA256SUMS 覆盖 KF00 目录全部受版本管理的文件，排除清单自身及 Python 字节码缓存。

## 本轮验收证据

本地资源 Gate：KF00_VERIFY=PASS；旧头像活动引用 0；NH07 两个冻结哈希通过；SVG 模板、NH07 像素合成、主预览和八种响应式预览一致；五种冻结背景校验通过且未写入；完整 SHA256SUMS 覆盖 42 个文件并逐文件核验。

GitHub Main 资产提交 SHA、状态检查点 SHA 和精确头 Admission 结果由 WORK_EXECUTION_STATE.json 记录，并在最终执行报告中复核。设计资源验收不代表 Android 运行时或真机验收。
