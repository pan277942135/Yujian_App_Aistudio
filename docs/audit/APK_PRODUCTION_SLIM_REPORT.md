# V3.2 APK production slimming

Measured by [CI run 50723610917](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/50723610917) for candidate `59b91851463afa9de5a81268b9d5c7f99f1dfbd9`. Full raw/compressed ZIP byte totals are in [measurement JSON](measurements/v32-apk-size-59b9185.json).

| Stage | Variant | APK bytes | Saved vs previous Debug | Source SHA | APK SHA256 |
|---|---|---:|---:|---|---|
| B0 | debug | 278,291,089 | — | `03c90a37e065fa5341782133cdfbdbdcee9323ca` | `64f0f03ad9582b3465dbd74a8eb075b0b65f5bb17f53e646a684060b5b34c2fc` |
| B1 | debug | 203,247,748 | 75,043,341 | `03c90a37e065fa5341782133cdfbdbdcee9323ca` | `6c6f929603d6e040328b328517bfb0ab486c4d14c714bc46fbdeacf47287bc00` |
| B2 | debug | 176,528,325 | 26,719,423 | `173b5861b3f894175ef2ed5e69065ab8c00fea47` | `5cfe3d7693a82d2d9aaeb04e1e10352b5a46ad22b81891f2235cf4c5069d0da1` |
| B3 | debug | 174,256,876 | 2,271,449 | `59b91851463afa9de5a81268b9d5c7f99f1dfbd9` | `895ad33127cecf47290147bd83679632baed3e2610cf0e8e781fc84858ba4ffb` |
| B4 | release | 87,297,209 | — | `59b91851463afa9de5a81268b9d5c7f99f1dfbd9` | `64ba748604f6ab5af37011fea95509a59d75620a5867abd514f325fdd99e9af6` |

B0 and B1 use the same isolated reconstructed pre-slim source with the latest Aqua Glass layout. B0 includes all ABIs and B1 selects ARM64. B2 restores eight deduplicated packaged files in a temporary candidate snapshot. B3 is the exact candidate Debug. The original B4 build lacked AndroidManifest.xml and resources.arsc and is INVALID. It must not be used as an acceptance APK. Subsequent builds use AGP's matching AAPT2 and require both entries. B4 is reported separately from Debug. Snapshot commits exist only in CI. Signing keys can differ between runs, so the APK SHA identifies each individual build.

The measured ARM64 Debug is 174.26 MB (decimal). The 87.30 MB B4 archive was invalid and is excluded from size conclusions. The Debug 150 MB target was not reached. Production models, native inference runtimes and frozen assets remain. No model was requantized and no production capability was removed to meet a size target.

## Resolved dependencies

The [benchmark artifacts](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/50723610917#artifacts) include the release runtime dependency tree and dependency insight for CameraX video, extended icons, ONNX Runtime, TensorFlow Lite and MediaPipe. CameraX video supports fish-memory capture. Extended icons are used by authentication and record screens. The inference runtimes have production callers. Release rules retain native entry points and the reflective MagicTouch engine; optional unused MediaPipe APIs are scoped in the R8 rules.

The [current benchmark workflow](https://github.com/pan277942135/Yujian_App_Aistudio/actions/workflows/v32-apk-size-benchmark.yml) validates the manifest and resource table before recording a stage. The release packaging diagnostic compares resource shrinking with the AGP-selected toolchain.

## Verification boundary

The final Main build has its own exact-SHA APK content audit and signing identity. Device rendering, Huawei ARM64 end-to-end timing and visual acceptance remain pending. SIX_SECOND_DEVICE_VALIDATION_PENDING.
