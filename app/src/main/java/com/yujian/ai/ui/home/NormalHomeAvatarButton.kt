package com.yujian.ai.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yujian.ai.R
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.designsystem.color.YuJianColors

/**
 * NH07 avatar button shared by every NORMAL home implementation.
 *
 * Extracted verbatim from `GeminiAvatarButton` so the Aqua Glass home reuses the already verified
 * identity machine (`normalHomeAvatarState` / `normalHomeAvatarVisual` / action + a11y strings)
 * instead of drawing a second avatar. Exactly one state machine exists for the avatar.
 *
 * Contract (R1-02): GUEST / DEFAULT / LOADING / FAILURE all render `nh07_default_avatar_3x_192`
 * (SHA b79dc7ea…); only a successfully decoded profile photo replaces it, and the remote decode is
 * keyed by owner + url + token so a different owner can never inherit the previous bitmap.
 */
@Composable
internal fun NormalHomeAvatarButton(
    isLoggedIn: Boolean,
    avatarUrl: String?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    avatarSize: Dp,
    touchTargetSize: Dp,
    onLoginClick: () -> Unit,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "gemini-home-avatar",
    glassRim: Boolean = false,
    fallbackArt: Modifier = Modifier,
) {
    val resolvedUrl = if (isLoggedIn) resolveImageUrl(avatarUrl)?.takeIf(String::isNotBlank) else null
    val loadResult = remember(isLoggedIn, resolvedUrl, accessToken) { mutableStateOf<Boolean?>(null) }
    val avatarState = normalHomeAvatarState(isLoggedIn, resolvedUrl, loadResult.value)
    val description = normalHomeAvatarContentDescription(isLoggedIn)
    val click = when (normalHomeAvatarAction(isLoggedIn)) {
        NormalHomeAvatarAction.LOGIN -> onLoginClick
        NormalHomeAvatarAction.PROFILE -> onProfileClick
    }
    val stateLabel = normalHomeAvatarStateDescription(avatarState)

    Box(
        modifier = modifier
            .size(touchTargetSize)
            .semantics {
                contentDescription = description
                role = Role.Button
                stateDescription = stateLabel
            }
            .clickable(role = Role.Button, onClick = click)
            .testTag("$testTagPrefix-button")
            .captureGeminiHomeBounds("$testTagPrefix-button"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize).then(com.yujian.ai.ui.auth.LocalAuthPortrait.current)
                .align(Alignment.CenterEnd)
                .offset(y = (-1).dp)
                .testTag("$testTagPrefix-visual")
                .captureGeminiHomeBounds("$testTagPrefix-visual"),
        ) {
            if (normalHomeAvatarUsesNh07(normalHomeAvatarVisual(avatarState))) {
                Image(
                    painter = painterResource(R.drawable.nh07_default_avatar_3x_192),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(fallbackArt)
                        .testTag("$testTagPrefix-nh07")
                        .semantics { this[GeminiHomeAvatarResourceKey] = NormalHomeAvatarFallbackResourceName },
                    contentScale = ContentScale.Fit,
                )
            }
            if (avatarState == NormalHomeAvatarState.PROFILE_LOADING ||
                avatarState == NormalHomeAvatarState.PROFILE_IMAGE
            ) {
                key(isLoggedIn, resolvedUrl, accessToken) {
                    RemoteImage(
                        url = resolvedUrl,
                        authToken = accessToken,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .testTag("$testTagPrefix-remote"),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onLoadResult = { loadResult.value = it },
                        placeholder = { Box(Modifier.fillMaxSize()) },
                    )
                }
            }
            if (glassRim) {
                androidx.compose.foundation.Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("$testTagPrefix-glass-rim"),
                ) {
                    val strokePx = (size.minDimension * 0.042f).coerceIn(1.2.dp.toPx(), 2.2.dp.toPx())
                    val rimRadius = (size.minDimension - strokePx) * 0.5f
                    drawCircle(
                        brush = androidx.compose.ui.graphics.Brush.linearGradient(
                            colors = listOf(
                                Color(0xF2FFFFFF),
                                Color(0xAAFFFFFF),
                                Color(0x78C8F5F5),
                            ),
                            start = androidx.compose.ui.geometry.Offset(size.width, 0f),
                            end = androidx.compose.ui.geometry.Offset(0f, size.height),
                        ),
                        radius = rimRadius,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                    )
                }
            }
            if (avatarState == NormalHomeAvatarState.PROFILE_LOADING) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(5.dp)
                        .background(YuJianColors.NormalHomeNavy.copy(alpha = 0.30f), CircleShape)
                        .testTag("$testTagPrefix-loading-indicator"),
                )
            }
        }
    }
}

/** Transparent spacer so the NH07 artwork is never stretched by a taller row. */
@Composable
internal fun NormalHomeAvatarSpacer(size: Dp, color: Color = Color.Transparent) {
    Box(Modifier.size(size).background(color))
}