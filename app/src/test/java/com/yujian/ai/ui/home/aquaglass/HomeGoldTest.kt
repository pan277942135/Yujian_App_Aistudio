package com.yujian.ai.ui.home.aquaglass

import java.io.File
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class HomeGoldTest {
    private val a=GoldPage("auth:u","a","c1","url1",300)
    private val b=GoldPage("auth:u","b","c2","url2",301)
    private val source=GoldStamp(1,2,"plan","layout","attempt",1L,"path","sha")
    private fun HomeGoldMotion.switch(page:GoldPage):GoldSwitch {
        val token=request(page)
        settled(token,page,true)
        return token
    }

    @Test fun allMilliseconds() {
        val csv=StringBuilder("elapsedMs,demoMs,head,tail,gain,slide\n")
        for(t in 0..770) {
            val p=GoldPose.at(t.toDouble())
            csv.appendLine(listOf(t,t+440,p.head,p.tail,p.gain,p.slide).joinToString(","))
            if(t<=278 || t>=558) assertEquals(0.0,p.gain,0.0)
            if(t<=120 || t==770) assertEquals(0.0,p.head+p.tail,0.0)
            if(t in 363..458) assertEquals(1.0,p.gain,0.0)
            if(t in 278..558) assertEquals(2.0,p.head+p.tail,0.0)
        }
        System.getenv("HG22_OUTPUT")?.let { File(it).writeText(csv.toString()) }
    }

    @Test fun frameBoundariesSurviveDroppedFrames() {
        for(dt in listOf(16_666_667L,11_111_111L,8_333_333L,600_000_000L)) {
            val player=HomeGoldMotion(a.record)
            val token=player.switch(b)
            val seen=mutableListOf<Int>()
            for(i in 0..150) {
                val pose=player.frame(token,source,dt*i,true)
                if(player.elapsed%1==0.0) seen.add(player.elapsed.toInt())
                if(pose!=null && pose.gain>0) assertEquals(1.0,pose.tail,0.0)
                if(player.ticket==null) break
            }
            assertEquals(listOf(0,120,181,278,418,558,646,770),seen.filter { it in listOf(0,120,181,278,418,558,646,770) })
            assertNull(player.ticket)
            assertNull(player.frame(token,source,dt*170,true))
        }
    }

    @Test fun onlySuccessfulFinalPhysicalPageCanPlay() {
        val player=HomeGoldMotion(a.record)
        for(offset in listOf(.38f,.39f,.88f,1f)) {
            assertFalse(goldCentered(301,301,301,offset,true,false))
            assertFalse(goldCentered(301,301,301,0f,false,true))
            assertFalse(goldCentered(301,301,300,0f,false,false))
            val aborted=player.request(b)
            player.cancel("CONSUMED")
            player.settled(aborted,b,true)
            assertNull(player.ticket)
        }
        assertTrue(goldCentered(301,301,301,.0009f,false,false))
        assertFalse(goldCentered(301,301,301,.001f,false,false))
        player.switch(a.copy(page=303))
        assertNull(player.ticket)
        for(page in listOf(b,a,b)) {
            val token=player.switch(page)
            assertEquals(token,player.ticket)
            assertNull(player.frame(token,source,0,true))
            assertNull(player.frame(token,source,120_000_000,true))
            assertNotNull(player.frame(token,source,181_000_000,true))
            for(n in 1..5) player.frame(token,source,n*1_000_000_000L,true)
            assertNull(player.ticket)
            player.settled(token,page,true)
            assertNull(player.ticket)
        }
    }

    @Test fun interruptionAtAnyStageAndStaleCompletionNeverResume() {
        for(cause in listOf("DOWN","CANCEL","DETAIL","LANDING","SHUTTER","PAUSED","REDUCED","REMOVED")) {
            for(ms in listOf(0,80,181,418,646)) {
                val player=HomeGoldMotion(a.record)
                val token=player.switch(b)
                for(t in 0..ms step 10) player.frame(token,source,t*1_000_000L,true)
                player.cancel(cause)
                assertNull(player.frame(token,source,700_000_000,true))
                assertNull(player.ticket)
                player.restored(b.record)
                player.switch(b)
                assertNull(player.ticket)
                val c=player.switch(b.copy(record="c",page=302))
                assertEquals(c,player.ticket)
                assertNull(player.frame(token,source,900_000_000,true))
                assertEquals(c,player.ticket)
            }
        }
    }

    @Test fun verificationCanJoinOnlyDuringSamePhotoHold() {
        val unverified=source.copy(attempt=null,revision=null,path=null)
        for(late in listOf(false,true)) {
            val player=HomeGoldMotion(a.record)
            val token=player.switch(b)
            player.frame(token,unverified,0,false)
            player.frame(token,unverified,if(late) 130_000_000 else 40_000_000,false)
            player.frame(token,source,if(late) 170_000_000 else 60_000_000,true)
            player.frame(token,source,180_000_000,true)
            assertEquals(!late,player.frame(token,source,200_000_000,true)!=null)
        }
        val player=HomeGoldMotion(a.record)
        val token=player.switch(b)
        player.frame(token,unverified.copy(plan="initial"),0,false)
        player.frame(token,source,60_000_000,true)
        assertEquals(0.0,player.elapsed,0.0)
        assertNull(player.frame(token,source,180_000_000,true))
        assertNotNull(player.frame(token,source,181_000_000,true))
        for(changed in listOf(source.copy(bitmap=8),source.copy(generation=7),source.copy(path="new"),
            source.copy(revision=2),source.copy(plan="new"),source.copy(digest="changed"),source.copy(geometry="new"))) {
            val run=HomeGoldMotion(a.record)
            val ticket=run.switch(b)
            run.frame(ticket,source,0,true)
            run.frame(ticket,changed,60_000_000,true)
            assertNull(run.ticket)
        }
    }

    @Test fun lateLayerCannotEnterOnFirstFrameFollowingAMissedDeadline() {
        val run=HomeGoldMotion(a.record)
        val token=run.switch(b)
        run.frame(token,source,0,false)
        run.frame(token,source,119_000_000,false)
        run.frame(token,source,133_000_000,true,127_000_000)
        assertNull(run.ticket)
    }

    @Test fun localAxisAndDepthNeverAssumeScreenDirection() {
        for(angle in listOf(.48,PI+.48,-1.57,1.57)) {
            val pixels=IntArray(256*256) { i ->
                val x=i%256-128; val y=i/256-128
                val u=x*cos(angle)+y*sin(angle); val v=y*cos(angle)-x*sin(angle)
                val span=when { u>85 -> 24; u>52 -> 8; else -> 31 }
                if(abs(u)<107 && abs(v)<span) -1 else 0
            }
            val axis=GoldAxis.inspect(256,pixels)
            assertTrue(axis.directed && axis.dx*cos(angle)+axis.dy*sin(angle)>.98)
            val p=FloatArray(2)
            for(t in listOf(0,120,770)) {
                GoldDepth.project(p,0,64.0,99.0,axis,GoldPose.at(t.toDouble()),166.0,1.0,-6.0)
                assertArrayEquals(floatArrayOf(64f,99f),p,0f)
            }
        }
        val axis=GoldAxis.inspect(120,IntArray(120*70){-1})
        assertFalse(axis.directed)
        val peak=GoldPose.at(278.0)
        assertEquals(1.197,GoldDepth.zoom(peak,0.0,134.0),.001)
        assertEquals(1.256,GoldDepth.zoom(peak,0.0,166.0),.001)
        assertEquals(1.0,GoldDepth.zoom(GoldPose.at(156.0),1.0,134.0),0.0)
        assertEquals(1.0,GoldDepth.zoom(GoldPose.at(734.0),0.0,134.0),0.0)
        assertTrue(GoldPose.at(242.0).tail<1 && GoldPose.at(594.0).head<1)
    }

    @Test fun lightIsConfinedDeterministicAndFollowsBothRealSampleContours() {
        val low=IntArray(180*90){0xff8899aa.toInt()}
        val flat=GoldTexture(180,90,low,GoldAxis.inspect(180,low))
        assertEquals(0,flat.count)
        assertSame(low,flat.shine(GoldPose.at(278.0)))
        val dir=System.getenv("HG22_INPUT") ?: return
        val observations=mutableListOf<String>()
        for(sample in listOf("qing","gui")) {
            val pixels=IntArray(640*778)
            java.io.DataInputStream(File(dir,sample).inputStream().buffered()).use { file ->
                for(i in pixels.indices) pixels[i]=file.readInt()
            }
            val axis=GoldAxis.inspect(640,pixels)
            val texture=GoldTexture(640,778,pixels,axis)
            val peak=texture.shine(GoldPose.at(418.0)).clone()
            val rise=texture.shine(GoldPose.at(363.0)).clone()
            assertFalse(rise.contentEquals(peak))
            assertArrayEquals(peak,texture.shine(GoldPose.at(418.0)))
            assertSame(pixels,texture.shine(GoldPose.at(558.0)))
            var changed=0
            for(i in pixels.indices) if(peak[i]!=pixels[i]) {
                assertTrue(pixels[i] ushr 24>180)
                changed++
            }
            observations.add("$sample directed=${axis.directed} depthClass=${texture.deep} sparks=${texture.count} changed=$changed")
            assertTrue(observations.last(),axis.directed && axis.dy>.9 && texture.count>0 && changed>500)
            assertEquals(sample=="gui",texture.deep)
        }
        File(dir,"observations").writeText(observations.joinToString("\n"))
    }

    @Test fun pagerAndHeroUseTheLiveReceiptAndOriginalDetailSlot() {
        val root=File("src/main/java/com/yujian/ai/ui/home/aquaglass")
        val pager=File(root,"AquaGlassHomeScreen.kt").readText().substringAfter("private fun AquaGlassAlbumPager(")
        val hero=File(root,"AquaGlassHeroCard.kt").readText()
        assertTrue(pager.contains("gold.settled(change") && pager.contains("gold = gold,"))
        assertTrue(pager.contains("bitmap = slot.fourth") && pager.contains("renderPlanHash = slot.third?.planHash"))
        assertFalse(listOf("FishFilmMotion.drag(","FishFilmMotion.tail(","glintGain(","tailProgressMs").any { it in pager })
        val photoDraw = hero.indexOf("drawContent()", hero.indexOf("finalPhotoReceipt.set(null)", hero.indexOf(".drawWithContent {")))
        assertTrue(photoDraw >= 0 && hero.indexOf("glint.draw(") > photoDraw)
        assertFalse(hero.contains("underLayer.record"))
        assertTrue(hero.contains("proof?.matches(") && hero.contains("Gold") && !hero.contains("drawFallbackFilm("))
    }
}
