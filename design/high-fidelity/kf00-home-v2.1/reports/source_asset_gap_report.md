# KF00 源素材状态与待办

状态：KF00_DESIGN_HANDOFF_READY__USER_MEDIA_INPUT_PENDING

此前将 NH07 默认头像和 Orb 标记为缺失资产，是错误的审计结论。本报告按仓库实际资源和实现修正。

## 已有并确认的资产 / 实现

1. 默认头像 NH07：高清母图、64/128/192 三档导出和 Android 192px drawable 均已存在。KF00 登录用户无有效头像时使用 NH07；真实头像优先；Guest 保持独立。NH07 自带圆形透明蒙版和白色细边，不允许再加第二道白边。
2. Orb：已有 HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets 和 Primary Capture Button V1.1。KF00 复用现有实现，不重做 Orb。后续再依据 KF00 冻结图检查视觉一致性，决定是否需要优化。
3. 鱼获照片：原始鱼获照片由用户上传，运行时作为 FishRecord 媒体使用，不要求固定照片进入公共仓库。仓库中的 sample_recent_catch.jpg 来源/发布权利未核实，不作为 KF00 正式用户照片。
4. 轮播侧卡：生产时读取相邻用户鱼获记录的真实照片。当前从扁平截图提取的左右条带仅供静态预览参考。

## 当前仍需完成

- 用户提供原始鱼获照片后，重新生成私有/审阅用 KF00 完整照片预览；不将个人照片自动提交到公开仓库。
- 本次更新了 NH07 资产映射和渲染器；现有已提交 PNG 预览尚未重新运行渲染器，需执行 README 中的复现命令刷新首页和八种响应式预览。
- Android 生产代码目前未修改。当前 NormalHomeAvatarContract.kt 仍保留旧 V2 fallback；将 NH07 绑定到 KF00 生产页面应作为单独实现任务并独立验收。
- 复核现有 HomeCameraButton / AIOrbCore 在 KF00 页面中的视觉尺寸、材质和状态；只有发现明确差异后才优化，不创建重复实现。

## 不构成缺口的事项

- NH07 原始头像：已存在。
- Orb / 拍照按钮独立生产实现：已存在。
- 用户鱼获照片：属于用户运行时输入，不是仓库缺失的固定素材。
