# DB_R1 最终完成门槛与交付矩阵（诚实状态版）

更新：2026-12-17　分支 `db/yujian-r1-production-closure`　HEAD `870d08c`　Tree `a1853f6e`

> 状态定义：**DONE** 有可复核证据；**PARTIAL** 已有审计/设计/基线但生产修复或实测未完成；**NOT-STARTED** 无对应实现/证据；**DEVICE-PENDING** 只能华为 CMS-AL20 终验。
> 本矩阵不把“计划/审计/单测通过”冒充 P0 功能 PASS。当前**不满足合同第 33/34 节软件完成条件**，不得标记 `R1_SOFTWARE_PASS`。

## A. 身份、审计与设计（合同 §01–04、§25–27）

| 要求 | 状态 | 证据 |
|---|---|---|
| 远端/Commit/Tree/工作树/APK 身份核验 | DONE | `DB_R1_BASELINE_EVIDENCE/git-identity.txt`、`device.txt`、`APK_PROVENANCE.json`；远端 orb=fc74、main 为其祖先；交接 APK 53bebad6 本机缺失已如实记录 |
| 只读审计三文档 + baseline evidence | DONE | `DB_R1_ARCHITECTURE_AUDIT.md`、`DB_R1_MODULE_DEPENDENCY_MAP.md`、`DB_R1_ROOT_CAUSE_MATRIX.csv`（14 行）、`DB_R1_BASELINE_EVIDENCE/` |
| 目标架构设计（12 项必需图/协议） | DONE | `DB_R1_TARGET_ARCHITECTURE.md`（六层、Session、13 阶段、资源/GPU 时序、Glyph 分层、能量事务、所有权、Evidence、6s 路径、模块清单、测试计划） |
| 独立分支、不改 Main、保留原分支 | DONE | `db/yujian-r1-production-closure` 从 fc74 创建；KF00 本地提交 dfc0dac 保留，未 force 远端 52a0ab29 |
| 基线构建/单测/冒烟 | DONE（本机） | BUILD SUCCESSFUL 10m35s；135 套件 724 测试 0 失败；APK C4BAB34C…；模拟器安装启动无 FATAL（`smoke/r1_smoke_01.png`）。仅 1 个 Windows 路径测试可移植性修复（870d08c） |

## B. 十二项缺陷修复（合同 §08–19）

| ID | 状态 | 已完成 | 缺口（必须的代码/实测） |
|---|---|---|---|
| P0-01 Glyph 82 项生产化 | PARTIAL | 82 口径定位（GPU 源捕获 82，合同+Exporter 硬校验）；资产审计 143 文件/哈希/分层；R01 修复方向 | 固定/动态分层与离线/异步捕获改造、Preloader 时机、鱼种资源并行、`GLYPH_TRANSITION_READY` 接线；模拟器时间线 |
| P0-02 Orb 首帧 | PARTIAL | 首帧回调与 ORB_ANCHOR 仅几何的差异定位 | OrbResourceManager 状态机；RELEASE 等待 FIRST_FRAME_PRESENTED；预热前置；实测首帧 |
| P0-03 水光寻鱼/坐标链 | NOT-STARTED | 现有坐标/路径强校验已记录 | 统一 PhotoCoordinateTransform、BBox 提示弱化、FishPath 主路径；多素材叠加证据 |
| P0-04 Mask/FishPath 轮廓 | NOT-STARTED | MagicTouch 数据与 Gate 现状记录 | 四层轮廓导出、简化误差、关键点/边界指标 |
| P0-05 金光真实回执 | NOT-STARTED | 五级回执缺口与 1.5s 软超时定位 | GOLD 几何/GPU/提交/呈现/像素回执；降级终态 |
| P0-06 能量事务 | PARTIAL | 现有 eventId/目标阶段/拒绝点/RETURN 强校验已地图化 | 事务状态机、迟到回执归档、超时取消与降级编排；竞争时间线 |
| P0-07 解体凝字 | NOT-STARTED | 24 个 transition 源与 Gate 链定位 | 就绪硬前置或统一干净降级；连续录屏与名称像素稳定 |
| P0-08 Result 所有权/Orb 残留 | PARTIAL | **双路径根因静态闭环**：`RecognitionResultRuntime.isSnapshotReady` 无所有权条件、formInteractions 短路、YujianApp:2654 直达日志、Store RESULT_ATTACHED 置位点、正规 HandoffConsumer | VisualOwnershipManager + 可见性策略接线、Store 置位与 OWNER_TRANSFER 原子化、teardown 残留检测；androidTest |
| P0-09 6s 性能 | NOT-STARTED | 算术约束：阶段下限合计 6000ms 且模型链 ~3.3s；并行甘特设计 | 单调 Timeline 埋点、并行/流式/预组合优化；模拟器与真机两套数据；不达标给关键路径证明 |
| P0-10 GPU/Bitmap 生命周期 | NOT-STARTED | 分配热点假设与生命周期类定位 | 引用计数/对象池/后台 IO/GL 版本；PSS/Graphics 曲线与压测 |
| P1-11 26KF Evidence | PARTIAL | KF 映射、Recorder/Exporter、PixelCopy EVIDENCE_ONLY 定位；Ticket 架构设计 | 独立 CaptureTicket 异步调度、四态报告、26 点实测 |
| P1-12 Result 保存读回 | NOT-STARTED | 领域模型/模块定位 | 编辑→保存→持久源重读→重启再读逐字段报告 |

## C. 模拟器四轮与最终交付（合同 §28–35）

| 要求 | 状态 | 说明 |
|---|---|---|
| 真实鳜鱼素材与多构图样本 | PARTIAL | 仓库内 `test_catches/test_fish_03_mandarin_fish.jpg`(1000×1136)、`04_mandarin_perch.jpg`(1080×1440) 及横竖/过小/出界引导图；用户华为原始鳜鱼照片未提供到本机 |
| Round01–04 真实安装/截图/录屏/日志 | NOT-STARTED | 仅完成基线冒烟启动；尚未驱动选图→识别全流程（软件渲染，需显式标记） |
| 16 场景/逐帧视觉对比/量化指标 | NOT-STARTED | 无 R1 候选构建的识别链路截图与母版对比 |
| 26KF 完整性报告 | NOT-STARTED | 无新 run；禁止用历史 2/26 或其他帧补造 |
| 6s E2E 时间线 | NOT-STARTED | 无 T0→resultStable 实测；不得宣称达标 |
| Result 保存读回报告 | NOT-STARTED | 无实测 |
| 全模块测试/Lint/CI 绿 | PARTIAL | 本机 JVM 724 绿；未跑 androidTest/Lint 全量；未派发 R1 CI run |
| 唯一最终 APK + SHA + Commit/Tree 绑定 | PARTIAL | 仅有基线调试 APK C4BAB34C（对应 fc74 主源 + 测试修复提交 870d08c）；**非最终修复 APK**，最终须 clean HEAD 重建 |
| 完整 Evidence ZIP | PARTIAL | 阶段 1–3 文档/日志/冒烟证据打包（`DB_R1_PHASE1-3_EVIDENCE_*.zip`），非合同最终 Evidence ZIP |
| 华为 CMS-AL20 待验清单 | DONE（随报告） | 见 E 节 |

## D. 下一执行轮的最小顺序（可直接续跑，入口见 SESSION_STATE.md）

1. 设备自动化跑通基线鳜鱼流程并抓 logcat/录屏，建立 `DB_R1_BASELINE_EVIDENCE/device-run/`，确认 82 捕获是否在生产路径、是否开 PNG evidence。
2. P0-08：新增 `VisualOwnershipManager`（runtime 纯逻辑 + JVM），把 `RecognitionResultRuntime` 可见性/交互改为“数据可预挂载 + 可见必须 OWNER 或 degradedTeardown”，更新/新增 Store 与导航测试；androidTest 验证无 Orb 残留。
3. P0-01/02：Preloader 空闲触发 + 82 捕获分帧/异步与 evidence IO 开关；Orb 首帧接入 RELEASE 前置。
4. P0-03/04/05/06：坐标链、轮廓、金光与能量事务回执。
5. P0-07/09/10、P1-11/12：凝字降级、Timeline/内存、26KF、保存读回。
6. 每轮提交+Tree；最终 clean APK、androidTest、CI、ZIP、四轮报告与华为清单。

## E. 华为 CMS-AL20 真机待验收（模拟器不可替代）

Maleoon 935/GLES3.2 下：Orb 首帧与 11 render pass、82 GPU 捕获/Atlas 实际上传耗时、AGSL/3D 纹理/体积切片性能与发热、6s E2E、Glyph 凝字像素稳定性、后台/Surface 重建、PSS/GPU 内存。软件渲染模拟器结果一律标记 `SOFTWARE_RENDERER`，不得写真机 PASS。

## F. 结论

当前为 **R1 阶段 1–3 + 基线软件安全网 + Round01 静态根因细化** 的可复核检查点；十二项 P0/P1 的**生产代码修复与模拟器/真机闭环尚未完成**，因此不满足合同第 33–35 节，不能交付“最终 APK/CI PASS/Evidence 完整”的终态结论。后续按 D 节进入实现与实测轮次。

---

## G. 2026-12-17 晚增量（P0 启动补充合同 + P0-08 地基）

提交：`03f9a84`（启动注册表+并行调度）、`25312be`（所有权策略+冷启动证据）；均已推送 `db/yujian-r1-production-closure`。

| 新增项 | 状态 | 证据 |
|---|---|---|
| P0-STARTUP §06 全局 READY 注册表（11 门禁、版本/耗时/proof、反伪造） | DONE（框架与已接源） | `EngineStartupRegistry.kt` + 8 单测通过 |
| P0-STARTUP §01–02 模型/CPU 资源启动即并行单飞 | DONE（调度层） | `YujianApplication.kt` 删除 MT→Pipeline 串行等待；冷启动实测 DETECTOR/CLASSIFIER/MAGICTOUCH 同窗口预热，MT 单实例，APP onCreate 166ms |
| 冷启动测试 A/B | PARTIAL（软件模拟器，含负面预警） | `DB_R1_BASELINE_EVIDENCE/cold-start/`：Pipeline total 10653ms、MT warmUp 8889ms/SHA；首页渲染、无 app FATAL/ANR，但出现 `system_app_anr`（SystemUI），证明需有界并发+华为实测 |
| GPU 三门禁/GL 线程预热、WaterWorld CPU 完成回调、SCENE/Result/Evidence 回执 | NOT-STARTED | 注册表保持 NOT_REQUESTED/LOADING，未伪造 READY |
| 启动测试 C–F（不重复初始化/连续识别/后台 GL 恢复/内存首帧） | NOT-STARTED | 需设备自动化与 Profile |
| P0-08 单一所有权策略 | PARTIAL（纯逻辑+10 单测，未翻转线上 Compose/导航门禁） | `ResultOwnershipPolicy.kt`；线上接线需插桩全流程验证，避免 Result 软锁 |
| 全量单测 + HEAD 绑定 APK | 进行中/以构建日志与 APK_PROVENANCE 为准 | `logs/full-test-apk-25312be.log` |

**仍未满足目标判定的硬缺口**：P0-01~07/09/10 生产修复、P1-11/12、四轮模拟器与 16 场景、6s E2E、26KF、Result 保存重读重启、测试 C–F、CI 全绿、最终 clean APK 与完整 Evidence ZIP、华为 CMS-AL20 验收。当前 APK 为**检查点包而非合同最终唯一 APK**。
