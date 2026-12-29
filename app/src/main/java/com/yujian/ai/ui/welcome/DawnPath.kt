package com.yujian.ai.ui.welcome

import kotlin.math.*

internal val sun = Point(393*748.5/841,872*615.5/1870)
internal fun moon(t: Double): Point {
    val w = 379*(1+0.012*sm(0.0,420.0,min(t,251.0)))
    val m = sm(251.0,588.0,t)
    return Point(mix(198+w*(881.5/1254-0.5),sun.x,m),
        mix(296+w*(465.5/1254-0.436),sun.y,m)-9*sin(PI*m))
}
internal fun beam(t: Double,cta: Point): Point {
    val end = mix(761.4,cta.y,sm(808.0,1000.0,t))
    val y = mix(sun.y,end,sm(633.0,1040.0,t))
    val v = cl((y-404)/(end-404).coerceAtLeast(1.0))
    return Point(mix(sun.x,cta.x,sm(0.0,1.0,v))+7*sin(tau*v)*sin(PI*v),y)
}
internal fun wave(t: Double,echo: Boolean) = cl((t-if(echo) 1057 else 995)/394)
