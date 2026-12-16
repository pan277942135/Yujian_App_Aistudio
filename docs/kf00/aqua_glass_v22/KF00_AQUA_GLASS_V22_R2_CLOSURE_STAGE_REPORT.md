# KF00 Aqua Glass V2.2 — R2 FINAL CLOSURE Stage Report (round 2)

Status: **V22_R2_INCOMPLETE** (software checks pass; GPU/device evidence and several R2 items still open).

Baseline: branch `codex/kf00-aqua-glass-v22-clean-home`, BASE `f680225`, previous HEAD `c7c5a72` (CI run 49692413249 success).

## Stage 1 — R2-01 / R2-02 (partial)

- R2-01A: added `AquaGlassRawMapTable.kt` — formal table of the 19 frozen raw maps (4 background + 3 wave + 3 frame + 9 bubble) with asset id, manifest res name, shader, uniform, channels/semantics, sampling (CLAMP+LINEAR), process-static lifecycle and missing-asset policy. Static fallbacks, brand, CTA art and shadows are excluded. Unit tests read `asset_manifest.json` and the 4 `.agsl` files directly and assert: exactly 19 unique res/uniform bindings, every one present in the manifest with mode RGB and role containing "raw data", every shader `uniform shader` declaration covered one-to-one (bubble variants ×3 depths).
- R2-01B: **not implemented** — raw maps still bind with `BitmapShader` (CLAMP, LINEAR, ARGB_8888, `inScaled=false`, `inDensity=0`) via `setInputShader`. `RuntimeShader.setInputBuffer` raw-buffer semantics were not verified against a device/API contract; no API evidence document produced yet.
- R2-02A: from round 1 (C0→C1 wave with uUnder=C0, frame uUnder=C1, text last, single fallback per layer).
- R2-02B: added `AquaGlassLayerCache.kt` — `AquaGlassCardCacheKey` (accountKey, cardId, photoSha256, source size, cropPlanHash, materialVersion, shaderVersion, manifestSha256, density, card px size) and bounded `AquaGlassLruCache` with eviction callback and hit/miss/put/eviction stats. Keys hold account isolation, material version and photo identity; tests cover equality/invalidation and LRU bound + eviction/clear callbacks. The key/cache is **not yet wired into HeroCard** (still Compose-state keyed).
- R2-02C tests: 19-map manifest match, uniform one-to-one, cache key isolation, LRU eviction. Missing: shader compile failure, runtime exception, missing-resource fallback, duplicate-draw, bitmap reuse tests; GPU output evidence.

## Stage 2 — R2-03: NOT DONE (B0 materialization, bubble sampling from B0, visual calibration, B0–B3 evidence).

## Stage 3 — R2-06: NOT DONE (immutable RenderPlan/planHash, removal of SUBJECT_CORE_FRACTION 0.6 gate, 0.799/0.800/0.801 tests, real-fish regression).

## Stage 4 — R2-07 / R2-08 (partial)

- R2-07: "全部" entry now draws the project vector `all_chevron_v12` instead of the U+203A text glyph; CTA maps stay undecoded. Not done: location marker icon, NH07 cross-account isolation tests.
- R2-08: from round 1 (removed `−200f` reservation, real horizontal insets, SCROLL content stacking). Not done: legacy 43-case CPU regression restore, SubcomposeLayout runtime probe, extended responsive matrix.

## Stage 5 — R2-09 (partial)

- Added `AquaGlassFrozenStore`: process-wide single owner of frozen maps, loaded on `Dispatchers.IO` through `produceState` (`rememberAquaGlassFrozenMapsAsync`), first frame shows base tint, one decode per process, manual `release()` recycles bitmaps. LRU cache utility added (above).
- Not done: wiring cache to HeroCard, decode/frame timing metrics, device first-frame/P95 collection.

## Stage 6 — verification

- Local JVM: `:app:testDebugUnitTest` 209 tests 0 failures 0 skipped; `:app:lintDebug` 0 errors 58 warnings; `:app:compileReleaseKotlin`, `:app:assembleDebug`, `:app:compileDebugAndroidTestKotlin` success.
- GPU/device: NOT MEASURED (no KVM/GPU; no device connection). Huawei CMS-AL20 acceptance: DEVICE_PENDING.
- CI for this HEAD and artifact IDs: see CI delivery message / evidence `ci/run.json`.
- Inherited failing workflows W1/W4/W5/Design Governance/Design Manager Pages: not root-caused this round (still OPEN, not claimed as historical).