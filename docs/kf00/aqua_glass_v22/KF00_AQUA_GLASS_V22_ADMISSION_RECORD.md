# KF00 Aqua Glass V2.2 — Scoped Admission Record

This file is the repository-side record of the owner authorisation for this round. It does **not**
modify, re-open or re-label any historical review status inside the frozen resource pack; the pack
stays as delivered.

## Authorisation

| Field | Value |
| --- | --- |
| authorised_by | repository owner `pan277942135` |
| authorisation_reference | 2026-12-16 owner instruction: *"Aqua Glass V2.2 … 资源版本已经冻结，授权进入开发，不再进行设计探索 … 本轮必须重新开发完整正常首页 … 严格按照附件执行 P0–P6 … 最终生成可安装 APK，由我进行华为真机高保真验收"* |
| goal_id | `KF00_AQUA_GLASS_V22_CLEAN_HOME_IMPLEMENTATION_V1` |
| goal_document | `KF00_Aqua_Glass_V2_2_CodeX_CLEAN_HOME_GOAL_V1.md` (supplied with the instruction) |
| branch | `codex/kf00-aqua-glass-v22-clean-home` |
| branch_base | `fa67c41b491ed97e6e71353a5bfad885cce87c31` |
| scope | P0–P6 of the goal document |
| main_writes | **FORBIDDEN** |
| force_push | **FORBIDDEN** |
| registration | `harness/SCOPED_BRANCH_ADMISSION.json` entry `codex/kf00-aqua-glass-v22-clean-home`, `status=ACTIVE` |
| admission check | `python3 scripts/validate_control_plane_admission.py` → `CONTROL_PLANE_ADMISSION=PASS` (`mode=EXPLICIT_SCOPED_BRANCH_ADMISSION`) |
| expires_on | 2027-01-31 |

## Why the base is not `main`

`main` (`8917fab`) does not contain `app/src/main/java/com/yujian/ai/ui/home/GeminiHomeResolvedGeometry.kt`
— the single pure card solver the goal document requires this round to inherit. `fa67c41b` is a
superset of `main` (it contains `100e024`, which merged `8917fab`) plus the already accepted R2.6
visual close-out and the V2.0/V2.1/V2.2 photo work. Basing the clean home there keeps the inherited
solver and photo planner available without inventing them again.

Consequences, recorded so nobody has to rediscover them:

* the candidate branch carries commits that are not on `main`; the eventual PR must state that
  explicitly instead of presenting itself as a `main`-only diff;
* the scoped admission entry lives on the candidate branch because writes to `main` are forbidden;
  the owner should merge/carry it to `main` when the branch is accepted;
* `MagicTouch`, recognition and detector work on `main` is untouched by this branch.

## Freeze guarantees

* The resource pack is used byte-identically: 37 admitted runtime candidates, no recompression, no
  recolour, no crop. Proven continuously by `AquaGlassFrozenAssetsTest` (SHA256 of every file vs the
  manifest, which itself carries the ZIP hash `f8d00ca8…57fa` and `PACK_INTEGRITY_PASS 239/239`).
* Nothing in the pack is re-authored; the only new binaries in the repository are the two official
  Noto Sans CJK SC 2.004 font files required by `FONT_SOURCE.md`.
* Empty state, KF01, recognition flow, detector and model assets are untouched.