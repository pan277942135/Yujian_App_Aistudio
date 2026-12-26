package com.yujian.ai.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import com.yujian.ai.R
import com.yujian.ai.ui.designsystem.components.YuJianBackAction
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianIconAction
import com.yujian.ai.ui.designsystem.components.YuJianIconActionFamily
import com.yujian.ai.ui.designsystem.components.YuJianIconActionTone
import com.yujian.ai.ui.designsystem.components.YuJianTitleOnlyTopBar
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.designsystem.lakeglass.LakeGlassBackgroundHost
import kotlinx.coroutines.delay

internal val AuthActiveAccent = YuJianColors.ActiveAccent
internal val AuthBorder = Color(0xFFD5DFE6)
internal val AuthError = Color(0xFF9B3026)

@Composable
internal fun AuthV2Scaffold(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF9FBFA)),
    ) {
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val compact = maxHeight < 640.dp
        val topSpace = when {
            imeVisible -> 68.dp
            compact -> 100.dp
            else -> (maxHeight * 0.35f).coerceIn(168.dp, 324.dp)
        }
        // A fixed full-viewport lake prevents the horizon from moving when a field gains focus.
        LakeGlassBackgroundHost(modifier = Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.43f to Color.Transparent,
                    0.98f to Color(0x776BD6D6),
                ),
            ),
        )
        if (!imeVisible && !compact) {
            Image(
                painter = painterResource(R.drawable.kf00_ag22_brand_wordmark),
                contentDescription = null,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding()
                    .padding(top = 54.dp).size(width = 96.dp, height = 48.dp),
            )
        }
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 500.dp)
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = topSpace, bottom = 24.dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xEDF1FCFC), Color(0xDFD4F6F4))))
                .border(1.dp, Color.White.copy(alpha = 0.86f), shape)
                .padding(horizontal = 20.dp, vertical = 20.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                YuJianTitleOnlyTopBar(
                    title = title,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalPadding = 0.dp,
                    minHeight = 0.dp,
                    statusBarInset = false,
                    titleStyle = YuJianTypography.pageTitle.copy(
                        fontSize = 28.sp,
                        lineHeight = 36.sp,
                        color = YuJianColors.DeepLakeBlue,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
                Text(
                    text = subtitle,
                    color = YuJianColors.MistBlueGray,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 13.dp),
                )
            }
            content()
        }
        YuJianBackAction(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 10.dp, top = 4.dp),
        )
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
internal fun AuthV2Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    helperText: String? = null,
    errorText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions(),
    focusRequester: FocusRequester? = null,
    autofillType: AutofillType? = null,
    passwordVisible: Boolean? = null,
    onTogglePasswordVisibility: (() -> Unit)? = null,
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester),
    ) {
        Text(
            text = label,
            color = YuJianColors.DeepLakeBlue,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 7.dp)
                .heightIn(min = 56.dp)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onGloballyPositioned { layout ->
                    autofillNode?.boundingBox = layout.boundsInWindow()
                }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) {
                        autofillNode?.let { node -> autofill?.requestAutofillForNode(node) }
                    } else {
                        autofillNode?.let { node -> autofill?.cancelAutofillForNode(node) }
                    }
                },
            enabled = enabled,
            isError = !errorText.isNullOrBlank(),
            singleLine = true,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            supportingText = (errorText ?: helperText)?.let { message ->
                {
                    Text(
                        text = message,
                        color = if (errorText != null) AuthError else YuJianColors.MistBlueGray,
                        fontSize = 14.sp,
                        lineHeight = 16.sp,
                    )
                }
            },
            textStyle = YuJianTypography.body.copy(fontSize = 16.sp, lineHeight = 20.sp),
            placeholder = {
                Text(
                    text = placeholder,
                    color = YuJianColors.MistBlueGray.copy(alpha = 0.72f),
                    fontSize = 14.sp,
                )
            },
            leadingIcon = leadingIcon?.let { icon ->
                {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = YuJianColors.MistBlueGray,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
            trailingIcon = if (passwordVisible != null && onTogglePasswordVisibility != null) {
                {
                    YuJianIconAction(
                        icon = if (passwordVisible) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Visibility
                        },
                        contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                        onClick = onTogglePasswordVisibility,
                        family = YuJianIconActionFamily.CONTEXT,
                        tone = YuJianIconActionTone.ON_LIGHT,
                        enabled = enabled,
                    )
                }
            } else {
                null
            },
            visualTransformation = visualTransformation,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AuthActiveAccent,
                unfocusedBorderColor = AuthBorder,
                disabledBorderColor = Color(0xFFE3E9E9),
                errorBorderColor = AuthError,
                focusedTextColor = YuJianColors.DeepLakeBlue,
                unfocusedTextColor = YuJianColors.DeepLakeBlue,
                disabledTextColor = YuJianColors.MistBlueGray,
                cursorColor = AuthActiveAccent,
                focusedContainerColor = Color.White.copy(alpha = 0.96f),
                unfocusedContainerColor = Color.White.copy(alpha = 0.94f),
                disabledContainerColor = Color(0xFFF2F5F5),
            ),
        )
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
            fontSize = 14.sp,
            lineHeight = 18.sp,
            modifier = modifier.fillMaxWidth(),
        )
    }
}
