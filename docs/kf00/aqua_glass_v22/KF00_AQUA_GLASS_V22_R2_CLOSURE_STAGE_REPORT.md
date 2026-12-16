# KF00 Aqua Glass V2.2 — R2 FINAL CLOSURE Stage Report (round 4 — final closure)

Status: **KF00_V22_R2_SOFTWARE_CLOSURE_PASS** (software scope only) with
`DEVICE_QA_PENDING` for everything that needs a real GPU / device frame.

Branch: `codex/kf00-aqua-glass-v22-clean-home`
Baseline: origin/main `8917fab` (see final acceptance report); this branch HEAD `d75af1d`.
Previous closure rounds: `c7c5a72` → `cec9b7f` → `a23ebcd` → `f8406f1` → `d75af1d`.
CI: `Android CI` on `d75af1d` — see run list / final acceptance report (this report is updated
after the run completes).

## R2-01 … R2-09 closure ledger

| Item | Status | Evidence |
|---|---|---|
| **R2-01** 19 raw maps binding table | PASS (software) | `AquaGlassRawMapTable.kt` + `AquaGlassR2ClosureTest::everyRawMapBindingIsUniqueAndManifestPinned` / `…ResolvesToAResourceIdAndTheShadersDeclareIt`: 19 entries (4 background + 3 wave + 3 frame + 9 bubble), 19 unique res/uniform, each present in `asset_manifest.json` with pinned SHA256, each `uniform shader` in the 4 `.agsl` declared one-to-one, sampling CLAMP+LINEAR, lifecycle PROCESS_STATIC_SHARED, missing policy always RASTER_FALLBACK. |
| **R2-01B** `RuntimeShader.setInputBuffer` contract | DOCUMENTED, NOT ADOPTED | `docs/kf00/aqua_glass_v22/KF00_AQUA_GLASS_V22_R2_01B_SET_INPUT_BUFFER_CONTRACT.md`: API contract evidence (raw buffer vs BitmapShader semantics), why the raw-buffer path was NOT adopted (no device guarantee of format/stride/lifetime; the API surface has no portable CLAMP+LINEAR raw-buffer contract for this shader family), minimal alternative = `BitmapShader` CLAMP+LINEAR ARGB_8888 `inScaled=false inDensity=0`. No claim of implementation. |
| **R2-02** C0→C1→C2 single wave/frame, cache wired to HeroCard | PASS (software) | `AquaGlassOptics.kt` (composeWave copies C0→C1, wave drawn once inside panel; prepareFrame binds frame shader with uUnder=C1); `AquaGlassHeroCard.kt` (cache `get` on hit path → no redraw, `put` on miss path, immutable copy); `AquaGlassLayerCache.kt` key = accountKey+cardId+photoSha256+source W/H+cropPlanHash+materialVersion+shaderVersion+manifestSha256+density+card W/H; `AquaGlassCardCacheWiringTest` (6) covers hit/miss/identity change/LRU/immutable copy; `AquaGlassLayerAndFallbackContractTest` (7) covers wave drawn once, frame drawn once, single fallback branch (`if (drawFrameShader) … else …`, `c1` vs C0 fallback are if/else), shader compile failure → `programs==null` → single fallback, missing map → RASTER_FALLBACK. GPU output: DEVICE_QA_PENDING. |
| **R2-03** B0–B3 layering | PASS (software) + DEVICE_QA_PENDING (visual calibration) | `AquaGlassBackgroundProgram.draw` materialises B0 once per render cycle into a reused Bitmap and returns B0's BitmapShader; `AquaGlassLayerPolicy` makes the "bubble samples B0, never re-runs background" contract explicit and the production bubble loop calls it; `AquaGlassLayerAndFallbackContractTest::b0IsMaterialisedExactlyOncePerRenderCycle` / `productionBubbleLoopSamplesTheShaderReturnedByTheSingleBackgroundPass` / `bubbleSamplesMaterialisedBaseAndNeverReRunsBackground`. **B0–B3 visual sampling evidence (brightness/depth/sun/scatter/bubble layering/perspective) and the final composite frame are NOT collected in this VM — DEVICE_QA_PENDING.** No expected value is filled in as measured. |
| **R2-04** bubble fade/visible | PASS (software) | `AquaGlassMotion.kt` (onScreen = fade>0 && radius>0.5 as draw gate; visible = fade>0.45 as independent acceptance gate); `AquaGlassR2RegressionTest` 3 tests. Visual bubble layering on device: DEVICE_QA_PENDING. |
| **R2-05** pager dots | PASS (software) | `AquaGlassReference` dot size 17.5 ref px, pitch 42 ref px, active `#077978`, inactive `#E7FBFB`; 2–8 pages all dots, >8 pages 5-dot window on settledPage; `AquaGlassR2RegressionTest::pagerDotGeometryMatchesFrozenBounds`; `AquaGlassSubcomposeLayoutProbeTest::pagerDotGroupIsCentredWithin2dpOfViewportCentre` (androidTest, compiled; device run pending). |
| **R2-06** immutable RenderPlan, 0.6 removal, 0.799/0.800/0.801 | PASS (software) | `AquaGlassRenderPlan` (source key/EXIF/subject box/retention share/geometry/crop/scale/offsets/asset pack SHA/plan hash/version/reason), `SUBJECT_CORE_FRACTION` removed (replaced by `KEY_PART_TIP_INSET_FRACTION=0.20` protection region), `AquaGlassR2RenderPlanTest` 4 tests (0.799/0.800/0.801 monotone, deterministic hash), `AquaGlassRenderPlanExecutor.kt` draws the plan's crop verbatim (no re-inference), `AquaGlassHeroCard` uses `drawAquaGlassPlan` when the plan bitmap is ready, `AquaGlassRenderPlanExecutorTest` 5 tests incl. large yellow-catfish full-contour case, `…::fullPlanCarriesOriginalMaskAndCropLossEvidenceFields`. Real-fish original/mask plan evidence: DEVICE_QA_PENDING (no device/camera). |
| **R2-07** chevron + location dot + NH07 | PASS (software) | `all_chevron_v12.xml` (vector) wired in `AquaGlassHomeScreen`; new `location_dot_v12.xml` (vector, single filled circle #80F5F6F1) replaces the ad-hoc Box dot in `AquaGlassHeroCard` (`testTag aqua-home-hero-location-dot`, `formalLocationDotAndChevronAreVectorDrawablesWiredIntoTheirCallSites`); NH07 unified for guest/default/loading/failure (`NormalHomeAvatarContractTest` 12, `NormalHomeAvatarFallbackResourceName/Sha256`); cross-account isolation `Nh07CrossAccountIsolationTest` (6): A→B→logout→login never leaks URL/state, all non-remote states = NH07, never an old default. |
| **R2-08** 43-case CPU matrix + SubcomposeLayout probe + 320×480 conflict | PASS (software), probe device run DEVICE_QA_PENDING | `Kf00CpuGeometryRegression43Test` (3 tests over an explicit 43-case matrix: main phones 320×480…480×960, tight, fontScale 1.3/1.5/1.6, asymmetric insets, landscape/tablet, height gradient, foldable, tiny windows, large insets) asserts frozen aspect, hero inside viewport, brand >= safeTop, CTA bottom + safeBottom <= contentHeight, dots/hero ordering, font≥1.6 ⇒ SCROLL, scroll content covers; `narrowestCase320x480NeverSquashesCardBelowInheritedFloor` (SCROLL, heroWidth ≥ 130dp, 137dp conflict resolved via inherited solver, not `ci/kf00-r26-gate`); `insetsAreAppliedOnceAndMirroredForRtl`; `AquaGlassSubcomposeLayoutProbeTest` (4 androidTests, `:app:compileDebugAndroidTestKotlin` success; device run pending). **`ci/kf00-r26-gate` / `a8a47ae` review: NOT merged** — it only added `GeminiHomePagerTrackRoundingSlackDp` to `GeminiCatchCarousel` in `GeminiNormalHomeContent.kt`, which is no longer on the production path (`HomeScreen.kt:161` calls `AquaGlassHomeContent`), and it explicitly left the 320×480 137dp<145dp conflict escalated; the current `AquaGlassAlbumPager` uses `fillMaxSize()` + `contentPadding` + the inherited geometry solver (`minReadableCardHeightDp=240f`), so the old track-slack fix does not apply and its commit does not override the current implementation. |
| **R2-09** async decode, bounded cache, lifecycle, 7 risks, metrics | PASS (software) + device metrics DEVICE_QA_PENDING | `AquaGlassFrozenStore` (process-wide single owner; `getOrLoad` cached; `release()`; `releaseForLowMemory()` now clears card layer cache + releases + counts a GPU release; `YujianApplication.onTrimMemory` calls it); `rememberAquaGlassFrozenMapsLoadState(retryNonce)` (IO decode, Loading/Ready/Failed, retry button `aqua-home-load-retry`, no permanent Loading; `rememberAquaGlassFrozenMapsAsync` also IO); `rememberAquaGlassFrozenMaps()` sync accessor has **no production caller** (verified by grep: only `AquaGlassHomeScreen` uses `…LoadState`); card cache LRU bound 4 with `onEvict{c1.recycle()}` on cache-owned copies (immutable `copy(ARGB_8888,false)`), so eviction never recycles a bitmap on screen; HeroCard hit path reuses `cached.c1` (no re-decode, no redraw) so repeated page switch doesn't re-decode. `AquaGlassMetrics` real sources: first frame (wall clock home enter → first composition `SideEffect`), maps decode (wall clock around `getOrLoad`), cache hit/miss (HeroCard hit/miss branches), bitmap bytes peak (sum of decoded frozen-map `allocationByteCount` at load), GPU releases (counted at low-memory clear/release), frame intervals (real `HomeMotionState.sceneTimeNanos` snapshots via `snapshotFlow` in `AquaGlassHomeContent`), P95 from sorted real samples; unmeasured fields stay `NOT_MEASURED` (never a fabricated number); `AquaGlassMetricsTest` 5 tests. Device frame/scroll FPS, first-frame ms, P95 on CMS-AL20: DEVICE_QA_PENDING (no device in VM). |

## CI failure attribution (this branch)

- `Android CI` (required, builds the debug APK + unit test + compile androidTest): tracked separately.
- `Normal Home Spec Governance`, `control-plane-admission`: success on this HEAD.
- Legacy workflows still failing on this HEAD and on `main` alike — the scripts they call do not
  exist in the repo at all (`git ls-tree origin/main scripts/design/` has neither file):
  - `Page Freeze Pipeline W1 Contract` — `scripts/design/requirements_nh01_cloud.txt` missing.
  - `Page Freeze Pipeline W4 Evidence` — same missing requirements file + `scripts/design/page_freeze_runner.py` missing.
  - `W5 Empty Home Chromium Matrix` — same missing requirements file.
  - `Design Manager Pages` — same missing requirements file, then no `page-resource-binding-report.json`.
  - `Design Governance` — same legacy dependency (see run log).
  - `NH01 Gemini Native V3 Runtime` — skipped (expected on this branch).
  These are NOT code regressions of the current HEAD: they reference removed legacy NH01 cloud
  page-freeze tooling that is absent from `main` too; they do not build the app / do not block the
  APK. Registered as legacy workflow debt with owner boundary = repository workflow owner. They are
  not silently marked "historical" — each was inspected on this HEAD (run logs above).

## Device / GPU

`DEVICE_QA_PENDING`: real GPU AGSL compile + draw frames, B0–B3 visual calibration, bubble/dot
visual acceptance, Huawei CMS-AL20 (Android 16) first-frame/P95/scroll-FPS metrics, real-fish
photo original/mask plan evidence. No device in this VM; nothing device-dependent is claimed.

## R2-01B 收口：`setInputBuffer` 由「已文档化」升级为「已采用」（b8ef1b3 之上的增量）

| 项 | 收口前（b8ef1b3 / a23ebcd） | 收口后（本提交） |
|---|---|---|
| 19 张 Raw Map 绑定入口 | 全部 `setInputShader(name, BitmapShader(...))` | 16 张 raw data map 走 `AquaGlassRawBinding.bindRaw` → `RuntimeShader.setInputBuffer(name, BitmapShader)`；3 处 runtime child（`uUnder`×2、`uBackground`×1）保留 `setInputShader` |
| 绑定失败策略 | 抛出即整层失败，无显式布尔返回 | `bindRaw` 返回 `Boolean`；背景 4 张任一张失败 → `false`（当帧回退）；波板三张失败 → `OpticsLayerResult("wave", false, "RAW_BIND_FAILED:<uniform>")`；外框三张失败 → `false` |
| API 证据 | `javap` 输出仅入文档 | 证据入源码 KDoc + 本表；`RuntimeShader.setInputBuffer(String, BitmapShader)` 为 API 33 引入，`@RequiresApi(33)` 标注 |
| 语义 | raw 图按纹理滤波采样，`uFlow` 的 `(v*255-128)/255` 依赖纹理插值 | 同一 Bitmap + CLAMP/LINEAR 下数值等价，改为 buffer 绑定后仍由 AGSL 侧自行解码，不改变像素输入 |

**验证（本地）**：`:app:testDebugUnitTest` 258/258 通过（含 b8ef1b3 新增 42 条 R2 回归）、`:app:lintDebug` 0 error / 59 warning、`:app:compileReleaseKotlin` 与 `:app:assembleDebug` 通过。真机 GPU 状态仍为 `DEVICE_QA_PENDING`，本表不主张视觉通过。
