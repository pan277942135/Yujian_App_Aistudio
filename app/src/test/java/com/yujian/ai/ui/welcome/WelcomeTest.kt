package com.yujian.ai.ui.welcome

import org.junit.Assert.*
import org.junit.Test

class WelcomeTest {
    @Test fun installationIsIndependentOfAnEmptyArchive() {
        assertEquals(Install.IN_PROGRESS,eligible(Install.UNSEEN,true,false))
        assertEquals(Install.EXISTING,eligible(Install.UNSEEN,false,false))
        assertEquals(Install.EXISTING,eligible(Install.UNSEEN,true,true))
        for(state in Install.entries.drop(1)) assertEquals(state,eligible(state,false,true))
    }

    @Test fun completedAlbumSurvivesRotationButNeverRelaunches() {
        assertTrue(resumeDemo(Install.COMPLETED,true,true,true))
        assertFalse(resumeDemo(Install.COMPLETED,false,true,true))
        assertFalse(resumeDemo(Install.COMPLETED,true,false,true))
        assertFalse(resumeDemo(Install.IN_PROGRESS,true,true,false))
        assertFalse(resumeDemo(Install.SKIPPED,true,true,true))
        assertTrue(resumeDemo(Install.IN_PROGRESS,false,false,true))
    }

    @Test fun sharedSunAndMeasuredShutter() {
        assertEquals(sun,moon(588.0))
        assertEquals(sun,beam(633.0,Point(172.0,682.0)))
        for(center in listOf(Point(182.0,700.0),Point(196.5,761.018182),Point(220.0,794.0))) {
            assertEquals(center,beam(1040.0,center))
        }
        assertEquals(0.0,wave(995.0,false),0.0)
        assertEquals(0.0,wave(1057.0,true),0.0)
        assertTrue(wave(1057.0,false)>0)
        assertEquals(1.0,wave(1451.0,true),0.0)
    }

    @Test fun allFishAndWatersSurviveRotationAndReselection() {
        val pick=Demo().tick(1.42) {}
        assertEquals(1,pick.fish)
        assertEquals(0,pick.cycle(-1).fish)
        assertEquals(2,pick.cycle(1).fish)
        for(i in 0..2) {
            val worlds=(0..99).map { seed ->
                val selected=pick.cast(i,seed)
                assertEquals(i,selected.fish)
                assertEquals(selected,Demo.restore(selected.save()))
                assertNotEquals(selected.scene,selected.pick().cast(i,seed).scene)
                selected.scene
            }
            assertEquals((0..4).toSet(),worlds.toSet())
        }
        assertEquals(Stage.PICK,Demo.restore(doubleArrayOf()).stage)
    }

    @Test fun manualGatesAndOneShotCues() {
        val cues=mutableListOf<Cue>()
        val start=Demo(stage=Stage.PICK,time=1.94).cast(1,83)
        val before=start.tick(4.549,cues::add)
        assertSame(before,before.lift())
        assertEquals(Stage.JUMP,before.copy(time=4.55).lift().stage)
        val jump=Demo.restore(before.save()).copy(time=14.38).lift()
        assertEquals(14.38,jump.hit,0.0)
        assertEquals(jump.hit,jump.back()!!.time,0.0)
        val early=jump.tick(1.119,cues::add)
        assertSame(early,early.shoot())
        assertTrue(jump.copy(time=1.12).canShoot)
        val locked=jump.tick(6.34,cues::add).shoot()
        assertSame(locked,locked.shoot())
        assertEquals(6.34,locked.back()!!.time,0.0)
        assertNotEquals(locked.shot,locked.back()!!.tick(0.1,cues::add).shoot().shot)
        val land=locked.tick(3.17,cues::add)
        assertEquals(Stage.PICK,land.back()!!.stage)
        val album=land.tick(1.04,cues::add).tick(3.0,cues::add)
        assertEquals(locked.shot,album.shot)
        assertEquals(Stage.ALBUM,album.open().back()!!.tick(0.46,cues::add).stage)
        assertNull(album.back())
        assertEquals(listOf(Cue.BITE,Cue.ECHO,Cue.LAND),cues)
    }

    @Test fun deformingMouthTransmitsStrikeToFootAndTip() {
        for((fish,hit,e) in listOf(Triple(0,4.55,0.0),Triple(1,4.439,0.0),Triple(2,14.38,6.34))) {
            val p=swimming(1.94,hit,e)
            val mesh=FishMesh(fish)
            mesh.pose(p)
            val water=waterLevel(p.t,e)
            val q=tackle(p.t,e,mesh.mouth,water)
            assertEquals(mesh.mouth.x,q.bait.x,0.001)
            assertEquals(mesh.mouth.y,q.bait.y,0.001)
            assertEquals(listOf(132.75146,138.16028,45.12125)[fish],mesh.mouth.x,0.01)
            assertEquals(listOf(324.93733,304.07716,305.93660)[fish],mesh.tail.x,0.01)
            assertEquals(listOf(112.07390,113.54213,-18.33319)[fish],q.foot.x,0.01)
            assertEquals(listOf(-7.11019,8.03426,-795.85795)[fish],q.tip.y-water-waver(q.tip.x,p.t),0.01)
        }
    }
}
