# R1 执行状态与续跑指针（DB_R1_PRODUCTION_CLOSURE）

> 最后更新：2026-12-17 晚（UTC+8）。本文件供跨轮次/上下文压缩后续跑，只记录事实与下一步，不替代正式报告。

## 身份（已核验）

- 仓库 `D:\DB\Yujian_App_Aistudio`；R1 分支 `db/yujian-r1-production-closure` 已从 `fc74eee` 创建（detached 核验后 `git checkout -b`）。
- HEAD=`fc74eeeff2a796e16512ca4a41b0c3f7039c5af9`；Tree=`30df3d103ce085cc8f62b058b8a187ab45a3d651`。
- 远端 `codex/yujian-orb-v21-final` HEAD 同为 fc74；`origin/main=d6c7a79` 是其祖先。未改 Main、未 push R1。
- KF00 现场：本地分支 `codex/kf00-aqua-glass-v22-r3-final-closure` 提交 `dfc0daca`（F02 测试修复，未推送成功）；远端同名分支已被他人/CI 推进到 `52a0ab29`。**不要在 R1 中处理 KF00，不要 force/rebase 覆盖。**
- 交接 APK `53bebad6…` 本机缺失；设备 emulator-5554（API36/1280×2832）当前装的是 KF00 APK（versionCode 同为 6，只能靠 SHA 区分）。
- 模拟器为 KF00 排障遗留的无窗口软件渲染会话；R1 需重新评估 GPU 模式并显式标记 SwiftShader/软件渲染。启动命令历史：`D:\Android-SDK\emulator\emulator.exe -avd kf00_r3_api36_365dp -no-snapshot -no-boot-anim -no-window -gpu off -memory 3072 -no-audio`。

## 已交付文档（D:\DB\DB_R1_PRODUCTION_CLOSURE\）

- `DB_R1_ARCHITECTURE_AUDIT.md`（含证据分级 FIELD/STATIC/HYPOTHESIS/RUNTIME-PENDING）
- `DB_R1_MODULE_DEPENDENCY_MAP.md`（调用链与文件:行索引）
- `DB_R1_ROOT_CAUSE_MATRIX.csv`（14 行：P0-01~P1-12 + X-01/X-02，UTF-8 BOM，10 列）
- `DB_R1_TARGET_ARCHITECTURE.md`（六层/协议/13 阶段/所有权/6s 预算/四轮计划，设计已冻结 v1）
- `DB_R1_BASELINE_EVIDENCE\git-identity.txt`、`device.txt`
- `logs\baseline-build-test.log`（后台基线构建+单测输出）

## 关键代码结论（续跑直接用）

- 阶段枚举/最小时长：`recognition-runtime/.../waterlight/core/RecognitionSceneFrame.kt:8-26`，时长合计=6000ms；阶段事件仅 Controller 可发 `:394-408`。
- Gate 策略：`RecognitionGateDeadlinePolicy.kt`；视觉 Gate 几乎全 SOFT+DEGRADED_SATISFY（FISH_GOLD :191、RETURN :201 800ms、ORB_TO_GLYPH :216、NAME_STABLE :222）；尾部门禁 HANDOFF_ACK/SCENE_OWNER_TRANSFER/RESULT_INFO/STABLE :235-238；6000 预算 :90。
- 能量：`WaterLightEnergy.kt`（eventId :54、targetStage :98、RETURN 强校验 :164-178）；Controller 拒绝点 `RecognitionSceneAnimationController.kt:1661`。
- **P0-08 双路径**：`app/.../YujianApp.kt:2639-2674` 数据就绪即记录 DIRECT_RESULT_NAVIGATION_ACCEPTED；`RecognitionResultRuntime.kt:180-206` isSnapshotReady 只要求 transactionStatus∈{RESULT_ATTACHED,HANDOFF_COMPLETED}，无所有权/余辉条件；`:232-236` 交互短路；正规双提交 `RecognitionResultHandoffConsumer.kt`；Store 在 `RecognitionRevealSessionStore.kt:1440-1448` 与 `:1667-1670` 置 RESULT_ATTACHED（需读函数名与 Controller canAccept 门控，确认 ORB_RETURN 为何接受早期 handoff）。
- Glyph：运行时逐字光栅 `OrbGlyphTextMaskFactory.kt:141-218`；LRU `OrbGlyphGlyphMaskPrewarmCache.kt`（15）；Manifest `transition_visual_execution/v1_1/PRODUCTION_ASSET_MANIFEST.json` assetCount=14（6 组），OBJECT_BEHAVIOR=46、BINDINGS=38、ENERGY_PATHS=15；华为“82 项”口径未定位，线索 `OrbGlyphEvidenceExporter.kt:583-587` 的 82 item capture progress；Preloader `WaterWorldProductionPreloader.startPreload`（生产调用点在 app main，需定位；测试断言见 IntegrationDualTrackContractTest:28）。
- Orb 首帧：`WaterWorldProductionOrb.kt:787-794` 回调；ORB_ANCHOR Gate 只等几何（策略 :126），首帧接线待查。
- 素材：`app/src/main/assets/test_catches/test_fish_03_mandarin_fish.jpg`(1000×1136)、`test_fish_04_mandarin_perch.jpg`(1080×1440)；另有 catfish/yellow_catfish；`res/drawable-nodpi/first_use_guide_*` 提供横/竖/过小/出界/遮挡样本；`app/src/androidTest/assets/performance/fishmask-demo`。

## 下一步（Round01 入口）

1. 等基线 `assembleDebug + testDebugUnitTest` 结果；失败先修环境/记录，不在 R1 删测试。
2. 定位“82”真实计数与 Preloader 生产触发时机；产出 `GLYPH_ASSET_AUDIT.csv/json`。
3. 精读 `RecognitionRevealSessionStore.kt:1360-1700` 与 Controller `canAcceptResultHandoffEvent`，形成 P0-08 调用链闭环证据，再按 TARGET_ARCHITECTURE §9 改所有权。
4. 启动模拟器装 R1 基线 APK 复现：鳜鱼流程录屏/logcat（统一 tag），建 `DB_R1_BASELINE_EVIDENCE/device-run/`。
5. 每轮提交到 R1 分支并记录 Commit/Tree；最终 APK/CI/Evidence ZIP 与 HEAD 绑定。

## 用户偏好（本专项相关）

- 严格区分模拟器软件渲染与华为 CMS-AL20 真机；不伪造 6s/26KF/CI/APK 绑定 PASS。
- 结构化表格+证据链；官方/代码一手来源；独立分支，不合 Main，不 force。
- 最终交付：唯一 APK+SHA256、Commit/Tree、CI Run、Evidence ZIP、审计/架构/矩阵、四轮对比、6s 时间线、26KF 报告、Result 读回报告、华为待验清单。

## 更新 2026-12-17 20:46

- 基线软件门禁绿：`assembleDebug testDebugUnitTest` BUILD SUCCESSFUL 10m35s；135 suites / 724 tests / 0 failures/errors/skipped。
- R1 首个提交 `870d08c59d87a05a22ee8bb51f8561a9331ba799`（仅 Windows 测试分隔符修复），Tree `a1853f6ed3976749ad937cd0252c9ecc40ad632f`。
- 基线 APK 298,808,546 B / SHA256 `C4BAB34CA3258A33D0017A1180BF53AB305E951A7D52171C0863F5F5B12648CB`，已 `adb install -r -d` 到 emulator-5554（Success）。构建于测试修复提交前，但差异仅 test 源集，主 APK 运行时源=fc74。
- 详见 `DB_R1_BASELINE_EVIDENCE/APK_PROVENANCE.json`。
