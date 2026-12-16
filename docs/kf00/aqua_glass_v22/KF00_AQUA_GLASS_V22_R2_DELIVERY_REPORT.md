# KF00 Aqua Glass V2.2 — DB R2 FINAL Execution Report (partial iteration, honest status)

Task: KF00_AQUA_GLASS_V22_DB_R2_FINAL_EXECUTION
Branch: codex/kf00-aqua-glass-v22-clean-home
BASE: f68022514b5fd38f34c15d55a8676dbcb19a42ab (product commit 11c0462)
Status: **V22_R2_INCOMPLETE** (code compiles, software checks pass, but R2-01/02/03/06/09 are only partially implemented and no device/GPU evidence exists).

## Done in this commit

| Item | Change | Files | Verification |
|---|---|---|---|
| R2-02 (partial) | Removed the two identical `uUnder` readers. Card optics now runs an offscreen C0→C1→frame chain: `composeWave` copies C0 to C1, draws the wave shader with `uUnder=C0` inside the panel rect only; if wave fails, the frozen RGBA wave map is composited into C1 once. `prepareFrame` binds the frame shader with `uUnder=C1` (includes panel). The screen draws either C1 + frame shader OR C1 + frame fallback, never both. `drawWave/drawFrame` boolean results are now consumed; a false result overlays the frozen fallback in the same frame. | AquaGlassOptics.kt, AquaGlassHeroCard.kt | compile + unit tests; GPU output NOT VERIFIED on device |
| R2-04 (partial) | Bubble draw gate switched from `visible` (fade>0.45) to continuous `onScreen` (fade>0, radius>0.5); `visible` stays as the independent acceptance gate. | AquaGlassMotion.kt, AquaGlassHomeScreen.kt | AquaGlassR2RegressionTest: 0/.10/.25/.44 drawn, .44 not counted, .45 not counted, .46 counted |
| R2-05 (partial) | Pager dot size 12→17.5 ref px, pitch 30→42 ref px (≈7.49dp / 17.98dp at 360dp). Colors: selected `#077978` solid, unselected `#E7FBFB` (replaces the translucent dark teal). Layout uses `groupWidth=(n−1)·pitch+d`, `startX=safeCenterX−groupWidth/2`. 2–8 pages show all dots; >8 uses a 5-dot window following `settledPage`. | AquaGlassReference.kt, AquaGlassHomeScreen.kt | AquaGlassR2RegressionTest::pagerDotGeometryMatchesFrozenBounds |
| R2-07 (partial) | Removed the unused `ctaCrystal` / `ctaHighlight` decodes from the home frozen-map loader (files remain in the asset manifest). | AquaGlassAssets.kt | compile |
| R2-08 (partial) | Removed the `viewport − insets − 200f` reservation: available card height is now derived from frozen anchors (album row bottom + hero bottom gap). `horizontalSafeInsetDp` now receives the real left/right window insets (RTL-aware). SCROLL mode lays out CTA/pager in content coordinates (never pinned to viewport bottom) and `contentHeight = max(ctaBottom + safeBottom + breath, heroBottom)`. | AquaGlassHomeScreen.kt, AquaGlassLayout.kt | AquaGlassR2RegressionTest::shortScreenScrollNeverOverlapsHeroPagerCta (320×480, top=24, bottom=16, fontScale=1.3); AquaGlassLayoutTest updated to accept SCROLL branch |

## Not done (remaining blockers)

- R2-01: raw maps still bind through `setInputShader(BitmapShader)` — `RuntimeShader.setInputBuffer` raw-buffer binding was NOT implemented; no binding table / 19-input check; no missing-map/uniform-error tests.
- R2-02: cache key is still keyed by Compose state (recordId/size), not the full owner/planHash/material-version cache; no C0/C1 sample evidence.
- R2-03: background still renders one pass; bubbles still evaluate the background shader directly (no materialized B0); no B0–B3 layer sampling or brightness calibration.
- R2-06: no immutable production plan with stable `planHash` executed by the renderer; `SUBJECT_CORE_FRACTION=0.6` still present; no 0.799/0.800/0.801 test set.
- R2-07: "全部" chevron still a text glyph; location marker icon not replaced; NH07 cross-account isolation tests not added.
- R2-08: no SubcomposeLayout measured probe; legacy 43 CPU cases still not located.
- R2-09: synchronous decode still in `remember`; no bounded background decode, cache metrics, frame timings; CI run for this HEAD pending.

## Local verification (this VM, JVM only; no KVM / no GPU)

- `:app:testDebugUnitTest` — 205 tests, 0 failures, 0 skipped (XML in app/build/test-results).
- `:app:lintDebug` — 0 errors, 58 warnings.
- `:app:compileReleaseKotlin` — success.
- `:app:assembleDebug` — success (local debug APK is NOT the delivery artifact; only CI APK counts).
- `:app:compileDebugAndroidTestKotlin` — success.

Real GPU/shader output, device frames and Huawei CMS-AL20 visual acceptance: NOT MEASURED / DEVICE PENDING.