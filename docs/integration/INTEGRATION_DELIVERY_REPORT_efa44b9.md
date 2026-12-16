# 双主线集成交付说明 — YuJian_Integration_MagicTouch_V15_KF00_AquaGlass

Status at integration SHA `efa44b9`: **INTEGRATION_APK_READY_DEVICE_PENDING**

- Integration branch: `integration/magictouch-v15-kf00-aquaglass`
- Integration SHA: `efa44b9fa0b489b4a484ba0ed12557c03cad8708`
- Main baseline at report creation: `8917fab3d6c98b37fae8af2ee3aa611154b71fa7` (before the consolidation described below)
- MagicTouch V1.5 source SHA: `d63756513c28bebb02cf9ceedbc368c9bf0b8b4c` (branch `codex/magictouch-handoff`, incl. `9982354` V1.5 production closure + `d637565` waterworld staged-asset protection; CI run 49751995021 success)
- KF00 V2.2 R2 source SHA: `557aefec61c6e4278fd84639789a9ef4e3be4055` (branch `codex/kf00-aqua-glass-v22-clean-home`, incl. R2-01B setInputBuffer; Android CI run 49729028353 success)
- CI Run: https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49755294154 (on efa44b9; **build job SUCCESS**; android-runtime emulator matrix 7/9 failed → see attribution)
- APK: YuJian_Integration_MagicTouch_V15_KF00_AquaGlass.apk, 298,282,090 bytes
- APK SHA256: ff9a8d81a7f76d16a113e24f70f73a619bbb545caa83523012b833a72afa2358
- Package: com.yujian.ai.uiv2 | versionCode 6 | versionName 2.3.3-orb-wake-v1.1-20261103 | minSdk 24 | targetSdk 35
- ABI: arm64-v8a, armeabi-v7a, x86, x86_64
- Signature: debug keystore (Android Debug)

## 集成动作（自 b3e7737 起新增）
1. 来源基线仍是 main `8917fab`。
2. `77a38cf` merge KF00 `557aefe`（R2-01B：16 张 raw optical maps 改用 `RuntimeShader.setInputBuffer` via `AquaGlassRawBinding.bindRaw`，显式失败策略）。
3. `80caa1e` merge MagicTouch `9982354`（V1.5 production closure，41 文件；`YujianApplication.kt` 中 `WaterWorldProductionPreloader.startPreload(this)` 改为 onCreate 直接启动，由 ProcessPreloadSlot 进程级单飞保证）。
4. `8fc69f1` 适配 `IntegrationDualTrackContractTest` 的初始化顺序断言：`magicTouchRuntimeManager.startPreload()` → recognition `startPrewarm` 仍有序；WaterWorld CPU preload 改为 onCreate 中 staging、独立于模型就绪。
5. `efa44b9` merge MagicTouch `d637565`（waterworld staged assets 移出 cacheDir 到 filesDir 版本化目录 + renderer create failure containment）。

## 验证（集成 SHA efa44b9）
- CI run 49755294154 **build job success**：9 个模块单测（含 magictouch-runtime、app）、`:app:lintDebug`、Assemble debug APK、APK identity/manifest/native libs/signature 校验、Export model trace、model release contract 全部通过。
- 本地：waterlight-renderer 单测通过；此前 945 条全模块单测 0 失败（试合并树）。
- APK 内资产：kf00 46、glyph 9。
- apk_model_trace.json：build_sha=efa44b9…、apk_sha256=ff9a8d81…、`slim_sam.removed_from_production: true`。
- SHA256SUMS 全部 OK。

## android-runtime 门禁失败归因（非本次集成引入）
MagicTouch `9982354` 的 `android.yml` 新启用了 API28 模拟器矩阵。在该 SHA 上首次运行（GitHub-hosted）：
- 通过：gemini-home-v2、runtime-parity（均非必需）
- 失败 7 个必需 gate：normal-home-v1 / data-sanitization / fish-guide-v1 / login-v2 / camera-runtime-v1 / recognition-frozen / empty-home-v2
- 根因：均为 **KF00 分支既有 androidTest 债务**——KF00 把 `HomeScreen` 换成 `AquaGlassHomeContent`，但旧 androidTest 仍断言旧 UI（`gemini-home-content` testTag、文案「最近鱼获」、旧滚动结构、CameraX 模拟相机超时、缺失 `detector/golden_cases.json` 资产等）。KF00 自己的 CI（49729028353）中 android-runtime 为 **skipped**，main 的 Android CI build 自 49340041227 起失败同样从未跑过该矩阵，因此这些失败在本次合并前即已存在。

## 后续 Main 收敛说明
- 本报告是在 integration 分支提交 `001d9fa` 添加，前文的状态、基线和 CI 结果均对应报告编写时的集成 SHA `efa44b9`。
- `efa44b9` 的应用源码已包含在 Main 收敛提交 `8cf923d3fc85592973a6fbc2298a7c17a855cdcd`。该 Main 提交的 Android CI run `49770944024` 完成成功，包括全模块单测、运行时契约测试、APK 打包校验、lint、Release Kotlin 编译及 Full-Surface APK 与来源清单上传。
- API 36/KVM 预检未运行（环境没有 KVM）；Huawei CMS-AL20 / Android 16 真机验收仍待完成。交付状态中的设备待验要求继续适用。
- 此历史报告随后以文档更新合入 Main；该文档更新不改变 `8cf923d` 的应用代码或依赖内容。

## 未完成 / 设备待验
- `DEVICE_QA_PENDING`：HUAWEI CMS-AL20 / Android 16 真机验收（由用户完成）—— 冷启动首页 → 识鱼 → Result → 返回首页 → 第二次识别 → Result 交叉流程；GPU AGSL 真实编译/帧、B0–B3 视觉校准、SubcomposeLayout 探针设备运行、真机性能指标；真机 Evidence ZIP。
- 本文记录的历史 APK 是 CI 构建的 debug 签名包，未经真机安装验证；Main 的当前 Full-Surface artifact 是由上述 Main CI 单独构建并上传的。
