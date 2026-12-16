package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.graphics.Color

/**
 * KF00 Aqua Glass V2.2 — frozen reference contract.
 *
 * Every number here is transcribed from the frozen resource pack:
 *  - `01_GEOMETRY/geometry_v22.json` (reference canvas 841 x 1870 px, reference width 360 dp)
 *  - `08_ANDROID_CONTRACT/typography/font_contract.json`
 *  - `08_ANDROID_CONTRACT/Android.md`
 *
 * The values are *reference* measurements, not device pixels: [AquaGlassLayoutSolver] maps them
 * through the real viewport, and `Responsive.md` explicitly forbids pinning them as absolute
 * screen pixels. Nothing in this file may be edited without a new frozen pack revision.
 */
internal object AquaGlassReference {
    /** Full edge-to-edge master canvas the annotations were measured on. */
    const val CANVAS_W_PX = 841f
    const val CANVAS_H_PX = 1870f

    /** The master was authored for a 360 dp wide screen; used to convert px -> dp. */
    const val REFERENCE_WIDTH_DP = 360f

    /** px per dp on the reference canvas (841 / 360). */
    const val PX_PER_DP = CANVAS_W_PX / REFERENCE_WIDTH_DP

    /** Hero card: 555 x 744 px, ratio 0.745968. */
    const val HERO_W_PX = 555f
    const val HERO_H_PX = 744f
    const val HERO_RATIO = HERO_W_PX / HERO_H_PX // 0.745968
    const val HERO_WIDTH_FRACTION = 0.659929f
    const val HERO_LEFT_PX = 144f
    const val HERO_TOP_PX = 641f
    const val HERO_CORNER_RADIUS_PX = 49f
    const val HERO_PHOTO_INSET_PX = 10f

    /** Wave information panel, card-local offset (11, 534), size 534 x 199. */
    const val PANEL_OFFSET_X_PX = 11f
    const val PANEL_OFFSET_Y_PX = 534f
    const val PANEL_W_PX = 534f
    const val PANEL_H_PX = 199f

    /** Text safe rectangle inside the panel: (50, 42) to (503, 180). */
    const val PANEL_TEXT_LEFT_PX = 50f
    const val PANEL_TEXT_TOP_PX = 42f
    const val PANEL_TEXT_RIGHT_PX = 503f
    const val PANEL_TEXT_BOTTOM_PX = 180f

    /** Side cards: visible width 0.17 W, height 0.732527 of the hero, scale 0.84 / 0.733, +-3 deg. */
    const val SIDE_VISIBLE_FRACTION = 0.172414f
    const val SIDE_HEIGHT_FRACTION = 0.732527f
    const val SIDE_SCALE_X = 0.84f
    const val SIDE_SCALE_Y = 0.733f
    const val SIDE_ROTATION_DEG = 3f

    // ---- header -------------------------------------------------------------
    const val BRAND_WORDMARK_LEFT_PX = 59f
    const val BRAND_WORDMARK_TOP_PX = 181f
    const val BRAND_WORDMARK_W_PX = 163f
    const val BRAND_WORDMARK_H_PX = 74f
    const val BRAND_STROKE_LEFT_PX = 54f
    const val BRAND_STROKE_TOP_PX = 250f
    const val BRAND_STROKE_W_PX = 195f
    const val BRAND_STROKE_H_PX = 43f
    const val AVATAR_LEFT_PX = 684f
    const val AVATAR_TOP_PX = 176f
    const val AVATAR_SIZE_PX = 108f

    // ---- statistics ---------------------------------------------------------
    const val STAT_COLUMN_CENTERS_PX = "175,421,668"
    val STAT_CENTERS_PX = floatArrayOf(175f, 421f, 668f)
    const val STAT_BLOCK_TOP_PX = 363f
    const val STAT_NUMBER_BASELINE_PX = 412f
    const val STAT_LABEL_BASELINE_PX = 458f
    const val STAT_DIVIDER_HALF_PX = 0.3545f
    const val STAT_DIVIDER_RIGHT_HALF_PX = 0.6465f

    // ---- album row ----------------------------------------------------------
    const val ALBUM_TITLE_BASELINE_PX = 588f
    const val ALBUM_TITLE_TOP_PX = 544f
    const val ALBUM_ROW_BOTTOM_PX = 592f
    const val ALL_ENTRY_BASELINE_PX = 580f
    const val ALL_ENTRY_RIGHT_PX = 793f

    // ---- pager / cta --------------------------------------------------------
    const val PAGER_CENTER_Y_PX = 1429f
    const val PAGER_DOT_SIZE_PX = 17.5f
    const val PAGER_DOT_GAP_PX = 42f
    const val CTA_ART_LEFT_PX = 307f
    const val CTA_ART_TOP_PX = 1470f
    const val CTA_ART_W_PX = 228f
    const val CTA_ART_H_PX = 220f
    const val CTA_OPTICAL_W_PX = 201f
    const val CTA_OPTICAL_H_PX = 201f
    const val CTA_LABEL_TOP_PX = 1700f
    const val CTA_LABEL_BASELINE_PX = 1731f
    const val CTA_LABEL_BOTTOM_PX = 1740f
    /** Minimum touch target for the capture entry, dp. */
    const val CTA_MIN_TOUCH_DP = 48f

    // ---- typography (font_contract.json) ------------------------------------
    const val STAT_NUMBER_SP = 25.26f
    const val STAT_LABEL_SP = 12.41f
    const val ALBUM_TITLE_SP = 20.55f
    const val ALBUM_ALL_SP = 12.84f
    const val HERO_TITLE_SP = 11.13f
    const val HERO_WEIGHT_SP = 26.54f
    const val HERO_UNIT_SP = 20.55f
    const val HERO_SECONDARY_SP = 11.56f
    const val HERO_LOCATION_SP = 9.42f
    const val CTA_LABEL_SP = 14.55f

    val STAT_NUMBER_COLOR = Color(0xFF0A565A)
    val STAT_LABEL_COLOR = Color(0xFF27666A)
    val ALBUM_TITLE_COLOR = Color(0xFF0A5559)
    val ALBUM_ALL_COLOR = Color(0xFF176E71)
    val HERO_TITLE_COLOR = Color(0xFF155055)
    val HERO_METRIC_COLOR = Color(0xFF085357)
    val HERO_SECONDARY_COLOR = Color(0xFF386867)
    val HERO_LOCATION_COLOR = Color(0xFF386665)
    val CTA_LABEL_COLOR = Color(0xFF135656)

    /** Product copy frozen by the contract — the album is "my catches", never "recent". */
    const val ALBUM_TITLE = "我的渔获"
    const val ALBUM_ALL_LABEL = "全部"
    /** U+203A single right angle quote: the frozen affordance next to "全部". */
    const val CHEVRON = "\u203A"
    const val CTA_LABEL = "拍照识鱼"
    const val STAT_LABEL_SPECIES = "累计鱼种"
    const val STAT_LABEL_CATCHES = "累计鱼获"
    const val STAT_LABEL_DAYS = "记录天数"

    /**
     * Subject protection: a card-ratio window must keep at least this share of the trusted fish
     * body. This is *protection*, not the 80% fill switch — the fill switch is [COVERAGE_FILL_THRESHOLD].
     */
    const val SUBJECT_RETENTION_THRESHOLD = 0.80f
    /** Data.md: coverage = area(EXIF-corrected fit image ∩ rounded card) / area(rounded card). */
    const val COVERAGE_FILL_THRESHOLD = 0.80f
    /**
     * Share of the trusted subject that may sit under the wave panel before a full-bleed fill is
     * rejected. Restored to the frozen Data.md value by R1-06: the previous round raised it to 0.60
     * without authorisation, which would have legalised hiding the fish behind the panel.
     */
    const val PANEL_OCCLUSION_LIMIT = 0.12f

    /** Visual order of the card layers; text is always drawn last (contract 08/Android.md). */
    const val LAYER_ORDER =
        "bloom>shadow>photo>wave_panel>frame_optics>info_text"

/** R2-05 pager dot colours: selected solid deep teal, unselected ice white. */
val PAGER_DOT_ACTIVE_COLOR = Color(0xFF077978)
val PAGER_DOT_INACTIVE_COLOR = Color(0xFFE7FBFB)
    /** Frozen pack SHA256 (KF00_Aqua_Glass_V2_2_FINAL_Resource_Pack.zip) used as asset version. */
    const val FROZEN_PACK_SHA256 = "f8d00ca8a894ca233db590308f20e7ecb5f77ccda6f7775ed9903d4eceed57fa"
}
