package com.yujian.ai.ui.home.aquaglass

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.yujian.ai.ui.home.CaptureNavigationTransition
import com.yujian.ai.ui.home.HomeMotionState
import com.yujian.ai.ui.home.captureClickHaptic
import com.yujian.ai.ui.identify.RecognitionFirstCaptureGuideStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Capture entry: frozen crystal artwork (`06_CAPTURE_CTA`) plus the existing business activation.
 *
 * The activation order is intentionally identical to the inherited `HomeCameraButton`:
 * first-run guide → camera permission → `CaptureNavigationTransition` morph → navigation. Only the
 * artwork is new, so the capture flow itself is not at risk.
 */
@Composable
internal fun AquaGlassCaptureCta(
    layout: AquaGlassLayout,
    maps: AquaGlassFrozenMaps,
    motionState: HomeMotionState,
    onIdentify: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val guideStore = remember(context) { RecognitionFirstCaptureGuideStore(context) }
    val activationJob = remember { arrayOfNulls<Job>(1) }
    val transitionActive = CaptureNavigationTransition.active.value

    fun activate() {
        if (CaptureNavigationTransition.active.value) return
        CaptureNavigationTransition.homeDiameterDp = layout.ctaOpticalDp
        CaptureNavigationTransition.begin()
        activationJob[0] = scope.launch {
            delay(CaptureNavigationTransition.HeroExpandMs)
            CaptureNavigationTransition.entering.value = true
            onIdentify()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) activate() else onIdentify()
    }

    DisposableEffect(Unit) {
        onDispose {
            activationJob[0]?.cancel()
            if (!CaptureNavigationTransition.entering.value) CaptureNavigationTransition.finish()
        }
    }

    val artW = layout.heroWidthDp * AquaGlassReference.CTA_ART_W_PX / AquaGlassReference.HERO_W_PX
    val artH = layout.heroHeightDp * AquaGlassReference.CTA_ART_H_PX / AquaGlassReference.HERO_H_PX
    val active = motionState.running && !motionState.reduceMotion
    val sceneTime = if (active) motionState.sceneTimeSeconds else 0f
    val highlightAlpha = if (active) {
        (0.18f + 0.22f * (0.5f + 0.5f * sin(2f * PI.toFloat() * sceneTime / 4.6f))).coerceIn(0f, 0.5f)
    } else {
        0.22f
    }

    Box(
        modifier = modifier
            .size(artW.dp, artH.dp)
            .offset(layout.ctaArt.left.dp, layout.ctaArt.top.dp)
            .alpha(if (transitionActive) 0f else 1f)
            .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                CaptureNavigationTransition.homeCenter = bounds.center
                CaptureNavigationTransition.homeDiameterDp = layout.ctaOpticalDp
            }
            .testTag("aqua-home-cta")
            .clickable(role = Role.Button) {
                if (!transitionActive) captureClickHaptic(context, view)
                if (!guideStore.isCompleted()) {
                    onIdentify()
                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    activate()
                } else {
                    permission.launch(Manifest.permission.CAMERA)
                }
            },
    ) {
        maps.ctaCrystal?.let { crystal ->
            Image(
                bitmap = crystal.asImageBitmap(),
                contentDescription = AquaGlassReference.CTA_LABEL,
                modifier = Modifier.fillMaxSize().testTag("aqua-home-cta-art"),
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
            )
        }
        maps.ctaHighlight?.let { highlight ->
            Image(
                bitmap = highlight.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().alpha(highlightAlpha),
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
            )
        }
    }
}