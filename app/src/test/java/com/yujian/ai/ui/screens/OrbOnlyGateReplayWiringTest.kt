package com.yujian.ai.ui.screens

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OrbOnlyGateReplayWiringTest {

    @Test
    fun revealDecisionReplaysEarlyOrbOnlyRouteAfterParentSatisfies() {
        val app = File("src/main/java/com/yujian/ai/YujianApp.kt").readText()

        assertTrue(app.contains("ORB_ONLY_GATE_REPLAY_AFTER_REVEAL"))
        assertTrue(app.contains("RecognitionGateId.REVEAL_DECISION"))
        assertTrue(app.contains("RecognitionRevealDecisionState.ORB_ONLY_READY"))
        assertTrue(app.contains("revealSessionStore.snapshot?.orbOnlyReturnPathSnapshot"))
        assertTrue(app.contains("armRecognitionGate(RecognitionGateId.ORB_ONLY_RETURN_PATH)"))
        assertTrue(app.contains("ORB_ONLY_RETURN_PATH:\${route.pathId}:v\${route.geometryVersion}:replay-after-reveal"))
        assertTrue(app.contains("route.sessionId == event.recognitionSessionId"))
        assertTrue(app.contains("route.attemptId == event.attemptId"))
        assertTrue(app.contains("route.photoSha256 == event.contentHash"))
    }
}
