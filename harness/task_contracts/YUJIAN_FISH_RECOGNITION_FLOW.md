# Android recognition flow · development and integration

Owner: Codex in an isolated worktree on `codex/fish-recognition-flow`. Task: `YUJIAN_FISH_RECOGNITION_FLOW`.
AI Studio and DB continue UI/UX on main. The app's main branch owns control, CI and accepted integration.
One long-lived task covers capture, real model inference, masks, reveal, realm rendering, editing, persistence and return.
Use the smallest possible shared-file changes. No redesign of home, gallery, stats or other pages.
No model replacement, upload of photos, safety-gate edits, release, forced updates or automatic main merge.

## Stage handoff

* Start V9 only. Use the fixed QA repo pan277942135/Yujian_Visual_QA commit 1161e9e06521cbdd25f339845ddb40984b57f530.
  Yujian_R22_V9_Cloud_FINAL.zip SHA256 00b32f3eb6c24714ef45dfb58f8892ed295c7825932b1f556821062e555d3183.
  Verify the ZIP and manifest, then read the full enclosed contract. Use its visual, test and performance requirements.
  A missing V8 handoff can be replaced by an explicit dependency audit and real baseline run.
  Record historical gaps as pending. Do not reuse earlier acceptance.
* V10 requires separate stage instructions and verified V9 handoff with V10_READY=YES.
  Yujian_R235_V10_Cloud_FINAL.zip SHA256 afa505ca7a5520a9c84763da6876842b5e0f3954ab61cffb98141a888ca1b839.
  Subsequent stages need explicit scope. No new branch or task ID per stage.
* Collect real API 36 emulator baseline and candidate runs, timed video, browser comparison, model output,
  saved data, and distinct hardware, blind sample and performance evidence. No CI-only visual pass.
  Record recovery notes outside the product tree every 15 minutes and before interruption.
  Deliver an exact-head APK digest, ledger, first failure, evidence and rollback per stage.

## Daily checks and integration

After fetching main and the task remote, run from the clean task worktree:

```sh
python3 scripts/validate_control_plane_admission.py --task-id YUJIAN_FISH_RECOGNITION_FLOW --base-main-sha "$(git rev-parse origin/main)" --head-sha "$(git rev-parse HEAD)"
```

For daily development the baseline is the unique common ancestor with current main.
An advance on main may be tolerated only with unchanged trusted policy, an in-scope branch diff,
no shared changed paths and exact main and candidate identity. Keep dynamic main state unchanged at the baseline.
Read the latest main state from origin/main. A development pass cannot authorize integration.
An ordinary merge from main preserves history. Stop on shared conflicts and coordinate ownership.
For handoff to main synchronize latest main, repeat the command with --integration,
run complete impacted tests and review exact candidate CI. A PR to main enforces integration checks.
Never merge automatically. After approved integration update main state separately and recheck main.
Use a history-preserving merge so the same branch remains usable for subsequent stages.
