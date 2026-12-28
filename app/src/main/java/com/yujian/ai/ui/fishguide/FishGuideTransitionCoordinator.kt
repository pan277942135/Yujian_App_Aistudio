package com.yujian.ai.ui.fishguide

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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

    var tracks by mutableStateOf(flightTracks(0f, false))
        private set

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
    private var currentInstanceToken: Int = 0

    fun saveSettledRole(speciesId: String, role: String) {
        if (speciesId.isNotBlank() && role.isNotBlank()) {
            settledRoleBySpecies[speciesId] = role
        }
    }

    fun savedSettledRole(speciesId: String): String =
        settledRoleBySpecies[speciesId] ?: "HERO"

    fun clearSession() {
        cancelAndReset()
        settledRoleBySpecies.clear()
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
        if (locked || phase != FishGuideTransitionPhase.IDLE) return
        savedRingAngleDeg = flightOrigin.ringAngleDeg
        savedSelectedSpeciesId = flightOrigin.speciesId
        hasPlayedUnfoldThisSession = true
        pendingReturnSpeciesId = null
        origin = flightOrigin
        fromRing = true
        startFlight(false, reduceMotion, scope, onNavigate)
    }

    fun beginReturn(
        speciesId: String,
        reduceMotion: Boolean,
        scope: CoroutineScope,
        onPopBack: () -> Unit,
    ) {
        if (locked || phase != FishGuideTransitionPhase.ACTIVE || origin?.speciesId != speciesId) return
        pendingReturnSpeciesId = speciesId
        savedSelectedSpeciesId = speciesId
        // The outgoing detail stays mounted for the flight while NavHost restores the actual ring.
        startFlight(true, reduceMotion, scope, onPopBack)
    }

    fun updateReturnSource(rect: Rect, rotation: Float) {
        if (phase == FishGuideTransitionPhase.RETURNING && !rect.isEmpty) {
            origin = origin?.copy(rectInWindow = rect, rotationDeg = rotation)
        }
    }

    private fun startFlight(returning: Boolean, reduce: Boolean, scope: CoroutineScope, navigate: () -> Unit) {
        val token = ++currentInstanceToken
        activeJob?.cancel()
        locked = true
        phase = if (returning) FishGuideTransitionPhase.RETURNING else FishGuideTransitionPhase.ENTERING
        tracks = flightTracks(0f, returning, reduce)
        fun complete() {
            if (token != currentInstanceToken) return
            tracks = flightTracks(0f, returning, true)
            if (returning) resetIdle() else {
                phase = FishGuideTransitionPhase.ACTIVE
                locked = false
            }
        }
        try {
            navigate()
        } catch (failure: Throwable) {
            cancelAndReset()
            throw failure
        }
        if (reduce) return complete()
        activeJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            try {
                val duration = FishGuideR2Tokens.UNLOCK_MS
                animate(0f, duration.toFloat(), animationSpec = tween(duration.toInt(), easing = LinearEasing)) { ms, _ ->
                    if (token == currentInstanceToken) tracks = flightTracks(ms, returning)
                }
            } finally {
                complete()
            }
        }
    }

    /** Called when detail is opened from outside the ring (e.g., catch detail deep-link). */
    fun markDirectEntry() {
        cancelAndReset()
        fromRing = false
    }

    fun cancelAndReset() {
        currentInstanceToken++
        activeJob?.cancel()
        activeJob = null
        pendingReturnSpeciesId = null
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
