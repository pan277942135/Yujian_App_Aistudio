# KF00 V2.1 专项 B｜临时分支授权记录（审计用）

- Goal：`YUJIAN_KF00_V2_1_PRODUCTION_VISUAL_QUALITY_B_V1`
- 分支：`codex/kf00-v2.1-visual-quality-b-v1`（自 `bb5643d` 起）
- 治理现状（`CONTROL_PLANE_REGISTRY.yaml`）：
  - `product_branch_rule: main is the only writable Aistudio product-development line`
  - `allowed_branch_local: []`
- 授权来源：仓库 owner（`pan277942135`，token `admin=true`）在本轮对话中**明确指定**使用独立分支
  `codex/kf00-v2.1-visual-quality-b-v1`，并要求"未经华为真机验收不得合入 Main"。
- 处理方式（最小改动）：
  1. 不修改任何控制面 YAML / 状态文件，避免虚构 Work 状态或破坏 validator；
  2. 仅在本分支新增 `KF00_B/` 审计目录登记本授权；
  3. 合入 Main 时再按六层控制面规则补登记，并结束本临时授权。
- Admission：`python scripts/validate_control_plane_admission.py` → `CONTROL_PLANE_ADMISSION=PASS`
  （在 `b8969d7` 与 `bb5643d` 两处均执行通过）
- 结论：`KF00_B_BRANCH_ADMISSION=PASS_WITH_OWNER_AUTHORIZATION`
