package com.yujian.ai.ui.recognition.reveal

/**
 * P0-08 single visual-ownership rule for the Result surface.
 *
 * Business snapshot attachment ([RecognitionHandoffTransactionStatus.RESULT_ATTACHED])
 * only authorizes the Result data to be pre-mounted. It must NOT by itself make the
 * Result surface visible/interactive while the Orb/Glyph scene still owns the screen.
 *
 * Visibility/interaction is granted only by one of two terminal routes:
 *  1. clean ownership transfer: scene owner transferred + optical residue settled +
 *     Result scene stable (or the transaction already reached HANDOFF_COMPLETED);
 *  2. an explicit degraded terminal: visual teardown completed or the native-name
 *     recovery form became legally exposed.
 *
 * This object is intentionally side-effect free so the session store, navigation
 * acceptance and Compose coordinator all evaluate the same predicate instead of each
 * re-deriving a weaker shortcut.
 */
enum class ResultSurfaceOwnership {
    /** Data may be cached/pre-composed, but the surface must not claim ownership. */
    PREMOUNTED_HIDDEN,

    /** Clean Orb/Glyph -> Result ownership transfer finished; interactions allowed. */
    INTERACTIVE_CLEAN,

    /** Visual chain could not complete, but an explicit degraded terminal is reached. */
    INTERACTIVE_DEGRADED,
}

data class ResultOwnershipSnapshot(
    val dataReady: Boolean,
    val navigationStatus: RecognitionHandoffTransactionStatus?,
    val sceneOwnerTransferred: Boolean,
    val opticalResidueComplete: Boolean,
    val resultSceneStable: Boolean,
    val degradedTeardownComplete: Boolean,
    val nativeNameRecoveryReady: Boolean,
) {
    /**
     * Business attachment states that prove a validated Result payload exists.
     * Earlier states (CREATED/PROCESSING/HANDOFF_READY/NAVIGATION_REQUESTED/...) must
     * not expose the Result surface even if some form state was precomputed.
     */
    val businessAttached: Boolean
        get() = navigationStatus in ATTACHED_STATUSES

    companion object {
        val ATTACHED_STATUSES = setOf(
            RecognitionHandoffTransactionStatus.NON_ANIMATED_RESULT_READY,
            RecognitionHandoffTransactionStatus.RESULT_ATTACHED,
            RecognitionHandoffTransactionStatus.HANDOFF_COMPLETED,
        )
    }
}

object ResultOwnershipPolicy {

    fun evaluate(snapshot: ResultOwnershipSnapshot): ResultSurfaceOwnership {
        if (!snapshot.dataReady || !snapshot.businessAttached) {
            return ResultSurfaceOwnership.PREMOUNTED_HIDDEN
        }

        val cleanTransfer =
            snapshot.navigationStatus == RecognitionHandoffTransactionStatus.HANDOFF_COMPLETED ||
                (snapshot.sceneOwnerTransferred &&
                    snapshot.opticalResidueComplete &&
                    snapshot.resultSceneStable)

        if (cleanTransfer) return ResultSurfaceOwnership.INTERACTIVE_CLEAN

        val degradedTerminal =
            snapshot.degradedTeardownComplete || snapshot.nativeNameRecoveryReady

        return if (degradedTerminal) {
            ResultSurfaceOwnership.INTERACTIVE_DEGRADED
        } else {
            // RESULT_ATTACHED with the Orb still present / residue active is the exact
            // Huawei 6855 ms ORB_RETURN + early Result condition: keep pre-mounted hidden.
            ResultSurfaceOwnership.PREMOUNTED_HIDDEN
        }
    }

    /** The Result form may receive user input only after a clean or degraded terminal. */
    fun canInteract(ownership: ResultSurfaceOwnership): Boolean =
        ownership != ResultSurfaceOwnership.PREMOUNTED_HIDDEN

    /**
     * Visibility for the Result host. Data pre-mount is allowed while hidden so the
     * eventual transition does not recompose from scratch, but the host must not be the
     * visible owner (alpha/translation entrance gated by the caller).
     */
    fun isVisible(ownership: ResultSurfaceOwnership): Boolean =
        ownership != ResultSurfaceOwnership.PREMOUNTED_HIDDEN
}
