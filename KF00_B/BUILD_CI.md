# KF00 V2.1 专项 B｜构建与 CI 记录

| 项 | 值 |
| --- | --- |
| Goal | `YUJIAN_KF00_V2_1_PRODUCTION_VISUAL_QUALITY_B_V1` |
| 分支 | `codex/kf00-v2.1-visual-quality-b-v1` |
| 分支基点 | `bb5643d`（最新 main） |
| 源码完整 SHA | `65ba4790449ae5f55425f89198ac9c492d1e71e2` |
| PR | #2 |
| CI Run ID | `49218876594`（Android CI / `pull_request` / **success**） |
| CI 产物名 | `YuJian-debug-65ba4790449ae5f55425f89198ac9c492d1e71e2-MODEL_CROP_M1_v0.2` |
| APK 文件名 | `YuJian-debug.apk` |
| APK 大小 | 212,246,762 bytes（202.4 MiB） |
| APK SHA256 | `88265ecd258eca0dcaf6529674782e018c8ba98d97eadbf731241accfeb3375b` |
| package | `com.yujian.ai.uiv2` / versionCode 6 / `2.3.3-orb-wake-v1.1-20261103` |
| minSdk / target | 24 / 35 |
| 签名 | Android SDK 默认 debug keystore（CI 内 `Provision CI-only debug signing keystore` 步骤生成） |
| 构建方式 | GitHub Actions `ubuntu-latest`，JDK 21 + Gradle 9.3.1，`Assemble debug APK` 步骤 |
| 本地同源验证 | 云主机 `./gradlew test` + `:app:assembleDebug` 均 BUILD SUCCESSFUL |
| 安装验证 | **NOT_RUN**（本机无 KVM / 无真机；需用户在 HUAWEI CMS-AL20 上安装） |

## 本地侧门槛结果

- `./gradlew --version` → Gradle 9.3.1 / Kotlin 2.2.21 / JVM 21.0.13.1
- `./gradlew test` → BUILD SUCCESSFUL（含更新后的相机光学断言）
- `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL
- `python scripts/validate_control_plane_admission.py` → `CONTROL_PLANE_ADMISSION=PASS`（mainline 语境）
- 分支治理：CI `control-plane-admission` 在 PR 上 **FAIL**，原因 `MAINLINE_ONLY=FAIL product implementation Work must run on main` / `mode=READ_ONLY_BRANCH_REJECTED`
  → 状态标记 `KF00_B_BRANCH_ADMISSION_BLOCKED`（按 §3.2，需治理层显式授权非 main 分支才能合入）

## 结论状态

`KF00_B_DEVICE_DIAGNOSTIC_CANDIDATE`

- B-01 / B-02 / B-03 已在代码层落地并通过 CI 构建
- B-04 轮播几何、B-05 纵向留白未实施
- B-06 16 视口运行时矩阵 = `BLOCKED_INFRA`（无 /dev/kvm，按 AGENTS.md 不启用 TCG）
- 分支合入被 `MAINLINE_ONLY` 门禁拦截，需治理授权
