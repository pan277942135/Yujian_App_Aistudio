# KF00 合成与视觉保真报告（资产权威修订 V1）

- 设计基准：冻结湖光背景 SHA 与首页参考图 SHA 均按任务给定值核验。
- 背景处理：Pillow 确定性三段 9-slice；不重绘、调色或增加水草/气泡。
- 文案：Noto Sans CJK SC 实际字体栅格化；文字、数据和渐变独立于照片。
- Logo、卡片资源、箭头：复用仓库已有独立文件。
- 默认头像：改用已注册的 NH07 晨湖垂钓者资产；真实用户头像覆盖 NH07，Guest 使用独立资源。NH07 自带白色细边，渲染时不得再叠加第二道边框。
- 鱼获照片：由用户上传原始照片；公开预览不携带个人照片，使用清楚标记的占位。仓库现有 sample fixture 不作为用户原图。
- 轮播侧卡：生产使用相邻 FishRecord 的真实用户照片；截图裁切条仅供静态预览参考。
- Orb：生产复用现有 HomeCameraButton + AIOrbCore + Primary Capture Button V1.1。包内 242×242 截图裁切仅用于静态参考，不作为 Android 生产资产，不再将 Orb 列为缺失项。
- 当前 Android 生产页面、头像状态绑定和业务数据未修改；设计交接不等于 Runtime PASS。

预览刷新注意：本次提交修正了 NH07 的 canonical source 和渲染器，但当前仓库中的 PNG 预览仍是修订前生成的文件。需重新运行 render_kf00.py --generate-backgrounds --all-responsive 后，才能将新预览作为 NH07 fallback 的视觉证据。
