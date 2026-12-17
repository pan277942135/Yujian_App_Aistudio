# MAIN_UNIFIED_V2 · 本地基础测试报告

- 执行环境：Linux 云主机（`vm`），JDK 21 / Android SDK Platform 35 / Build-Tools 35.0.0 / Gradle Wrapper 9.3.1
- 执行时间：2026-12-17
- 整合 HEAD（本报告所测代码）：`bab95bc`（integration/main-unified-v2-20261217）
- 无 `/dev/kvm`、无 GPU：**未运行**模拟器、**未执行** `connectedAndroidTest`

## 1. Gradle 任务

```bash
./gradlew test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest \
          :app:compileReleaseKotlin --continue
# BUILD SUCCESSFUL in 17m 52s (425 actionable tasks)
```

## 2. 全模块 JVM 单元测试

| 模块 | tests | failures | errors | skipped |
| --- | --- | --- | --- | --- |
| app | 339 | 0 | 0 | 0 |
| application-core | 83 | 0 | 0 | 0 |
| magictouch-runtime | 4 | 0 | 0 | 0 |
| recognition-domain | 10 | 0 | 0 | 0 |
| recognition-result-ui | 22 | 0 | 0 | 0 |
| recognition-runtime | 152 | 0 | 0 | 0 |
| recognition-ui | 304 | 0 | 0 | 0 |
| waterlight-renderer | 53 | 0 | 0 | 0 |
| **合计** | **967** | **0** | **0** | **0** |

`recognition-result-components` 无测试源（不计入合计）。

## 3. Lint / 编译 / 打包

| 项 | 结果 |
| --- | --- |
| `:app:lintDebug` | **0 errors**, 68 warnings |
| `:app:compileDebugKotlin` | PASS |
| `:app:compileReleaseKotlin` | PASS |
| `:app:assembleDebugAndroidTest` | PASS（AndroidTest APK 编译，**非**设备执行） |
| `:app:assembleDebug` | PASS，本地产物 297,665,541 B（本地构建，不作为验收交付） |

## 4. 专项静态合同

| 合同 | 命令 | 结果 |
| --- | --- | --- |
| Orb 生产所有权 | `python3 scripts/verify_v21_production_orb_ownership.py` | `V21_PRODUCTION_OWNERSHIP=PASS tab3-four-fish stages=13 shared-gl=neutral capture-cta=frozen` |
| 冻结 AGSL 资产 | `sha256sum app/src/main/assets/kf00/ag22/shaders/aqua_glass_v22.agsl` | `074983e5ba3cb3e80c9d30353106ce0142c61e86dfb5d791d3919fa41b5c3cd8`（与冻结值一致，未修改） |
| 旧 Orb 资源残留 | `find . -name AIOrbCore.kt -o -name OrbV3PhotoCompositeOverlay.kt -o -name ProcessingWaterOrb.kt` | 无命中 |
| 固定 Mask/BBox 反例 | `grep -rn "FIXED_MASK\|fixedMask\|mockMask\|fakeBBox"`（生产源） | 无命中 |

## 5. 本轮修复导致的测试变化

`waterlight-renderer` 的 `ProcessPreloadSlotTest` 在整合后确定性失败（Main 上同一实现，属既存竞态）；修复实现后该模块 53 个用例全部通过，测试代码与断言未修改。

## 6. 未执行项（如实登记）

| 项 | 原因 | 状态 |
| --- | --- | --- |
| `connectedAndroidTest` / 模拟器运行 | 无 `/dev/kvm`、无 GPU | NOT_EXECUTED |
| API 36 运行时 Gate | 无可用设备/模拟器 | NOT_EXECUTED |
| 华为 CMS-AL20 真机视觉与六秒闭环 | 用户侧执行 | NOT_EXECUTED（DEVICE_PENDING） |
| 841×1870 母版颜色比对 | 母版缺失 | NOT_EXECUTED |

CI 结果见最终报告；本文件只覆盖本地门禁。
