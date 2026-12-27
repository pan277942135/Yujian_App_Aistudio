package com.yujian.ai.ui.p1

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Frozen Account R3 sRGB brushes (393 x 872 design reference).
 * Ported directly from Yujian_Account_R3_P1_1_Kit/R3/android/R3Brushes.kt.
 */
internal object R3Brushes {
    val milk: Brush = Brush.verticalGradient(
        0.0f to Color(0xFAFAFFFE),
        0.31f to Color(0xF2EDFCF9),
        0.73f to Color(0xDEE2FDF9),
        1.0f to Color(0xBFD6FCF8),
    )

    val lakeFog: Brush = Brush.verticalGradient(
        0.0f to Color(0x1FF3FDFB),
        0.48f to Color(0x00EFFFFF),
        0.68f to Color(0x99B2F6ED),
        1.0f to Color(0x78CEFBF9),
    )

    val moss: Brush = Brush.linearGradient(
        0.0f to Color(0xFF078E83),
        0.48f to Color(0xFF006F6C),
        1.0f to Color(0xFF025359),
    )

    val thin: Brush = Brush.linearGradient(
        0.0f to Color(0xFFFFFFFF),
        0.25f to Color(0x8CFFFFFF),
        0.58f to Color(0x40F6FFFF),
        1.0f to Color(0xEDFFFFFF),
    )

    val aurora: Brush = Brush.linearGradient(
        0.0f to Color(0xF5FFFFFF),
        0.33f to Color(0xE6F2FFFE),
        0.75f to Color(0xCCEAFFFD),
        1.0f to Color(0xBDE8FFFF),
    )

    val wash: Brush = Brush.verticalGradient(
        0.0f to Color(0x12FFFFFF),
        0.37f to Color(0x08E1FFFE),
        0.6f to Color(0x99D9FDFA),
        1.0f to Color(0x73E7FFFD),
    )

    val tide: Brush = Brush.verticalGradient(
        0.0f to Color(0x1AF3FFFC),
        0.3f to Color(0x0FE8FBFC),
        0.6f to Color(0x3DC2F1EE),
        1.0f to Color(0x61F5FFFE),
    )

    val fogface: Brush = Brush.verticalGradient(
        0.0f to Color(0xFFFFFFFF),
        0.42f to Color(0xDEFFFFFF),
        0.56f to Color(0xB5FFFFFF),
        0.76f to Color(0x1AFFFFFF),
        1.0f to Color(0x00FFFFFF),
    )

    val depth: Brush = Brush.verticalGradient(
        0.0f to Color(0x78F6FFFF),
        0.45f to Color(0x26D5F8FC),
        0.84f to Color(0x1AD5F9F7),
        1.0f to Color(0x00C9F6F5),
    )

    val aquarelle: Brush = Brush.linearGradient(
        0.0f to Color(0xFAEDFFFA),
        0.31f to Color(0xFFD1F6F2),
        0.62f to Color(0xFFB9ECE8),
        1.0f to Color(0xFFFAFFF9),
    )

    val iris: Brush = Brush.linearGradient(
        0.0f to Color(0xFFFFFFFF),
        0.14f to Color(0xFFF3FFFF),
        0.21f to Color(0xFF96D7D8),
        0.45f to Color(0xFF459B9C),
        0.54f to Color(0xFFFBFFFB),
        0.58f to Color(0xFFFAE5B8),
        0.72f to Color(0xFFC9F0E9),
        1.0f to Color(0xFFFFFFFF),
    )

    val halo: Brush = Brush.linearGradient(
        0.0f to Color(0xFFFFFFFF),
        0.3f to Color(0xFFFFFCEE),
        0.51f to Color(0xFF88D0CA),
        0.55f to Color(0xFFDCFFFF),
        1.0f to Color(0xFFFFFFFF),
    )

    val shell: Brush = Brush.verticalGradient(
        0.0f to Color(0xE8FFFFFF),
        0.44f to Color(0xB2EAFFFD),
        1.0f to Color(0xD6F3FFFD),
    )

    val rippleGold: Brush = Brush.linearGradient(
        0.0f to Color(0x00FFFFFA),
        0.4f to Color(0xFAFFFFFF),
        0.7f to Color(0xE6FFEDB5),
        1.0f to Color(0x0AFAFDFA),
    )

    val shadowTint = Color(0xFF146763)
    val rippleShadowTint = Color(0xFF075E69)
    val fieldFill = Color(0xF7FFFFFF)
    val fieldBorder = Color(0xD1FFFFFF)
    val dividerHairline = Color(0x22073C42)
}
