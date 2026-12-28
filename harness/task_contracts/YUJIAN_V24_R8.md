# 渔见 V2.4 R8

Main authority at 6625a226119078d8b0cca0f5106808aeb6171bdd in pan277942135/Yujian_App_Aistudio, docs/design/Yujian_R8_Codex_Cloud.zip, execution brief and Acceptance.csv R8-01–74. The embedded R3.3 reference SHA256 is d8023b9441d76ddc45d3d506340e8c01e278ba38e50067abe6334dbdfeb605f1. Keep samples and probes outside production.

1. Home, carousel, shared shutter, camera and attempt-scoped wait. Keep the real inference deadline.
2. Existing Fish Scan with real masks, two laps, wave, bounce, ink and spray. Presentation runs for 6200 ms including the final 520 ms handoff.
3. Real draw receipts, Result, three decimal places within (0,1000], local catch time, verified idempotent save.
4. Shared image to Home or detail A, return to the same record, layered detail flip and privacy.

Keep model, identity, privacy and evidence protections. Require static checks, JVM tests, lint, Debug and AndroidTest assembly, resource integrity, Main admission and exact-head Android CI. Preserve historical failures. Follow the existing bounded recovery and state-only checkpoint protocol. Record unobserved runtime and Huawei visual acceptance separately as DEVICE_PENDING. No release authorization.

## R8 framing addendum

Main fe175bfc34b9361c5d64b3b50a386b5175a4f520 adds docs/design/Yujian_R8_Framing_P0.md and the framing reference (SHA256 b40b2e2bedbc7b18a452bde88b50d7184203eccf5a709ea28422528818e37903). Apply P0-F01–06 in the same task. Update R8-25 to distinguish safe and conservative projection, retaining the previous album projection only in isolated tests. Keep the original, locked transform, shared water clock and real 6200 ms reveal. Retain device-pending status for actual measurements.

## R9–R14 incremental contract

Main f7625e70c1de40fb014009407bf6d7c6407fa4e7 adds docs/design/Yujian_R9_R14_Codex_DELTA.zip. Apply the 48 Acceptance_Delta cases to this same work. R13 supersedes only the specified save feedback, destination water, petal and optical parameters. R14 is the independently switchable Debug underwater candidate. Keep P0, all nonconflicting R8 gates and the release default. Preserve source identity and record ownership across all three surfaces. Device and visual evidence remain DEVICE_PENDING.

## Codex 自测入口

后续自测按 [鱼获 R1–R16 合同](../../docs/design/Yujian_V24_Demo_R1_R16_Acceptance_Contract.md) §00 执行。用 `python scripts/yujian_v24_selftest.py init ../qa-run/cases.csv` 生成本轮清单，填写后将 init 改为 check 核对证据。复跑使用新目录。P0 构图与 R13 冻结项优先，R14–R16 候选单列。台账检查不授予运行、视觉或发布通过。

## YJ_V131_ANDROID · V13.1 R2 · 2026-12-28

本次用户指定 BASIC_PUSH，仅适用于 [V13.1 R2](https://github.com/pan277942135/Yujian_Visual_QA/blob/07450703fc562f3f894798f3edef6a2900925f4e/V13_1/Yujian_V13_1_Android_Contract.md) W1–W10，按第 07 节与 Main 效率 V2.0 执行。范围限于识鱼输入调度、展示算法、派生显示缓存、交接、Debug 诊断及软件测试。沿用原照写入和归属校验，不改变权限、业务记录或迁移规则。
基础项包括差异与静态准入、模块和资源合同、受影响调用链编译与 JVM 回归。通过后快进推送 main，确认同一 SHA 的 Android CI 已触发即结束。47 项与受影响旧用例、设备、视觉、性能和盲测由独立 QA 验证。保留此前任务全部记录和发布限制。

## YJ_P123_DELTA_R1 · 2026-12-28 · BASIC_PUSH

用户对[本次增量合同](https://github.com/pan277942135/Yujian_Visual_QA/blob/615d81eab1c85097a4cc313989b414862b597a4d/P123_DELTA_R1/CONTRACT.md)单独指定 BASIC_PUSH，基线 3218dc7。范围为 R1–2、S1、L1–3、A1–5、D1–3、M1–2、H1、Y1–3 的界面、调度及显示消费端。沿用 V13.1 鱼体、身份绑定和缓存。X1–6 仅做界面防护、脱敏复现与依赖记录。迁移、正式协议、整条删除、存储协议、权限策略、凭据持久化仍需专项，不启动旧任务。
按第 07 节完成差异与模块边界检查、资源合同、受影响调用链编译、JVM 回归及原型数值比对。通过后仅快进一次，确认本次 Android CI 已触发即结束。设备、视觉、服务实测、独立 QA 和发布资格均不在此次授权内。

## RF-01 · 2026-12-28 · BASIC_PUSH

用户为[本次冻结合同](https://github.com/pan277942135/Yujian_Visual_QA/blob/3bab61188e100b15d38ffa0e43da8b2ccbad04f6/RF-01/Yujian_Result_Feedback_Contract.md)授权 BASIC_PUSH。基线 6b3fa8f。范围为四个结果状态、选种交接、11 组反馈与确认的可达入口，以及 V101MatrixTest 的挂起调用编译修复。保持识别判定、V13.1、账号与存储协议及未开放能力边界。对不确定保存回执只读复核原 ID。
完成主仓准入、差异、模块边界、资源、实际调用方和 AndroidTest 源码编译、相关 JVM 检查与仓外交接表结构核对。通过后正常推送 main，确认 Android CI 触发即结束。Q01–Q08、设备、视觉、完整场景实测和 APK 留给独立 QA。长期门禁及历史预算不变。

## YJ_TL24_R1 · 2026-12-28 · BASIC_PUSH

用户本轮单独授权 [鱼尾聚光与五套新鱼境 R2.4](https://github.com/pan277942135/Yujian_Visual_QA/blob/9704a21acd838442629d4324ce26da42488a39b1/YJ_TL24_R1/Yujian_TL24_R1_Contract.md) 使用 BASIC_PUSH。基线 19e1f8a，限 T1–T8。普通 Debug 的 V13.1 成功路径对新版水面使用已有 S→O 7800 ms 档，H 在 7280 ms，保留 520 ms 接管。保留原时长回退、旧档及发布策略，不改变识别超时、身份和回执条件。
本单执行准入、源码与资产、模块、Gradle 软件检查和 537 个计算采样点核对。推送后核实精确 Main SHA 对应的 Android CI 已触发即止。45 项中的设备、性能和视觉证据留待独立 QA 与真机，不改长期门禁、轮次与历史记录。

## AG_R1 · 2026-12-28 · BASIC_PUSH

用户本轮授权按[鱼获管理与鱼鉴增量合同](https://github.com/pan277942135/Yujian_Visual_QA/blob/7d71a434839af6203062f3b43c37ab9aae7c9050/AG_R1/Contract.md)在 e42b92c 上补齐 F01–F06、C01–C02、J01、G01–G03，以及同日插入前序记录能复现的 A05 定位偏移。保留既有数据、模型、权限和服务边界。
本单按第 3 节执行准入、差异、模块与资源、受影响 Kotlin 编译、B01–B14 和相关 JVM 回归。面板下拉由超过三分之一改为严格超过 28%。通过后正常推送 main，确认对应 Android CI 触发即止。Q01–Q07、设备视觉、CMS 实图和 APK 留待独立 QA。长期规则及历史预算不变。

## POND_R2 · 2026-12-28 · BASIC_PUSH

按用户授权在 AG_R1 交付基线 9653f1b 接续[放鱼入境 R2 合同](https://github.com/pan277942135/Yujian_Visual_QA/blob/97c5ef1d82d0738564e511291c4958185441b0d5/POND_R2/Contract.md)。保留 K01–K04，限定 P01–P12 的两页共用显示、交互和山溪资源增量。保留模型、数据、账户、原照片和服务边界。
执行当前准入、模块、资源、差异、Kotlin 编译、相关 JVM 测试、原型数值对照与 T01–T14 软件核查。普通推送后确认精确 SHA 对应的 Android CI 已触发即止。Q01–Q06、APK、设备视觉和性能留待独立 QA。长期门禁和历史预算不变。

## HG22 · 2026-12-28 · BASIC_PUSH

本轮用户授权按[鱼鳞流金 R2.2 合同](https://github.com/pan277942135/Yujian_Visual_QA/blob/f17d29691260d080946ab772ff2abe9648d18122/HG22/Contract.md)接续 ac91117e，仅改普通有记录首页 G1–G8。保留 K1–K4，原始媒体、存储、模型及快门所有权不变。
执行本单准入、模块与资源、差异、受影响 Kotlin 编译、相关 JVM 回归、771 时刻曲线校验和 T01–T18 软件验证。通过后正常推送 main，确认对应 APK CI 触发即止。D01–D08、设备证据及 APK 验证交独立 QA。本授权限本单，长期策略、历史台账及旧专项验收状态不变。

## FLOW_R1 · 2026-12-28 · BASIC_PUSH

本次用户授权在 00521173 上按[FLOW_R1 合同](https://github.com/pan277942135/Yujian_Visual_QA/blob/fda4c658fff016ea91e951bb19fb6991e7bef3fc/FLOW_R1/Contract.md)增量处理 01–24、T01–T16，05 仅为参照。保留 HG22、POND 与已有身份、模型和发布边界。仅本任务采用软件准入，检查真实调用、模块、资源、差异、编译和 JVM 行为。源码及状态分别提交，回读 main 并确认精确 SHA 的 Android CI 触发后结束。无设备、线上写入、APK 或独立 QA 验收。既有预算、全局门禁和待验项不变。
