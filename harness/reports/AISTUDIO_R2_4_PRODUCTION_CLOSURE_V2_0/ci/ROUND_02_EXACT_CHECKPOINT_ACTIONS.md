# Round 02 exact-checkpoint Actions evidence

- Repository: `pan277942135/Yujian_App_Aistudio`
- Main checkpoint: `d2dca2561138b291e7183d60d39252a79cada93e`
- Product implementation ancestor: `ba51d5a2e01cf17d5d013bbf4872df8ae37e82aa`
- Android CI Run [49258486908](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49258486908): `success`
- Admission Run [49258487006](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49258487006): `success`

## Android CI

Eight source module unit-test tasks passed: recognition-domain, recognition-runtime, application-core, waterlight-renderer, recognition-ui, recognition-result-components, recognition-result-ui, and app. Camera runtime harness contract tests passed. `assembleDebug`, Android runtime test APK compilation, packaged launcher/recognition/classifier/raster/Orb alpha/model trace checks, `lint`, Release Kotlin compilation, and artifact preparation/upload passed. The workflow log confirms APK SHA-256 `4a5061a2c72cfe8bb5e09eb1c6cf2edb675e1b58e8509a4598aa5db9674f0af2`, size `212270930` bytes, and embedded build SHA matching the checkpoint. The APK is an internal CI artifact only.

The aggregate number of individual test cases was not printed in available run/job summaries, so no aggregate count is claimed.

## Not run

API36/KVM preflights, Android runtime/smoke, visual evidence capture and physical-device jobs were skipped. Classify them `NOT_RUN`; this is not runtime or visual acceptance. Huawei validation remains scheduled once after Round 04.
