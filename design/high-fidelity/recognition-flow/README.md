# 渔见 AI｜识鱼主流程高保真与动态合同

**Package ID:** `YUJIAN_RECOGNITION_HIGH_FIDELITY_CONTRACTS_V1`  
**Repository:** `pan277942135/Yujian_App_Aistudio`  
**Branch:** `main`（本设计包先经独立文档分支审查合并）  
**Canvas:** 1080×2400 px，9:20（本识鱼页面专用设计母版；不修改全局 9:16 设计系统基准）  
**Scope:** KF00–KF03、KF01→KF02 五帧按钮形变、KF03 Orb Running 动态合同

## 1. 目的

本目录是 KF00 首页至识鱼启动阶段的持续设计、资产治理、Android 实现和测试指导入口。冻结视觉是生产实现输入，不得在开发过程中被静默重绘或重新解释。

本设计包只记录和指导视觉/交互合同。本次文档更新不修改 Android 生产代码、不宣称 APK 或真机验收通过。

## 2. 权威顺序

发生冲突时按以下顺序处理：

1. 用户明确冻结的页面母版与五帧分镜。
2. 本目录中对应版本的产品视觉合同及状态映射。
3. 仓库已登记的原始资产 manifest、SHA256SUMS 和设计源文件。
4. 现有 Android 组件、Renderer 和运行时证据（用于判断实现能力，不得反向覆盖已冻结的产品视觉）。
5. 历史聊天描述、旧版截图派生资源和旧状态名称（仅作追溯参考）。

没有可核验文件路径和 SHA256 的图片，不得伪造资产路径或声称已经完成 GitHub 二进制入库；须登记为待资产注册项。

## 3. 当前状态总览

| 项目 | 产品版本 | 当前状态 | 设计/工程处理 |
|---|---|---|---|
| KF00 首页 | V2.1 | FROZEN_BASELINE | 复用现有分层资产包 |
| KF01 拍照识鱼 | V2.3 | FROZEN_BASELINE | 页面端点冻结；二进制源图路径需完成注册核验 |
| T01–T05 | V1.0 | FROZEN_BASELINE | KF01→KF02 五帧过渡子序列，不新增 KF 编号 |
| KF02 照片理解 | V2.2 | FROZEN_BASELINE | 复用冻结页面与新版 Orb 终态；源图路径/SHA 需完成注册核验 |
| KF03 AI Orb 动态运行 | V1.0 | READY_FOR_REVIEW_NOT_FROZEN | KF02 V2.2 是唯一页面母版；只动画 KF02 已有 Orb 内容，不新增页面或静态图 |
| KF04 任务能量输出 | — | NOT_STARTED | 不属于本包已冻结范围 |

**注意：** KF03 动态合同已定义，但尚未收到产品负责人单独冻结确认，因此不能标记为 FROZEN。

## 4. 关键文档

- [KF01→KF02｜水晶拍照按钮液态形变五帧合同 V1.0](./KF01_KF02_BUTTON_TO_AI_ORB_5KF_V1.md)
- [KF03｜AI Orb 动态运行合同 V1.0](./KF03_ORB_RUNNING_CONTRACT_V1.md)
- [机器可读状态、资产权威与验收映射](./recognition_flow_contract_v1.json)
- [AI Orb Core 组件设计与当前产品决策补充](../../system/components/ai_orb_core/README.md)

## 5. 已核验的仓库资产

### KF00 与公共背景

- KF00 高保真：`design/high-fidelity/kf00-home-v2.1/previews/KF00_HOME_V2_1_1080x2400.png`
  - SHA256：`9ee56a37fc5638c8c758caff0d10bf9a8a3cfda70c4ab6235080cc40eb66a72a`
- 冻结公共背景：`design/visual-system/backgrounds/global_water_background_v2_1_master.png`
  - SHA256（来自 KF00 source manifest）：`96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea`
- 默认头像：NH07，唯一登录用户默认头像来源，详见 `design/high-fidelity/kf00-home-v2.1/source/source_asset_manifest.json`。
- 首页主鱼获照片：用户上传的原始照片；生产字段为 `FishRecord.photoUri`，不得以截图裁切或生成图替代。

### KF01 / KF02 / T01–T05

产品视觉冻结状态已记录，但本次未取得这些冻结 PNG/分镜源文件的可核验 GitHub 路径与 SHA256。因此：
- 不在本次提交中伪造二进制文件。
- 不以截图派生图冒充原始源图。
- 后续收到原始文件后，必须登记路径、尺寸、色彩模式、Alpha 通道、SHA256 和来源角色。
- 生产代码只能引用经注册的源资产或既有 Renderer，不得引用聊天截图临时裁切。

## 6. AI Orb 既有工程复用边界

已核验的既有入口：

- `app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt`
- `recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt`
- `app/src/main/java/com/yujian/ai/ui/home/CaptureButtonRasterAssets.kt`
- `design/system/components/ai_orb_core/README.md`

复用原则：
- 不新增第二套 AI Orb Renderer。
- 不用整张 Orb PNG 平面旋转伪装三维运动。
- 不把旧版 `ORB_WAKE` 继续当作用户可见的“苏醒”产品阶段。
- 旧枚举、日志和兼容实现必须先做调用链审计；不得为改名直接删除历史字段或破坏 Evidence。
- 现有 `processing_water_core_v1.webp` 的历史来源记录不能自动证明它等同于最新冻结 KF02/T05 Orb；必须进行源资产与运行时视觉核对。

## 7. 画布与响应式规则

- KF00–KF02 的页面高保真交付画布为 1080×2400 px，9:20。
- 这是本识鱼页面族的专用设计画布，不改变 `design/README.md` 中全局 Core UI 的 1080×1920 / 9:16 基准。
- Android 运行时不得将整张 9:20 截图作为屏幕背景缩放；必须使用共享背景、独立 UI 图层、dp 几何和系统安全区适配。
- KF00 已有 8 种响应式预览，可作为验证尺寸参考；KF01/KF02 仍需独立完成对应运行时布局验证，不能把 KF00 预览报告当作它们的验收。
- Orb 视觉中心、照片卡片和标题区域须按内容区与 WindowInsets 响应式布局，不能仅按物理屏幕高度写死坐标。

## 8. 后续开发与测试工作顺序

1. 注册并校验 KF01、KF02、T01–T05 原始冻结图及新版 Orb 源资产。
2. 审计现有 Button Morph、Photo Morph、PhotoSession 和共享时钟；明确现有 900ms Orb transition / 700ms photo morph 与五帧设计的关系。时间尚未冻结，不得未经测量直接改为 600ms。
3. 按五帧合同实现 Camera 成功与 Gallery 选图成功两条入口的同一形变体验。
4. 完成 T05→KF02→KF03 的连续运行验证，确保不重置 Orb 运动相位。
5. 以 KF02 V2.2 原始母版建立 KF03 静态区域/动态区域 Mask；只动画 KF02 已有 Orb 内容，再按合同验证 L1 Core、L2 Resident 与 L3 Task 的隔离。
6. 采集真实生产 Renderer 的连续录屏、逐帧截图、运行日志、帧耗时、掉帧、内存与设备信息。
7. 通过独立视觉回归和功能回归后，才允许推进 KF04。

## 9. 变更管理

- 已冻结的 KF00/KF01/KF02/T01–T05 不得原地覆盖；修改必须增加新版本并保留旧版本。
- KF03 当前为待审合同，只有明确冻结后才能升级状态。
- 运动周期、插值曲线、渲染成本阈值均为待测参数，不是已冻结常量。
- 本目录的文档更新不等于 Android 生产接线、构建、CI、模拟器或华为真机验收。
