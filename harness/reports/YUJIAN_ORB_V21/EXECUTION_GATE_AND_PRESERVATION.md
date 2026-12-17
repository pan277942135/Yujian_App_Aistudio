# 渔见 AI Orb V2.1 准入与保全状态

记录时间：2026-12-16 16:43 UTC

状态：控制面准入通过；产品重构尚未开始；等待恢复既有候选成果。

## Main 与分支

- 静态控制面提交：`e7efe426b3cc166b490fb09c11d72227722820a7`
- Main 状态检查点：`d6c7a79e117805e680fc9483c9612f1dfd281437`
- 当前远端 Main、任务分支 Base Main 与分支 exact HEAD 均为 `d6c7a79e117805e680fc9483c9612f1dfd281437`。
- Main Admission：GitHub run `49848915072`，PASS。
- `codex/yujian-orb-v21-final` Admission：GitHub run `49849067454`，PASS。
- Main Android CI：run `49843660893` 在前一 Main 状态检查点 `7b2f9344fc1c9e7783417845d48bb17ece73ad20` 上 PASS；包括全模块单测、相机合同测试、debug APK、AndroidTest APK、打包校验、lint 和 release Kotlin 编译。其后 Main 仅有控制面与状态变更。
- 最新 Main Android CI run `49848915328`（HEAD `d6c7a79`）仍在执行；API 36 运行作业按环境约束跳过。
- 自动合并为关闭状态（`allow_auto_merge=false`）；未创建 PR。
- Branch Protection API 返回 HTTP 403；未将保护规则记作已核验。

## 准入实现与本地回归

- 默认仍为 Main-only，只注册 `YUJIAN_ORB_V21` 与 `codex/yujian-orb-v21-final` 例外。
- 校验器和交付守卫读取 Main-owned 授权及校验器；每次 Admission 的 `base_main_sha` 必须等于当时精确的 `origin/main`，且该 SHA 必须在候选历史中。
- 同时要求授权源 Main 为祖先、候选 exact HEAD 与远端分支 HEAD 一致、工作树干净、可信控制面文件与当前 Main 相同；不允许 force push 或自动合并。
- 本地回归：Main 晋升 9 项、任务分支准入 14 项、交付守卫 16 项均 PASS；Registry、完整 Main Admission 和分支 Control Plane Sync 均 PASS。
- Page Freeze Pipeline W1 Contract run `49848915394` 在“Install schema dependencies”失败。尝试读取 GitHub 日志时日志服务返回 403，无法确认更细原因；该结果不改变 Main/任务分支 Admission 的 PASS。

## 指定视觉来源与 Main 现状

- `AI-Orb-Demo` Main 在本次只读核验时为 `16a1105362936244c812aa861aacec27f41fd699`。其 `TAB3_HIGH_FIDELITY_REFERENCE_MANIFEST.json` 标明 Tab3 Water World 场景包含 Core、五个 Resident、四条鱼、植物、岩石和水下光照；源仓库中也有四鱼静态渲染与 OrbGlyph 运行测试。
- Aistudio Main 现有 `WaterWorldProductionOrb`；`ProductionShaderSource.kt` 当前 UV 写法为 `vUv = p * 0.5`。
- 同时仍有旧 `AIOrbCore.kt`、`OrbV3PhotoCompositeOverlay.kt`、`ProcessingWaterOrb.kt` 及其生产引用。此次没有改动这些产品文件。

## 未恢复的保全材料

共享工作区、当前可见仓库和分支中未找到：

- `Yujian_Orb_V21_Candidate` 与 `Yujian_Orb_V21_Audit`；
- 55 项已跟踪改动的 `preservation/manifest.json`、差异补丁及逐文件 SHA256；
- 2 个原始未跟踪文件；
- `ORB_IMPLEMENTATION_OWNERSHIP_MATRIX.json` 与 `GLYPH_PREWARM_82_ITEM_PRODUCTION_MATRIX.json`；
- 所述 109 项渲染模块测试/编译证据。

这些文件尚未恢复，因此没有删除、覆盖或重新制作原 Orb/Glyph 成果，也没有开始 P0 产品代码修改。恢复后应以当前 Main exact SHA 为基线，先逐项核对原清单、补丁、文件哈希和矩阵，再继续任务合同的产品阶段。
