package com.yujian.ai.ui.screens

import android.app.Activity
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.SoftWater
import com.yujian.ai.ui.home.NormalHomeAvatarButton
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.home.GeminiHomeLayoutVariant
import com.yujian.ai.ui.home.HomeMotionState
import com.yujian.ai.ui.home.aquaglass.AquaGlassHomeContent
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionController
import com.yujian.ai.ui.home.aquaglass.CatchTransitionSource
import com.yujian.ai.ui.home.rememberHomeMotionState
@Composable
internal fun HomeScreen(
    nickname: String,
    statistics: CatchStatistics,
    recentCatches: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    isLoggedIn: Boolean,
    avatarUrl: String?,
    showEmptyState: Boolean,
    isResolving: Boolean = false,
    onIdentify: () -> Unit,
    onAlbumClick: () -> Unit,
    onLoginClick: () -> Unit,
    onSpeciesClick: () -> Unit,
    onCatchesClick: () -> Unit,
    onRecordDaysClick: (() -> Unit)? = null,
    onProfileClick: () -> Unit,
    onCatchClick: (String) -> Unit,
    layoutVariant: GeminiHomeLayoutVariant = GeminiHomeLayoutVariant.ADAPTIVE_V2,
    initialSelectedCatchId: String? = null,
    motionStateOverride: HomeMotionState? = null,
    transitionController: CatchDetailTransitionController? = null,
    onCatchOpen: ((CatchTransitionSource) -> Unit)? = null,
    ownerScope: String,
    onFirstPhotoDrawn: ((String) -> Unit)? = null,
    firstSavePromptVisible: Boolean = false,
    onFirstSaveRegister: (() -> Unit)? = null,
    onFirstSaveDismiss: (() -> Unit)? = null,
    onFirstSaveDisplayed: (() -> Unit)? = null,
    reserveFirstSavePrompt: Boolean = firstSavePromptVisible,
    syncSummary: com.yujian.ai.ui.p1.CatchSyncSummary? = null,
    onRetryUnconfirmed: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val homeMotionState = motionStateOverride ?: rememberHomeMotionState()

    val dawn = com.yujian.ai.ui.welcome.LocalDawn.current
    DisposableEffect(view, dawn) {
        val activity = view.context as? Activity
        activity?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = AndroidColor.TRANSPARENT
            window.navigationBarColor = AndroidColor.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.navigationBarDividerColor = AndroidColor.TRANSPARENT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = dawn == null || dawn.dawnTime >= 480
                isAppearanceLightNavigationBars = false
            }
        }
        onDispose { }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (showEmptyState) {
            // V8 G2: Brand-new R21.2 dawn lakeside empty home. Only mounted when the
            // active owner archive is confirmed empty (never on loading or error).
            com.yujian.ai.ui.home.dawn.R212DawnEmptyHome(
                onIdentify = onIdentify,
                onAlbumClick = onAlbumClick,
                motionState = homeMotionState,
                modifier = Modifier.fillMaxSize(),
            )
            val corner = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 18.dp, top = 8.dp)
            when (
                com.yujian.ai.ui.p1.resolveEmptyHomeAvatarMode(
                    isLoggedIn = isLoggedIn,
                    isResolving = isResolving,
                    allowGuestEntry = com.yujian.ai.BuildConfig.EMPTY_LOGIN,
                )
            ) {
                com.yujian.ai.ui.p1.EmptyHomeAvatarMode.MEMBER_PROFILE -> {
                    NormalHomeAvatarButton(
                        isLoggedIn = true,
                        avatarUrl = avatarUrl,
                        resolveImageUrl = resolveImageUrl,
                        accessToken = accessToken,
                        avatarSize = 40.dp,
                        touchTargetSize = 48.dp,
                        onLoginClick = onLoginClick,
                        onProfileClick = onProfileClick,
                        modifier = corner,
                        testTagPrefix = "empty-home-avatar",
                        glassRim = true,
                    )
                }
                com.yujian.ai.ui.p1.EmptyHomeAvatarMode.GUEST_NH07 -> {
                    // A16: genuine guest state using NH07 artwork (never faking isLoggedIn=true,
                    // never rendering a bulky login pill). Distinct a11y + action handled inside NormalHomeAvatarButton.
                    NormalHomeAvatarButton(
                        isLoggedIn = false,
                        avatarUrl = null,
                        resolveImageUrl = resolveImageUrl,
                        accessToken = "",
                        avatarSize = 40.dp,
                        touchTargetSize = 48.dp,
                        onLoginClick = onLoginClick,
                        onProfileClick = onProfileClick,
                        modifier = corner,
                        testTagPrefix = "empty-home-avatar",
                        glassRim = true,
                    )
                }
                com.yujian.ai.ui.p1.EmptyHomeAvatarMode.HIDDEN_RESOLVING -> Unit
            }
        } else if (isResolving && recentCatches.isEmpty()) {
            // Unresolved cold start / archive load / error state: hold a calm static
            // water backdrop instead of flashing the dawn empty home or fake cards.
            CaptureFrostedBackground(Modifier.fillMaxSize())
            if (isLoggedIn) {
                // An unconfirmed migration is neither a confirmed empty account nor a guest list.
                NormalHomeAvatarButton(
                    isLoggedIn = true, avatarUrl = avatarUrl, resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken, avatarSize = 40.dp, touchTargetSize = 48.dp,
                    onLoginClick = onLoginClick, onProfileClick = onProfileClick,
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp),
                    testTagPrefix = "checking-home-avatar", glassRim = true,
                )
                androidx.compose.foundation.layout.Column(
                    Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("云端鱼获尚未核实", color = DeepInk)
                    TextButton(onClick = onIdentify) { Text("拍照识鱼", color = DeepInk) }
                    TextButton(onClick = onAlbumClick) { Text("从相册选择", color = DeepInk) }
                }
            }
        } else {
            // KF00 Aqua Glass V2.2: the NORMAL home is a from-scratch implementation on the
            // frozen resource pack. The old GeminiNormalHomeContent is no longer called here.
            AquaGlassHomeContent(
                statistics = statistics,
                recentCatches = recentCatches,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                isLoggedIn = isLoggedIn,
                avatarUrl = avatarUrl,
                onIdentify = onIdentify,
                onLoginClick = onLoginClick,
                onSpeciesClick = onSpeciesClick,
                onCatchesClick = onCatchesClick,
                onRecordDaysClick = onRecordDaysClick ?: {},
                onProfileClick = onProfileClick,
                onCatchClick = onCatchClick,
                isResolving = isResolving,
                motionState = homeMotionState,
                initialSelectedCatchId = initialSelectedCatchId,
                modifier = Modifier.fillMaxSize(),
                transitionController = transitionController,
                onCatchOpen = onCatchOpen,
                ownerScope = ownerScope,
                onFirstPhotoDrawn = onFirstPhotoDrawn,
                firstSavePromptVisible = firstSavePromptVisible,
                onFirstSaveRegister = onFirstSaveRegister,
                onFirstSaveDismiss = onFirstSaveDismiss,
                onFirstSaveDisplayed = onFirstSaveDisplayed,
                reserveFirstSavePrompt = reserveFirstSavePrompt,
                syncSummary = syncSummary,
                onRetryUnconfirmed = onRetryUnconfirmed,
            )
        }
    }
}
