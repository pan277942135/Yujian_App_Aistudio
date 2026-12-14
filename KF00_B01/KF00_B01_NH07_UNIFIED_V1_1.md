# B-01 · NH07 四状态头像统一 × 设计合同 V1.1 · 实施记录

Task: `KF00_B_01_NH07_UNIFIED_FIVE_STATE_VISUAL_CONTRACT_V1_1`
状态: `B01_IMPLEMENTATION_PARTIAL_ACCEPTANCE_PENDING`（代码+本地测试+APK 完成；Main 落地待窗口）

## 1. 用户冻结决策

GUEST / DEFAULT / LOADING / FAILURE 统一 NH07 视觉；REAL 用真实头像。
统一的是**视觉资源**，不是身份状态、无障碍语义、点击行为。

## 2. 代码改动清单

| 文件 | 改动 |
| --- | --- |
| `app/src/main/java/com/yujian/ai/ui/home/NormalHomeAvatarContract.kt` | 新增 `NormalHomeAvatarVisual`（NH07 / NH07_WITH_LOADING_HINT / REMOTE_PROFILE）、`normalHomeAvatarVisual()`、`normalHomeAvatarUsesNh07()`、`normalHomeAvatarAction()`、`normalHomeAvatarContentDescription()`、`normalHomeAvatarStateDescription()`、`NormalHomeAvatarFallbackResourceName`、`NormalHomeAvatarFallbackSha256`；四态枚举保持不变 |
| `app/src/main/java/com/yujian/ai/ui/home/GeminiNormalHomeContent.kt` | `GeminiAvatarButton` 四种非真实状态统一渲染 `R.drawable.nh07_default_avatar_3x_192`；删除 `guestAvatar` 参数（Gemini 链 4 处：调用、TopSection 签名、透传、AvatarButton 签名）；删除 `Icons.Default.Person` 回退与相关 import；语义（contentDescription / stateDescription / 点击）改由合同函数派生；LOADING 提示由白色徽章点改为低对比 `GeminiHomeVisualNavy 30%` 5dp 圆点（无红点、无第二道白描边） |
| `app/src/main/java/com/yujian/ai/ui/home/NormalHomeRuntimeAssets.kt` | `GeminiNormalHomeRuntimeAssets` 删除 `guestAvatar` 字段与其解码；**空首页 `NormalHomeRuntimeAssets` 及其 Guest 位图完全保留** |
| `app/src/test/java/com/yujian/ai/ui/home/NormalHomeAvatarContractTest.kt` | 3 组共 12 个用例：状态机 4 / 视觉映射 4 / 交互与语义 4 |
| `app/src/androidTest/.../GeminiNormalHomeResponsiveTest.kt` | 旧合同断言反转：guest 现在必须显示 NH07（1 个节点）、`gemini-home-avatar-guest` 节点必须为 0；新增 guest 的 contentDescription/stateDescription 断言；报告字段升级为 V1.1 |

## 3. 设计合同与资产

- `design/pages/home/normal_home/07_avatar_states/README.md` → **V1.1**（显式作废四条历史规则，保留为历史说明）
- 新增 `design/pages/home/normal_home/07_avatar_states/assets/avatar_asset_manifest_v1_1.json`
  - `id=normal_home_avatar_fallback_nh07_v1_1`，`scope=NORMAL_HOME_ALL_NON_REAL_AVATAR_STATES`
  - SHA256 `6027675557f1f577317ac3aa431ebd96d02f8628df141171b417c3432c23e021`
  - 五态矩阵 + runtime_binding + legacy 资产角色声明
- **V1 Manifest 原文件未改字节**；`nh07_*` 四个 PNG 未重新生成、未改字节（脚本内复算 SHA 全部一致）
- 注册表指针更新：`experience_registry_v1.json`(2 处)、`assets/asset_manifest.json`、`navigation.json`、`Page_Resource_Binding_V1.json`(新增 nh07_v1_1 条目并保留 v1)、`normal_home/README.md`、`design/manager/README.md`
- `guest_avatar.png` 保留（SHA `8a6219ee…`），角色改为 `HISTORICAL_NOT_NORMAL_HOME_SIGNED_SURFACE_RUNTIME`

## 4. 本地验证结果

| 项 | 结果 |
| --- | --- |
| `:app:testDebugUnitTest` | **PASS** — 138 tests / 25 suites / 0 failures / 0 skipped；`NormalHomeAvatarContractTest` 12/12 PASS |
| `:app:assembleDebug` | **PASS** — 203MB `app-debug.apk` |
| `:app:assembleDebugAndroidTest` | **PASS** — 5.1MB |
| `:app:lintDebug` | **PASS** — 0 error / 56 warning（与基线同数量级） |
| `scripts/verify_nh01_gemini_native_source.py` | 4 FAIL，**与 main 基线逐条同集合**；其中 `gemini_runtime_bundle_excludes_guest_and_nh07_images` 由本轮修复转为 PASS |
| `scripts/design/verify_normal_home_contract_v1.py` | PASS 60 / 0 |
| `scripts/validate_control_plane_registry.py` / `feature_matrix` / `unified_contract` | PASS |
| `scripts/verify_normal_home_runtime_v1.py` | PASS |
| `scripts/verify_normal_home_visual_evidence.py` | INVALID（`list index out of range`），main 基线同错 → `PRE_EXISTING_BASELINE_FAILURE` |

## 5. 阻塞项

1. **Main 并发写入**：本会话期间 main 从 `ffdc2a2`(13:43) 前进到 `bf3c4ac`(15:04) → `00b82df`(15:05)，P0 V1.4 处于 RUNNING。按用户规则**不硬推 Main**。
2. **分支门禁**：`control-plane-admission` 拒绝非 main 分支（`MAINLINE_ONLY=FAIL`），故本提交不能靠分支 PR 通过门禁。
3. **真机验收**：未在 HUAWEI CMS-AL20 安装验证；`NOT_RUN`。
4. **Compose UI 运行时断言**：androidTest 只完成编译，未在设备/模拟器执行（无 KVM）。

## 6. 未改（守住边界）

Detector / Classifier / SlimSAM / 推理调度 / Mask / FishPath / 识鱼状态机 / 鱼获保存同步 / RemoteCatch / 数据库 / API / 登录业务 / CameraX / KF01 / KF02+ / Tab3 Water World / 空首页冻结视觉 / 共享 Profile Avatar / NH01 整页。
