# Aistudio source lock and disposition review

- Repository: `pan277942135/Yujian_App_Aistudio`
- Branch and source HEAD: `main` / `86ba5a89327c615932ba575184a2ab11aba789fe`
- Upstream static reference: `pan277942135/Yujian_App` at verified `main` commit `38e7230dfe6e5409c511bd41386d5f3af3cf0d56`
- Source lock: `/tmp/aistudio-source-lock-20261210T134724Z/`
- Locked paths: **514** (7 tracked modifications and 507 untracked additions)
- Backup archive SHA256: `c87350b7bbb4555c1ea1741f1b6224738b8031a1b0fb431f34d376c89c940019`
- Tracked patch SHA256: `59122310de6f649702448b8625104f33af6f48846294d603bb52ede0eba8c0df`
- Lock manifest SHA256: `55eec8caa2d4aad4285617e9b71fcdbc30698d9f4f8dc7508ce9c662d3ba00ce`
- Per-path source hash, classification, disposition and reason: [`AISTUDIO_SOURCE_LOCK_DISPOSITION_20261210.csv`](AISTUDIO_SOURCE_LOCK_DISPOSITION_20261210.csv)

## Disposition counts

- `ARCHIVE_SOURCE_AND_REBUILD_LOCALLY`: 2
- `HISTORICAL_REFERENCE_ONLY`: 4
- `KEEP_AND_LOCALIZE`: 17
- `KEEP_AND_REGISTER_AS_STATIC_REFERENCE`: 15
- `KEEP_AND_REGISTER_AS_STATIC_TOOL`: 2
- `KEEP_AS_EXTERNAL_STATIC_CONTRACT`: 17
- `KEEP_AS_UPSTREAM_STATIC_REFERENCE`: 457

## Rules applied

- Aistudio's six-layer control plane and admission/recovery scripts are localized to this repository.
- Project and Work state snapshots from Yujian are preserved under `harness/historical_references/yujian_app_20261210/` and replaced by state built only from Aistudio commits.
- Registered design systems, page references, Android integration contracts, and task definitions remain static upstream references. Any embedded Yujian CI/runtime IDs, PASS values, APK results, or issue links are historical source material and are not Aistudio acceptance evidence. The local Feature Matrix runtime status is set to `NOT_VERIFIED_IN_AISTUDIO`.
- The upstream runtime-resumption note, repository inventory snapshot, resource audit, and NH01 QA conclusion are kept only in the historical reference area.
- No Detector, Classifier, SlimSAM model, mask quality gate, FishPath, Orb waterlight, Result business logic, or R2.3 performance instrumentation source was changed during this import review.

## Existing control and page workflows reviewed

- `.github/workflows/control-plane-admission.yml` remains the single required six-layer admission workflow; its concurrency group is now Aistudio-scoped.
- `.github/workflows/design-manager-pages.yml` remains scoped to the local design manager and now points its active Pages URLs to the Aistudio repository path.
- `.github/workflows/swos-web-input-pack-live-audit.yml` was removed from the active Aistudio workflow set. Its job was hard-gated to `pan277942135/Yujian_App` and referenced `scripts/verify_swos_web_input_pack_live.sh`, which is absent from this checkout. Activating it here would run a Yujian-specific audit without its required script or authority.
- The remaining workflow references to the original repository are historical source references or backend/design URLs; they were not redirected mechanically.
