# MAIN_UNIFIED_V2 构建收口（BUILD CLOSURE）

- 日期：2026-12-17
- 基线：`4551f5e`（Main)
- 收口分支：`codex/main-unified-v2-build-closure`
- 范围：只动构建配置、CI、打包/校验脚本与模型打包路径；不改业务 Kotlin、不改首页/识鱼视觉架构

## 1. 结论先行

| 项 | 收口前 | 收口后 |
| --- | --- | --- |
| APK ABI | `arm64-v8a` + `armeabi-v7a` + `x86` + `x86_64` | 验收包只有 `arm64-v8a`；通用包（推送/运行时）仍是四 ABI |
| APK 体积（下载） | 297,981,458 B | 194,440,694 B（−103,540,764 B，−34.75%） |
| 训练资产 | `.pth`×1、`.pt`×2 随包 | 0 个；移入 `model_archive/` |
| 重复模型副本 | ONNX/TFLite 各多一份镜像 | 0 个；只留生产路径 |
| 内容门禁 | 只断言"含 arm64" | ABI 精确匹配 + 禁用资产 + 11 项资产 SHA256 + 未压缩约束 + 唯一签名 + 包名/版本 + source SHA，任一失败即 FAIL |
| 单测任务 | 9 次 Gradle 调用（每次 `--no-daemon --info --profile`） | 1 次 Gradle 调用，复用 daemon |

## 2. CI 单测效率治理

- `scripts/ci/run_android_module_unit_tests.sh` 改为单次 Gradle invocation，9 个模块任务一次提交，`--continue` 保证一个模块失败不遮蔽其它模块。
- 去掉了 `--no-daemon`（同一 Job 内复用 daemon）、`--info`（日志量），`--profile` 只在专项诊断时开启。
- 每模块结果从 Gradle 已产出的 JUnit XML 统计（tests/failures/errors/skipped），无测试源的模块按 `NO-SOURCE` 记为 `PASS_NO_SOURCE`；任务未执行/编译中断记为 `FAIL_NO_RESULT` 并失败退出，不允许"缺结果=通过"。
- `--max-workers` 由 `UNIT_TEST_MAX_WORKERS` 控制（CI 设 2）。
- 测试合同未变：本地 967 用例、0 失败、0 跳过（app 339 / recognition-ui 304 / recognition-runtime 152 / application-core 83 / waterlight-renderer 53 / recognition-result-ui 22 / recognition-domain 10 / magictouch-runtime 4；recognition-result-components 无测试源）。

### 基准耗时（run 50062358775，push @4551f5e）

| 步骤 | 耗时 |
| --- | --- |
| Unit tests（旧，9 次调用） | 5m32s |
| Assemble debug APK | 1m02s |
| Compile androidTest APK | 1m15s |
| Android lint | 2m23s |
| Compile Release Kotlin | 2m29s |
| build job 合计 | ≈15m40s |

### 收口后实测（PR #7，run 50076876707 @5e3e6ad）

| 步骤 | 耗时 |
| --- | --- |
| Acceptance APK contract gate self-tests | <1s（13 例） |
| Unit tests（新，1 次调用） | **3m45s**（较 5m32s 减少 1m47s，−32%） |
| Assemble debug APK | 47s |
| Compile androidTest APK | 52s |
| `build` 作业 | success |

> 事实更正：本轮实测该运行在约 16 分钟内正常跑完 build 作业（unit tests 步骤仅 5m32s）。此前把"步骤长时间无输出"判为 hang 并反复 force-cancel，是误判——被取消的运行本来会成功。真正的失败只有 `Package exact-head V2.1 Evidence ZIP`（缺少 runtime gate 结果，因未跑模拟器）。

## 3. ARM64 验收构建

- `app/build.gradle.kts` 新增 `yujianAcceptanceAbi` / `YUJIAN_ACCEPTANCE_ABI` 开关：非空时在 `defaultConfig.ndk.abiFilters` 裁剪 ABI，构建阶段生效，不做签名后改包。
- 仅 `build_only` 派发（交付路径）带 `-PyujianAcceptanceAbi=arm64-v8a`；推送/模拟器运行时仍是通用四 ABI 包，保证 x86_64 运行时作业可用。
- 保留 Package Name `com.yujian.ai.uiv2`、versionCode 6、versionName 不变。

## 4. 冗余训练资产清理

从 `app/src/main/assets/` 移出（`git mv`，保留在仓库 `model_archive/`）：

- `models_DET_FISH_v0.3_best_ckpt.pth`（训练 checkpoint）
- `models_MODEL_CROP_M1_v0.2_model_state_dict.pt`（训练 state dict）
- `models_MODEL_CROP_M1_v0.2_model_torchscript.pt`（TorchScript 导出）
- `models_MODEL_CROP_M1_v0.2_confusion_matrix.csv`（离线评估）
- `models_DET_FISH_v0.3_fish_detector_yolox_nano_v0_1.onnx`（与 `assets/fish_detector_yolox_nano_v0_1.onnx` 字节一致）
- `models_MODEL_CROP_M1_v0.2_export_MODEL_CROP_M1_v0.2.tflite`（与 `assets/fish_classifier.tflite` 字节一致）

生产加载路径未动：`fish_detector_yolox_nano_v0_1.onnx`（`FishDetectorEngine.MODEL_FILE`）、`fish_classifier.tflite`（`FishRecognitionEngine.MODEL_FILE`）、`class_map.json`、`models/magic_touch_v2_int8.task`（`MagicTouchModelSpec.MODEL_ASSET_PATH`）。全仓无代码引用被移走的 6 个文件。

## 5. APK 内容硬门禁

`scripts/ci/acceptance_apk_contract.json` + `scripts/ci/package_v21_build_only_apk.py`：

1. 打包 ABI 必须**恰好**等于 `["arm64-v8a"]`，且存在 arm64 原生库；
2. 禁止 `.pth/.pt/.ckpt/.safetensors/.pkl/.h5/.npy/.npz`，禁止 `assets/models_` 前缀与 `best_ckpt|state_dict|torchscript|confusion_matrix` 命名；
3. 11 项必需资产逐项 SHA256 校验（detector / classifier / class_map / tensor_contract / magic_touch task+manifest / aqua_glass shader / orb manifest ×2 / 两套字体）；
4. `.task` 必须 `ZIP_STORED`（AssetManager mmap 前提）；
5. 模型二进制不得重复打包、不得出现契约外的模型文件；
6. `apksigner` 必须恰好 1 个签名证书；applicationId 必须是 `com.yujian.ai.uiv2`；
7. `--source-sha` 必须等于 `git rev-parse HEAD`。

任一不满足 → 打印 `ACCEPTANCE_APK_CONTRACT_VIOLATION` 并以 1 退出，不产出交付目录。

正反例测试 `scripts/ci/tests/test_acceptance_apk_contract.py`（13 例，全通过）：合规包通过；四 ABI、缺 arm64、含 `.pth`、含 torchscript、`models_` 镜像、缺模型、模型被篡改、`.task` 被压缩、多出模型、无签名/双签名、包名错、source SHA 不符全部被拒。

真实产物验证：旧通用包（297,981,458 B）触发 ABI + 训练资产 + 镜像资产共 15 条违规并以 1 退出；新 arm64 包 `ACCEPTANCE_APK_CONTRACT=PASS`。

## 6. 本地门禁结果

| 门禁 | 结果 |
| --- | --- |
| 全模块单测 | 967 / 0 失败 / 0 跳过（单次 Gradle 调用） |
| Lint | 0 errors / 68 warnings（与 Main 一致） |
| `assembleDebug`（arm64） | SUCCESS，194,440,694 B |
| `assembleDebugAndroidTest` | SUCCESS |
| `compileReleaseKotlin` | SUCCESS |
| Orb 所有权 | `V21_PRODUCTION_OWNERSHIP=PASS tab3-four-fish stages=13 shared-gl=neutral capture-cta=frozen` |
| Orb APK 合同 | `V21_PRODUCTION_ORB_APK_PASS` |
| 启动图标 / 抓拍栅格 / MagicTouch 模型 / 分类器张量绑定 | PASS |
| 验收内容门禁 | `ACCEPTANCE_APK_CONTRACT=PASS` |

两项本地无法复现（与本轮改动无关，未改动线程已复现同一报错，CI 环境下通过）：`verify_packaged_android_apk.py` 依赖 CI 侧 release 身份文件；`export_apk_model_trace.py` 依赖同一身份。

## 7. 未执行 / 边界

- 模拟器、`connectedAndroidTest`、API36、华为真机：NOT_EXECUTED。
- `installed_footprint`：NOT_EXECUTED（需真机安装实测）。
- 通用（四 ABI）包仍用于运行时作业，不能当验收件；验收件只能来自 `build_only` 派发产出的 ARM64 包。
