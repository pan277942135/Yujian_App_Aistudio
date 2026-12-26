package com.yujian.ai.ui.fishguide

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class FishGuideTransitionPhase {
    IDLE,
    ENTERING,
    ACTIVE,
    RETURNING,
}

data class FishGuideFlightOrigin(
    val speciesId: String,
    val speciesName: String,
    val rectInWindow: Rect,
    val rotationDeg: Float,
    val imageUrl: String?,
    val imageCacheIdentity: String?,
    val discovered: Boolean,
    val bitmap: Bitmap?,
    val ringAngleDeg: Float,
)

/**
 * Lightweight UI-only transition coordinator for Fish Guide Ring <-> Species Detail.
 * Lives in YujianApp composition (never passes Bitmaps through NavHost routes).
 * Guarantees:
 * - Single-object flight when entered from a real ring card (`fromRing == true`)
 * - Normal navigation (no fake origin) for catch-detail deep-links (`fromRing == false`)
 * - Lock released after UNLOCK_MS (555ms) or immediately on cancel/dispose
 * - Remembers ring angle, last speciesId, and last settled knowledge role per species
 * - Suppresses unfold replay when returning from detail or archive
 */
@Stable
class FishGuideTransitionCoordinator {
    var phase by mutableStateOf(FishGuideTransitionPhase.IDLE)
        private set

    var fromRing by mutableStateOf(false)
        private set

    var origin by mutableStateOf<FishGuideFlightOrigin?>(null)
        private set

    var locked by mutableStateOf(false)
        private set

    /** Continuous flight progress: 0 = ring home, 1 = species detail. */
    val progress = Animatable(0f)

    /** Target detail main poster bounds in window coordinates (updated by Detail on layout). */
    var detailTargetRect by mutableStateOf<Rect?>(null)

    /** Persisted ring state across detail & archive round trips. */
    var savedRingAngleDeg by mutableFloatStateOf(0f)
    var savedSelectedSpeciesId by mutableStateOf<String?>(null)
    var hasPlayedUnfoldThisSession by mutableStateOf(false)

    /** Species ID waiting to smoothly align to top on return from detail. */
    var pendingReturnSpeciesId by mutableStateOf<String?>(null)

    /** Per-species last settled knowledge role (HERO, IDENTIFICATION, ECO, GEAR, SKILL). */
    private val settledRoleBySpecies = HashMap<String, String>()

    private var activeJob: Job? = null
    private var unlockJob: Job? = null
    private var currentInstanceToken: Int = 0

    private val frozenEase = CubicBezierEasing(
        FishGuideR2Tokens.EASE_X1,
        FishGuideR2Tokens.EASE_Y1,
        FishGuideR2Tokens.EASE_X2,
        FishGuideR2Tokens.EASE_Y2,
    )

    fun saveSettledRole(speciesId: String, role: String) {
        if (speciesId.isNotBlank() && role.isNotBlank()) {
            settledRoleBySpecies[speciesId] = role
        }
    }

    fun savedSettledRole(speciesId: String): String =
        settledRoleBySpecies[speciesId] ?: "HERO"

    fun clearSession() {
        cancelAndReset()
        savedRingAngleDeg = 0f
        savedSelectedSpeciesId = null
        hasPlayedUnfoldThisSession = false
        pendingReturnSpeciesId = null
    }

    fun beginEnter(
        flightOrigin: FishGuideFlightOrigin,
        reduceMotion: Boolean,
        scope: CoroutineScope,
        onNavigate: () -> Unit,
    ) {
        if (locked) return
        activeJob?.cancel()
        unlockJob?.cancel()
        currentInstanceToken++
        val token = currentInstanceToken

        savedRingAngleDeg = flightOrigin.ringAngleDeg
        savedSelectedSpeciesId = flightOrigin.speciesId
        pendingReturnSpeciesId = null
        origin = flightOrigin
        fromRing = true
        phase = FishGuideTransitionPhase.ENTERING
        locked = true

        // Navigate immediately — never wait for HERO network payload.
        onNavigate()

        if (reduceMotion) {
            scope.launch {
                progress.snapTo(1f)
                if (token == currentInstanceToken) {
                    phase = FishGuideTransitionPhase.ACTIVE
                    locked = false
                }
            }
            return
        }

        unlockJob = scope.launch {
            delay(FishGuideR2Tokens.UNLOCK_MS)
            if (token == currentInstanceToken) {
                locked = false
            }
        }
        activeJob = scope.launch {
            try {
                progress.snapTo(0f)
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = FishGuideR2Tokens.FLIGHT_DURATION_MS,
                        easing = frozenEase,
                    ),
                )
                if (token == currentInstanceToken) {
                    phase = FishGuideTransitionPhase.ACTIVE
                }
            } finally {
                if (token == currentInstanceToken && phase == FishGuideTransitionPhase.ENTERING) {
                    phase = FishGuideTransitionPhase.ACTIVE
                }
            }
        }
    }

    fun beginReturn(
        speciesId: String,
        reduceMotion: Boolean,
        scope: CoroutineScope,
        onPopBack: () -> Unit,
    ) {
        if (!fromRing || origin == null || origin?.speciesId != speciesId) {
            cancelAndReset()
            onPopBack()
            return
        }
        if (phase == FishGuideTransitionPhase.RETURNING) return
        activeJob?.cancel()
        unlockJob?.cancel()
        currentInstanceToken++
        val token = currentInstanceToken

        pendingReturnSpeciesId = speciesId
        savedSelectedSpeciesId = speciesId
        phase = FishGuideTransitionPhase.RETURNING
        locked = true

        if (reduceMotion) {
            scope.launch {
                progress.snapTo(0f)
                if (token == currentInstanceToken) {
                    onPopBack()
                    resetIdle()
                }
            }
            return
        }

        unlockJob = scope.launch {
            delay(FishGuideR2Tokens.UNLOCK_MS)
            if (token == currentInstanceToken) {
                locked = false
            }
        }
        activeJob = scope.launch {
            try {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = FishGuideR2Tokens.FLIGHT_DURATION_MS,
                        easing = frozenEase,
                    ),
                )
            } finally {
                if (token == currentInstanceToken) {
                    onPopBack()
                    resetIdle()
                }
            }
        }
    }

    /** Called when detail is opened from outside the ring (e.g., catch detail deep-link). */
    fun markDirectEntry() {
        cancelAndReset()
        fromRing = false
    }

    fun cancelAndReset() {
        activeJob?.cancel()
        unlockJob?.cancel()
        activeJob = null
        unlockJob = null
        currentInstanceToken++
        resetIdle()
    }

    private fun resetIdle() {
        phase = FishGuideTransitionPhase.IDLE
        fromRing = false
        locked = false
        origin = null
        detailTargetRect = null
    }
}
