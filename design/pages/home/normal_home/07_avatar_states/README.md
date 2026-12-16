# NH07 · 头像状态（Avatar States）· Design Contract V1.1

> **V1.1（2026-12-14，用户正式冻结）· 五状态视觉统一：** Normal Home 有数据首页中，**GUEST / DEFAULT / LOADING / FAILURE 四种非真实状态统一使用 NH07 同一视觉资产**，`REAL` 继续使用用户真实头像。
>
> 本节正式替代 V1 中以下四条历史规则，它们自本版起**不再有效**：
> 1. ~~NH07 仅作为已登录缺省头像~~；
> 2. ~~Guest 必须使用独立 Guest 头像~~；
> 3. ~~Guest ≠ Signed-in Default（视觉层面）~~；
> 4. ~~NH07 不再作为 Gemini 当前 fallback~~。
>
> **统一的是头像视觉资源，不是身份状态、无障碍语义和交互行为。** 游客依然被朗读为"访客头像"并进入登录/注册；登录用户依然是"个人中心"。`GUEST ≠ SIGNED_IN` 在身份、权限、点击与语义四层继续成立，只在"画什么图"这一层统一。

**状态：`VISUAL_CONTRACT_V1_1_FROZEN` / 设计合同与运行时实现同源；NH01 冻结整页布局不动。**
范围：Normal Home Header 头像局部；**不修改 NH01 冻结整页、不修改其他页面共享头像组件**。设计版本：V1 = 2026-10-10；V1.1 = 2026-12-14。

## 设计目标与来源

- 先验收过的整页示意：Normal Home 原 1080×1920 冻结结构，右上头像替换为“清晨山湖垂钓者”。`NH01` 整页其他像素不变。
- 头像画面设计：冷灰蓝的群山与雾湖，岸边深色垂钓者剪影、极小暖金日照，**不可出现 HUD/霓虹、默认首字母、鱼 logo、AI 人脸**。
-  头像包以仓库内正式存储的高清母图 [`assets/nh07_default_avatar_master_1254.png`](assets/nh07_default_avatar_master_1254.png)（1254×1254，1,255,352 bytes，SHA-256 `12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643`）下采样输出。**它与整页局部示意属于同一视觉方案，不声称与页面截图局部逐像素相同**。
- 原始 NH01 冻结图 `design/system/core_visual_v1/reference/normal_home_v1.png`，SHA-256 `6ab9d3348b4a9a7e77ddca3a06235b4991798a309bd3512cc6fb9ea7aeb1d377`，仍保持不可变。NH07 的头像视觉是该位置的后续**局部设计修订提案**，其余布局不重开。

## 1 · 状态决策矩阵（V1.1 冻结）

| 状态 | 条件 | 视觉资源（V1.1） | 附加效果 | 点击 |
| --- | --- | --- | --- | --- |
| A / REAL | 登录，真实头像 URL 已成功解码 | 实际用户照片，圆形裁切；不得用生成人像冒充 | 无 | My / Profile |
| B / DEFAULT | 登录，但未设置头像、URL 无效或响应为空 | **NH07** | 无 | My / Profile |
| C / LOADING | 登录，远程头像尚在加载 | **NH07**（远程图未解码成功前不得覆盖） | 低对比加载提示，仅叠加在 NH07 之上 | My / Profile |
| D / FAILURE | 登录，头像网络错误或解码失败 | **NH07**（回到 B，不叠加错误文字/红点/自动跳转） | 无 | My / Profile |
| E / GUEST | 访客或未登录 | **NH07**（与 B/C/D 同一资产） | 无 | Login / Register |

补充合同（V1.1）：

- 五种状态**共用同一个 NH07 视觉资产来源**：`app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png`（设计侧同源母图与三档导出不变）。
- `LOADING` 只允许在 NH07 上叠加低对比加载提示；该提示不是徽章、不是红点、不得加第二道白色描边（NH07 自带烘焙白边）。
- 远程头像**成功解码后原位切换到 REAL**；失败立即恢复 NH07，不保留上一张图。
- **登出必须立即清除上一账号头像**并切到 NH07，避免旧账号照片闪现。
- 游客**不得触发远程个人头像请求**。
- 登录状态下不得把 NH07 误判为真实用户头像（`stateDescription` 仍按状态区分）。
- 触控区域宽高各 ≥48dp；视觉圆与可点击容器是两种几何，沿用 NH01 坐标，不改位置。
- 不引入 HUD、红点、账号徽章或额外描边。

## 2 · 图片规格与交付

### 高清设计母图 · 已正式入库

- **原始高清源文件（非放大稿）：** `design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png`
- 尺寸 `1254×1254`；原始 `RGBA PNG`；大小 `1,255,352 bytes`；SHA-256 `12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643`；Git Blob SHA `667c4496194cc09b56d4616a77dc397218d908a0`。
- 在 Design Manager 的 NH07 工作区展示完整母图缩放预览，点击图片以 **对话框放大查看**，键盘 `Esc` 或关闭按钮返回；另可点击“打开原始 PNG”以浏览器原始分辨率查看或保存。
- 设计系统的真实源图与 @1x/@2x/@3x 缩略图同时保留；禁止由 192px 导出放大图冒充母图，禁止编辑已冻结的旧 NH01 页面或已有三档位导出。
- 这枚母图与先前放入 NH01 的头像是同一视觉方案，但不声明二者在圆形头像内逐像素同源；**不以母图上线代替最终整页视觉验收**。



- 前端运行时缩略主资源：`design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_3x_192.png`，**192×192 PNG，调色板 RGBA/透明索引**，不包含页面背景，透明外围，圆形画面与内置白色细边；禁止再加第二道白描边。
- 倍率：`@1x 64×64`、`@2x 128×128`、`@3x 192×192`，路径和精确 SHA 见 [asset manifest V1.1](assets/avatar_asset_manifest_v1_1.json)（V1 记录保留为历史）。这是**名义 64px 设计单元**，不是强制页面 64dp。
- 正式画面显示尺寸沿用 NH01 的 **1080×1920 参考画布 92px 视觉圆直径**；实际布局按已批准的 Normal Home 响应式映射。照片用等比 Fill/Crop，不拉伸；默认资产自带圆形透明蒙版时用 Fit，不重复裁掉边框。
- 点击区域需包住视觉圆并满足**宽高各 ≥48dp**，视觉直径和可点击透明容器是不同几何类型。保持 Header 水平/垂直坐标不变。
- 规范化色域为 sRGB，文件不得附加不可信 GPS/EXIF；透明像素必须是真 alpha，不能用白色方块代替透明。
- Asset 工作流：提交先核对尺寸、通道、SHA/文件大小，再更新 Manifest；每个新视觉修改必须升级版本，禁止直接覆盖已登记 SHA。

## 3 · 权威与历史兼容

1. `NH07` 只调整 Normal Home **登录账号缺失/失败头像**的页面局部视觉，不修改 shared Profile Avatar 的其他页面语义。
2. 现有 `app/src/main/res/drawable-nodpi/normal_home_default_avatar_v2.png`（V2）保留历史引用，**NH07 V1 一旦经整页实机视觉复核批准，作为 HOME 专属 V3 资源替代它；不直接删除/修改 V2**。目前尚未实施 Android，因此不能把“设计已登记”说成“App 已更换”。
3. `app/src/main/assets/normal_home_runtime_v1/avatar/guest_avatar.png` 自 V1.1 起**不再是 Normal Home 有数据首页的运行时头像来源**，仅作历史资源保留（字节不得改动，SHA-256 `8a6219ee213af8693e7ca4ff39684fad607c0be891c6c5f31872f96a6ca0120b`）。空首页冻结路径与其它页面对该资源的引用不受本版影响；`Guest ≠ Signed-in Default` 仍在身份、权限、点击与无障碍语义层成立，仅在视觉层统一为 NH07。NH02/NH04 旧冻结图中的 V1/V2 头像图形可作为历史页面示例；**不篡改 NH02/NH04 原 Frozen PNG**。
4. `NH01` 继续决定所有页面元素尺寸和位置；`NH07` 不触及 CTA/Camera、Hero、背景权威或全屏构图。
5. Design Manager 展示的五张卡为**状态规范演示，不是替代 NH01 的新全屏 Frozen authority**；菜单状态为 `SPEC_FROZEN`，直到单独的最终整页视觉与资产一并冻结前不能标 `FROZEN — VISUAL`。

## 4 · 设计验收

- [ ] 五种状态、两种点击目的地正确且不混用账号资源
- [ ] （V1.1）GUEST / DEFAULT / LOADING / FAILURE 渲染同一 NH07 资产；REAL 渲染真实头像；LOADING 期间 NH07 不被覆盖
- [ ] 1254px 原始母图与 64/128/192px 导出均为真实透明 PNG，原尺寸正确；SHA 与 manifest 完全一致
- [ ] Design Manager 点击母图放大可查看、可用 Esc/关闭返回；原图直链指向 1254px 已核验字节
- [ ] 圆形细白边在深湖和浅雾环境均可读，最终效果与 NH01 信息层级协调
- [ ] 头像无昵称文字、无额外 BADGE/红点/账号 HUD；24–48dp 下仍可辨认
- [ ] 实际触控 ≥48dp；RTL / safe insets 不改变物理位置计算规则
- [ ] 登录、登出、加载成功/失败无旧头像闪现、无遮挡、无无意义弹窗
- [ ] 后续 Android 与多设备测试标为 `NOT_RUN`，不得因本设计更新虚报通过

## 5 · 相关权威

- `design/pages/home/normal_home/navigation.json` — NH07 二级菜单
- `design/registry/experience_registry_v1.json` — Design Manager 驱动注册
- `design/pages/home/normal_home/assets/asset_manifest.json` — 页面资源映射
- `design/pages/home/normal_home/authority/authority_map.json` — 优先级与历史替代
- `design/pages/home/normal_home/04_component_content_states/README.md` — NH04 旧组件边界
- `design/system/components/profile_avatar_v1/default_profile_avatar_contract.json` — 其他页面共享语义
- `design/pages/home/normal_home/assets/normal_home_default_avatar_v2_manifest.json` — 较早 V2 页面资产
