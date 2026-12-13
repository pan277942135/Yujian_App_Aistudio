# P1-07 完整识别链路质量回归

**结论：`PARTIAL`** — 自动化与静态回归已完成，真机金标准照片回归未执行（无 ARM64 设备）。

## 1. 已执行的回归

| 项 | 结果 |
| --- | --- |
| `gradlew test`（全模块 JVM 单测） | 299 tests，298 PASS，**1 FAIL** |
| `:app:lintDebug` | **0 errors, 56 warnings** |
| `:app:assembleDebug` | BUILD SUCCESSFUL |
| `:app:assembleDebugAndroidTest` | BUILD SUCCESSFUL（仅编译，不等于真机执行） |

### 唯一失败项及其归属

`RecognitionEvidenceZipExporterTest.boundedCommandCaptureDegradesGracefullyOnTimeoutTruncationAndMissingBinary`
（`RecognitionEvidenceZipExporterTest.kt:494`，`expected:<TIMEOUT> but was:<FAILED>`）

该用例执行 `sh -c "echo first_line; sleep 2"` 并期望 150 ms 超时被判定为 `TIMEOUT`。
本机核实：

```
Get-Command sh  → 不存在（CommandNotFoundException）
```

Windows 上没有 `sh`，子进程启动即失败，于是返回 `FAILED` 而不是 `TIMEOUT`。
这是**平台性、预存在的失败**（测试本身按 Linux/CI 环境编写，同文件还引用
`/no/such/logcat_binary_for_test`），与本轮 P1 改动无交集：
本轮改动文件清单里不含 `RecognitionEvidenceZipExporter*`。

结论按事实记录：**该失败不是本轮回归**，但也没有被"修好"——
不在授权范围内改动无关测试的断言。

## 2. 未执行的部分（不得声称通过）

以下必须用既有金标准照片与冻结验收样本在真机上跑：

- 照片选择 → 身份建立 → Detector → Detection Quality Gate → Classifier →
  SlimSAM Encoder → Embedding Cache → Decoder → Mask PostProcess → Mask Quality Gate →
  Mask READY → PNG Evidence → Contour → FishPath READY → Result 交付 → 保存读回 → Evidence ZIP

覆盖的 10 类照片：清晰单鱼、多鱼、小鱼、边缘复杂、低光照、水下反光、遮挡、背景复杂、横向、纵向。

优化前后需对比：识别类别、分类置信度、Detector 几何、Mask IoU、Mask 面积比、
Contour 闭合率、FishPath 几何、识别成功率、失败原因、端到端耗时。

## 3. 为什么不能用模拟器代跑这项

模拟器（x86_64 + SwiftShader）在本项目的实测历史里，SlimSAM Encoder 单次就出现
`durationMs=120452` 与 `SLIMSAM_PREWARM_DEADLINE attempt_timeout_ms=60000`，
并伴随 5 次进程崩溃。在这样的算力下，Mask READY 会因为超时而失败，
"质量回归"会退化成"看谁先超时"，不能证明识别质量是否保持。

因此本轮不产出金标准照片的质量对比数字，也不写"质量保持"的结论。

## 4. 本轮状态

| 项 | 状态 |
| --- | --- |
| 单测 / Lint / 双 APK 构建 | 完成（1 个平台性失败已归因） |
| 金标准照片质量回归 | 未执行 |
| 质量保持结论 | **未得出** |