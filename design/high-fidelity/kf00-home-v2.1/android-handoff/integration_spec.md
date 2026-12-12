# KF00 Compose integration specification

## Framework evidence

The checked project uses Jetpack Compose. NormalHomeContent.kt defines the existing home Composable, measures with BoxWithConstraints, and accepts SafeDrawingInsetsDp. The KF00 composition remains a design handoff; this revision does not modify production UI or app behavior.

## Suggested component boundary

    KF00HomeContent
    ├── WaterBackground (edge-to-edge, cached 3-slice draw)
    ├── HeaderRow
    │   ├── BrandLogo
    │   └── ProfileAvatarState
    │       ├── REAL → authenticated profile media
    │       ├── DEFAULT / LOADING / FAILURE → NH07
    │       └── GUEST → separate guest_avatar.png
    ├── CatchStatisticsRow
    ├── RecentCatchSection
    │   └── CatchCarousel
    │       └── CatchCard (user photo, border, gradient, metadata)
    └── IdentifyFishAction
        └── existing HomeCameraButton / AIOrbCore

## Avatar authority

- NH07 master: design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png, 1254×1254 RGBA, SHA-256 12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643.
- Android export: app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png, 192×192 PNG, SHA-256 b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2.
- REAL profile media overrides NH07 only after successful download/decode.
- DEFAULT uses NH07. LOADING uses NH07 with a subtle progress state. FAILURE returns to NH07. GUEST uses the separate app/src/main/assets/normal_home_runtime_v1/avatar/guest_avatar.png.
- NH07 has a precomposed circular alpha mask and baked white rim. Use Fit; do not apply a second white border.
- The NH07 definition is scoped to this KF00 fallback mapping. Preserve the separate Gemini NH01/NH02 Avatar V1.1 override and do not silently broaden either contract.
- Runtime caveat: the existing NormalHomeAvatarContract.kt still describes the older V2 fallback. This design commit does not change production binding; a separate Android implementation task must connect the KF00 page to NH07 and verify the resulting runtime state.

## Orb authority

- Reuse app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt.
- Renderer: app/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt.
- Raster loader: app/src/main/java/com/yujian/ai/ui/home/CaptureButtonRasterAssets.kt.
- Design authority: design/system/components/ai_orb_core/README.md.
- Frozen Primary Capture Button V1.1 source: design/system/components/primary_capture_button/assets/capture_button_main_v1.png, SHA-256 501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327.
- The screenshot-derived KF00 Orb PNG is static reference material only. It is not a second production implementation. Compare the existing runtime component against the frozen KF00 appearance later; optimize only if a measured visual difference is found.

## User-provided catch media

- The main fish photo is uploaded by the user and bound from the saved FishRecord media.
- Carousel side cards use neighboring user-uploaded FishRecord photos.
- Do not generate, fabricate, or substitute screenshot crops as production catch media.
- Do not commit identifiable user-uploaded photos into the public repository as sample data without explicit publication authorization.
- Main photo uses ContentScale.Fit to preserve the complete fish; if a design-approved crop is later used, retain auditable crop focus and verify head/tail visibility.

## Responsive measurement sequence

1. Read BoxWithConstraints width/height in dp, font scale, and safe drawing insets.
2. Select a width class using design/responsive_rules.json; cap the content column at 440 dp (480 dp tablet) and the primary card at 340 dp.
3. Select short / regular / tall behavior. Compress gaps and card height before reducing type; use scrolling if large font scale cannot fit.
4. Draw the background edge-to-edge; keep interactive content inside WindowInsets.safeDrawing.
5. Give profile, all-entry, carousel and capture actions independent semantics and at least 48×48 dp targets.

## Background rules

Load the frozen background once and cache the top / center / bottom source bands. Scale width uniformly and vertically resize only the center band. Do not apply ContentScale.FillBounds to the whole master.

## Production gate

This design handoff does not integrate business data, change NormalHomeContent, change avatar runtime state logic, or constitute Android / physical-device acceptance. Those remain separate implementation and evidence gates.
