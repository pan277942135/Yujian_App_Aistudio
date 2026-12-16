# KF00 Aqua Glass V2.2 — DB R2 FINAL Delivery Report (software closure)

Task: KF00_AQUA_GLASS_V22_DB_R2_FINAL_EXECUTION
Branch: `codex/kf00-aqua-glass-v22-clean-home`
HEAD: `d75af1d` (parents `f8406f1` → `a23ebcd` → `cec9b7f` → `c7c5a72` → BASE `f680225`)
Status: **KF00_V22_R2_SOFTWARE_CLOSURE_PASS** for the software scope; `DEVICE_QA_PENDING` for
GPU/device evidence (real AGSL frames, B0–B3 calibration, device metrics, CMS-AL20 visual).

## What changed across the R2 closure commits

| Item | Change | Files | Verification |
|---|---|---|---|
| R2-01 | 19 raw maps binding table (4 background + 3 wave + 3 frame + 9 bubble), manifest SHA pinned, uniform one-to-one, CLAMP+LINEAR, missing policy RASTER_FALLBACK | AquaGlassRawMapTable.kt | AquaGlassR2ClosureTest 2 tests |
| R2-01B | `RuntimeShader.setInputBuffer` API contract evidence; NOT adopted; BitmapShader CLAMP+LINEAR is the minimal alternative | docs/.../R2_01B_SET_INPUT_BUFFER_CONTRACT.md | document only (no implementation claim) |
| R2-02 | C0→C1→C2 with single wave/frame; card layer cache wired into HeroCard (hit = no redraw, miss = compose + put copy); key carries account/photo/plan/material/shader/manifest/density/size; LRU bound 4 with evict recycle | AquaGlassOptics.kt, AquaGlassHeroCard.kt, AquaGlassLayerCache.kt | AquaGlassCardCacheWiringTest (6), AquaGlassLayerAndFallbackContractTest (7), AquaGlassR2ClosureTest (cache key/lru) |
| R2-03 | B0 materialised once per render cycle into a reused Bitmap; bubbles sample B0's shader (never re-run background); explicit `AquaGlassLayerPolicy` used by the production bubble loop | AquaGlassOptics.kt, AquaGlassLayerPolicy.kt, AquaGlassHomeScreen.kt | AquaGlassLayerAndFallbackContractTest (B0 once/bubble never re-runs); **visual B0–B3 calibration & sampling evidence = DEVICE_QA_PENDING** |
| R2-04 | bubble draw gate `onScreen` (fade>0, radius>0.5), `visible` (fade>0.45) independent acceptance gate | AquaGlassMotion.kt, AquaGlassHomeScreen.kt | AquaGlassR2RegressionTest |
| R2-05 | pager dots 17.5 ref px, pitch 42 ref px, active #077978 / inactive #E7FBFB, 2–8 all dots, >8 5-dot window on settledPage, centred | AquaGlassReference.kt, AquaGlassHomeScreen.kt | AquaGlassR2RegressionTest, AquaGlassSubcomposeLayoutProbeTest (compiled androidTest) |
| R2-06 | immutable `AquaGlassRenderPlan` + stable planHash; `SUBJECT_CORE_FRACTION=0.6` removed; 0.799/0.800/0.801 tests; executor draws plan crop verbatim (no second inference); HeroCard uses the executor when the plan bitmap is ready | AquaGlassRenderPlan.kt, AquaGlassPhotoPolicy.kt, AquaGlassRenderPlanExecutor.kt, AquaGlassHeroCard.kt, RemoteImage.kt | AquaGlassR2RenderPlanTest (4), AquaGlassRenderPlanExecutorTest (5), AquaGlassR2ClosureTest (threshold tests) |
| R2-07 | `all_chevron_v12` vector for "全部"; new formal `location_dot_v12.xml` vector replaces the ad-hoc Box dot (`aqua-home-hero-location-dot`); NH07 unified guest/default/loading/failure; NH07 cross-account isolation suite | res/drawable/location_dot_v12.xml, AquaGlassHeroCard.kt, AquaGlassHomeScreen.kt | NormalHomeAvatarContractTest (12), Nh07CrossAccountIsolationTest (6), AquaGlassLayerAndFallbackContractTest (icon wiring test) |
| R2-08 | explicit 43-case CPU geometry matrix + 320×480 inherited-floor test + RTL/inset mirror test; SubcomposeLayout measured probe (4 androidTests) | Kf00CpuGeometryRegression43Test.kt, AquaGlassSubcomposeLayoutProbeTest.kt | 3 CPU tests pass; androidTest compiled (`:app:compileDebugAndroidTestKotlin` success), **device run = DEVICE_QA_PENDING**; `ci/kf00-r26-gate`/`a8a47ae` NOT merged (path no longer production; 320×480 conflict escalated there is resolved by the current inherited solver) |
| R2-09 | async decode via LoadState (Loading/Ready/Failed + retry, no permanent Loading), store single owner, card cache bounded LRU, low-memory clears card cache + releases, measured metrics with NOT_MEASURED honesty | AquaGlassAssets.kt, AquaGlassMetrics.kt, AquaGlassHomeScreen.kt, AquaGlassHeroCard.kt, YujianApplication.kt | AquaGlassMetricsTest (5), AquaGlassFrozenAssetsTest (4), AquaGlassCardCacheWiringTest (6) |

## Verification (this VM, JVM only; no KVM / no device)

- `:app:testDebugUnitTest --tests "com.yujian.ai.ui.home.*"` — 192 tests, 0 failures, 0 errors
  (XML under `app/build/test-results/testDebugUnitTest`, includes all aquaglass tests,
  Kf00CpuGeometryRegression43Test, Nh07CrossAccountIsolationTest, NormalHomeAvatarContractTest).
- `:app:compileDebugKotlin` — success; `:app:compileDebugAndroidTestKotlin` — success.
- CI `Android CI` on `d75af1d` — see run list / final acceptance report (build job + unit test +
  compile androidTest). Legacy workflows (W1/W4/W5/Design Manager Pages/Design Governance) fail
  because their required scripts (`scripts/design/requirements_nh01_cloud.txt`,
  `scripts/design/page_freeze_runner.py`) do not exist in the repo at all — on main too (verified
  `git ls-tree origin/main scripts/design/`); they are not code regressions of this HEAD and do
  not block the APK. Registered with owner = repository workflow owner.

## Not measured / device pending

- Real GPU AGSL compile/draw frames, B0–B3 visual calibration (brightness, depth, sun, scatter,
  bubble layering, perspective) and the final composite evidence — DEVICE_QA_PENDING.
- Huawei CMS-AL20 (Android 16) metrics: first-frame ms, maps decode ms, cache hit rate, scroll FPS,
  P95 frame time, bitmap peak, GPU release — DEVICE_QA_PENDING (AquaGlassMetrics records the real
  source on device; unmeasured values stay NOT_MEASURED).
- SubcomposeLayout probe and RenderPlan real-fish evidence require a device — DEVICE_QA_PENDING.
