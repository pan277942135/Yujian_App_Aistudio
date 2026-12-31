package com.yujian.ai.ui.home.aquaglass

import org.junit.Test
import org.junit.Assert.*

class HomeRealmTest {
    @Test fun reorderReversalAndSingleton(){
        assertEquals(1,RealmPaging.index(listOf("b","a"),"a",0))
        assertEquals(0,RealmPaging.index(listOf("b"),"a",1))
        assertEquals(1,RealmPaging.next(0,-1,2))
        assertEquals(0,RealmPaging.next(0,-1,1))
        assertFalse(RealmPaging.advance(21f,22))
        assertTrue(RealmPaging.advance(-30f,55))
        assertTrue(RealmPaging.advance(100f,800))
        assertEquals(390f,RealmPaging.duration(.5f,1f,true),.01f)
    }
    @Test fun lateArrivalCannotTakeOver(){
        val anchor=HomeAnchor()
        val ticket=anchor.begin()
        anchor.save("new","b")
        val ids=listOf("a","b")
        assertFalse(anchor.publish(ticket,ids,"a",true))
        assertEquals("b",anchor.resolve(ids,true))
        assertTrue(anchor.publish(anchor.begin(),ids,"b",false))
        anchor.save("new","a")
        assertEquals("b",anchor.resolve(ids,true))
        assertEquals("a",anchor.resolve(listOf("a"),true))
    }
    private fun catch(id:String,key:String,name:String="")=
        com.yujian.ai.catches.RemoteCatch(id,"file://$id",key,name,1f,"","","")

    @Test fun distinctValidatedAttachmentsOnly(){
        val slots=SchoolSlots(catch("lead","grass_carp"))
        assertNull(slots.candidate(catch("lead","snakehead")))
        assertNull(slots.candidate(catch("same","","草鱼")))
        assertNull(slots.candidate(catch("bad","pending","鳜鱼")))
        assertNull(slots.candidate(catch("conflict","snakehead","草鱼")))
        assertNull(slots.candidate(catch("manual","manual_unknown","鲤鱼")))
        // Missing mask does not consume a species slot.
        assertEquals("mandarin_fish",slots.candidate(catch("missing","","鳜鱼")))
        listOf("mandarin_fish","common_carp","yellow_catfish","crucian_carp").forEachIndexed { i,k ->
            val valid=catch("next$i",k)
            assertEquals(k,slots.candidate(valid))
            slots.accept(k)
            assertNull(slots.candidate(catch("duplicate$i",k)))
        }
        assertTrue(slots.full)
        assertNull(slots.candidate(catch("over","snakehead")))
    }

    @Test fun attachmentIdentityScopesAndVersions(){
        val r=catch("id","grass_carp")
        val first=identity("one",r,"photo",null,1)
        assertNotEquals(first,identity("two",r,"photo",null,1))
        assertNotEquals(first,identity("one",r,"replacement",null,1))
        assertNotEquals(first,identity("one",r,"photo",null,2))
        assertNotEquals(first,identity("one",r.copy(clientRecordId="new"),"photo",null,1))
    }
}
