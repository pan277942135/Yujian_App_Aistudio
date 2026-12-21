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

    /** Hero card: 620 x 920 px inner glass frame, ratio 0.673913. */
    const val HERO_W_PX = 620f
    const val HERO_H_PX = 920f
    const val HERO_RATIO = HERO_W_PX / HERO_H_PX // 0.673913
    const val HERO_WIDTH_FRACTION = HERO_W_PX / CANVAS_W_PX // 0.737218
    const val HERO_LEFT_PX = 110.5f
    const val HERO_TOP_PX = 474f
    const val HERO_CORNER_RADIUS_PX = 51f
    const val HERO_PHOTO_INSET_PX = 0f
    const val HERO_FRAME_OUTSET_PX = 5f

    /** Wave information panel, card-local width 620, compact 112 (mode 0) / normal 196 (mode 1..3). */
    const val PANEL_OFFSET_X_PX = 0f
    const val PANEL_OFFSET_Y_PX = 724f
    const val PANEL_W_PX = 620f
    const val PANEL_H_PX = 196f
    const val PANEL_COMPACT_H_PX = 112f

    /** Cubic Bezier wave control points in 620px local card coordinates (relative to panel top y). */
    const val WAVE_P0_X = -10f
    const val WAVE_P0_Y = 0f
    const val WAVE_P1_X = 135f
    const val WAVE_P1_Y = -24f
    const val WAVE_P2_X = 335f
    const val WAVE_P2_Y = 35f
    const val WAVE_P3_X = 630f
    const val WAVE_P3_Y = -8f

    /** Text safe rectangle inside the normal 620x196 panel. */
    const val PANEL_TEXT_LEFT_PX = 39f
    const val PANEL_TEXT_TOP_PX = 42f
    const val PANEL_TEXT_RIGHT_PX = 580f
    const val PANEL_TEXT_BOTTOM_PX = 180f

    /** Side cards: center step 623 px, uniform scale 0.89, +-4.24 deg (0.074 rad). */
    const val SIDE_CENTER_STEP_PX = 623f
    const val SIDE_CENTER_Y_PX = 958f
    const val SIDE_VISIBLE_FRACTION =
        (CANVAS_W_PX / 2f - SIDE_CENTER_STEP_PX + 0.89f * HERO_W_PX / 2f) / CANVAS_W_PX // ~0.0873
    const val SIDE_HEIGHT_FRACTION = 0.89f
    const val SIDE_SCALE_X = 0.89f
    const val SIDE_SCALE_Y = 0.89f
    const val SIDE_ROTATION_DEG = 4.24f

    // ---- header -------------------------------------------------------------
    // kf00_ag22_brand_wordmark.png is 163x74 with ink at (6,2..161,74); left=48, top=105 places ink at x=54, y=107.
    const val BRAND_WORDMARK_LEFT_PX = 48f
    const val BRAND_WORDMARK_TOP_PX = 105f
    const val BRAND_WORDMARK_W_PX = 163f
    const val BRAND_WORDMARK_H_PX = 74f
    const val BRAND_STROKE_LEFT_PX = 43f
    const val BRAND_STROKE_TOP_PX = 174f
    const val BRAND_STROKE_W_PX = 195f
    const val BRAND_STROKE_H_PX = 43f
    const val AVATAR_LEFT_PX = 684f
    const val AVATAR_TOP_PX = 100f
    const val AVATAR_SIZE_PX = 102f

    // ---- statistics ---------------------------------------------------------
    const val STAT_COLUMN_CENTERS_PX = "176,420.5,665"
    val STAT_CENTERS_PX = floatArrayOf(176f, 420.5f, 665f)
    const val STAT_BLOCK_TOP_PX = 238f
    const val STAT_NUMBER_BASELINE_PX = 282f
    const val STAT_LABEL_BASELINE_PX = 327f
    const val STAT_DIVIDER_TOP_PX = 254f
    const val STAT_DIVIDER_BOTTOM_PX = 314f
    const val STAT_DIVIDER_HALF_PX = 0.3543f
    const val STAT_DIVIDER_RIGHT_HALF_PX = 0.6451f

    // ---- album row ----------------------------------------------------------
    const val ALBUM_TITLE_BASELINE_PX = 426f
    const val ALBUM_TITLE_TOP_PX = 384f
    const val ALBUM_ROW_BOTTOM_PX = 434f
    const val ALBUM_LEFT_PX = 51f
    const val ALL_ENTRY_BASELINE_PX = 423f
    const val ALL_ENTRY_RIGHT_PX = 786f

    // ---- pager / cta --------------------------------------------------------
    const val PAGER_CENTER_Y_PX = 1445.5f
    const val PAGER_DOT_SIZE_PX = 15f
    const val PAGER_ACTIVE_DOT_WIDTH_PX = 29f
    const val PAGER_DOT_GAP_PX = 14f
    const val CTA_ART_LEFT_PX = 306.5f
    const val CTA_ART_TOP_PX = 1511f
    const val CTA_ART_W_PX = 228f
    const val CTA_ART_H_PX = 220f
    const val CTA_OPTICAL_CENTER_Y_PX = 1621f
    const val CTA_OPTICAL_W_PX = 202f
    const val CTA_OPTICAL_H_PX = 202f
    const val CTA_LABEL_TOP_PX = 1749f
    const val CTA_LABEL_BASELINE_PX = 1780f
    const val CTA_LABEL_BOTTOM_PX = 1790f
    /** Minimum touch target for the capture entry, dp. */
    const val CTA_MIN_TOUCH_DP = 48f

    // ---- typography (qa/reference.json: fontDesignPx * 360 / 841 at fontScale 1) ----
    const val STAT_NUMBER_SP = 22.69f
    const val STAT_LABEL_SP = 10.70f
    const val ALBUM_TITLE_SP = 19.26f
    const val ALBUM_ALL_SP = 13.27f
    const val HERO_TITLE_SP = 18.41f
    const val HERO_WEIGHT_SP = 20.12f
    const val HERO_UNIT_SP = 11.56f
    const val HERO_SECONDARY_SP = 11.56f
    const val HERO_LOCATION_SP = 11.13f
    const val CTA_LABEL_SP = 13.70f

    val STAT_NUMBER_COLOR = Color(0xFF004B52)
    val STAT_LABEL_COLOR = Color(0xFF004B52)
    val STAT_DIVIDER_COLOR = Color(0x61046472)
    val ALBUM_TITLE_COLOR = Color(0xFF004B52)
    val ALBUM_ALL_COLOR = Color(0xFF004B52)
    val HERO_TITLE_COLOR = Color(0xFF004B52)
    val HERO_METRIC_COLOR = Color(0xFF004B52)
    val HERO_SECONDARY_COLOR = Color(0xFF275C65)
    val HERO_LOCATION_COLOR = Color(0xFF275C65)
    val CTA_LABEL_COLOR = Color(0xFF004B52)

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
     * rejected.
     */
    const val PANEL_OCCLUSION_LIMIT = 0.12f

    /** Visual order of the card layers; text is always drawn last (contract 08/Android.md). */
    const val LAYER_ORDER =
        "bloom>shadow>photo>wave_panel>frame_optics>info_text"

    /** V3.2 pager dot colours: active short teal capsule, inactive ice white circle. */
    val PAGER_DOT_ACTIVE_COLOR = Color(0xFF00A7AD)
    val PAGER_DOT_INACTIVE_COLOR = Color(0xFFF3FFFF)
    /** Frozen pack SHA256 (KF00_Aqua_Glass_V2_2_FINAL_Resource_Pack.zip) used as asset version. */
    const val FROZEN_PACK_SHA256 = "f8d00ca8a894ca233db590308f20e7ecb5f77ccda6f7775ed9903d4eceed57fa"
    /** V3.2 REFRESH frozen home PNG SHA256. */
    const val FROZEN_V32_PNG_SHA256 = "3e9889367bc7c67828a17df6a94453ccf00e6a5778bbf257244e19ec179d825a"
}
