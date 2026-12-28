package com.yujian.ai

import com.yujian.ai.ui.auth.EntryDraft
import com.yujian.ai.ui.home.R3ShutterPulse
import com.yujian.ai.ui.home.aquaglass.SaveMotion
import com.yujian.ai.ui.home.aquaglass.FishFilmMotion
import com.yujian.ai.ui.p1.*
import com.yujian.ai.ui.recorddetail.DeltaEdit
import org.junit.Assert.*
import org.junit.Test

class DeltaRoutesTest {
    @Test fun registerIntentIsConsumedAndPasswordCleared() {
        val draft = EntryDraft()
        draft.password.value = "synthetic"
        assertFalse(draft.canRegister("demo",true,false,true))
        assertFalse(draft.canRegister("demo",true,true,false))
        assertTrue(draft.canRegister("demo",true,true,true))
        draft.registered("demo")
        assertEquals("",draft.password.value)
        assertEquals("demo",draft.account.value)
        assertFalse(draft.canRegister("DEMO",true,true,true))
        draft.clear()
        assertNull(draft.created)
        assertEquals(1490L,AuthSuccessReceipt.registered(2L).durationMs)
    }
    @Test fun staleMigrationCannotReleaseAnotherSession() {
        val lock = MigrationLockToken("A",2,4)
        assertFalse(lock.matches("B",2,4))
        assertFalse(lock.matches("A",3,4))
        assertFalse(lock.matches("A",2,5))
        assertTrue(lock.matches("A",2,4))
        val guest = com.yujian.ai.ui.home.CatchArchiveState(ownerKey = "guest:test",resolved = true)
        assertFalse(guest.beginLoad("B").resolved)
    }
    @Test fun matrix() {
        val variants = mutableSetOf<String>()
        for (owner in listOf("guest:test","auth:test")) for (source in listOf("camera","album"))
            for (face in listOf("A","B")) for (home in listOf(true,false)) {
                val id = listOf(owner.substringBefore(":"),source,face,home).joinToString("-")
                variants.add(id)
                val route = if (home) "home" else savedDetailRoute(id)
                assertEquals(!home,route.endsWith("?section=memory"))
                if (!home) assertEquals("catch/"+id+"?section=memory",route)
                assertEquals(if(home && owner.startsWith("guest:")) 490f else 320f,
                    SaveMotion.durationMs(true,home,owner),0f)
                assertEquals(320f,SaveMotion.durationMs(false,home,owner),0f)
            }
        assertEquals(16,variants.size)
    }
    @Test fun flipAndReverseKeepMetadataStill() {
        for (ms in 0..890) for (reverse in listOf(true,false)) {
            val pose = FishFilmMotion.flip(ms.toFloat(),reverse)
            assertEquals(620f * (if (reverse) 890-ms else ms) / 890f,pose.localT,.001f)
            assertEquals(1f,pose.metaAlpha,0f)
        }
    }
    @Test fun keyboardAndLegacyDraft() {
        assertEquals("1234.56", "12345.567".fold("") { s,k -> DeltaEdit.digit(s,k.toString()) })
        assertEquals("0.1",DeltaEdit.digit("0.1","."))
        val long = "𩸽".repeat(301)
        assertEquals(long,DeltaEdit.story(long,long+"!"))
        assertEquals(long.dropLast(2),DeltaEdit.story(long,long.dropLast(2)))
        assertEquals("湖",DeltaEdit.dictate("湖","湖"))
    }
    @Test fun mediaUndoNeverMutatesTheOriginalOrder() {
        val all = listOf("a","b","c").map { com.yujian.ai.catches.CatchMemoryMedia(it,it,"image/jpeg") }
        val pending = linkedMapOf("b" to all[1],"a" to all[0])
        fun visible() = all.filterNot { it.id in pending }
        assertEquals(listOf(all[2]), visible())
        pending.remove("a")
        assertEquals(listOf(all[0],all[2]), visible())
        fun eligible(resumed: Boolean) = com.yujian.ai.ui.recorddetail.mayUnlink(resumed,pending["b"],all[1],all)
        assertFalse(eligible(false))
        assertTrue(eligible(true))
        pending.remove("b")
        assertFalse(eligible(true))
        assertEquals(all,visible())
    }
    @Test fun singleWave() {
        for (ms in listOf(0L,160L,230L,539L,540L)) {
            assertEquals(ms !in 1L..539L,R3ShutterPulse.legacyAllowed(R3ShutterPulse.Owner.CAMERA,ms,false))
            assertTrue(R3ShutterPulse.legacyAllowed(R3ShutterPulse.Owner.NONE,ms,false))
            assertTrue(R3ShutterPulse.legacyAllowed(R3ShutterPulse.Owner.CAMERA,ms,true))
            assertFalse(R3ShutterPulse.legacyAllowed(R3ShutterPulse.Owner.NAVIGATION,ms,false))
        }
    }
}
