# YuJian AI Orb Core V1

**Component ID:** `intelligence.ai_orb_core`  
**Version:** V1 · **Status:** REVIEW  
**Registry boundary:** Candidate only. The frozen `Component_Registry_V3_FINAL.json` remains unchanged until product-owner visual acceptance.

## Identity and four supplied visual assets
AI Orb is YuJian's brand-level visual representation of intelligence: a transparent lake-water glass core, internal refraction, restrained sunlight-gold highlights, lake-blue water light and muted aquatic-green life ribbons.

- **Asset 01 — Transparent lake-water glass sphere:** visual master reference for the Orb core (1254×1254 RGBA; SHA-256 `2773e4628ff6132605314693742488542c3e70fd04b581d8825dd13cea0067ee`).
- **Asset 02 — Transparent glass-water camera ring:** activated capture visual and the first stage of Button Morph (1254×1254 RGBA; SHA-256 `9c24d789078a83e9cf3eb16aa7e558eac8f23e4fd8de14ea0ab3116e427dbe13`). Existing Android WebP derivative is 384×384 RGBA at `recognition-ui/src/main/res/drawable-nodpi/capture_button_main_v1.png`, SHA-256 `f8114d5d6d1b2211ce3527e849b07ed9434d8d102f88b247bac28aa2eaea870a`.
- **Asset 03 — Emerald star-lit flowing crystal sphere:** motion/space reference only (1254×1254 RGB; SHA-256 `910d15313b39ee2afa277356c46290e2cb7739b80a60e9ab4efaa14a29d74122`). Do not use its baked dark background or detached bokeh as runtime layers.
- **Asset 04 — Home lake-fishing scene:** page composition and environment reference only (941×1672 RGB; SHA-256 `f6ddf1bf27319b08c43c4becdb8179dbf8f643fae7d58077b5ebf69a9cf7defd`).

The Home/Capture idle control remains the separately frozen Primary Capture Button V1.1. Asset 02 is not a second navigation button; it is the activated visual used at the beginning of the 900ms camera-shutter-to-Orb transition.

## Ownership
AI Orb owns its shared renderer, visual state model, time-derived motion frame, transparent core raster, internal refraction and front/rear ribbon rendering. Page hosts own navigation, CameraX/Gallery, the single PhotoSession and original photo, the 700ms photo transform, recognition/model events, trusted Mask/Contour gates and result routing. AI Orb never owns inference or business state.

## Cross-page behavior
- Home/Empty/Normal: frozen Primary Capture Button V1.1; click navigates to Capture; no Orb Morph on Home navigation.
- Camera Capture Ready: same frozen idle artwork and existing touch/haptic behavior.
- KF01 Camera capture success → Processing: execute the frozen T01–T05 camera-button-to-Orb morph from the current KF01 capture-button visual.
- KF01 Gallery selection success → Processing: execute the same T01–T05 morph from the same capture-button visual; do not synthesize a camera-shutter event or shutter haptic.
- Cancelled/failed capture or gallery selection remains in Capture Ready and must not create a partial Orb.
- Processing: Photo Morph and Orb Morph run in parallel from the same stable photo-frame clock and the same PhotoSession; inference must not wait for the visual transition.
- Processing → Result: consume existing real-result completion/contraction and hand off to RR09; do not add a delay.
- Result: Orb is hidden and never morphs back into a camera button during successful flow.


## Current product-owner visual contract update (2026-12-13)

The following decisions supersede conflicting legacy cross-page behavior above and are the current product-level source of truth for KF01–KF03. They do not change the component registry status (`REVIEW`) and do not claim production runtime acceptance.

### KF01 → KF02 Button Morph

- The five-frame sequence `T01–T05` is frozen as a visual transition sub-sequence; it does not add a new main KF number.
- T01 is the exact frozen KF01 camera-button endpoint; T05 is the exact frozen KF02 AI Orb endpoint.
- Both successful Camera capture and successful Gallery selection from KF01 trigger the same morph.
- Gallery selection must not fabricate a shutter event or shutter haptic.
- Cancel/failure leaves the user in Capture Ready.
- The frozen decision is the five-frame visual order and endpoint identity, not an exact duration.
- This README historically recorded a 900ms Orb morph and a 700ms Photo Morph. Those are existing implementation/documentation values pending audit, not newly frozen product timing. A previously discussed 600ms value is also only an initial visual proposal. Do not change runtime duration until the unified clock and actual renderer are measured.
- Photo Morph and Orb Morph share the same PhotoSession and timebase; model inference runs in parallel.

### KF02 → KF03

- KF02 is the stable photo + fully established Orb state.
- KF03 is designed directly on the KF02 V2.2 page master. KF02 owns all page composition, layout, photo, typography, Orb geometry, base material and visual hierarchy; KF03 is only a controlled motion state of existing KF02 Orb content.
- The KF03 first frame must match KF02 under the same device and viewport. Only approved Orb motion regions may change; background, photo, card, title, status copy and layout remain fixed.
- Do not add new UI, new Orb entities, new page artwork or a standalone KF03 static image. If an object is absent from the frozen KF02 source/layered assets, register the discrepancy rather than inventing it.
- KF03 product stage name is `ORB_RUNNING`: Core and Resident continue running from T05 without a second wake/activation animation or motion-phase reset.
- L1 Core and L2 Resident run continuously. L3 Task Energy remains disabled until KF04.
- No Orb-to-photo beam, perimeter arrival, scan line, BBox or fish contour is allowed in KF03.

### Legacy code and asset audit

- Current source still contains technical identifiers such as `RecognitionSceneStage.ORB_WAKE`, `OrbWakeBreathReleaseV11` and `ORB_WAKE_VISIBILITY`. Treat these as legacy implementation identifiers pending a full call-site, log, test, serialization and Evidence-consumer audit. Do not delete or rename them blindly; they must not be exposed as a second user-visible wake phase.
- The frozen KF01 button and KF02/T05 Orb are the visual authorities. Existing Asset 02 or `processing_water_core_v1.webp` may only be used after proving visual/source equivalence; historical asset provenance is not proof that it matches the newly rebuilt Orb.
- The current component status remains `REVIEW` until the component registry and runtime acceptance are separately completed.

## Seven material responsibilities
1. Environment halo/reflection — page-owned environment layer.
2. Detached droplets/particles — disabled in the current Processing baseline.
3. Rear life ribbons — native Canvas paths.
4. Outer glass shell — retained in transparent core raster.
5. Inner water/refraction — core raster plus native Canvas refraction.
6. Front life ribbons — native Canvas paths.
7. Specular glints — baked base plus moving Canvas glint.

Camera Core is a separate state slot, not an eighth material bitmap.

## Frozen implementation inputs
- Idle button: `design/system/components/primary_capture_button/assets/capture_button_main_v1.png`, 208×208 RGBA, SHA-256 `501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327`.
- Activated camera-water source: Asset 02 above; reuse its existing Android WebP derivative for the morph.
- Existing Processing core: `recognition-ui/src/main/res/drawable-nodpi/processing_water_core_v1.webp`, 384×384 RGBA, SHA-256 `daa85a1fc13fac4a7ca562959c2d19172ee0f1e94277c3eeb32ef1f09a1a7b09`. Its current extraction provenance is Asset 03; compare the runtime appearance against Asset 01 before final visual freeze.
- The Android idle button resource must be a byte-identical copy of the frozen 208×208 V1.1 source. Do not resize, recolor or overwrite the design-system source.

## Geometry and accessibility
- Orb core 80dp standard / 68dp compact; ribbons travel no more than 14dp outside the core.
- Keep visual bounds separate from semantic touch bounds; capture retains the registered minimum target.
- Orb is decorative and does not duplicate button semantics or TalkBack focus.
- Respect responsive geometry, lifecycle, Reduce Motion and low-performance rendering.

## Prohibitions
No whole-sphere raster spin, mechanical closed orbital rings, dark rectangular background, detached particles in formal Processing, HUD/scan line, fake progress, fake fish geometry or inference changes.

Final visual freeze remains REVIEW until product-owner acceptance.
