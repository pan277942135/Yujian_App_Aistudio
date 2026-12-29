# YUJIAN_NIGHT_1229 · Main 限定恢复与验收

本附录绑定 Main 的 YUJIAN_V24_R8、G-YUJIAN-V24-R8 和既有 J01–J19。仅用于负责人 2026-12-29 授权的识鱼集成后增量和回归。设计、模型、证据、身份隔离、软件准入、单写者及发布门禁继续有效。禁止发布、真实用户迁移和自动合并。

[上游合同与矩阵](https://github.com/pan277942135/Yujian_Visual_QA/tree/cc67c805daece10049f8763b7e015466593435c9/YUJIAN_NIGHT_1229) 固定采用 Plan.json、Contract.md、Runbook.md、Motion.md、QA.md、UIUX.md、References.md、Report.md 及 SHA256SUMS 中全部表。执行前逐文件核对摘要。

[原 R1](https://github.com/pan277942135/Yujian_Visual_QA/tree/22c043efd318575e4a3d77cd7782e8a2d758eff8/CAPTURE_R27_AVD_5R_DIAG_R1) 的原计划为 455be0e07c10d5ee78a841ec237e284faf93a1de56964d194369c6be457dbed6。保留 HIGH_RISK_FOREIGN_HAND_IN_INDEPENDENT_LAYER 停测结论和原台账。FLOW_R2 继续封存。原分支授权不延伸至 Main。

- 仅在 PR 15 审核候选普通合并回读后开展 M5。以真实原鱼的可信可见部分确定运动，修补和后处理独立执行与回滚。先离线复现五鱼，核实 A43 钓线和 A45 手腕隔离、异常回滚与真实动作，再进入 T1。
- T1 以 Main 新方案覆盖五鱼、320 项和全部展开与对照。原已用 1/5，本次最多新增 3 轮，累计上限 4/5。原台账只读，以状态证据双向关联。
- T2 七阶段含 20 分钟初筛，T3 启动与首次体验，各最多 3 轮。T4 仅清理有授权的未决项与共同回归，最多 5 轮。轮数不可互借。
- 使用 scripts/check_functional_rounds.py，按各任务冻结完整清单并追加整轮，首次计入。换候选完整复验。跨任务继承同一症状和首败，单门禁累计最多 3 次，执行全部更严停测条件。危险路径立即停止，T4 不解禁。
- 每轮绑定源码、安装包、配置和证据，分开记录宿主、模拟器、真机与人工结论。在 Yujian_QA_Evidence 的 NIGHT_1229 下回读脱敏轮报后推进。缺证保持开放。
