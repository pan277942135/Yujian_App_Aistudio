# KF00 素材审计（资产权威修订 V1）

审计范围：AISTUDIO 当前 Main 中的 KF00 资源包、NH07 头像注册资产、Primary Capture Button / AIOrbCore 现有实现。

| 资产 | 核验结果 | KF00 处理 |
|---|---|---|
| 全局背景 | 冻结母版 934×1685，SHA 与冻结记录一致 | 原样复用；9-slice 只延展中部低纹理水体 |
| 渔见 Logo | 仓库已有独立透明 PNG | 直接复用 |
| 默认头像 | NH07 高清母图 1254×1254、64/128/192 三档已登记；192px Android drawable 已存在 | KF00 登录用户无有效头像时使用 NH07；不重复添加白边 |
| 真实头像 | 来自用户账户的真实头像媒体 | 有效头像优先显示；不从首页扁平截图裁切个人头像 |
| Guest 头像 | 独立 guest_avatar.png 已存在 | 与登录用户 NH07 默认头像严格分离 |
| 中央鱼获照片 | 由用户上传原始鱼获照片 | 作为 FishRecord 运行时媒体，不作为仓库固定样例；公开预览使用占位 |
| 左右预览 | 来自相邻鱼获记录的用户上传照片 | 运行时使用真实记录；当前截图裁切条仅供静态预览参考 |
| Orb / 拍照入口 | HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets 和 Primary Capture Button V1.1 已存在 | 复用既有实现；截图提取 PNG 仅作静态参考，后续再决定是否优化 |
| 相机图标 | 已包含在现有拍照按钮组件视觉中 | 不单独创建第二份生产图标 |
| 卡片描边/渐变 | 仓库已有独立资产 | 直接复用 |
| 箭头 | 仓库已有 SVG | 直接复用 |
| 中文字体 | Noto Sans CJK SC + SIL OFL 1.1 | 按现有授权和字体映射使用 |

## 运行时状态边界

- NH07 设计资产已注册并存在于 AISTUDIO 仓库；本次只修正 KF00 设计交接映射，不代表 Android NormalHomeAvatarContract.kt 已切换到 NH07。
- REAL profile media 覆盖 NH07；DEFAULT/LOADING/FAILURE 使用 NH07；GUEST 使用独立 Guest 资源。
- 鱼获照片由用户上传，不能用仓库中来源/发布权利未核实的 sample_recent_catch.jpg 冒充用户原图。
- Orb 已有生产组件与素材链路，不再列为缺失资产；当前截图裁切图仅保留为静态设计参考。

精确来源、尺寸和 SHA-256 见 source/source_asset_manifest.json。
