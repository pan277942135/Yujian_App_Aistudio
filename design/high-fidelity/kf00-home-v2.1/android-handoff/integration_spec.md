# KF00 Compose integration specification

## Framework evidence

The checked project uses Jetpack Compose. `NormalHomeContent.kt` defines the existing home Composable, measures with `BoxWithConstraints`, and accepts `SafeDrawingInsetsDp`. `app/build.gradle.kts` declares Compose UI / Foundation / Material 3 through BOM `2025.01.00`. No XML or Views implementation is specified. The KF00 composition is a separate design handoff; the current product composable is unchanged.

## Suggested component boundary

```text
KF00HomeContent
├── WaterBackground (edge-to-edge, cached 3-slice draw)
├── HeaderRow (Logo, ProfileButton)
├── CatchStatisticsRow (three equal columns)
├── RecentCatchSection
│   ├── SectionHeader
│   └── CatchCarousel (main item + adjacent peeks)
│       └── CatchCard (photo, border, gradient, metadata)
└── IdentifyFishAction (label + 1:1 Orb, >=48dp target)
```

## Responsive measurement sequence

1. Read `BoxWithConstraints` width and height in dp, current font scale, and safe drawing insets.
2. Select a width class using `design/responsive_rules.json`; cap the content column at 440 dp (480 dp tablet) and the primary card at 340 dp.
3. Select short / regular / tall height behavior. On short screens reduce gaps and card height before reducing type. If a larger system font still cannot fit, use a scroll container.
4. Position interactive content inside safe insets. The background may draw behind system bars.
5. Give the profile, all-entry, carousel, and identify actions independent semantics and at least 48×48 dp clickable targets.

## Photo and background rules

- Main image uses `ContentScale.Fit` so the source photo is not cut at the fish head or tail. Use a blurred fill only for the ratio margins if the product design accepts it; the foreground photo stays fully visible.
- The reference Orb and side peeks are screenshot-derived raster assets. Do not claim their alpha or crop is equivalent to an original transparent source.
- Load the frozen background once and cache the top / center / bottom source bands. Scale width uniformly; vertically resize only the center band. Do not apply `ContentScale.FillBounds` to the whole master.
- Keep metadata as native Text nodes; never bake it into the photo. The preview numbers and catch fields must be replaced by repository/database values in the eventual product implementation.

## Production stop gate

Before implementation, resolve photo publication/source rights, obtain or approve the independent avatar and Orb assets, and review the private full preview against the frozen reference. Then obtain user approval of KF00 appearance. This package itself does not integrate business data, change `NormalHomeContent`, or constitute an Android/physical-device acceptance result.
