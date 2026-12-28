package com.yujian.ai.ui.auth

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.password
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import com.yujian.ai.ui.components.RemoteImage
import androidx.compose.ui.graphics.asImageBitmap
import com.yujian.ai.ui.p1.P1Colors
import com.yujian.ai.ui.p1.P1Motion
import com.yujian.ai.ui.p1.R3Brushes
import com.yujian.ai.ui.p1.R3LoginLake
import com.yujian.ai.ui.p1.R3Portrait
import com.yujian.ai.ui.p1.r3FormPlate
import com.yujian.ai.ui.p1.r3InputRow
import kotlinx.coroutines.delay

internal val AuthActiveAccent = P1Colors.ActionTeal
internal val AuthBorder = Color(0xFFD5DFE6)
internal val AuthError = P1Colors.WarningCoral

/**
 * Shared R3 Auth scaffold for A01 (Login), A02 (Register), A07 (Register w/ photo), A08 (Login w/ photo).
 * Locks the morning lake backdrop under IME & mode switch, anchors the frosted glass plate to the bottom
 * (330ms top shift 415 <-> 347), and renders NH07 avatar on the right shoulder when there is no catch photo
 * or a 6-degree tilted local catch photo when catches exist.
 */
@Composable
internal fun AuthV2Scaffold(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    previewPhotoRef: String? = null,
    statusBanner: String? = null,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFE5F6F5)),
    ) {
        val density = LocalDensity.current
        val imePx = WindowInsets.ime.getBottom(density)
        val imeVisible = imePx > 0
        val imeDp = with(density) { imePx.toDp() }
        val compact = maxHeight < 640.dp
        val showBrand = !imeVisible && !compact
        val showShoulder = !imeVisible

        // Locked full-window morning lake backdrop.
        R3LoginLake(modifier = Modifier.fillMaxSize())

        // Brand calligraphy wordmark + water stroke centered near top (151, 67 ref).
        if (showBrand) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.kf00_ag22_brand_wordmark),
                    contentDescription = "渔见",
                    modifier = Modifier.size(width = 91.dp, height = 41.dp),
                    contentScale = ContentScale.Fit,
                )
                Image(
                    painter = painterResource(R.drawable.kf00_ag22_brand_stroke),
                    contentDescription = null,
                    modifier = Modifier
                        .offset(y = (-4).dp)
                        .size(width = 96.dp, height = 11.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }

        // Bottom-anchored frosted glass plate (no duplicate safeDrawing + 30% blank gap).
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = imeDp)
                .verticalScroll(scrollState)
                .padding(start = 18.dp, end = 18.dp, top = if (imeVisible) 64.dp else 96.dp, bottom = 20.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = tween(
                                durationMillis = P1Motion.FORM_SWITCH_MS,
                                easing = P1Motion.FormEase,
                            ),
                        )
                        .r3FormPlate()
                        .padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (showShoulder) 88.dp else 0.dp),
                    ) {
                        Text(
                            text = title,
                            color = P1Colors.InkPrimary,
                            fontSize = 27.sp,
                            lineHeight = 33.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = subtitle,
                            color = P1Colors.InkSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(top = 5.dp, bottom = 14.dp),
                        )
                    }
                    if (!statusBanner.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x1E9E432D))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = statusBanner,
                                color = P1Colors.WarningCoral,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                    content()
                }

                // Right-shoulder hero slot: real catch photo (tilted 6 deg) when present, NH07 orb when empty.
                if (showShoulder) {
                    if (!previewPhotoRef.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (-14).dp, y = (-35).dp)
                                .size(width = 85.dp, height = 89.dp)
                                .then(LocalAuthPhoto.current)
                                .rotate(6f)
                                .shadow(
                                    elevation = 10.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    ambientColor = R3Brushes.shadowTint.copy(alpha = 0.22f),
                                    spotColor = R3Brushes.shadowTint.copy(alpha = 0.25f),
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(3.dp)
                                .testTag("auth_shoulder_photo"),
                        ) {
                            val prepared = LocalGuestPreview.current?.takeIf { it.first == previewPhotoRef }
                            if (prepared != null) Image(
                                bitmap = prepared.second.asImageBitmap(),
                                contentDescription = "待同步的本机鱼获照片",
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(11.dp)),
                                contentScale = ContentScale.Crop,
                            ) else RemoteImage(
                                url = previewPhotoRef,
                                authToken = "",
                                contentDescription = "待同步的本机鱼获照片",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(11.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    } else {
                        R3Portrait(
                            radius = 38.dp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (-18).dp, y = (-38).dp)
                                .then(LocalAuthPortrait.current).testTag("auth_shoulder_nh07"),
                        )
                    }
                }
            }
        }

        // Back button aligned to R3 reference (31, 63) with full 48dp accessible hit target.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 7.dp, top = 4.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onBack)
                .semantics { contentDescription = "返回" }
                .testTag("auth_back_button"),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.p1_ic_back),
                contentDescription = null,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

/**
 * Compact R3 inline form row: height 54dp, inline icon + inline label + horizontal input + optional eye toggle.
 * Eliminates out-of-row stacked labels and excess padding so CTA buttons align cleanly across Login and Register.
 */
@Composable
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
internal fun AuthV2Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    iconRes: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    errorText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions(),
    focusRequester: FocusRequester? = null,
    autofillType: AutofillType? = null,
    passwordVisible: Boolean? = null,
    onTogglePasswordVisibility: (() -> Unit)? = null,
    onBlur: () -> Unit = {},
) {
    val autofill = LocalAutofill.current
    val autofillTree = LocalAutofillTree.current
    val autofillNode = remember(autofillType) {
        autofillType?.let { type ->
            AutofillNode(autofillTypes = listOf(type), onFill = onValueChange)
        }
    }
    DisposableEffect(autofillTree, autofillNode) {
        autofillNode?.let { autofillTree += it }
        onDispose { autofillNode?.let { node -> autofillTree.children.remove(node.id) } }
    }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible, focused, errorText) {
        if (imeVisible && focused) {
            delay(80)
            bringIntoViewRequester.bringIntoView()
        }
    }
    val hasError = !errorText.isNullOrBlank()
    val borderColor = when {
        hasError -> AuthError
        focused -> AuthActiveAccent.copy(alpha = 0.72f)
        else -> R3Brushes.fieldBorder
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .r3InputRow()
                .border(if (focused || hasError) 1.2.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
                .padding(start = 15.dp, end = if (passwordVisible != null) 4.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = label,
                color = P1Colors.InkSecondary,
                fontSize = 14.4.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.widthIn(min = 44.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = P1Colors.InkMuted.copy(alpha = 0.58f),
                        fontSize = 15.sp,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = if (enabled) P1Colors.InkPrimary else P1Colors.InkMuted,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    cursorBrush = SolidColor(AuthActiveAccent),
                    visualTransformation = visualTransformation,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    modifier = modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .padding(vertical = 10.dp)
                        .then(if (passwordVisible == null) Modifier else Modifier.semantics { password() })
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .onGloballyPositioned { layout ->
                            autofillNode?.boundingBox = layout.boundsInWindow()
                        }
                        .onFocusChanged {
                            if (focused && !it.isFocused) onBlur()
                        focused = it.isFocused
                            if (it.isFocused) {
                                autofillNode?.let { node -> autofill?.requestAutofillForNode(node) }
                            } else {
                                autofillNode?.let { node -> autofill?.cancelAutofillForNode(node) }
                            }
                        },
                )
            }
            if (passwordVisible != null && onTogglePasswordVisibility != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = enabled,
                            role = Role.Button,
                            onClick = onTogglePasswordVisibility,
                        )
                        .semantics { contentDescription = if (passwordVisible) "隐藏密码" else "显示密码" },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(if (passwordVisible) R.drawable.p1_ic_eye else R.drawable.p1_ic_hide),
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
        if (hasError) {
            Text(
                text = errorText.orEmpty(),
                color = AuthError,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp),
            )
        }
    }
}

/**
 * Segmented clickable agreement line (A02/A07).
 * Uses FlowRow so standard 393dp renders on one clean line while narrow/large-font wraps whole segments
 * — never orphan-wrapping a single character of《隐私政策》.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AuthSegmentedAgreement(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .offset(x = (-10).dp)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Checkbox,
                    onClick = { onCheckedChange(!checked) },
                )
                .semantics {
                    contentDescription = if (checked) "取消同意用户协议和隐私政策" else "同意用户协议和隐私政策"
                    stateDescription = if (checked) "已勾选" else "未勾选"
                }
                .testTag("register_agreement_checkbox"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(17.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (checked) P1Colors.ActionTeal else Color.White.copy(alpha = 0.92f))
                    .border(
                        width = 1.2.dp,
                        color = if (checked) P1Colors.ActionTeal else P1Colors.InkMuted.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(5.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Image(
                        painter = painterResource(R.drawable.p1_ic_tick),
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
        FlowRow(
            modifier = Modifier
                .weight(1f)
                .offset(x = (-14).dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "已阅读并同意",
                color = P1Colors.InkSecondary,
                fontSize = 12.8.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            Text(
                text = "《用户协议》",
                color = P1Colors.ActionTeal,
                fontSize = 12.8.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onOpenTerms)
                    .padding(vertical = 4.dp)
                    .testTag("register_terms_link"),
            )
            Text(
                text = "和",
                color = P1Colors.InkSecondary,
                fontSize = 12.8.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            Text(
                text = "《隐私政策》",
                color = P1Colors.ActionTeal,
                fontSize = 12.8.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onOpenPrivacy)
                    .padding(vertical = 4.dp)
                    .testTag("register_privacy_link"),
            )
        }
    }
}

@Composable
internal fun AuthV2ErrorMessage(
    error: String?,
    modifier: Modifier = Modifier,
) {
    if (!error.isNullOrBlank()) {
        Text(
            text = error,
            color = AuthError,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

// Only the active guest's local archive entry may supply the auth shoulder.
internal val LocalGuestPreview = androidx.compose.runtime.compositionLocalOf<Pair<String, android.graphics.Bitmap>?> { null }

@Composable
internal fun rememberGuestPreview(owner: String, ref: String?): Pair<String, android.graphics.Bitmap>? =
    androidx.compose.runtime.key(owner, ref) {
        androidx.compose.runtime.produceState<Pair<String, android.graphics.Bitmap>?>(null, owner, ref) {
            if (ref != null && ref.startsWith("file://")) {
                val path = android.net.Uri.parse(ref).path ?: return@produceState
                val bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(path, opts)
                    opts.inJustDecodeBounds = false
                    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 640) {
                        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
                    }
                    android.graphics.BitmapFactory.decodeFile(path, opts)
                }
                if (bitmap != null) value = ref to bitmap
            }
        }.value
    }

/** Memory only. Cleared on exit, success and owner changes. */
class EntryDraft {
    val account = mutableStateOf("")
    val password = mutableStateOf("")
    var created by mutableStateOf<String?>(null)
        private set
    fun registered(name: String) {
        account.value = name
        password.value = ""
        created = name
    }
    fun clear() { account.value = ""; password.value = ""; created = null }
    fun canRegister(name: String, valid: Boolean, agreed: Boolean, published: Boolean) =
        valid && agreed && published && !name.trim().equals(created, ignoreCase = true)
}

internal val LocalAuthPortrait = androidx.compose.runtime.compositionLocalOf<Modifier> { Modifier }
internal val LocalAuthPhoto = androidx.compose.runtime.compositionLocalOf<Modifier> { Modifier }
internal val LocalAuthRecord = androidx.compose.runtime.compositionLocalOf<String?> { null }
