# V3.2 integration report

DB source: b686dcd887320642bbbf9a7114d1a78a38742d55. All 11 DB-only commits are retained by the two-parent integration merge. Original Main: e2e46bb249defd68177af87c46f78359d51e5ab6. Main at the last synchronization: 7fd5cfe41c6da54c4f6a83f8eef8c28b742b2043. Main design ZIPs and Aqua Glass layout are retained. No older DB branch was merged separately.

## Visual handoff

The source gate verifies the single draw of the ink name, 0.085/0.030 halo strokes, the 4*cardEase*(1-cardEase) envelope, 36 ms water exit and the V3.2 assets. Controller, handoff track, wave profile, FishRealm and fish-body tests run in the all-module suite. The frozen card coordinates are 0.064, 0.125, 0.938, 0.385. The Result geometry and actual pixel continuity require device visual validation. No new frame capture was performed.

## Result

The production scene uses the real recognition session. Receipt identity is checked before navigation. Result rendering holds the name until handoff, and failed receipt handling is explicit. Saved-result session cleanup is deferred until navigation leaves the result route. Bitmap ownership tests cover retained drawing references. Evidence export remains available.

## Performance

Historical DB S→O: shallows 3600 ms, deep 3670 ms. Historical SwiftShader T0→O: 7900–8075 ms. These figures are not a Huawei device measurement. Unified event timestamps and stage timing remain available for device validation. Frozen animation budgets are unchanged. SIX_SECOND_DEVICE_VALIDATION_PENDING.

## Software evidence

[Android CI 50734818468](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/50734818468) passed on 768d99964c2cf136062deab25d755d9acd334b8b. Nine source modules, 1004 tests, 0 failures, 0 skipped. Lint, Kotlin compilation, AndroidTest compilation and both APK content contracts passed. Runtime jobs were skipped as requested. The historical 361 DB checks describe the earlier DB evidence set and cannot be added to or equated with the 1004 Gradle unit tests. The same functional areas are exercised by the current FishScan, FishRealm, FishBody, navigation, bitmap and source-contract gates. No device or emulator was run.

See [No-Orb audit](DB_V32_NO_ORB_DEPENDENCY_AUDIT.md), [slimming report](../../audit/APK_PRODUCTION_SLIM_REPORT.md) and [model inventory](../../audit/PRODUCTION_MODEL_INVENTORY.md).
