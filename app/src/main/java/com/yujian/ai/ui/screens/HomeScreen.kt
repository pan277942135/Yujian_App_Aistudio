package com.yujian.ai.ui.screens

import android.app.Activity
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
) {
    val view = LocalView.current
    val homeMotionState = motionStateOverride ?: rememberHomeMotionState()

    DisposableEffect(view) {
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
                isAppearanceLightStatusBars = true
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
        } else if (isResolving && recentCatches.isEmpty()) {
            // Unresolved cold start / archive load / error state: hold a calm static
            // water backdrop instead of flashing the dawn empty home or fake cards.
            CaptureFrostedBackground(Modifier.fillMaxSize())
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
            )
        }
    }
}
