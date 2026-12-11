# R2.5 SlimSAM Mask 粗轮廓业务接线与设备验收状态

**Work:** `YUJIAN_AISTUDIO_P0_R2_4_AUTONOMOUS_PRODUCTION_CLOSURE_V2_0`（原 Work 内继续执行；未创建新 Work/Goal）  
**Repository / branch:** `pan277942135/Yujian_App_Aistudio` / `main`  
**产品源码提交:** `bc500518e29a1ebdb4d9ea1657c7c1b7b4c8faa0`  
**Starting Main:** `26bdaab0ec752ca6753b942cf771fe8779c8c3d0`
**Evidence path:** This R2.5 continuation is part of the existing R2.4 Work, so its report is nested under that Work’s report root.

## 结论分栏

- **业务轮廓接线：** 产品代码已接上并通过主机回归、Lint、APK 打包和 AndroidTest 编译。当前云环境没有 Android 设备、`/dev/kvm` 或 USB 设备节点；App 入口的实机识鱼、轮廓首显、Result 编辑保存读回及生产 ZIP 导出尚未执行，状态为 **`DEVICE_QA_PENDING`**。不记录为设备业务跑通。
- **轻量模型提速：** **`NOT_IMPLEMENTED_NOT_VALIDATED`**。本轮只消费原 SlimSAM 本次识别产生的真实 Mask；没有使用 Fishial 权重，也没有训练新模型。现有模型权重/数据许可与 30 张留出照门仍是轻量模型提速的独立未决项；下方 APK 是 SlimSAM Mask 业务接线构建，不是轻量模型提速版。

## 实现内容

`RecognizingScreen` 在可信 SlimSAM Mask 发布后异步提取可选粗轮廓。提取仅以 Mask alpha 前景为输入：保留最大前景连通域，使用小半径十字开运算清除细小鳍条和窄毛刺，跟踪闭合边界并平滑/简化。Mask 前景触及照片边缘安全带时拒绝生成完整鱼轮廓，避免把明显截断的鱼体封成完整轮廓。未使用 BBox、椭圆、固定鱼形或合成 Mask 生成轮廓。

轮廓绑定同一 session、attempt、image、照片 SHA 与 Mask SHA，且 Attempt 仍须有效。Mask 缺失、失效、过期、身份变化、提取失败或触边时不画轮廓；提取放在 `Dispatchers.Default`，不等待粗轮廓再进入 Result。原有细轮廓、水光、识鱼及 Result 产品实现未改动。

Evidence journal 增加同一 Attempt 的 READY、SKIPPED、EXPIRED 和 Canvas draw-submitted 事件。draw-submitted 明确标记为“已提交绘制命令，不是显示器呈现回执”；物理可见性仍由设备截图与 UI 节点验收。

本轮修改文件：

- `recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognizingScreen.kt`
- `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/RecognitionCoarseFishContourExtractor.kt`
- `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/RecognitionCoarseFishPathBinding.kt`
- `recognition-ui/src/test/java/com/yujian/ai/ui/recognition/RecognitionCoarseFishContourExtractorTest.kt`
- `app/src/androidTest/java/com/yujian/ai/RecognitionResultHandoffProductionNavigationTest.kt`

Detector、Classifier、SlimSAM 权重/质量门、鱼种识别、Orb、水光、Result 表单产品实现及原高精 FishPath 未修改。

## 主机验证

工具链为 JDK 21、Gradle 9.3.1、Android SDK Platform 35、Build-Tools 35.0.0。

在 `SOURCE_SHA=bc500518e29a1ebdb4d9ea1657c7c1b7b4c8faa0` 下运行：

```text
./gradlew test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
BUILD SUCCESSFUL
```

JUnit XML 汇总为 **795 tests、0 failures、0 errors、0 skipped**；Lint **40 warnings、0 errors**；Debug APK 与 AndroidTest APK 打包成功。AndroidTest 仅编译，未在设备执行。

另外针对 Mask/Result 解耦执行了现有主机合同回归：

- `RecognitionCoarseFishContourExtractorTest.emptyAndInvalidMasksReturnNoPath`
- `RecognitionCoarseFishContourExtractorTest.aCoarsePathCannotOutliveItsMaskOrRecognitionAttempt`
- `RecognitionCoarseFishContourExtractorTest.maskConnectedToPhotoEdgeIsNotClosedAsACompleteFish`
- `RecognitionRevealDecisionGateTest.classifierFirstWithUntrustedMaskChoosesOrbOnly`
- `RecognitionRevealDecisionGateTest.mediumOrLowClassifierResultUsesNavigableStaticRouteWithoutAnimationPass`
- `Stage04ArrivalPathWithoutMaskTest.directResultModeHoldsAtOrbReturnAndSkipsGlyphRevealStages`
- `RecognitionDirectResultDeliveryContractTest.directFormOpensForTheAttachedValidAttemptWithoutLegacyHandoffOrPresentFence`

以上是主机逻辑回归，不是从真实 App 入口执行的 Mask 不可用设备测试。AndroidTest 中的物理路径现已增加：在 Result 前等待粗轮廓无障碍节点并保存截图；先编辑/保存并读回，再点击生产 Evidence 导出；打开 ZIP 验证同一 Attempt 的照片 SHA、Mask SHA、粗轮廓/绘制事件、SlimSAM timing 和保存回执。该设备测试尚未执行。

## APK 与保留件

Debug APK 以产品提交 `bc500518e29a1ebdb4d9ea1657c7c1b7b4c8faa0` 构建；`BuildConfig.SOURCE_REVISION` 已核对为该 SHA。

| Artifact | Size | SHA-256 | 状态 |
| --- | ---: | --- | --- |
| [R2.5 SlimSAM 业务 Debug APK](/workspace/aistudio-delivery/r2_5-slimSam-business-app-debug.apk) | 172,709,747 bytes | `462a0a066fb22b328f1ac789107a685e7152de44e0756b46c9f94171ede0ba1d` | 已构建；实机未验收；不是轻量模型提速版 |
| [AndroidTest APK](/workspace/aistudio-delivery/r2_5-androidTest-debug.apk) | 5,222,378 bytes | `4b9047fc35b7f8aae2db8d0882a80a2dd31853a227f7959f080e7657501048a4` | 已编译；未执行 |
| [保留的 R2.4 Debug APK](/workspace/aistudio-delivery/r2_4-preserved-app-debug.apk) | 172,476,782 bytes | `bf254a7fba84b5e7858a5ecbb76f7f645a093ac1b32b9f98bd49c0666582cc3a` | 字节与既有 R2.4 记录一致，未覆盖 |

R2.5 APK 签名证书 SHA-256：`dba629e10c963cb6791c79eb4dfbb5fb5ef103fcea99d4542fcb175d91d48df0`。

## 设备验收与下一步

当前 `adb devices -l` 为空，`/dev/kvm` 不存在，`/dev/bus/usb` 不存在。因此本轮没有安装/启动 App，没有真实鱼照推理，没有轮廓截图，没有设备 Mask-unavailable Result 测试，也没有按生产按钮生成或打开本次 Attempt 的 Evidence ZIP。既有 R2.4 APK 与原始 QA 记录保持不变。

下一项可执行 Work：在 HUAWEI CMS-AL20 / Android 16 上安装表中精确 Debug APK，按生产入口完成：选真实鱼照 → 识鱼 → 确认 Mask 与轮廓实际可见 → Result 编辑、保存及读回 → 生产导出并打开同一次 Attempt ZIP；随后执行 Mask 不可用路径并确认 Result 仍可用。回传原始 ZIP、轮廓截图和设备/API/APK 身份后再关闭 `DEVICE_QA_PENDING`。不要以主机测试、AndroidTest 编译、Gradle CI 或“draw submitted”替代物理呈现证据。

## Exact-head Admission、CI 与设备派发

- 在 Main 检查点 `f9346711b33baa26e5b798823116a1ca6c1ecfaa` 上，唯一 Admission 入口通过；GitHub control-plane run `48715113760` 与 Android CI run `48715113693` 均为 `success`。Android CI 的单测、AndroidTest APK 编译、Debug APK、Lint、Release Kotlin 编译和 exact-source APK pair 上传步骤通过。API36 KVM job 按基础设施条件跳过。
- 为争取自托管设备执行，workflow_dispatch runs `48715141208`、`48719203274`、`48721325631` 都完成了构建；三次 `recognition-result-handoff-api36-physical` job 均为 `skipped`，没有开始 Instrumentation，也没有 runner 设备身份、屏幕截图或 Evidence ZIP。CI 构建成功不计作 App 业务实跑。
- 当前 Cloud 容器 `adb devices -l` 为空，`/dev/kvm` 与 `/dev/bus/usb` 不存在。实际 App 入口、Mask 不可用入口和同一 Attempt Evidence ZIP 均保持 **`DEVICE_QA_PENDING`**。
