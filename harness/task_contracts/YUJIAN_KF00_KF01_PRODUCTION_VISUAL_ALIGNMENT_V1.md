# CodeX｜KF00 V2.1 × KF01 V2.3 冻结高保真生产视觉对齐 × 响应式几何校准 × 现有组件复用 × 功能零回归 Goal V1.0

**Task ID：** `YUJIAN_KF00_KF01_PRODUCTION_VISUAL_ALIGNMENT_V1`

**Repository：** `pan277942135/Yujian_App_Aistudio`

**Target Branch：** `main`

**执行环境：** CodeX 云端 Work

**唯一目标：** 基于 GitHub Main 最新生产代码，将 KF00 首页和 KF01 拍照识鱼页分别对齐各自已经冻结的高保真视觉标准，在不改变任何现有业务功能、数据、模型、交互行为及业务流程的前提下，完成生产页面视觉优化、Android 响应式几何校准、APK 构建、自动化回归和可核验的视觉交付。

---

# 第一部分｜最高优先级执行原则

## 1.1 唯一目标

本轮是一次生产页面 Visual Alignment（视觉对齐）任务。

不是重新设计产品，不是重写页面，不是重新开发组件，也不是功能迭代。

必须遵守：

1. 冻结设计决定最终视觉效果。
2. 现有生产代码决定功能实现。
3. 已验收视觉资产优先复用。
4. 现有 Compose 组件优先复用。
5. 响应式几何独立校准。
6. 任何视觉修改不得改变现有业务行为。
7. 以实际运行的生产 APK 截图作为最终验收依据。

**不允许为了实现高保真而重新开发已经存在的功能。**

## 1.2 两个页面的冻结身份

| 页面 | 唯一视觉权威 | 本轮目标 |
|---|---|---|
| KF00 | `KF00 V2.1` | 首页生产视觉完整对齐 |
| KF01 | `KF01 V2.3` | 拍照识鱼页生产视觉完整对齐 |

必须注意：

- KF00 不得被旧首页设计、Gemini 旧版设计或其他页面设计覆盖。
- KF01 不得被历史 KF01 V1.x、V2.0 或旧 Camera Runtime 参考图覆盖。
- KF00 与 KF01 共用已经冻结的全局水体背景及公共视觉 Token。
- 两个页面可以共享视觉组件，但不能相互覆盖各自的页面几何。
- KF01 不得擅自进入 KF02 开发。

## 1.3 严格禁止的功能修改

以下内容全部冻结：

| 模块 | 修改权限 |
|---|---|
| Detector / Classifier / SlimSAM | 禁止修改 |
| TFLite 模型及模型参数 | 禁止修改 |
| AI 识鱼推理链路 | 禁止修改 |
| Mask / FishPath | 禁止修改 |
| CameraX 初始化与生命周期 | 禁止修改 |
| ImageCapture | 禁止修改 |
| 相册 Picker | 禁止修改 |
| Flash / Torch | 禁止修改 |
| ZoomState / 变焦计算 | 禁止修改 |
| PhotoSession | 禁止修改 |
| PHOTO_STABLE | 禁止修改 |
| KF02 交接协议 | 禁止修改 |
| Recognition 状态机 | 禁止修改 |
| 数据库及数据结构 | 禁止修改 |
| API、网络、后端 | 禁止修改 |
| 登录、游客及用户中心 | 禁止修改 |
| 导航路由及页面跳转 | 禁止修改 |
| 现有业务回调 | 禁止修改 |

允许修改：

- Compose 页面布局。
- 页面专属尺寸及间距。
- 字体、字号、字重、颜色。
- 背景资产接线。
- 图片显示方式。
- 卡片边框及圆角。
- 玻璃面板材质。
- 取景框的视觉几何。
- 已冻结视觉资产的显示尺寸及位置。
- 页面专属响应式布局参数。
- 纯视觉组件的必要封装。

如果发现某个视觉问题必须改变业务代码才能解决：

**停止该项修改，记录问题及原因，不得擅自扩大任务范围。**

---

# 第二部分｜Phase 00：GitHub 最新 Main 与执行环境 Admission

## 2.1 唯一代码来源

仓库：

`pan277942135/Yujian_App_Aistudio`

执行开始必须重新读取：

1. GitHub Main 最新 HEAD。
2. 最近提交历史。
3. 工作区状态。
4. `WORK_EXECUTION_STATE.json`。
5. KF00 V2.1 完整冻结合同。
6. KF01 V2.3 完整冻结合同。
7. 最新视觉资产目录。
8. Android 生产页面代码。
9. 现有测试和 CI 状态。

此前观察到的 Main：

`9b803e59dfc107c1da6f676346386dbe48b01dc1`

仅作为历史参考，不得将其直接当作本次执行的最新 HEAD。

必须以执行时重新读取的 Main 为准。

## 2.2 生产页面入口核验

重点检查：

```text
app/src/main/java/com/yujian/ai/ui/
```

KF00：

```text
screens/HomeScreen.kt
home/GeminiNormalHomeContent.kt
home/GeminiHomeAdaptiveLayoutPolicy.kt
home/NormalHomeAvatarContract.kt
home/HomeCameraButton.kt
```

KF01：

```text
screens/IdentifyScreen.kt
screens/CaptureFrostedBackground.kt
screens/CaptureZoomDial.kt
```

如果文件实际路径不同，以最新 Main 的真实代码为准。

必须建立完整调用关系：

```text
HomeScreen
    ├── EmptyHomeContent
    └── GeminiNormalHomeContent
            ├── Header
            ├── Statistics
            ├── CatchCarousel
            ├── CaptureCTA
            └── HomeCameraButton

IdentifyScreen
    ├── CameraX Preview
    ├── CaptureGuide
    ├── FramingOverlay
    ├── CaptureZoomDial
    └── CaptureBottomPanel
            ├── Album
            ├── CaptureOrb
            └── Flashlight
```

特别注意：

**KF00 必须修改真正被正常首页调用的 `GeminiNormalHomeContent` 生产路径，不能只修改已经不再使用的 `NormalHomeContent`。**

**KF01 必须修改真正运行的 `IdentifyScreen`，不能只制作一张静态视觉效果图。**

## 2.3 基线保护

修改前：

1. 记录 Main SHA。
2. 记录工作区状态。
3. 保存相关页面基线截图。
4. 保存现有测试结果。
5. 保存 APK 构建基线。
6. 记录原始视觉资产 SHA256。
7. 建立本轮允许修改的文件清单。

禁止：

- 覆盖他人未提交的修改。
- 清理历史文件。
- 重置工作区。
- 强制推送。
- 删除既有合同。
- 伪造历史 PASS。
- 清理其他项目阻塞项。

## 2.4 Admission 停止条件

发现以下情况时，必须先处理资产或代码来源问题：

- 冻结合同无法确认。
- 视觉母版 SHA 不匹配。
- 生产页面入口无法确认。
- 公共资产存在版本冲突。
- 现有工作区存在无法安全隔离的修改。

不得以自己重新生成一张图、重新绘制一个按钮或使用旧版本截图代替缺失的冻结资产。

Admission 结果必须明确：

`KF00_KF01_VISUAL_ADMISSION_PASS`

或者：

`KF00_KF01_VISUAL_ADMISSION_BLOCKED`

不得把部分检查通过标记为完整 PASS。

---

# 第三部分｜Phase 01：KF00 V2.1 冻结视觉资产核验

## 3.1 唯一 KF00 视觉基准

以 GitHub Main 中已经冻结的：

`design/high-fidelity/kf00-home-v2.1/`

为准。

重点检查：

```text
design/high-fidelity/kf00-home-v2.1/
    README.md
    design/
        kf00_layout.json
    android-handoff/
        integration_spec.md
        dimension_tokens.json
        asset_mapping.json
    design/
        responsive_rules.json
    reports/
        asset_authority_correction_v1.md
```

实际路径以最新仓库为准。

标准画布：

- 1080 × 2400 px。
- 参考布局：360 × 800 dp。
- 导出比例：3 倍。
- 布局单位：dp。
- 字体单位：sp。

必须读取完整合同，不能只根据文件名和局部代码推断。

## 3.2 全局水体背景

唯一背景资产：

`global_water_background_v2_1_master.png`

必须从冻结资产目录定位实际文件。

保持：

- 顶部水面波纹。
- 右上角阳光。
- 自然空气水泡。
- 中部通透青蓝水体。
- 底部柔和焦散。
- 原始颜色、光线和空间关系。

要求：

1. 不重新生成背景。
2. 不重新绘制背景。
3. 不使用旧版背景。
4. 不改变原始背景 SHA。
5. 不允许整张背景使用 FillBounds 拉伸。
6. 不允许 KF00 与 KF01 使用不同版本的背景。

按照冻结背景适配规则实现九宫格或指定分区拉伸。

优先复用现有背景渲染组件。

如果必须新增适配组件，采用页面无关的纯视觉组件，不能影响其他现有页面。

## 3.3 Logo 与头像

Logo：

- 按照 KF00 冻结布局坐标。
- 360 × 800dp 参考画布中，参考边界为 x=32dp、y=38dp、76×27dp。
- 保持原始比例。
- 不重新设计 Logo。

头像：

优先核验：

`app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png`

使用 KF00 头像权威修订合同。

头像状态：

| 状态 | 视觉呈现 |
|---|---|
| REAL | 真实用户头像 |
| DEFAULT | NH07 |
| LOADING | NH07＋轻量加载 |
| FAILURE | NH07 |
| GUEST | 独立 Guest 头像 |

要求：

- 不修改登录状态。
- 不修改真实头像加载流程。
- 不修改头像点击跳转。
- 不叠加第二层白色边框。
- 不重新绘制默认头像。
- 不影响其他页面的头像合同。

## 3.4 统计区

保留现有真实数据来源和数据计算。

按照 KF00 V2.1：

- 三列水平对齐。
- 数字视觉优先。
- 统计标签清晰。
- 三列宽度均衡。
- 不发生文字截断。
- 不因小屏而压缩到不可读。

目标字号和间距必须以冻结 Token 为准。

此前审查得到的参考目标：

- 统计数字约 28sp。
- 统计标签约 14sp。

如果正式 Token 与参考值存在差异，以正式冻结 Token 为准。

不得写死样例统计数据。

## 3.5 最近鱼获卡片

优先复用：

```text
GeminiCatchCarousel
现有 PagerState
现有 FishRecord 数据绑定
现有鱼获图片加载组件
```

必须保持：

- 当前鱼获数量。
- 当前选中记录。
- 左右滑动。
- 点击记录跳转。
- 原有数据更新逻辑。
- 图片 URI 来源。
- 长度、重量、时间、地点格式化。

视觉要求：

| 元素 | 冻结目标 |
|---|---|
| 主卡宽度 | 按 KF00 布局合同 |
| 主卡圆角 | 16dp |
| 左右卡片 | 约12%侧露 |
| 图片 | 完整呈现真实鱼体 |
| 边框 | 白色细描边 |
| 渐变 | 底部覆盖约34% |
| 鱼种名称 | 主信息 |
| 长度、重量 | 次级信息 |
| 时间、地点 | 辅助信息 |

特别检查：

当前代码中的：

`smartFishPhoto = true`

是否导致鱼体被智能裁切。

如果与冻结合同的完整鱼体呈现冲突，只允许修改 KF00 页面专属的图片显示策略。

禁止修改：

- 鱼获原图。
- 数据库图片 URI。
- 图片坐标数据。
- 识鱼模型输出。
- 全局图片处理算法。

左右侧露卡片必须优先使用真实相邻用户鱼获记录，不得把设计预览占位图片作为生产鱼获。

## 3.6 底部拍照入口与 Orb

保留现有：

```text
HomeCameraButton
AIOrbCore
CaptureButtonRasterAssets
AIOrbCaptureVisualAssets.HOME_IDLE
```

优先复用生产组件和已有资源。

禁止重新绘制 Orb。

禁止重新生成水晶按钮。

视觉目标：

- Orb 水晶材质保持。
- 中心金色相机图标保持。
- 原始比例保持。
- 水蓝色材质保持。
- 视觉居中。
- 触摸热区不低于48×48dp。

冻结文案：

`拍照识鱼`

当前代码中的：

`记录下一条鱼`

应根据 KF00 冻结合同进行视觉文案对齐。

不得改变按钮点击回调。

不得改变：

- 相机页面跳转。
- 预热流程。
- 权限申请。
- 触觉反馈。
- Orb 状态机。
- 页面转场锚点。

必须检查 KF00 Orb 修改后，进入 KF01 时不会发生尺寸跳变或位置突变。

---

# 第四部分｜Phase 02：KF00 Android 生产视觉实现

## 4.1 实现原则

在现有：

`GeminiNormalHomeContent.kt`

以及：

`GeminiHomeAdaptiveLayoutPolicy.kt`

基础上进行最小范围修改。

优先调整：

1. 背景。
2. Logo。
3. 头像。
4. 统计区。
5. 最近鱼获标题。
6. 鱼获卡片。
7. 鱼获文字。
8. 拍照识鱼文案。
9. Orb 视觉尺寸。
10. 区域间距。

不得重写整个 HomeScreen。

不得新建第二套完整首页。

不得修改空首页业务。

## 4.2 视觉组件隔离

如果当前页面代码中的视觉布局和业务回调高度耦合，可以新增局部视觉组件。

例如：

```text
KF00VisualSpec
KF00Background
KF00HeaderVisual
KF00StatisticsVisual
KF00CatchCardVisual
KF00CaptureVisual
```

这些仅代表建议的职责边界，不要求为了命名而重复创建已有组件。

新组件只负责：

- 尺寸。
- 位置。
- 颜色。
- 字体。
- 图片显示。
- 视觉状态。

所有业务状态和回调继续由现有生产组件提供。

## 4.3 KF00 阶段验收

必须证明：

- 真正的正常首页已经发生视觉变化。
- 冻结背景已经正确显示。
- 头像正确。
- 统计正确。
- 鱼获卡片正确。
- Orb 正确。
- 现有首页功能完整。

完成后：

`KF00_PRODUCTION_VISUAL_ALIGNMENT_PASS`

如果视觉未达标：

`KF00_PRODUCTION_VISUAL_ALIGNMENT_PARTIAL`

不得因为编译成功就标记 PASS。

KF00 完成后，进入 KF01。

---

# 第五部分｜Phase 03：KF01 V2.3 冻结资产核验

## 5.1 唯一视觉母版

KF01 V2.3 唯一主视觉基准：

`KF01｜拍照识鱼.png`

原始文件名：

`青绿色拍照识鱼界面.png`

已记录的原始文件信息：

- PNG。
- 841 × 1870 px。
- SHA256：

`ed53faec1441e63fc417695eb8a6813e3b8cc7ec67dff47dfdb425828328cd8c`

必须在本轮实际取得的冻结文件上重新计算 SHA256。

不能仅凭文件名认定其为正确资产。

标准生产设计画布：

- 1080 × 2400 px。
- 9:20 竖屏。

841 × 1870 原图仅用于冻结视觉坐标和构图参考。

禁止将其直接拉伸为生产背景图片。

## 5.2 历史合同冲突处理

KF01 V2.3 是当前唯一视觉权威。

旧版 KF01 合同中存在：

- 横向鱼形引导框。
- 右侧纵向操作栏。
- 旧版辅助文案。
- 旧版布局。

这些不能覆盖 V2.3。

但未被 V2.3 明确覆盖的 Camera Runtime 业务行为继续保留。

禁止通过修改 CameraX 预览、拍摄或变焦功能来适配旧视觉合同。

## 5.3 资产完整性

必须核对：

1. 全局水体背景。
2. 拍照 Orb 原始透明 PNG 或已验证生产组件。
3. 四角取景框矢量资产。
4. 1.0x 变焦控件视觉资源。
5. 底部玻璃面板。
6. 返回图标。
7. 标题字体及颜色。
8. 相册图标。
9. 闪光灯图标。
10. 系统安全区。

所有资产必须有明确来源和 Android 映射。

不得：

- 将完整截图直接作为生产页面背景。
- 将相机预览截图作为实时 CameraX。
- 将截屏中的拍照按钮裁切后替代生产按钮。
- 重新绘制已经存在的合格 Orb。
- 虚构缺失的 SVG、PNG 或 Token。

如果 KF01 V2.3 的完整独立资产包尚未进入当前 Main：

先检查可访问的冻结源文件及已批准的资源交付。

允许在源素材完整、身份及 SHA 已验证后，按合同进行确定性资产转换。

如果原始资源确实缺失：

`KF01_ASSET_PIPELINE_PARTIAL_SOURCE_GAP`

停止缺失资产对应的生产实现，不得伪造 PASS。

KF00 已通过的成果不回退、不删除。

---

# 第六部分｜Phase 04：KF01 Android 生产视觉实现

## 6.1 实际生产入口

以：

`IdentifyScreen.kt`

为实际修改入口。

必须检查其真实调用链和当前运行状态。

优先复用：

- CameraX Preview。
- ImageCapture。
- CaptureZoomDial。
- CaptureBottomPanel。
- HomeCameraButton。
- AIOrbCore。
- 已有取景框组件。
- 已有玻璃背景组件。

不得创建第二套相机页面。

## 6.2 页面最终视觉顺序

严格按照 KF01 V2.3：

1. 顶部返回箭头及标题。
2. 主引导文字。
3. 垂直居中的完整取景框。
4. 取景框下方的1.0x控件。
5. 底部操作玻璃面板。
6. 左侧相册。
7. 中间原始拍照 Orb。
8. 右侧闪光灯。
9. 底部系统手势安全区域。

各区域不得重叠、裁切或拥挤。

## 6.3 背景

与 KF00 使用完全相同的：

`global_water_background_v2_1_master.png`

保持：

- 原始水体色彩。
- 顶部波纹。
- 右上方阳光。
- 水泡。
- 底部焦散。

真实 CameraX 预览必须保持独立。

不能用背景图覆盖真实预览。

不能为了让背景更明显而擅自改变相机画面透明度、裁切矩阵或显示比例。

## 6.4 顶部标题

保留：

- 原始返回箭头。
- `拍照识鱼`。
- `请将整条鱼放在取景框中央`。

保持原有文案及其视觉层级。

删除已废弃的双指缩放说明和已经取消的辅助拍摄文案。

不得增加新提示文字。

## 6.5 取景框

按照 KF01 V2.3 母版：

- 使用独立四角取景框。
- 保持取景框宽度。
- 保持取景框整体高度。
- 取景框位于页面有效区域的垂直中心。
- 不使用完整矩形替代四角样式。
- 不添加额外边框、扫描线或 HUD。
- 不添加额外装饰。

**不得通过拉伸整个页面或者整体缩小所有元素来实现取景框居中。**

必须基于冻结坐标和响应式安全区域重新计算几何。

特别检查当前 `IdentifyScreen.kt` 中：

```text
hintHeight
zoomBottomOffset
framingBottom
guideSpace
guideHeight
guideTop
```

如果已经删除双指缩放文案，必须同步处理其占位高度及依赖关系。

不能只隐藏文字而保留已经失效的布局占位。

## 6.6 1.0x 控件

位置：

取景框下方、底部玻璃面板上方。

要求：

- 水平居中。
- 垂直位置符合冻结母版。
- 不遮挡取景框。
- 不与面板重叠。
- 视觉样式与 V2.3 一致。
- 保留真实变焦倍率。

特别注意：

显示倍率必须来自当前真实 ZoomState。

禁止写死：

`1.0x`

不得修改：

- ZoomState。
- 变焦范围。
- 预设倍率。
- 双指变焦。
- 精细变焦。
- 变焦手势。

仅允许调整控件视觉呈现和布局位置。

## 6.7 底部玻璃面板

这是 KF01 本轮必须重点修复的视觉项目。

冻结要求：

**面板左上角和右上角均为90°直角。**

当前代码中发现旧版本圆角定义：

```kotlin
RoundedCornerShape(
    topStart = 32.dp,
    topEnd = 32.dp
)
```

必须检查所有实际生产绘制路径，包括：

- Ready。
- Capturing。
- 其他实际使用的拍摄状态。

不能只修改其中一处。

最终要求：

| 属性 | 冻结要求 |
|---|---|
| 左上角 | 90°直角 |
| 右上角 | 90°直角 |
| 左右边缘 | 与顶部直接连接 |
| 面板底部 | 保留原设计 |
| 背景材质 | 浅青蓝半透明玻璃 |
| 描边 | 白色细描边 |
| 面板高度 | 不改变 |
| 三个操作位置 | 不改变基本布局 |
| 底部安全区 | 保持 |

不得增加：

- 新分隔线。
- 独立装饰。
- 额外光效。
- 新按钮。
- 新文案。

建议统一现有 Ready 和 Capturing 状态的面板视觉实现，优先复用现有组件。

如果需要提取 `CaptureBottomGlassPanel`，只允许进行视觉组件封装，不能改变原有业务状态和点击回调。

## 6.8 三个底部操作

左侧：

相册缩略图及「相册」。

中间：

原始水晶拍照 Orb。

右侧：

闪光灯图标及「闪光灯」。

要求：

- 三个操作水平对称。
- Orb 与屏幕中心对齐。
- 图标及文字与母版一致。
- 不改变三个操作的基本位置和尺寸。
- 不改变点击热区。
- 不改变系统导航安全区。

所有点击事件继续绑定原来的业务回调。

## 6.9 首页 Orb 转场

当前 KF01 存在首页 Orb 转场锚点：

```text
CaptureNavigationTransition.homeCenter
CaptureNavigationTransition.homeDiameterDp
```

必须保留。

要求：

1. 首页 Orb 进入 KF01 时连续。
2. 不出现跳变。
3. 不出现突然缩放。
4. 不出现位置偏移。
5. Ready 终态符合 V2.3 母版。
6. 拍照状态切换正常。

不得通过修改业务转场状态机实现视觉对齐。

---

# 第七部分｜Phase 05：Android 响应式几何校准

## 7.1 基本原则

以冻结画布为视觉基准，以 Compose 真实布局为生产实现。

不能简单地把1080×2400设计图整体缩放到任意屏幕。

必须保留：

- 组件独立尺寸。
- 图片宽高比。
- 文字字号规则。
- 安全区域。
- 点击热区。
- 组件之间的空间关系。

KF00 与 KF01 分别建立页面专属响应式规则。

## 7.2 八种尺寸矩阵

必须完成以下八种尺寸的布局预览和几何验证：

| 编号 | 参考尺寸 dp |
|---|---|
| R01 | 320 × 568 |
| R02 | 360 × 640 |
| R03 | 360 × 720 |
| R04 | 360 × 800 |
| R05 | 393 × 873 |
| R06 | 412 × 915 |
| R07 | 480 × 960 |
| R08 | 600 × 960 |

必须输出：

- KF00 八种预览。
- KF01 八种预览。
- 组件坐标报告。
- 实际宽高。
- 字体尺寸。
- WindowInsets。
- 文字溢出检查。
- 元素重叠检查。

KF00 依据其宽度上限合同：

- 手机及中等屏幕不超过440dp。
- 平板内容最大480dp。

KF01 必须按照 V2.3 相机页几何独立计算。

不得直接套用 KF00 卡片布局。

如果某个尺寸不属于冻结设计支持范围，保留原有行为并如实记录，不得为了通过矩阵而重新设计页面。

## 7.3 系统安全区域

保留：

```text
WindowInsets.safeDrawing
SafeDrawingInsetsDp
系统状态栏
底部手势导航区域
```

检查：

- 顶部标题是否被状态栏遮挡。
- KF01 底部面板是否进入手势区域。
- Orb 是否被裁切。
- 相册与闪光灯热区是否完整。
- 文字是否被系统字体放大挤压。

至少验证：

- FontScale 1.0。
- FontScale 1.15。

不能通过关闭系统 Insets 来获得视觉对齐。

---

# 第八部分｜Phase 06：功能零回归合同

## 8.1 KF00 功能回归

逐项执行：

1. 正常首页启动。
2. 登录用户头像加载。
3. Guest 头像显示。
4. 三项统计显示。
5. 统计数据真实。
6. 最近鱼获加载。
7. 鱼获左右滑动。
8. 鱼获点击跳转。
9. 鱼获图片加载。
10. 拍照 Orb 点击。
11. 首页进入 KF01。
12. 原有转场正常。

每项必须有测试结果。

## 8.2 KF01 功能回归

逐项执行：

1. 页面正常打开。
2. CameraX Preview 正常。
3. 相机权限流程正常。
4. 相册正常打开。
5. 相册选择正常。
6. 拍照 Orb 正常点击。
7. ImageCapture 正常。
8. 闪光灯正常切换。
9. ZoomState 正常。
10. 1.0x 显示真实倍率。
11. 双指变焦正常。
12. 精细变焦正常。
13. 页面生命周期正常。
14. 返回流程正常。
15. PhotoSession 正常。
16. PHOTO_STABLE 正常。
17. 后续识鱼流程正常。

不得用静态图片模拟真实 CameraX Preview 作为生产验收。

## 8.3 现有自动化测试

先检查并运行当前 Main 中已经存在的：

```text
GeminiHomeDeviceMatrixTest
GeminiNormalHomeResponsiveTest
RecognitionCameraRuntimeTest
```

以及实际关联的：

- Compose UI Test。
- Robolectric。
- Camera Runtime Test。
- Navigation Test。
- 生产资源加载测试。
- Gradle Build。
- Lint。

如果已有测试不能覆盖视觉回归，增加页面专属测试。

禁止通过删除测试、跳过测试或降低断言来获得 PASS。

## 8.4 功能基线对比

必须将修改前后测试结果对比。

要求：

- 既有 PASS 不得变成 FAIL。
- 原有功能不得消失。
- 不得新增未授权业务行为。
- 不得改变 API 调用。
- 不得改变模型加载。
- 不得改变相机运行时序。

出现功能回归时：

立即停止继续扩大视觉修改。

优先回滚引起回归的最小视觉变更，不允许用新业务代码绕过问题。

---

# 第九部分｜Phase 07：视觉量化验收

## 9.1 母版与生产截图对照

必须分别取得：

1. KF00 冻结母版。
2. KF00 生产 APK 截图。
3. KF01 冻结母版。
4. KF01 生产 APK 截图。

所有截图使用统一尺寸、统一 Density 和统一 FontScale。

输出：

```text
evidence/
    KF00/
        master.png
        production.png
        overlay.png
        diff.png
        geometry.json

    KF01/
        master.png
        production.png
        overlay.png
        diff.png
        geometry.json
```

如果实际项目已有 Evidence 目录规范，则沿用现有规范。

## 9.2 视觉验收门槛

以下为本轮执行目标，若冻结合同存在更严格门槛，执行更严格者。

| 验收项目 | 标准 |
|---|---|
| 背景身份 | SHA256 完全匹配 |
| 原始 Orb 资产 | SHA256 完全匹配 |
| 头像资产 | SHA256 完全匹配 |
| 标准画布几何 | 偏差≤2dp |
| 主卡几何 | 偏差≤2dp |
| Orb 几何 | 偏差≤2dp |
| KF01 取景框几何 | 偏差≤2dp |
| KF01 面板顶部角 | 90°直角 |
| 1.0x 控件位置 | 符合冻结母版 |
| 文字裁切 | 0 |
| 元素意外重叠 | 0 |
| 安全区侵占 | 0 |
| 生产业务组件缺失 | 0 |

动态区域必须独立处理：

- 用户头像。
- 用户鱼获原图。
- CameraX 实时画面。
- Orb 动效。
- 加载状态。

不得用动态区域的像素差异掩盖静态视觉问题。

## 9.3 视觉差异必须有结论

每一个未达标项目必须记录：

```text
component_id
reference_asset
production_component
reference_bounds
actual_bounds
difference
root_cause
proposed_fix
verification_result
```

不能只写：

- 基本一致。
- 效果不错。
- 视觉正常。
- 构建成功。

必须明确具体偏差及是否达标。

---

# 第十部分｜Phase 08：APK 与 GitHub 正式交付

## 10.1 构建

以仓库实际 Gradle 配置为准。

优先构建：

```text
Debug APK
Release APK
```

如果当前环境的 Release 签名或上传配置需要用户凭据，不得伪造签名或者修改签名体系。

至少确保 Debug APK 可独立安装和测试。

## 10.2 APK 交付信息

必须记录：

| 字段 | 内容 |
|---|---|
| Repository | Yujian_App_Aistudio |
| Branch | main |
| Commit SHA | 完整 SHA |
| CI Run | Run ID |
| APK | 实际下载地址 |
| APK Size | 字节数 |
| SHA256 | 完整 SHA256 |
| Build Variant | Debug / Release |
| Build Result | PASS / FAIL |

不得使用旧 Run 的 APK 冒充本轮结果。

## 10.3 GitHub 提交

按顺序提交：

1. KF00 视觉优化。
2. KF00 视觉验收证据。
3. KF01 视觉优化。
4. KF01 视觉验收证据。
5. 最终 Goal 报告。

要求：

- 仅修改本任务必要文件。
- 不覆盖 KF00 冻结合同。
- 不覆盖 KF01 冻结合同。
- 不修改模型资产。
- 不修改数据库及后端。
- 不上传个人凭据。
- 不上传签名文件。
- 不上传 local.properties。
- 不删除历史证据。

遵守 Main 分支保护。

如果禁止直接推送，使用任务分支及 PR。

不允许强制推送。

---

# 第十一部分｜控制面与任务治理

## 11.1 执行顺序

严格：

```text
KF00 Admission
    ↓
KF00 Visual Alignment
    ↓
KF00 Production QA
    ↓
KF00 PASS
    ↓
KF01 Admission
    ↓
KF01 Visual Alignment
    ↓
KF01 Production QA
    ↓
KF01 PASS
    ↓
Goal Final Closure
```

KF00 未通过前，不得把 KF01 注册为 ACTIVE。

KF01 资产不完整时，不得伪造资产通过状态。

## 11.2 WORK_EXECUTION_STATE.json

执行前检查：

- `source_sha`。
- `current_work.exact_head`。
- 当前 ACTIVE 任务。
- 既有历史状态。
- 既有阻塞项。
- 既有 Admission 结果。

仅修改本任务所需字段。

保留所有历史记录。

不得：

- 清空 V1.3/V1.4。
- 删除 B010/B011。
- 删除既有项目阻塞项。
- 将历史 PARTIAL 改成 PASS。
- 通过创建虚假合同绕过 Admission。

本轮不进行全仓库控制面重构。

## 11.3 任务完成状态

分别记录：

```text
KF00_PRODUCTION_VISUAL_ALIGNMENT_PASS
KF01_PRODUCTION_VISUAL_ALIGNMENT_PASS
```

整体：

```text
KF00_KF01_VISUAL_GOAL_PASS
```

如果只有 KF00 完成：

```text
KF00_KF01_VISUAL_GOAL_PARTIAL
```

如果 KF01 资产缺失：

```text
KF01_ASSET_PIPELINE_PARTIAL_SOURCE_GAP
```

如果关键母版或代码来源不可信：

```text
KF00_KF01_VISUAL_ADMISSION_BLOCKED
```

不得把：

- APK 构建 PASS
- 单元测试 PASS
- CI PASS

等同于：

- 视觉 PASS
- 真机 PASS
- Goal PASS

---

# 第十二部分｜最终交付清单

必须提供完整交付报告。

## A. 执行基线

- 最新 Main SHA。
- 修改前工作区状态。
- 冻结合同版本。
- 原始资产 SHA。
- 生产页面入口。
- 原始测试结果。

## B. KF00 完成报告

- 具体修改文件。
- 背景接线情况。
- Logo 及头像。
- 统计区。
- 鱼获卡片。
- 拍照 Orb。
- 响应式几何。
- 八种尺寸预览。
- 视觉对比图。
- 功能回归结果。

## C. KF01 完成报告

- V2.3 母版核验。
- 独立视觉资产完整性。
- 背景接线。
- CameraX 预览区域。
- 取景框。
- 1.0x。
- 直角玻璃面板。
- 相册、Orb、闪光灯。
- 响应式几何。
- 八种尺寸预览。
- 视觉对比图。
- 功能回归结果。

## D. 生产构建报告

- Gradle Build。
- Lint。
- 自动化测试。
- APK 下载地址。
- APK 大小。
- APK SHA256。
- CI Run。
- Main SHA。

## E. 未完成项

必须列出：

- 尚未完成的内容。
- 未通过的测试。
- 资产缺失。
- 设备环境阻塞。
- 尚未进行的真机验收。
- 需要用户操作的事项。

不能隐藏失败项。

不能把待真机验收标记为已验收。

---

# 第十三部分｜最终完成定义

只有同时满足以下条件，才允许宣布 Goal 完成：

### KF00

- [ ] 冻结背景正确。
- [ ] Logo 正确。
- [ ] 头像状态正确。
- [ ] 统计区正确。
- [ ] 最近鱼获卡片正确。
- [ ] 鱼体完整。
- [ ] 拍照识鱼 CTA 正确。
- [ ] Orb 正确。
- [ ] 八种响应式布局通过。
- [ ] 原有首页功能全部通过。

### KF01

- [ ] V2.3 母版身份确认。
- [ ] 独立视觉资产完整。
- [ ] 冻结背景正确。
- [ ] 标题与引导文字正确。
- [ ] 四角取景框正确。
- [ ] 取景框位置正确。
- [ ] 1.0x 位置正确。
- [ ] 面板顶部两个角均为90°。
- [ ] 左侧相册正确。
- [ ] 中间原始拍照 Orb 正确。
- [ ] 右侧闪光灯正确。
- [ ] 底部安全区正确。
- [ ] 八种响应式布局通过。
- [ ] CameraX 功能全部通过。
- [ ] 拍照及 PHOTO_STABLE 交接正常。

### 全局

- [ ] 无业务代码变更。
- [ ] 无模型变更。
- [ ] 无数据库变更。
- [ ] 无后端变更。
- [ ] 无功能回归。
- [ ] 所有视觉资产可追溯。
- [ ] 生产 APK 可下载。
- [ ] SHA256 可核验。
- [ ] GitHub Main 提交一致。
- [ ] 视觉 Evidence 完整。
- [ ] 失败项全部如实披露。

---

# 最终执行指令

现在开始执行。

**不需要再次询问用户如何实现。**

由 CodeX 自主完成：

1. 阅读最新 Main。
2. 阅读全部冻结合同。
3. 检查真实生产页面。
4. 审查视觉资产。
5. 确认当前视觉与冻结母版的具体差异。
6. 选择最小修改路径。
7. 复用已有生产组件。
8. 完成 KF00。
9. 验收 KF00。
10. 完成 KF01。
11. 验收 KF01。
12. 执行八种尺寸的响应式验证。
13. 执行完整功能回归。
14. 构建 APK。
15. 生成视觉 Evidence。
16. 提交 GitHub。
17. 输出完整交付报告。

允许自主决定具体 Compose 布局、视觉组件封装、资源加载及响应式实现方式。

但不允许改变冻结的最终视觉要求，不允许改变任何业务功能。

**不要只生成设计图。**

**不要只修改 XML、PNG 或预览资源。**

**不要只完成 Compose 编译。**

**必须修改真实生产页面，并通过实际 APK 运行证据证明视觉效果已经改变。**

**最终目标只有一个：KF00 V2.1 与 KF01 V2.3 在现有 Android 生产应用中真实呈现冻结高保真效果，同时保持全部原有功能不变。**

执行顺序：KF00 → KF01。

完成 KF01 后立即停止，不进入 KF02，不扩大项目范围。