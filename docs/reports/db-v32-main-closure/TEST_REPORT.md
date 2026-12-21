# V3.2 software test report

[Android CI](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/50734818468) on 768d99964c2cf136062deab25d755d9acd334b8b: all 9 source modules, 1004 unit tests, 0 failures, 0 skipped. Lint, Kotlin compilation, AndroidTest compilation, Debug and shrunk ARM64 QA Release builds and packaged resource contracts passed.

| Earlier DB evidence | Integration verification |
|---|---|
| 361 reported gates | Historical DB evidence; a different counting scope from the 1004 Gradle tests. No aggregate equivalence is claimed. |
| Reveal controller, handoff track, wave profile | FishScanRevealControllerTest, FishScanHandoffTrackTest and FishScanWaveProfileTest |
| FishRealm and fish-body integrity | FishRealmCatalogTest, FishRealmCropTest, FishRealmSelectorTest and FishBodyIntegrityTest |
| Single ink, halo, 36 ms water exit, card geometry | scripts/verify_v32_fish_scan.py source checks and FishScan unit tests |
| Result navigation and bitmap ownership | FishScanNavigationOwnershipTest and RecognitionMaskBitmapOwnershipTest |
| Orb dependency and APK resources | scripts/verify_v32_fish_scan.py and scripts/verify_v32_production_slim.py, packaged assets and hashes |
| Device rendering and T0→O | Runtime jobs skipped. SIX_SECOND_DEVICE_VALIDATION_PENDING. |

The final Main exact SHA must have its own CI and APK audit.
