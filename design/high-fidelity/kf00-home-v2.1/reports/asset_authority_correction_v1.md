# KF00 资产权威修订 V1

日期：2026-12-12
目标仓库：pan277942135/Yujian_App_Aistudio
基线 Main：62db4ad90051359ef4957b762fd510e47a2ff38b

## 用户确认的三项权威

1. 原始鱼获照片由用户上传。KF00 主卡与轮播照片是 FishRecord 运行时媒体，不要求固定个人照片进入公开设计仓库。未上传前公开预览保留占位。
2. 默认头像沿用 NH07。使用已存在的晨湖垂钓者默认头像：1254×1254 RGBA 母图 SHA 12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643；192×192 Android 导出 SHA b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2。真实用户头像优先，Guest 资源独立；NH07 自带白色细边，不再叠加第二道边框。
3. Orb 已有实现。复用 HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets 和 Primary Capture Button V1.1（501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327）。KF00 截图裁切 Orb 只作为静态参考；后续通过视觉对比判断是否需要优化，不重新实现。

## 现有实现核验

- NH07 设计母图和 64/128/192 导出已在 design/pages/home/normal_home/07_avatar_states/assets/。
- NH07 192px 资源已在 app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png。
- NH07 状态定义：REAL / DEFAULT / LOADING / FAILURE / GUEST；Guest 与登录默认头像分离。
- Orb 生产组件：app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt，渲染器 app/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt。
- 本次只修正 KF00 设计资产清单、布局源、渲染器和 Android handoff；不修改生产 UI / avatar state code。

## 明确未宣称

- 不宣称 Android 已切换到 NH07：当前 NormalHomeAvatarContract.kt 仍记录旧 V2 fallback，需另立生产接线任务。
- 不宣称已完成真机视觉验收。
- 本次更新了渲染器，但仓库已提交的首页和八种响应式 PNG 尚未重跑；重新生成后才是 NH07 映射后的最新预览。
- 不把 Orb 截图裁切 PNG 作为 Android 运行时资产。
