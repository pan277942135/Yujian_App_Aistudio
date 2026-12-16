# KF00 V2.1 R2.3 — 基础测试报告

执行环境：云主机 vm（Ubuntu 22.04，2vCPU/4GB，无 /dev/kvm）
JDK Temurin 21.0.13.1，Gradle 9.3.1，AGP 9.1.1，Kotlin 2.2.10，compileSdk/target 35
命令：`./gradlew -Dorg.gradle.jvmargs="-Xmx2560m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8" :app:testDebugUnitTest :app:assembleDebug`

## 结果

| 项目 | 结果 |
| --- | --- |
| `:app:testDebugUnitTest`（全量 app 单测） | **PASS** — 144 tests / 0 failures / 0 errors |
| 其中 `com.yujian.ai.ui.home.*` | 78 tests PASS（含 `GeminiHomeGeometrySpecTest` 12×4=48 组策略用例 + 5 个附加方法，`NormalHomeAvatarContractTest` 12 例，`GeminiHomeAdaptiveLayoutPolicyTest`） |
| `:app:assembleDebug` | **PASS** |
| `NormalHomeAvatarContractTest`（B-01 头像合同） | PASS |
| B-02 Orb 光学（`orb.opticalDp × ratio == artworkDp`） | PASS（48 组矩阵内逐例断言） |
| B-03 HeroCard 几何 | PASS |
| B-04 侧露比例 0.10–0.14 | PASS（12 视口 × 4 字号） |
| B-05 纵向加权分配 | PASS |
| B-06 密度/父容器/大字号/横屏 | PASS |
| `:app:assembleDebugAndroidTest`（编译） | NOT_RUN_INFRA — 本地 4GB 内存下与单测同跑易触发 daemon 被杀；由 CI `AndroidTest Compile` 承担 |
| `:app:lintDebug` | NOT_RUN_LOCAL — 由 CI Lint 承担（本地 OOM 风险已记录） |

## 明确声明

- 48 组是**确定性策略单元测试**，不是 48 组真机运行。
- AndroidTest 仅编译，未运行（无 KVM，模拟器不可用：`BLOCKED_INFRA`）。
- 未执行视觉模板比对，不产出任何伪造截图/Overlay/Heatmap。
- 历史失败（设计类 workflow 缺 `scripts/design/requirements_nh01_cloud.txt` 等）属 `PRE_EXISTING_BASELINE_FAILURE`，不计入本轮回归。
