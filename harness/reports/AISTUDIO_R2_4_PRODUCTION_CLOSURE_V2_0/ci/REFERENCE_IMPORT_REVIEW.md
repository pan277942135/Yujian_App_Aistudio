# External Reference Import Review

## Scope

- Aistudio Main at review start: `47d5563bd6d86df8ea5e1115e4b0f7c79870ace7`.
- Static design/governance source: `pan277942135/Yujian_App@38e7230dfe6e5409c511bd41386d5f3af3cf0d56`.
- 73 files were retained after target-path and dependency review. Each source Git blob was fetched from the named commit and compared with its Aistudio target: 72 are byte-identical and one Python validator has only two trailing spaces removed after `git diff --check`. See the per-file source/target hashes in the manifest.
- Per-file source path, Git blob, SHA-256, size, category, and use are in [REFERENCE_IMPORT_MANIFEST.json](REFERENCE_IMPORT_MANIFEST.json).

## Disposition

| Category | Files | Decision |
|---|---:|---|
| `ci_or_provenance_verifier` | 18 | Retain; referenced by an Aistudio validator, workflow, runtime harness, frozen design input, or license/notice check. |
| `runtime_harness_or_design_verifier` | 30 | Retain; referenced by an Aistudio validator, workflow, runtime harness, frozen design input, or license/notice check. |
| `static_design_or_license_authority` | 25 | Retain; referenced by an Aistudio validator, workflow, runtime harness, frozen design input, or license/notice check. |

## Workflow and source changes reviewed

- Updated Android CI from JDK 17 to the project-required JDK 21.
- Android CI no longer calls the upstream-only `verify_yujian_resource_package.py` or `verify_lake_glass_route_coverage.py`, and no longer materializes the unrelated NH01 extraction ZIP. These inputs and scripts are not Aistudio build inputs; the lake glass Android packaging verifier is retained and run.
- Updated detector bootstrap to accept Aistudio Main-committed ONNX, metadata, and pipeline contract when the optional bundle ZIP is absent, with frozen ONNX SHA, model/dataset version, and pipeline-version checks. The full production-detector verifier still runs.
- Narrowed push path filters for upstream design-manager and page-freeze workflows to their owned Aistudio workspaces and contract validators so restoring static home/Orb assets does not invoke unrelated upstream project pipelines. Manual dispatch remains available.
- No Detector, Classifier, model, Mask quality gate, FishPath, Orb runtime, Result business code, or R2.3 performance acceptance code was changed.

## Excluded upstream-only state

- No `PROJECT_MASTER_STATE`, `WORK_EXECUTION_STATE`, feature/task runtime state, PASS/ACTIVE/RUNNING marker, environment secret, or device evidence was copied from the external design reference.
- The upstream lake-route coverage verifier and resource-package materializer were excluded from Aistudio Android CI because they depend on the source repository’s dynamic route map/resource-package authority and are not consumed by this Aistudio APK build.
- This disposition does not claim any device runtime or emulator result. Device-only gates remain pending where `/dev/kvm` or Huawei CMS-AL20 access is unavailable.
