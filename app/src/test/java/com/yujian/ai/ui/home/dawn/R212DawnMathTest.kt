package com.yujian.ai.ui.home.dawn

import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.home.HomeState
import com.yujian.ai.ui.home.aquaglass.SavedPhotoFlight
import com.yujian.ai.ui.home.resolveHomeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class R212DawnMathTest {

    @Test
    fun floatPoseMatchesFrozenFloatCsvVectors() {
        val p0 = R212DawnMath.floatPose(0f)
        assertEquals(629.5f, R212DawnMath.FLOAT_PIVOT_X + p0.dx, 1e-4f)
        assertEquals(1087.0f, R212DawnMath.FLOAT_PIVOT_Y + p0.dy, 1e-4f)
        assertEquals(0.0f, p0.angleRad, 1e-5f)

        val p20 = R212DawnMath.floatPose(0.020f)
        assertEquals(629.598028f, R212DawnMath.FLOAT_PIVOT_X + p20.dx, 1e-3f)
        assertEquals(1087.225857f, R212DawnMath.FLOAT_PIVOT_Y + p20.dy, 1e-3f)
        assertEquals(0.00130698f, p20.angleRad, 1e-5f)

        val p100 = R212DawnMath.floatPose(0.100f)
        assertEquals(629.988029f, R212DawnMath.FLOAT_PIVOT_X + p100.dx, 1e-3f)
        assertEquals(1088.119316f, R212DawnMath.FLOAT_PIVOT_Y + p100.dy, 1e-3f)
        assertEquals(0.00648425f, p100.angleRad, 1e-5f)

        val p360 = R212DawnMath.floatPose(0.360f)
        assertEquals(631.164416f, R212DawnMath.FLOAT_PIVOT_X + p360.dx, 1e-3f)
        assertEquals(1090.604487f, R212DawnMath.FLOAT_PIVOT_Y + p360.dy, 1e-3f)
        assertEquals(0.02115946f, p360.angleRad, 1e-5f)
    }

    @Test
    fun ripplesHaveExactPeriodAndHalfCycleOffset() {
        val pose = R212DawnMath.floatPose(0f)
        val r0 = R212DawnMath.ripple(0f, 0, pose)
        val r1 = R212DawnMath.ripple(0f, 1, pose)
        assertEquals(8f, r0.rx, 1e-4f)
        assertEquals(0f, r0.alpha, 1e-4f)
        assertEquals(8f + 51f, r1.rx, 1e-4f)
        assertEquals(1f, r1.alpha, 1e-4f)

        val r0AfterPeriod = R212DawnMath.ripple(R212DawnMath.RIPPLE_PERIOD_SEC, 0, pose)
        assertEquals(r0.rx, r0AfterPeriod.rx, 1e-3f)
        assertEquals(r0.ry, r0AfterPeriod.ry, 1e-4f)
    }

    @Test
    fun seededSunFlecksMatchFrozenSunCsvExactly() {
        val flecks = R212DawnMath.SUN_FLECKS
        assertEquals(42, flecks.size)
        assertEquals(718.297152f, flecks[0].x, 1e-3f)
        assertEquals(942.012407f, flecks[0].y, 1e-3f)
        assertEquals(8.260768f, flecks[0].r, 1e-3f)
        assertEquals(5.693837f, flecks[0].phaseRad, 1e-4f)

        assertEquals(769.246740f, flecks[1].x, 1e-3f)
        assertEquals(1124.945420f, flecks[1].y, 1e-3f)
        assertEquals(10.656240f, flecks[1].r, 1e-3f)
        assertEquals(4.465671f, flecks[1].phaseRad, 1e-4f)

        assertEquals(701.124022f, flecks[2].x, 1e-3f)
        assertEquals(980.631634f, flecks[2].y, 1e-3f)
        assertEquals(9.680213f, flecks[2].r, 1e-3f)
        assertEquals(1.451851f, flecks[2].phaseRad, 1e-4f)
    }

    @Test
    fun mistLayersMatchExactDesignRects() {
        val m0 = R212DawnMath.mistPosition(0f, 0)
        assertEquals(94f, m0.x, 1e-4f)
        assertEquals(589f, m0.y, 1e-4f)
        assertEquals(3, R212DawnMath.MIST_RECTS.size)
    }

    @Test
    fun emptyHomeIsStrictlyGatedOnConfirmedEmptyArchive() {
        assertNull(resolveHomeState(emptyList(), resolved = false))
        assertEquals(HomeState.EMPTY, resolveHomeState(emptyList(), resolved = true))

        val realCatch = RemoteCatch(
            id = "catch-1",
            imageUrl = "https://example.invalid/fish.jpg",
            speciesId = "crucian",
            speciesName = "鲫鱼",
            confidence = 0.92f,
            modelVersion = "v1",
            capturedAt = "2026-12-23T00:00:00Z",
            createdAt = "2026-12-23T00:00:00Z",
        )
        assertNull(resolveHomeState(listOf(realCatch), resolved = false))
        assertEquals(HomeState.NORMAL, resolveHomeState(listOf(realCatch), resolved = true))
    }

    @Test
    fun savedPhotoFlightDeclaresIsFirstCatchFlag() {
        val field = SavedPhotoFlight::class.java.getDeclaredField("isFirstCatch")
        assertEquals(Boolean::class.javaPrimitiveType, field.type)
    }
}
