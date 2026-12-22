# 渔见 AI Android App

> ## 新任务先读
>
> 渔见 V2.4 自测请从[鱼获全流程验收合同与台账命令](docs/design/Yujian_V24_Demo_R1_R16_Acceptance_Contract.md)开始，按仓库准入流程执行。
>
> 先读取本仓库 [`PROJECT_GUIDE.md`](PROJECT_GUIDE.md)，再读取项目级主指导文档：
> https://github.com/pan277942135/Yujian/blob/main/docs/PROJECT_GUIDE.md
>
> 本 README 下方包含早期阶段记录，其中“尚未接入真实 TFLite”等描述已经属于历史状态。**当前事实以 `PROJECT_GUIDE.md`、最新 `main` 代码和 CI 为准。**

渔见 AI / YuJian 的 MVP 用户端 Android 工程。当前已经把 P01–P08 串成一条可交互的 Jetpack Compose 主流程。

## 已实现页面

- P01 首页
  - 品牌区：渔见 AI / 收藏每一次渔获
  - 拍照识鱼主入口
  - 我的探索
  - 最近鱼获
- P02 拍照识鱼
  - 调用系统相机拍照
  - 从系统相册选择图片
  - 识别前照片预览
- P03 识别中
  - 识别轮廓
  - 分析鱼鳍与嘴型
  - 比对颜色和花纹
  - 2–3 秒状态反馈
- P04 识别结果
  - Top1 结果展示
  - 用户语言表达识别把握
  - 鱼种简介
  - 手动纠正鱼种
  - 保存为鱼获
- P05 图鉴首页
- P06 鱼种详情
- P07 我的鱼获详情
- P08 分享模板中心
  - 单条
  - 今日
  - 本周
  - 本月
  - 本年
  - 累计

## 已串通主流程

```text
P01 首页
  ↓
P02 拍照 / 相册
  ↓
P03 识别中
  ↓
P04 识别结果 / 人工纠正
  ↓
保存鱼获
  ↓
P07 鱼获详情
  ↓
P08 分享模板

P01 / Bottom Navigation
  └── P05 图鉴 → P06 鱼种详情 → P07
```

## 当前真实交互

- 系统相机：`ActivityResultContracts.TakePicturePreview`
- 系统相册：`ActivityResultContracts.GetContent`
- 相机/相册图片进入 Compose 状态并真实显示
- Bottom Navigation 可真实切换首页 / 识鱼 / 图鉴 / 鱼获 / 我的
- P04 可人工纠正鱼种，保存后 P07 使用当前保存结果
- P08 调用 Android 系统 Sharesheet

## 视觉基线

- 暖米白：`#F7F6F2`
- 水感青绿：`#2E8B83`
- 深墨：`#16313A`
- 柔水色：`#DCEFEB`
- 大圆角：22 / 24 / 28dp
- 轻阴影、贴纸式鱼插画、收藏手账气质

## KF00 V2.1 设计资产合同

- KF00 设计母版、可编辑 SVG、布局规则和响应式预览位于 design/high-fidelity/kf00-home-v2.1/。
- 登录用户默认头像唯一来源为 NH07；REAL 使用账户头像，Guest 使用独立资源。设计合同不代表 Android 生产头像绑定已切换。
- 主鱼获照片和相邻卡片照片由用户上传，生产数据读取 FishRecord.photoUri；公开静态预览没有授权照片时使用明确占位。
- Orb 和相机图标复用现有 HomeCameraButton / AIOrbCore；截图派生 Orb 仅供参考。
- 运行 python design/high-fidelity/kf00-home-v2.1/tools/verify_assets.py 可检查冻结输入、NH07、生成模板、八种响应式预览及 KF00 完整 SHA256SUMS。


## KF01–KF03 识鱼高保真合同

- 识鱼页面族的产品视觉与动态合同统一维护在 `design/high-fidelity/recognition-flow/`。
- KF01 V2.3、KF02 V2.2 与 T01–T05 V1.0 已冻结；KF03 `ORB_RUNNING` V1.0 已定义但尚待单独冻结。
- 用户在 KF01 拍照成功或相册选图成功后，均由当前拍照按钮连续形变为 AI Orb；取消/失败不切换。
- KF03 复用 KF02/T05，不单独生图；只运行 Core 与 Resident，任务能量从 KF04 才开始。
- AI Orb 复用既有 `AIOrbCore` Renderer；旧 `ORB_WAKE` 技术标识需要审计映射，不代表新的产品苏醒阶段。
- 设计合同、静态预览、Android 生产接线、CI、模拟器和华为真机验收是不同状态，不得互相替代。

入口：[Recognition High-Fidelity Flow](design/high-fidelity/recognition-flow/README.md)。

## Android 基线

- Namespace: `com.yujian.ai`
- Preview Application ID: `com.yujian.ai.uiv2`
- Min SDK: 23
- Target / Compile SDK: 35
- UI: Jetpack Compose + Material 3
- Navigation: Navigation Compose

## 本地构建与运行

环境要求：

- JDK 17 及以上（本仓库已在 JDK 21 上验证）
- Android SDK：Platform 35、Build-Tools 35.x、Platform-Tools
- Gradle：使用仓库内 Gradle Wrapper（9.3.1），无需单独安装

配置 SDK 路径（二选一）：

```bash
export ANDROID_HOME=$HOME/Android/Sdk      # macOS / Linux
export ANDROID_SDK_ROOT=$ANDROID_HOME
```

或在仓库根目录创建 `local.properties`（已在 `.gitignore` 中忽略）：

```properties
sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk
```

常用命令：

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew test                      # 各模块 JVM 单元测试
./gradlew :app:lintDebug            # Android Lint
```

Windows 使用 `gradlew.bat`。单元测试中 logcat 证据相关用例会调用 POSIX `sh`，
在 Windows 上需要把 Git for Windows 的 `usr/bin` 加入 `PATH` 才能通过。

环境变量模板见 `.env.example`。复制为 `.env` 后填写后端地址与采集 Key；
`YUJIAN_*` 只通过 `secrets` 插件注入 `BuildConfig`，`.env` 不入库。

Debug 构建使用 Android SDK 默认 debug 签名（`~/.android/debug.keystore`，首次构建自动生成）。
AI Studio 导出的源码包中不包含根目录 `debug.keystore`，因此改为默认 debug 签名以保证干净克隆可直接构建。

## 当前边界（历史记录）

> 以下内容是早期阶段记录，已经不是当前状态。请以根目录 `PROJECT_GUIDE.md`、项目级主指导文档、最新代码和 CI 为准。

P03 早期曾是完整的识别体验状态流，但当时还没有在本仓库接入生产 `fish_classifier.tflite`；P04 使用过 MVP 示例 Top1（草鱼 / 92%）作为识别输出，并支持用户纠正。后续阶段已经继续推进真实模型接入与 Runtime Parity 诊断。
