package com.yujian.ai.ui.welcome

import kotlin.random.Random

internal enum class Stage { INTRO, PICK, CHOOSE, SWIM, JUMP, ID, LAND, ALBUM, FULL, CLOSE }
internal enum class Cue { BITE, ECHO, LIFT, SHOT, LAND }
internal data class Shot(val fish: Int,val scene: Int,val chosen: Double,val hit: Double,val exposure: Double,val seed: Int)

// Immutable local state. No archive, account, model, photo paths or navigation handles.
internal data class Demo(
    val stage: Stage = Stage.INTRO,
    val time: Double = 0.0,
    val fish: Int = 1,
    val scene: Int = -1,
    val chosen: Double = 0.0,
    val hit: Double = 0.0,
    val exposure: Double = 0.0,
    val previous: Int = 1,
    val changed: Double = -1.0,
    val epoch: Int = 0,
    val seed: Int = 0,
) {
    val canLift get() = stage==Stage.SWIM && time>=4.55
    val canShoot get() = stage==Stage.JUMP && time>=1.12
    val viewable get() = stage==Stage.ALBUM || stage==Stage.LAND && time>=2.58
    val shot get() = Shot(fish,scene,chosen,hit,exposure,seed)
    private fun step(next: Stage,t: Double=0.0) = copy(stage=next,time=t,epoch=epoch+1)
    fun pick() = step(Stage.PICK).copy(previous=fish,changed=-1.0)
    fun cycle(direction: Int) = if(stage!=Stage.PICK) this else copy(
        previous=fish,fish=(fish+direction+3)%3,changed=time,epoch=epoch+1)
    fun cast(index: Int,random: Int=Random.nextInt()): Demo {
        if(stage!=Stage.PICK) return this
        val pool = (0..4).filter { it!=scene }
        return step(if(index==fish) Stage.SWIM else Stage.CHOOSE).copy(
            scene=pool[Random(random).nextInt(pool.size)],fish=index,previous=fish,chosen=time,
            hit=0.0,exposure=0.0,seed=random)
    }
    fun lift() = if(canLift) step(Stage.JUMP).copy(hit=time) else this
    fun shoot() = if(canShoot) step(Stage.ID).copy(exposure=time) else this
    fun open() = if(viewable) step(Stage.FULL) else this
    fun back(): Demo? = when(stage) {
        Stage.FULL -> step(Stage.CLOSE)
        Stage.ID -> step(Stage.JUMP,exposure)
        Stage.JUMP -> step(Stage.SWIM,maxOf(hit,4.8))
        Stage.SWIM,Stage.CHOOSE -> pick()
        Stage.LAND -> if(time<1.04) pick() else null
        else -> null
    }

    fun tick(delta: Double,cue: (Cue)->Unit): Demo {
        val t = time+delta
        fun crosses(v: Double) = time<v && t>=v
        when(stage) {
            Stage.INTRO -> if(t>=1.42) return pick()
            Stage.CHOOSE -> if(t>=0.28) return step(Stage.SWIM).copy(chosen=chosen+0.28)
            Stage.SWIM -> {
                if(crosses(4.216)) cue(Cue.BITE)
                if(crosses(4.290)) cue(Cue.ECHO)
            }
            Stage.ID -> if(t>=3.17) return step(Stage.LAND)
            Stage.LAND -> {
                if(crosses(1.04)) cue(Cue.LAND)
                if(t>=3.72) return step(Stage.ALBUM)
            }
            Stage.CLOSE -> if(t>=0.46) return step(Stage.ALBUM)
            Stage.FULL,Stage.ALBUM -> return this
            else -> Unit
        }
        return copy(time=t)
    }

    fun save() = doubleArrayOf(stage.ordinal.toDouble(),time,fish.toDouble(),scene.toDouble(),chosen,
        hit,exposure,previous.toDouble(),changed,epoch.toDouble(),seed.toDouble())
    companion object {
        fun restore(a: DoubleArray): Demo = runCatching {
            require(a.size==11 && a.all { it.isFinite() })
            Demo(Stage.entries[a[0].toInt()],a[1],a[2].toInt(),a[3].toInt(),a[4],a[5],a[6],
                a[7].toInt(),a[8],a[9].toInt(),a[10].toInt()).also {
                require(it.fish in 0..2 && it.previous in 0..2 && it.time>=0)
                require(it.stage<Stage.CHOOSE || it.scene in 0..4)
                require(it.stage<Stage.JUMP || it.hit>=4.55)
                require(it.stage<Stage.ID || it.exposure>=1.12)
            }
        }.getOrDefault(Demo(stage=Stage.PICK))
    }
}
