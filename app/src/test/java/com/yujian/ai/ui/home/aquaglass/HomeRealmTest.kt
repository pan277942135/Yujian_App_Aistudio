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
}
