# KF00 Compose integration specification

## Scope and runtime data

This is a design handoff. It does not change Android production code, business data, or the APK. The production page must read real profile data and saved catch records; static sample data is only for layout previews.

- KF00 main catch photo: original user media from FishRecord.photoUri.
- Neighboring carousel cards: original photos from adjacent FishRecord records.
- A photo preview uses ContentScale.Fit to retain the whole fish. Do not generate a substitute, use a screenshot crop as a production photo, or publish private user media without explicit authorization.
- Until an authorized review photo is supplied, public renders use clearly labeled placeholders for the main and side cards.

## Suggested Compose boundary

    KF00HomeContent
    ├── WaterBackground
    ├── HeaderRow
    │   ├── BrandLogo
    │   └── ProfileAvatarState
    ├── CatchStatisticsRow
    ├── RecentCatchSection
    │   └── CatchCarousel
    │       └── CatchCard
    └── IdentifyFishAction
        └── existing HomeCameraButton / AIOrbCore

## L03 avatar contract

| State | Source | Rule |
|---|---|---|
| REAL | Authenticated user's profile media | Takes precedence after successful load and decode |
| DEFAULT | NH07 | Sole signed-in default avatar |
| LOADING | NH07 with a subtle loading indicator | Retain a stable avatar while loading |
| FAILURE | NH07 | Return to the same default authority |
| GUEST | Independent Guest avatar | Never replace with NH07 |

- Design master: design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png, 1254×1254 RGBA, SHA-256 12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643.
- Android runtime export: app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png, 192×192 with indexed transparency, SHA-256 b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2.
- NH07 already has a circular alpha mask and baked white rim. Use Fit and preserve its alpha. Do not crop it again or add another rim.
- The separately registered Guest resource remains independent.
- This handoff does not claim that the Android production avatar binding has changed.

## L12 Orb and L13 camera icon

- Reuse app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt.
- Existing renderer: recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt.
- Existing raster loader: app/src/main/java/com/yujian/ai/ui/home/CaptureButtonRasterAssets.kt.
- Design authority: design/system/components/ai_orb_core/README.md.
- Frozen Primary Capture Button V1.1 source: design/system/components/primary_capture_button/assets/capture_button_main_v1.png, SHA-256 501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327.
- The screenshot-derived Orb and camera crops are REFERENCE ONLY. They are not runtime assets and do not create a second component.
- The camera icon remains inside the existing capture component.
- Compare the existing production component with the frozen KF00 visual before considering any later visual adjustment.

## Responsive behavior

1. Measure width, height, font scale, and safe drawing insets in dp.
2. Apply design/responsive_rules.json; cap the content column at 440 dp and tablet content at 480 dp. Keep the main card at or below 340 dp.
3. On short screens, compress spacing and card height before reducing type; allow scrolling when large font scale requires it.
4. Draw the frozen background edge-to-edge with the registered 9-slice rule. Keep interactive content inside WindowInsets.safeDrawing.
5. Give the profile, all-entry, carousel, and capture actions independent semantics and at least 48×48 dp targets.

## Asset classes

- DESIGN SOURCE: editable source and frozen source art.
- DESIGN PREVIEW: generated review renders.
- RUNTIME ASSET: Android runtime image or existing component.
- USER MEDIA: media supplied by the signed-in user at runtime.
- REFERENCE ONLY: screenshot-derived crops; never mark or use them as production assets.

Static design checks are not Android runtime, APK, or physical-device acceptance.
