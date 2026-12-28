package com.yujian.ai.ui.mycatches.filter

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.FishIllustration
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared editor backing both frozen `04_Length.png` and `05_Weight.png`.
 * Uses custom frosted numeric keypad (zero system IME) and a non-crossing dual-thumb ruler slider.
 */
@Composable
fun MeasureEditor(
    editor: FilterEditorRoute.Measure,
    selectedSpeciesIds: Set<String>,
    speciesNamesByKey: Map<String, String>,
    animationsEnabled: Boolean,
    bottomInsetPadding: PaddingValues,
    onBack: () -> Unit,
    onEditorChange: (FilterEditorRoute.Measure) -> Unit,
    onReset: () -> Unit,
    onConfirm: () -> Unit,
) {
    val dim = editor.dimension
    val parsed = remember(editor.minText, editor.maxText) {
        validateMeasureInput(editor.minText, editor.maxText)
    }

    // Resolve single mapped species illustration; neutral silhouette otherwise (never wrong fish!).
    val singleSpeciesDrawable = remember(selectedSpeciesIds, speciesNamesByKey) {
        if (selectedSpeciesIds.size == 1) {
            val key = selectedSpeciesIds.first()
            FilterAssets.speciesDrawableRes(key, speciesNamesByKey[key].orEmpty())
        } else {
            null
        }
    }

    // Subtle proportional visual scale strictly on length; constant ratio on weight.
    val fishScale = remember(dim, parsed.min, parsed.max, editor.sliderMaxBound) {
        if (dim != MeasureDimension.LENGTH || editor.sliderMaxBound <= 0f) {
            1f
        } else {
            val ref = parsed.max ?: parsed.min ?: (editor.sliderMaxBound * 0.55f)
            (0.82f + (ref / editor.sliderMaxBound).coerceIn(0f, 1.1f) * 0.24f).coerceIn(0.82f, 1.08f)
        }
    }

    // Track current sliderMaxBound frozen while dragging so thumb never jumps mid-gesture.
    val maxBound = editor.sliderMaxBound.coerceAtLeast(dim.defaultMax)
    val sliderMinVal = (parsed.min ?: 0f).coerceIn(0f, maxBound)
    val sliderMaxVal = (parsed.max ?: maxBound).coerceIn(sliderMinVal, maxBound)

    fun handleKeypad(key: String) {
        val updated = if (editor.focus == MeasureFieldFocus.MIN) {
            val nextText = applyKeypadKey(editor.minText, key, maxDecimals = if (dim == MeasureDimension.WEIGHT) 2 else 1)
            val nextVal = nextText.toFloatOrNull()
            val nextBound = if (nextVal != null && nextVal > maxBound) {
                resolveInitialSliderMax(dim, nextVal, parsed.max)
            } else {
                maxBound
            }
            editor.copy(minText = nextText, sliderMaxBound = nextBound)
        } else {
            val nextText = applyKeypadKey(editor.maxText, key, maxDecimals = if (dim == MeasureDimension.WEIGHT) 2 else 1)
            val nextVal = nextText.toFloatOrNull()
            val nextBound = if (nextVal != null && nextVal > maxBound) {
                resolveInitialSliderMax(dim, parsed.min, nextVal)
            } else {
                maxBound
            }
            editor.copy(maxText = nextText, sliderMaxBound = nextBound)
        }
        onEditorChange(updated)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = R4Tokens.SheetPadX, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            R4BackButton(onClick = onBack)
            Spacer(Modifier.width(2.dp))
            Text(
                text = dim.title,
                color = R4Tokens.Ink,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = R4Tokens.SheetPadX),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Two numeric cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MeasureInputCard(
                    label = dim.minLabel,
                    valueText = editor.minText,
                    unit = dim.unit,
                    isFocused = editor.focus == MeasureFieldFocus.MIN,
                    onClick = { onEditorChange(editor.copy(focus = MeasureFieldFocus.MIN)) },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "–",
                    color = R4Tokens.SubInk,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                )
                MeasureInputCard(
                    label = dim.maxLabel,
                    valueText = editor.maxText,
                    unit = dim.unit,
                    isFocused = editor.focus == MeasureFieldFocus.MAX,
                    onClick = { onEditorChange(editor.copy(focus = MeasureFieldFocus.MAX)) },
                    modifier = Modifier.weight(1f),
                )
            }

            // Transparent fish illustration stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (singleSpeciesDrawable != null) {
                    Image(
                        painter = painterResource(id = singleSpeciesDrawable),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .height(92.dp)
                            .graphicsLayer {
                                scaleX = fishScale
                                scaleY = fishScale
                            },
                    )
                } else {
                    FishIllustration(
                        size = 96.dp,
                        bodyColor = Color(0xFF4F8E8F).copy(alpha = 0.72f),
                        modifier = Modifier.graphicsLayer {
                            scaleX = fishScale
                            scaleY = fishScale
                        },
                    )
                }
            }

            // Ruler ticks + dual-thumb non-crossing slider
            R4RulerRangeSlider(
                minValue = sliderMinVal,
                maxValue = sliderMaxVal,
                upperBound = maxBound,
                step = dim.step,
                onMinChange = { newMin ->
                    val snapped = snapValue(newMin, dim.step).coerceIn(0f, sliderMaxVal)
                    onEditorChange(
                        editor.copy(
                            minText = if (snapped <= 0f) "" else formatDecimalTrim(snapped),
                            focus = MeasureFieldFocus.MIN,
                        ),
                    )
                },
                onMaxChange = { newMax ->
                    val snapped = snapValue(newMax, dim.step).coerceIn(sliderMinVal, maxBound)
                    onEditorChange(
                        editor.copy(
                            maxText = formatDecimalTrim(snapped),
                            focus = MeasureFieldFocus.MAX,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )

            // Hint or inline error
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                    parsed.error == null -> "可只填一项"
                    editor.minText.startsWith("-") -> rfTitle(138)
                    editor.maxText.substringAfter('.', "").length > 2 -> rfTitle(139)
                    parsed.error == "最小值不能大于最大值" -> rfTitle(137)
                    else -> parsed.error.orEmpty()
                },
                    color = if (parsed.error != null) R4Tokens.ErrorInk else R4Tokens.SubInk,
                    fontSize = 13.sp,
                    fontWeight = if (parsed.error != null) FontWeight.Medium else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }

            // Custom 4×3 frosted pill numeric keypad
            MeasureKeypad(
                onKey = ::handleKeypad,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
        }

        // Fixed footer bar
        R4FooterBar(
            resetLabel = "重置",
            primaryLabel = dim.confirmLabel,
            onReset = onReset,
            onPrimary = onConfirm,
            resetEnabled = editor.minText.isNotEmpty() || editor.maxText.isNotEmpty(),
            primaryEnabled = parsed.isValid,
            resetTestTag = "mc4_measure_reset",
            primaryTestTag = "mc4_measure_confirm",
            animationsEnabled = animationsEnabled,
            modifier = Modifier.padding(
                top = 6.dp,
                bottom = maxOf(bottomInsetPadding.calculateBottomPadding(), 10.dp),
            ),
        )
    }
}

@Composable
private fun MeasureInputCard(
    label: String,
    valueText: String,
    unit: String,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(72.dp)
            .shadow(
                elevation = if (isFocused) 4.dp else 1.dp,
                shape = shape,
                ambientColor = if (isFocused) R4Tokens.FocusBorder.copy(alpha = 0.25f) else R4Tokens.Ink.copy(alpha = 0.08f),
            )
            .clip(shape)
            .background(if (isFocused) R4Tokens.FocusCardBrush else R4Tokens.RestBrush)
            .border(
                width = if (isFocused) 1.6.dp else 1.dp,
                color = if (isFocused) R4Tokens.FocusBorder else Color.White.copy(alpha = 0.90f),
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = label,
                color = R4Tokens.SubInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = valueText.ifEmpty { "不限" },
                    color = if (valueText.isEmpty()) R4Tokens.MutedInk else R4Tokens.Ink,
                    fontSize = if (valueText.isEmpty()) 20.sp else 28.sp,
                    fontWeight = if (valueText.isEmpty()) FontWeight.Medium else FontWeight.Bold,
                    maxLines = 1,
                )
                if (isFocused) {
                    Spacer(Modifier.width(3.dp))
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(26.dp)
                            .background(R4Tokens.FocusBorder, RoundedCornerShape(1.dp)),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = unit,
                    color = R4Tokens.SubInk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun R4RulerRangeSlider(
    minValue: Float,
    maxValue: Float,
    upperBound: Float,
    step: Float,
    onMinChange: (Float) -> Unit,
    onMaxChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeThumb by remember { mutableStateOf<Int?>(null) } // 0 = min, 1 = max
    val currentMin by rememberUpdatedState(minValue)
    val currentMax by rememberUpdatedState(maxValue)
    val currentUpper by rememberUpdatedState(upperBound)
    val currentOnMin by rememberUpdatedState(onMinChange)
    val currentOnMax by rememberUpdatedState(onMaxChange)
    val thumbRadiusDp = 12.dp

    Column(modifier = modifier) {
        // Ruler ticks
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .padding(horizontal = thumbRadiusDp),
        ) {
            val totalTicks = 40
            val spacing = size.width / totalTicks
            for (i in 0..totalTicks) {
                val x = i * spacing
                val isMajor = i % 5 == 0
                val tickHeight = if (isMajor) 13.dp.toPx() else 7.dp.toPx()
                drawLine(
                    color = if (isMajor) Color(0x99357275) else Color(0x55478486),
                    start = Offset(x, size.height),
                    end = Offset(x, size.height - tickHeight),
                    strokeWidth = if (isMajor) 1.3.dp.toPx() else 0.9.dp.toPx(),
                )
            }
        }

        // Interactive dual-thumb track
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pad = thumbRadiusDp.toPx()
                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                        val fraction = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                        val value = fraction * currentUpper
                        val distMin = abs(value - currentMin)
                        val distMax = abs(value - currentMax)
                        if (distMin <= distMax) currentOnMin(value) else currentOnMax(value)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val pad = thumbRadiusDp.toPx()
                            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                            val minX = pad + (currentMin / currentUpper).coerceIn(0f, 1f) * usable
                            val maxX = pad + (currentMax / currentUpper).coerceIn(0f, 1f) * usable
                            activeThumb = if (abs(startOffset.x - minX) <= abs(startOffset.x - maxX)) 0 else 1
                        },
                        onDragEnd = { activeThumb = null },
                        onDragCancel = { activeThumb = null },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val thumb = activeThumb ?: return@detectHorizontalDragGestures
                            val pad = thumbRadiusDp.toPx()
                            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                            val fraction = ((change.position.x - pad) / usable).coerceIn(0f, 1f)
                            val value = fraction * currentUpper
                            if (thumb == 0) currentOnMin(value) else currentOnMax(value)
                        },
                    )
                },
        ) {
            val pad = thumbRadiusDp.toPx()
            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val trackHeight = 6.dp.toPx()
            val minX = pad + (minValue / upperBound).coerceIn(0f, 1f) * usable
            val maxX = pad + (maxValue / upperBound).coerceIn(0f, 1f) * usable

            // Background track
            drawRoundRect(
                color = Color(0xFFBDE3E3),
                topLeft = Offset(pad, centerY - trackHeight / 2f),
                size = Size(usable, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f),
            )
            // Active segment
            drawLine(
                color = R4Tokens.ActiveMid,
                start = Offset(minX, centerY),
                end = Offset(maxX.coerceAtLeast(minX), centerY),
                strokeWidth = trackHeight,
                cap = StrokeCap.Round,
            )

            // Draw both crystal pearl thumbs
            listOf(minX, maxX).forEach { cx ->
                drawCircle(
                    color = R4Tokens.Ink.copy(alpha = 0.16f),
                    radius = 12.dp.toPx(),
                    center = Offset(cx, centerY + 1.5.dp.toPx()),
                )
                drawCircle(
                    color = Color.White,
                    radius = 11.dp.toPx(),
                    center = Offset(cx, centerY),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF7BE8E6), Color(0xFF28B5B8)),
                        center = Offset(cx - 2.dp.toPx(), centerY - 2.dp.toPx()),
                        radius = 10.dp.toPx(),
                    ),
                    radius = 8.dp.toPx(),
                    center = Offset(cx, centerY),
                )
            }
        }
    }
}

@Composable
private fun MeasureKeypad(
    onKey: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "BACKSPACE"),
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { key ->
                    val shape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .shadow(1.dp, shape, ambientColor = R4Tokens.Ink.copy(alpha = 0.08f))
                            .clip(shape)
                            .background(R4Tokens.RestBrush)
                            .border(1.dp, Color.White.copy(alpha = 0.90f), shape)
                            .clickable(role = Role.Button) { onKey(key) }
                            .semantics {
                                contentDescription = if (key == "BACKSPACE") "退格" else key
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key == "BACKSPACE") {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = null,
                                tint = R4Tokens.Ink,
                                modifier = Modifier.size(21.dp),
                            )
                        } else {
                            Text(
                                text = key,
                                color = R4Tokens.Ink,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun snapValue(raw: Float, step: Float): Float {
    if (step <= 0f) return raw
    return (raw / step).roundToInt() * step
}
