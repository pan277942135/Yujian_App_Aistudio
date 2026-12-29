# Android recognition flow · development and integration

Owner: Codex in an isolated worktree on `codex/fish-recognition-flow`. Task: `YUJIAN_FISH_RECOGNITION_FLOW`.
AI Studio and DB continue UI/UX on main. The app's main branch owns control, CI and accepted integration.
One long-lived task covers capture, real model inference, masks, reveal, realm rendering, editing, persistence and return.
Use the smallest possible shared-file changes. No redesign of home, gallery, stats or other pages.
No model replacement, upload of photos, safety-gate edits, release, forced updates or automatic main merge.

## Joint development · V9.1 and V10 R26.2

The owner authorizes concurrent development, joint QA builds and repeated fixes for these two stages on the exact task branch only. Use one sequenced writer. No separate stage branch. Later stages need new scope. Main owns this policy and its authorization digest.

### Inputs and precedence

Use pan277942135/Yujian_Visual_QA. Verify bytes, SHA256, archive paths, CRC and the included manifests before running tools. Read the full enclosed contracts. Keep the historical task IDs, handoffs and acceptance records as evidence only.

| Commit | Asset | SHA256 |
|---|---|---|
| 1161e9e06521cbdd25f339845ddb40984b57f530 | Yujian_R22_V9_Cloud_FINAL.zip | 00b32f3eb6c24714ef45dfb58f8892ed295c7825932b1f556821062e555d3183 |
| 35cbbd6f826f385d3a7ee52eb42791b6a983aff3 | Yujian_V91_Cloud_Kit.zip | 0c4593465419bcb9d207adb59a8e75707f404146168ff25f3bb2f025fadbd383 |
| 35cbbd6f826f385d3a7ee52eb42791b6a983aff3 | Yujian_V10_R262_01_Dev.zip | 9e70f21e48547b9708573b0d969b4477e9f8da30fdb176280c850a52a3ac9286 |
| 35cbbd6f826f385d3a7ee52eb42791b6a983aff3 | Yujian_V10_R262_02_Reveal.zip | 3fb60ebba4ab22dcd96bb71deebbdf64f94416a8a63747327216cef076c6d729 |
| 35cbbd6f826f385d3a7ee52eb42791b6a983aff3 | Yujian_V10_R262_03_BFace.zip | 8d79c08a77cd265a1ae321af790f88703da540286932b2826e64354a2a505771 |

Verify the embedded Yujian_R235_V10_Cloud_FINAL.zip at SHA256 afa505ca7a5520a9c84763da6876842b5e0f3954ab61cffb98141a888ca1b839 as the prior motion reference. A missing V8 handoff still requires a dependency audit and real baseline run. Keep any gaps pending.

For development only, this contract supersedes V9/V9.1 exclusivity and stop-at-V9 clauses, the prior R26.2 G0 handoff block, and historical start/recovery text that conditions branch work on final acceptance. Retain all safety, scope, visual, evidence, integration and release requirements. Report actual stage activity. Never overwrite a historical verdict.

### Development decisions per candidate

* V9_DEV_READY requires successful live admission below, verified V9 and V9.1 inputs, and preservation of original data, model, real Mask and safe fallback. Permits scope-limited fixes and QA.
* V10_DEV_READY requires the same admission and scope, verified V10 assets/tools, dependency review and an isolated QA path with safe fallback. It is independent of V9_RELEASE_READY and legacy V10_READY. Missing blind samples, hardware, production performance or an independent repair success does not block development. Run unaffected work when a particular input or test is blocked.
* Use QA switches, keep new production defaults off. First reproduce the old scene. Fix both directions on Result and Detail under the final page-space mask. Integrate the five paired scenes, viewer, motion and materials alongside V9.1 repairs. For an unsafe repair discard the suspect patch. Never animate an incomplete, unreliable or direction-ambiguous fish. Use a trustworthy static scene or original photo. Never use motion or effects to conceal defects.
* Use real API 36 baseline and candidate runs, browser comparisons, timed video, exact model output and saved-data recovery. Keep original failures, retries, missing counts and separate software, emulator, CI, hardware, blind and performance verdicts. Save private recovery notes outside the product tree every 15 minutes and before interruption. Recheck identity, policy and progress on resume. Deliver the exact candidate SHA, APK digest, ledgers, evidence, first failure and rollback per stage.

### Acceptance and release remain closed by default

* V9_RELEASE_READY requires verified signed V9/V9.1 handoff with matching source, build flags, APK, known issues, independent real occlusion repair, protected structures, persistence, visual, performance, blind and Huawei evidence. Legacy V10_READY=YES remains a verified V9 handoff fact only. Never infer it from DEV readiness, a CI pass, a sample or a template.
* V10_RELEASE_READY additionally requires V9_RELEASE_READY, explicit verified V9 handoff and all V10 gates on the release candidate, including zero mask leaks, correct head direction, coverage, persistence, timing, device and independent acceptance. Preserve all numeric limits in the pinned contracts including independent blind sets of at least 100 events across at least eight species under the stated separation rules. No synthetic replacements. No self-signing. Missing, failed or mismatched evidence keeps the affected release verdict NO.
* DEV permits no main promotion, default enablement, tag, distribution or publication. Manual integration review and separate explicit authorization remain necessary. N009 human authorization remains mandatory for release even after both readiness verdicts. This task grants neither integration nor release.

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

## CAPTURE_R27_FIX_01 · scoped R27 maintenance

The owner continues work on the same recognition branch while the Main team runs UI work. This is a separate development and QA scope for the existing R27 implementation. It extends the two historical development stages above. It does not reopen their acceptance, modify the current Main task, reset any failure or round budget, or authorize release. The earlier V9/V10 resources remain historical references for this maintenance. They need not be replayed to start R27 maintenance.

* Use the same task ID, exact branch, latest Main authorization, single writer, daily admission and integration rules. The minimum reviewed Android base is aa6846639b579649f6df993ec08ff2c23a6b8a53. Preserve later Main changes. Obtain the reference from pan277942135/Yujian_Visual_QA at aab7e3c4b0fa45de4a41539f47272777e25dd73c under CAPTURE_R27_FIX_01. Verify Yujian_CAPTURE_R27_FIX_01_Kit.zip SHA-256 23e22905ea5d531f01e817ad64ca74d52de3cf233458f521115c431789e9ee0b and the internal checksums. Use its P0 requirements, evidence and cases. This Main contract assigns their implementation to the registered branch and overrides any prior instruction to edit Main or to commit reports outside the authorized paths.
* Exercise the journey from all three capture entries through inference, verified masks, presentation, handoff, result, save and return. Prioritize visible, safe primary-fish movement and a single safe original-photo projection from the first visible frame. Keep the existing R27 product path, default switches, model weights, safety gates, confidence, privacy and identity intact. Changes are limited to scoped recognition fixes and connected tests within the existing file allowlist. Reserve the Home, Detail, app host, shared shutter, saved-photo crop and UI integration changes for Main. Coordinate any shared dependency before writing. Only Main changes policy or checkpoints.
* Reproduce first. Separate display safety, repair, heading, motion, light source, lock adoption and measured on-screen evidence. Log the first failing condition and measured values. Never promote unsafe masks to motion, hide a reframe by delaying first draw, or count shutter effects as swimming. Controlled inputs and CI builds cannot sign off a phone. Report missing original captures separately.
* Prefer hosted build checks and isolated offline replay while Main uses the VM. No competing VM measurements, shared emulator modification, new cloud allocation, automatic Main merge or release. Preserve private checkpoints and the inherited FLOW_R2 diagnosis. Use only permitted targeted verification until there is capacity for an authorized full round. Do not reuse the UI task's budget.
* R27_FIX_01_DEV_READY denotes a development candidate with source-bound scope and software checks. Report device, motion, timing, regressions and missing cases independently. A development result cannot stand in for acceptance. No new release verdict is introduced. Preserve manual integration review and N009.
