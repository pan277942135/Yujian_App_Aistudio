# YuJian Android｜新任务启动指南

> 本文件是 Android 仓库的新任务入口。
>
> **项目级唯一主指导文档（canonical Source of Truth）位于：**
>
> https://github.com/pan277942135/Yujian/blob/main/docs/PROJECT_GUIDE.md

## 新任务必须先做

```text
1. 读取 Yujian/docs/PROJECT_GUIDE.md
2. 读取本仓库 PROJECT_GUIDE.md
3. 读取本仓库 README.md 与任务相关源码
4. 核对最新 main HEAD
5. 核对最新 CI 状态与当前失败点
6. 以 GitHub 最新代码/CI 为准，不使用历史聊天中的旧状态替代事实
7. 若任务涉及 KF00–KF03、拍照按钮形变或 AI Orb 动效，先读 `design/high-fidelity/recognition-flow/README.md`、对应合同和 `design/system/components/ai_orb_core/README.md`
```


## Recognition High-Fidelity / AI Orb 开发入口

涉及首页、拍照识鱼、照片理解、按钮→Orb 形变或 Orb 动态时，必须先读取：

1. `design/high-fidelity/recognition-flow/README.md`
2. `design/high-fidelity/recognition-flow/KF01_KF02_BUTTON_TO_AI_ORB_5KF_V1.md`
3. `design/high-fidelity/recognition-flow/KF03_ORB_RUNNING_CONTRACT_V1.md`（当前待审，不可当作已冻结）
4. `design/high-fidelity/recognition-flow/recognition_flow_contract_v1.json`
5. `design/system/components/ai_orb_core/README.md`
6. 对应 Android Renderer、PhotoSession、CameraX/Gallery 和统一时钟源码。

关键产品约束：
- KF00 V2.1、KF01 V2.3、KF02 V2.2、T01–T05 V1.0 是已冻结视觉端点/过渡序列；修改必须升级版本，不覆盖原冻结基线。
- Camera 成功与 KF01 Gallery 选图成功都必须从 KF01 当前拍照按钮视觉起点进入同一 T01–T05 形变；取消/失败留在 Capture Ready。
- T05→KF02→KF03 必须复用同一个 Orb 实例与连续时间相位；KF03 是 ORB_RUNNING，不是二次 ORB_WAKE。
- KF03 只运行 L1 Core 与 L2 Resident；L3 Task Energy 从 KF04 开始。
- 600ms 是历史视觉初始建议，不是冻结时长；当前组件文档记录的 900ms Orb morph / 700ms Photo Morph 也只是待审计的既有实现值。先采集运行时证据，再改时长。
- KF01/KF02/T01–T05 原始冻结图及新版 Orb 源文件必须先登记准确路径、尺寸、Alpha、SHA256；不得用截图裁切或猜测路径替代。
- 设计母版 1080×2400 / 9:20 不等于 Android 生产页面已完成响应式、构建或真机验收。

## 本仓库定位

`pan277942135/Yujian_App` 是渔见 AI 面向真实钓友的 Android 用户端。

项目分为两大主线：

```text
后台侧：pan277942135/Yujian
→ 内部 AI Model Factory
→ 数据 / 审核 / Dataset / Training / Evaluation
→ YOLO Detector / Species Classifier / Model Release / Feedback Review

前端侧：pan277942135/Yujian_App
→ 真实用户 Android App
→ 拍照识鱼 / 图鉴 / 鱼获 / 用户纠错 / Feedback / 消费级体验
```

## 当前阶段

Android App 仍处于第一版 0→1 产品阶段，离商用 MVP 还有较长距离。

已有真实推理、拍照、相册、Top-K、纠错、Feedback 等核心技术能力，但以下内容仍需要重点优化：

- 信息架构
- UI / UX
- 首页与识鱼主路径
- Camera UX
- 识别中与结果页
- Top-3 / 低置信度交互
- 用户纠错
- 图鉴内容
- 我的鱼获资产体系
- 持久化
- 图片生命周期
- 权限 / 异常处理
- Feedback 稳定上传
- Fish Knowledge 内容 API 与图鉴详情页
- Crash / 性能 / 真实设备测试
- Release signing / 正式 package

**Runtime Parity PASS 只代表 AI 能力可信接入 App，不代表 App 已达到商用 MVP。**

## Fish Knowledge 内容展示

图鉴首页与鱼种详情页从 Backend 的公开只读接口读取内容：

```text
GET /api/v1/fish/species
GET /api/v1/fish/species/{species_id}/detail
```

构建时可通过 `YUJIAN_FISH_KNOWLEDGE_BASE_URL` 指定内容 API 地址；未指定时复用 `YUJIAN_FEEDBACK_BASE_URL`。详情页按 `ACTIVE` 内容渲染列表封面、五张鱼鉴卡、Gallery、结构化知识和视频，并保留鱼获入口与排行榜占位。未配置地址或网络不可用时会明确显示离线预览，不影响本地 Detector / Classifier 推理。

## 当前模型方向

MVP 目标：

> 先把中国钓友最常见约 20–50 类鱼种做深，在真实钓鱼场景下达到可商用识别水平。

识别架构将逐步演化为：

```text
用户原始照片
→ YOLO Fish Detector
→ 鱼体 bbox
→ 合理扩边 / 保留完整鱼体
→ Letterbox / classifier preprocess
→ Species Classifier
→ Top-K / Confidence
```

App 不应自己猜模型输入与预处理 contract；后台发布模型时应提供明确的模型版本、SHA、class map、preprocess/export contract 与 Golden Parity 结果。

## MVP 模型发布策略

当前采用：

```text
后台训练 / 评测
→ Mobile Export
→ Python Runtime Parity
→ Android Runtime Parity
→ PASS
→ 集成 Android
→ App 发新版时一起更新模型
```

当前不做远程动态模型下载、灰度切换和自动 rollback。

规模化以后再考虑：

```text
App 内置基础模型
+ 后台远程下载新模型
+ SHA 校验
+ 版本管理
+ rollback
```

## 当前 P0 技术检查点（2026-08-31）

历史模型基线（2026-08-31；仅保留作诊断记录）：

```text
MODEL_M1_v0.6
```

Android 正式打包始终解析 `pan277942135/Yujian` 的 `mobile-model-v0.2`
Release 当前文件。Bootstrap 同时获取 TFLite、metadata、class_map 与
tensor_contract，生成并打包 `model_release_contract.json`；每个 APK 按该快照
记录实际模型 SHA、数据集、类别顺序和 tensor shape。禁止把旧 SHA 或类别数
作为持续生效的固定合同。

常见 RGB/BGR、NCHW/NHWC、ImageNet/0..1 组合已经诊断过，不能解释问题。

CI 持续比较：

```text
TorchScript 完整输出
vs
Python LiteRT/TFLite 完整输出
vs
Android 同输入 tensor 完整输出
```

若最新 GitHub / CI 已经解决该问题，以最新状态为准，并更新项目指导文档。

## 工程规则

```text
开发
→ 测试
→ commit
→ push
→ CI
→ 返回真实 Commit SHA / CI 结果
```

禁止：

- 只在临时本地修改而不 push
- 用历史聊天中的旧 SHA 当作当前事实
- 未执行测试却宣称 PASS
- Runtime Parity FAIL 时把 APK 能运行当作模型验收
