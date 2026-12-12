# KF00 素材审计（资产权威修订 V2）

审计范围：KF00 V2.1 设计目录、NH07 权威图像与 Android 导出、冻结公共背景、既有 Orb 组件、Android 资源映射和生成链路。

| 资产 | 分类与核验 | KF00 使用规则 |
|---|---|---|
| 全局水下背景 | DESIGN SOURCE；冻结母图 934×1685，SHA-256 96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea | 原样只读复用；响应式按注册的 9-slice 规则处理 |
| 渔见 Logo | DESIGN SOURCE；独立透明资源已存在 | 直接复用，不从首页截图提取 |
| 登录默认头像 | NH07 唯一权威；母图 1254×1254 RGBA，SHA-256 12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643 | 所有 KF00 默认头像引用均指向 NH07 |
| Android 默认头像资源 | RUNTIME ASSET；192×192 带索引透明度，SHA-256 b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2 | 保持资源字节不变；NH07 自带圆形蒙版和白色细边 |
| REAL 头像 | USER MEDIA：已验证加载的账户头像 | 成功后优先于 NH07；不把私人头像复制进公开仓库 |
| Guest 头像 | 独立 RUNTIME ASSET | 与登录用户默认头像分离 |
| L06 主鱼获照片 | USER MEDIA：用户上传的原始照片 | 生产读取 FishRecord.photoUri；公开静态预览使用明确占位 |
| L07 左右侧卡 | USER MEDIA：相邻 FishRecord 原始照片 | 截图裁切仅为 REFERENCE ONLY；公开预览使用明确占位 |
| Orb | 既有生产实现 | HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets、Primary Capture Button V1.1；不重复开发 |
| Orb / 相机截图裁切 | REFERENCE ONLY | 只作静态参考，不能标记为生产组件或运行时资源 |
| 卡片描边、渐变、箭头、字体 | 已有独立资源 | 复用源文件与授权，不从截图重建 |

## 头像状态合同

- REAL：使用已解码的真实账户媒体。
- DEFAULT：NH07。
- LOADING：NH07 加轻量加载状态。
- FAILURE：NH07。
- GUEST：独立 Guest 头像，不使用 NH07。
- NH07 保留原始比例和透明通道，禁止再次套圆形蒙版或叠加白色圆环。

## 范围边界

本次修改 KF00 设计目录、资源合同、合成/校验脚本与根 README。Android 生产 Kotlin、数据库、后端、识鱼模型和 APK 均不在本轮范围。静态资产验证不代表 Android Runtime 或真机验收。

精确文件信息见 source/source_asset_manifest.json。
