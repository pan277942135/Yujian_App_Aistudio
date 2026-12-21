# V3.2 APK production slimming

Measured by [CI run 50731937839](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/50731937839) for candidate `de03dae6364137e429d39331c94bf19a4b8eb735`. Full raw and compressed ZIP category bytes and ABI totals are in [the measurement JSON](measurements/v32-apk-size-de03dae.json).

| Stage | Variant | APK bytes | Saved vs previous Debug | Source SHA | APK SHA256 |
|---|---|---:|---:|---|---|
| B0 | debug | 278,291,089 | — | `03c90a37e065fa5341782133cdfbdbdcee9323ca` | `62c3a9ef0a599b08752113da8557e71147cf4cf953aa152a7344b98e853a2787` |
| B1 | debug | 203,247,748 | 75,043,341 | `03c90a37e065fa5341782133cdfbdbdcee9323ca` | `a3e9740a9f82670bc1557d0905f30ec6eb595d8b5b04f42fbf11b61e92941bba` |
| B2 | debug | 176,526,769 | 26,720,979 | `adaf6b5bc7af254a7d9b3482e7063758b32ad0bf` | `971e9f1b0d6d9e1021e69de0820c45cea55270f167153e552270d1be234fe8c9` |
| B3 | debug | 174,255,276 | 2,271,493 | `de03dae6364137e429d39331c94bf19a4b8eb735` | `7ef6e98bb1175e728dc7485b6ed318b60947ba4fccc30b962b393d0a18264df9` |
| B4 | release | 121,670,723 | — | `de03dae6364137e429d39331c94bf19a4b8eb735` | `7df3792b486d1c1f00c5864d3ae96d92fd8274473263019ec9914892c6b3b123` |

B0 and B1 use the same isolated reconstructed pre-slim source with the latest Aqua Glass layout. B0 includes all ABIs and B1 selects ARM64. B2 restores eight removed duplicate or historical packaged files in an isolated candidate snapshot. B3 is the candidate Debug. B4 is the candidate QA Release with R8 and resource shrinking. The snapshot commits exist only on CI runners. B4 is a separate Release measurement and does not contribute to Debug savings.

The measured ARM64 Debug is 174.26 MB and the validated QA Release is 121.67 MB (decimal). Debug remains above the 150 MB target. The original 87 MB Release archive was missing AndroidManifest.xml and resources.arsc and was rejected. The AGP-selected AAPT2 build passes both checks. Production models, native inference runtimes and frozen assets remain. No model was requantized.

## Resolved dependencies

The [benchmark artifacts](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/50731937839#artifacts) include the release runtime dependency tree and dependency insight for CameraX video, extended icons, ONNX Runtime, TensorFlow Lite and MediaPipe. CameraX video supports fish-memory capture. Extended icons are used by authentication and record screens. The inference runtimes have production callers. Release rules retain native entry points and the reflective MagicTouch engine. Optional unused MediaPipe APIs are scoped in the R8 rules.

## Verification boundary

The final Main build requires its own exact-SHA APK content audit and signing identity. Device rendering, Huawei ARM64 end-to-end timing and visual acceptance remain pending. SIX_SECOND_DEVICE_VALIDATION_PENDING.
