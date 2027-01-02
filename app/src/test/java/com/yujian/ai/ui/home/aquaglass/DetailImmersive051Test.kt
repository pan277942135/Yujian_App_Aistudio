package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.v3.FishBox
import com.yujian.ai.ui.recognition.v3.ImmersiveWindow
import com.yujian.ai.ui.recorddetail.detailUpgrade051
import com.yujian.ai.ui.recorddetail.detailMatchesPhoto
import org.junit.Assert.*
import org.junit.Test

class DetailImmersive051Test {
    @Test fun remoteDetailRequiresDecodedBytesEvenForUnchangedUrl() {
        val first = "a".repeat(64)
        val replacement = "b".repeat(64)
        assertFalse(detailMatchesPhoto("member", null, first))
        assertFalse(detailMatchesPhoto("member", replacement, first))
        assertTrue(detailMatchesPhoto("member", replacement, replacement))
        assertFalse(detailMatchesPhoto("member", "", ""))
        assertFalse(detailMatchesPhoto("", first, first))
        assertTrue(detailMatchesPhoto("guest:local", null, first))
    }


    @org.junit.Test fun pendingBackBelongsOnlyToTheOpeningEntry() {
        val gate = com.yujian.ai.DetailOpeningEntries<Any>()
        val target = Any()
        val other = Any()
        check(!gate.request(target))
        check(!gate.mounted(other))
        check(gate.mounted(target))
        check(gate.request(target))
        gate.disposed(target)
        check(!gate.request(target))
        gate.disposed(target)
        check(!gate.mounted(target))
        check(gate.request(other))
    }

    @Test fun stationaryPhotoSurvivesLeaseReleaseBeforeResume() {
        assertTrue(realmFrameReady(0L, receiving = true, idlePhoto = true, playing = false))
        assertTrue(realmFrameReady(0L, receiving = false, idlePhoto = true, playing = false))
        assertFalse(realmFrameReady(0L, receiving = false, idlePhoto = false, playing = false))
        assertFalse(realmFrameReady(0L, receiving = false, idlePhoto = true, playing = true))
        assertTrue(realmFrameReady(1L, receiving = false, idlePhoto = false, playing = true))
    }

    @Test fun prefetchBelongsToOneLocalTransitionAndFileRevision() {
        val k = PhotoReadKey("t", "guest:a", "one", "c", "file", 1L, 245L, 42L)
        assertEquals(k, k.copy())
        listOf(k.copy(token="other"), k.copy(owner="guest:b"), k.copy(id="two"), k.copy(client=null),
            k.copy(version="other"), k.copy(revision=2), k.copy(bytes=244), k.copy(modified=43))
            .forEach { assertNotEquals(k, it) }
    }

    @Test fun earlyBackOnlyConsumesTheMatchingHomeOpen() {
        assertEquals(EarlyDetailBack.CANCEL, earlyDetailBack(true, true, false))
        assertEquals(EarlyDetailBack.POP, earlyDetailBack(true, false, true))
        assertEquals(EarlyDetailBack.DELEGATE, earlyDetailBack(false, true, false))
        assertEquals(EarlyDetailBack.DELEGATE, earlyDetailBack(true, false, false))
    }

    @Test fun timeSpentLandingIsNotGrantedAgain() {
        val clock = DetailReturn051(10_000L)
        assertEquals(5000L, clock.remaining(10_000L))
        assertEquals(1L, clock.remaining(14_999L))
        assertEquals(0L, clock.remaining(15_000L))
        assertEquals(0L, clock.remaining(17_000L))
    }

    @Test fun rejectStaleOrInvisibleTargets() {
        val box = Rect(10f, 20f, 380f, 500f)
        val slot = CatchTransitionSession("active", "catch", "hash", "owner", 4,
            "image", "v2", box, box, 10f)
        val pose = PhotoEndpoint.fit(box, .75f, 10f)
        assertTrue(detailTarget051(slot, "active", "catch", "v2", box, pose))
        assertFalse(detailTarget051(slot, "old", "catch", "v2", box, pose))
        assertFalse(detailTarget051(slot, "active", "other", "v2", box, pose))
        assertFalse(detailTarget051(slot, "active", "catch", "v1", box, pose))
        assertFalse(detailTarget051(slot, "active", "catch", "v2", Rect.Zero, pose))
        assertFalse(detailTarget051(slot, "active", "catch", "v2", box, pose.copy(image = Rect.Zero)))
    }

    @Test fun lateMaskCanImproveOnlyTheUnownedL4AfterLanding() {
        val l4 = ImmersiveWindow.auto(941, 1672, null)
        val clear = ImmersiveWindow.auto(941, 1672, FishBox(.02, .46, .99, .66))
        assertFalse(detailUpgrade051(l4, clear, true))
        assertTrue(detailUpgrade051(l4, clear, false))
        assertFalse(detailUpgrade051(clear, clear, false))
        assertFalse(detailUpgrade051(clear, l4, false))
        assertFalse(detailUpgrade051(l4, clear.copy(width = 500), false))
    }

    @Test fun alternateAspectsRetainTheProvidedBox() {
        for ((w, h) in listOf(1200 to 1200, 1920 to 1080, 901 to 1600)) {
            val plan = ImmersiveWindow.auto(w, h, FishBox(.14, .37, .82, .62))
            assertTrue(plan.valid())
            assertTrue(requireNotNull(plan.keep) >= .99999)
            println("DETAIL051 ${w}x$h ${plan.level} keep=${plan.keep} rect=${plan.rect}")
        }
    }
}
