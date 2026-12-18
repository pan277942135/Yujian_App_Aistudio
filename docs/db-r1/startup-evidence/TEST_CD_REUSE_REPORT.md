# P0 启动合同测试 C/D：预热复用与连续识别（模拟器实测）

时间：2026-12-17 22:20　设备：emulator-5554 API36，软件渲染/x86（**不外推华为 CMS-AL20**）
用例：`com.yujian.ai.PrewarmReuseRuntimeTest#prewarmedPipelineServesConsecutiveRecognitionsWithoutRestart`
产物：`reuse-instrument.txt`、`reuse-logcat.txt`

## 结果（真实 logcat / instrumentation）

```
OK (1 test)   Time: 5.528
PREWARM_START_count=1
22:20:31.218 FishRecognitionPipeline PREWARM_START thread=main
22:20:35.869 PREWARM_END status=WARM_READY detector_ms=2608 classifier_ms=51 total_ms=4650
22:20:37.092 PrewarmReuseRuntime REUSE_RUN status1=READY ready1=true
   species1=grass_carp conf1=0.34030372 first_ms=709
   status2=READY ready2=true species2=grass_carp conf2=0.34030372 second_ms=480
   model=MODEL_CROP_M1_v0.2
```

## 对应合同条款

- **测试 C（首次拍照不重复初始化）**：清进程后 Application 触发一次 Detector/Classifier 预热；测试再次调用 `startPrewarm` 命中单飞，全进程 `PREWARM_START` 计数为 **1**；预热完成后的首次识别仅 709ms，未再承担会话构建成本（对比冷启动 detector 会话构建为秒级）。
- **测试 D（连续识别复用）**：同一 Application 级 pipeline 连续两次 `recognize` 均 `READY`，模型版本同为 `MODEL_CROP_M1_v0.2`，结束后 `prewarmState()` 仍为 `WARM_READY`，无释放/重启；第二次 480ms。

## 边界（不得外推）

1. 仅覆盖 **Detector+Classifier 管线**；MagicTouch V2、Orb/WaterLight/Glyph 的“拍照后不重建”本轮未在该用例断言（MagicTouch 由 Application 独立单飞预热，但本用例未调用分割）。
2. 未走相机/选图 UI 与真实 Session/Attempt 身份隔离字段断言；连续识别使用同一解码 fixture。分类置信度 0.340 偏低（质量门 READY 与物种置信度是两套判定），不代表识别准确率验收。
3. 软件模拟器耗时仅用于证明“无二次初始化/复用路径成立”，绝对耗时与发热、NNAPI/GPU 表现以华为真机为准。
4. 测试 E（后台/GL 丢失恢复）、F（PSS/Native Heap/GPU/GC/首帧）仍未执行。

## 复跑

```powershell
$adb="D:\Android-SDK\platform-tools\adb.exe"
.\gradlew.bat :app:assembleDebugAndroidTest
& $adb install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
& $adb shell am force-stop com.yujian.ai.uiv2
& $adb logcat -c
& $adb shell am instrument -w -e class com.yujian.ai.PrewarmReuseRuntimeTest `
  com.yujian.ai.uiv2.test/androidx.test.runner.AndroidJUnitRunner
& $adb logcat -d | Select-String "PREWARM_START|PREWARM_END|REUSE_RUN"
```
