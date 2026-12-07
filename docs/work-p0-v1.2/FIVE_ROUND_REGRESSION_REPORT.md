# Five-round regression report

**State: `NOT_RUN` — zero of five API36 production cycles completed.**

No emulator or device was available. The five runs cannot be replaced with unit tests or APK compilation. The current local evidence is:

| Check | Result |
|---|---|
| `recognition-ui` JVM suite | 237/237 PASS |
| `app` JVM suite | 126/126 PASS |
| Targeted fixed-fixture tests | 2/2 PASS (included in 237) |
| Debug APK build | PASS |
| Release Kotlin compile | PASS |
| Lint task | PASS, warnings present |
| AndroidTest APK compile/package | PASS; instrumentation not executed |
| Fish-Mask host Robolectric suite | 38/39 PASS; 4-photo production path PASS. One `NativeLifecycleTest` reset assertion failed (expected EMPTY, observed PLAYING); no identical rerun. Initial Robolectric setup failures and final XML/log are retained. |
| API36 real detector/classifier/encoder/decoder/mask/path/gate/draw/result | NOT_RUN |
| Five continuous cycles / memory safety | NOT_RUN |

The Fish-Mask setup failures are not classified as recognition failures: Robolectric’s test JVM could not resolve its Maven repository. Full raw logs and XML remain in the Evidence ZIP.
