# KF00 Aqua Glass V2.2 — Interface Inheritance Matrix

Goal: `KF00_AQUA_GLASS_V22_CLEAN_HOME_IMPLEMENTATION_V1`
Branch: `codex/kf00-aqua-glass-v22-clean-home` (base `fa67c41b`, see the delivery report for why)

The new NORMAL home is a from-scratch implementation, but **nothing that was already verified may be
re-invented**. This matrix records, interface by interface, what is inherited, what is additive, and
what is deliberately not reused.

## 1. Business entry point

| Interface | Location | Inherited | Change |
| --- | --- | --- | --- |
| `HomeScreen(...)` signature (20 params incl. `layoutVariant`, `initialSelectedCatchId`, `motionStateOverride`) | `app/.../ui/screens/HomeScreen.kt` | yes, byte-identical signature | NORMAL branch now calls `AquaGlassHomeContent(...)`; `GeminiNormalHomeContent(...)` is no longer referenced from any production call site |
| `statistics`, `recentCatches` supply | `YujianApp.kt` → `CatchArchiveState` | yes | untouched |
| `resolveHomeStatValues(statistics, catches)` | `app/.../ui/home/HomeStats.kt` | yes | reused verbatim, only the rendering is new |
| `onIdentify / onAlbumClick / onLoginClick / onSpeciesClick / onCatchesClick / onRecordDaysClick / onProfileClick / onCatchClick(id)` | `HomeScreen.kt` params | yes | every callback is wired to the same action; the album passes the real `recordId` |
| Empty state / KF01 | `HomeEmptyScene`, `EmptyHomeContent` | yes, untouched | out of scope for this round |

## 2. Geometry

| Interface | Inherited | Notes |
| --- | --- | --- |
| `resolveResolvedHomeGeometry(...)` — the single pure card solver | **yes** | Additive parameter `cardAspect: Float = GeminiHomeCardAspect`. The V2.2 hero is 555:744 = 0.745968, so the solver is *fed* the aspect instead of a second solver being written. Existing callers are untouched (default keeps 247:293). |
| `ResolvedHomeGeometry.cardWidthDp / cardHeightDp / scrollPolicy` | yes | The V2.2 page consumes `cardWidthDp` (hero width) and `scrollPolicy`; the page solver may not contradict it. |
| `GeminiHomeGeometrySpec` frozen constants | partially | Only used by the legacy path. V2.2 numbers come from `geometry_v22.json` and live in `AquaGlassReference`. |
| New: `solveAquaGlassLayout(...)` | additive | Lays out the V2.2 anchors (brand 181 px, stats baselines 412/458, album 588/580, hero 641, pager 1429, CTA 1470/1731) around the inherited card. It computes the CTA, panel, dots and the album row only. |

## 3. Photography and subject protection

| Interface | Inherited | Notes |
| --- | --- | --- |
| `RemoteImage(...)` incl. `smartFishPhoto`, `fishBoundingBox`, `fishSubjectAmbiguous`, `fishPhotoSourceVersion` | **yes** | The hero card renders the photo through the same loader (auth, cache, EXIF, orientation). |
| `FishPhotoCropPlanner` V2.2 (`SUBJECT_RETENTION_FILL_THRESHOLD = 0.80`, `largestCardRatioWindow`, `subjectRetention`) | **yes, unmodified** | The card media box is 555:744 minus the frozen 10 px inset, so the planner plans against the V2.2 aspect automatically. |
| `CatchCompositionHint.toFishPhotoBoundingBox()` | yes | unchanged mapping from the persisted composition hint. |
| New: `decideAquaGlassPhoto(...)` | additive probe | Calls the same `plan()` with the same inputs and derives `coverageCard`, `coverageMedia`, `subjectRetention`, `panelOcclusion` + the fill/keep mode. It is a *measurement and gate*, not a second crop solver — the pixels come from `FishPhotoCropPlanner` inside `RemoteImage`. |

## 4. Rendering / optics

| Asset or program | Use |
| --- | --- |
| `aqua_glass_v22.agsl` + `field_static_rgb`, `sun_add_rgb`, `flow_normal_atlas`, `flow_residual_atlas` | full-viewport background pass, uniforms exactly as bound in `shader_bindings_v22.json` |
| `bubble_refraction_v22.agsl` + `{near,mid,far}_{normal,material,transmission}` | seven bubbles sampled from the background shader; motion equation copied from `07_MOTION/motion.json` |
| `wave_frost_v22.agsl` + `wave_{material,normal,depth}` | wave information panel, `uUnder` = the card's own composited under-layer |
| `hero_optics_v22.agsl` + `frame_{material,normal,tint}` | card frame optics, same `uUnder` |
| RGBA fallbacks (`frame_fallback`, `wave_fallback`, `*_fallback` bubbles, `kf00_clean_plate_candidate`) | always drawn *under* the shader output, so a device that cannot bind a program still shows the authored glass instead of a hole |

Deviations, stated explicitly:

1. **`uUnder` scope.** The contract describes `hero_optics.uUnder` as "backdrop + photo + panel". The
   implementation snapshots *photo + band treatment only*; the panel is drawn before the frame and is
   composited by the screen, not re-sampled into `uUnder`. Reason: a per-frame offscreen capture of a
   Compose subtree is not verifiable in this VM (no `/dev/kvm`), and the frame art only has coverage
   on the outer rim, where the panel never reaches. Recorded as `OPTICS_UNDERLAY_SCOPE=PHOTO_ONLY`.
2. **Snapshot cadence.** The under-layer is captured once per settled card (after the photo decodes),
   not per frame. The photo and the card are static per page, so the optical result is identical and
   the memory cost stays bounded to one card-sized bitmap.
3. **Bubble sampling.** Bubbles evaluate the background *shader* directly instead of a cached
   background bitmap. Same pixels, no full-frame readback per frame.

## 5. Typography

| Interface | Inherited | Notes |
| --- | --- | --- |
| Noto Sans CJK SC 2.004 Regular/Bold | new binary, official release | `app/src/main/res/font/kf00_noto_sc_{regular,bold}.otf`, verified `name` family/version, 44 810 glyphs, SHA256 in the frozen-asset test; OFL text shipped in `assets/kf00/ag22/font/OFL_LICENSE.txt` |
| Sizes/colours | `typography/font_contract.json` | 25.26 / 12.41 / 20.55 / 12.84 / 11.13 / 26.54 / 11.56 / 9.42 / 14.55 sp and the `#0A565A…` palette, all in `AquaGlassReference` |
| Baseline placement | new helper `BaselineText` | positions by measured first baseline so `412 / 458 / 588 / 580 / 1229 / 1297 / 1337 / 1731` land where the master says |

## 6. Achievements

| Interface | Inherited | Notes |
| --- | --- | --- |
| `RemoteCatch` model (no bbox/mask field) | yes | stays authoritative; the album never invents geometry |
| `PresentationSanitizer.resolveTimestamp / formatDayLabel / sanitizeOptionalText` | yes | dates and locations are formatted by the existing sanitizer, never fabricated |
| New: `resolveAchievementCoverage`, `selectHomeAchievements` | additive | `FULL_VERIFIED / PARTIAL / UNKNOWN`, dedupe by `recordId`, max 8 cards, deterministic tie-break, scope-honest titles, `ACHIEVEMENT_HISTORY_BLOCKED` reason |

## 7. Deliberately not reused

| Item | Why |
| --- | --- |
| `GeminiNormalHomeContent` / `GeminiCatchCard` / old `HeroCard` / old background layers | explicitly forbidden: the V2.2 page must not be a re-skin with `if (v22)` branches. The file still compiles for other tests but is unreachable from `HomeScreen`. |
| `rememberGeminiNormalHomeRuntimeAssets` | no longer loaded by the NORMAL branch (saves the old bitmap set). |
| Any new backend endpoint | forbidden; coverage limits are surfaced instead. |