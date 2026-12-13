# SlimSAM P1 性能专项 — 状态汇总

采集时间：2026-12-13（UTC+8）
产品基线：`4511b712f373dba0f1e57e7c49d26019640aed83`
控制面 HEAD（开工时）：`c99b011aaeef6c244e6bf565d52db4912e00ead1`

## 1. 七项状态

| 编号 | 内容 | 状态 | 证据 |
| --- | --- | --- | --- |
| P1-01 | Detector / Classifier 预热 | PARTIAL（实现完成，读数 PENDING） | `P1_01_PREWARM.md`、`P1_DEVICE_VALIDATION.md` |
| P1-02 | ORT 1.29 vs 1.31 A/B | BLOCKED / DEVICE_AB_REQUIRED | `P1_02_ORT_AB.md` |
| P1-03 | XNNPACK A/B | BLOCKED / DEVICE_AB_REQUIRED | `P1_03_XNNPACK_AB.md` |
| P1-04 | Encoder 2/4/6 线程对比 | BLOCKED / DEVICE_AB_REQUIRED | `P1_04_THREAD_AB.md` |
| P1-05 | 14 阶段计时分离 | PARTIAL（实现完成，采样 PENDING） | `P1_05_HASH_RECEIPT.md` |
| P1-06 | Mask → FishPath 交接去冗余 | PARTIAL（实现完成，收益未测） | `P1_06_MASK_HANDOFF.md` |
| P1-07 | 完整质量回归 | PARTIAL | `P1_07_QUALITY_REGRESSION.md` |

没有任何一项被标记为 PASS。P1-02/03/04 没有任何实验数据，只有可切换配置。

## 2. 构建与测试

| 项 | 结果 | 证据 |
| --- | --- | --- |
| `:app:assembleDebug` | BUILD SUCCESSFUL | `D:\DB\logs\p1_build3.log`（11m47s）、`p1_build7.log`（1m34s） |
| `:app:assembleDebugAndroidTest` | BUILD SUCCESSFUL（仅编译，非真机执行） | `p1_build3.log` |
| `:app:lintDebug` | 0 errors, 56 warnings | `app\build\reports\lint-results-debug.txt` |
| `gradlew test` | 299 项，298 PASS，1 FAIL | `p1_test1.log`、`RecognitionEvidenceZipExporterTest.xml` |

唯一失败项 `RecognitionEvidenceZipExporterTest.boundedCommandCaptureDegradesGracefullyOnTimeoutTruncationAndMissingBinary`
（`expected:<TIMEOUT> but was:<FAILED>`）死因为本机无 `sh`（Windows），子进程启动即失败。
该用例同文件还引用 `/no/such/logcat_binary_for_test`，是平台性、预存在的失败，与本轮改动无交集；
按事实记录，未修改无关断言。

## 3. 产出物

- APK：`app\build\outputs\apk\debug\app-debug.apk`，202,719,597 B，
  SHA256 `2F38BD88F08578D3E3877707330C236A0D97E5E89991552730EFE2F3C6F9CE31`（含门控修正后的产物）
- 测试 APK：`app-debug-androidTest.apk`，4,687,881 B，SHA256 `D93098AF777DD1741540FE8D889D3269E7D0CDF4200FA0C9D02AA1C5D75CC57D`
- 证据：`evidence/emulator_startup_diagnostics.png`、`evidence/emulator_launcher_anr.png`、`raw/logcat_emulator_p1.txt`

## 4. 未完成项（不得视为已完成）

1. 全部七项均无 ARM64 真机性能读数；预热是否生效尚未被任何日志证实。
2. P1-02/03/04 无任何 A/B 数据。
3. P1-07 的金标准照片质量回归（10 类照片、IoU / 面积比 / 闭合率 / 识别类别对比）完全未执行。
4. 模拟器无法进入主界面（应用自带启动诊断页 + 系统 Launcher ANR），模拟器路线终止。

## 5. 结论语义

本任务当前结论为 **`IMPLEMENTATION_PASS_DEVICE_VALIDATION_PENDING`**，不是 `GOAL_PASS`。
"实现完成"指代码、配置、构建、静态检查与可切换实验开关就位；"设备验证待补"指所有性能与
正确性数字都还必须由 ARM64 真机产出。两者不可互相替代。