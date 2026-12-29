package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.subject.ImmutableMaskBytes
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Optional observations are read only from the same pinned manifest as M0.
 * Legacy fixtures without detector provenance cannot establish equivalence. */
class R27DecisionReplayTest {
    @Test fun compareRealInputBeforeSceneAndMotion() {
        PrivateScanFixture.read().use { f ->
            val assets=requireNotNull(FishScanRenderAssetFactory.prepare(
                f.photo,f.png,f.contour,Rect(0f,0f,1f,1f),ImmutableMaskBytes(f.binary)))
            val snapshot=f.metadata.optJSONObject("captureDecision")
            assumeTrue("Same-attempt detector observations required",snapshot!=null)
            val actual=requireNotNull(snapshot)
            fun box(o:JSONObject)=NormalizedFishBox(o.getDouble("x1").toFloat(),o.getDouble("y1").toFloat(),
                o.getDouble("x2").toFloat(),o.getDouble("y2").toFloat()).also { require(it.isValidNormalized()) }
            val all=actual.getJSONArray("detections")
            val boxes=List(all.length()) { index ->
                val value=all.getJSONObject(index)
                FishDetection(value.getDouble("confidence").toFloat(),box(value))
            }
            val primary=boxes[actual.getInt("primaryIndex")]
            val decision=NaturalCapture.evaluate(assets,primary,boxes,box(actual.getJSONObject("producer")),f.binary)
            assertEquals(actual.getString("ownerSupport"),decision.owner.detail)
            assertEquals(actual.getString("rawIntegrity"),decision.integrity.reason)
            val previous=actual.getString("inputDecision")
            if (previous.startsWith("BODY_")) {
                assertEquals(previous,NaturalCapture.archiveReason(assets,decision.integrity,decision.owner.blocked))
                assertEquals("PREPARING",decision.reason)
            } else assertEquals(previous,decision.reason)
            val owner=ScanOwner("local","replay","fixture",f.metadata.getString("pixelSHA"),f.metadata.getLong("version"))
            val motion=MotionInput.prepare(owner,f.photo,assets,f.metadata.getString("pngSHA"),primary,boxes,decision)
            if (decision.owner.bound) {
                val source=requireNotNull(motion)
                check(source.matches(owner,source.raw,source.maskSha))
                check(!source.matches(owner.copy(attempt="other"),source.raw,source.maskSha))
                check(!source.matches(owner,source.raw,"other"))
                val isolated=source.isolated
                check(source.permits(isolated))
                check(!source.permits(isolated) { true })
                if (source.foreign) {
                    check(isolated !== source.raw)
                    check(!source.permits(source.raw)) // rollback may not restore contamination
                    check(!source.matches(owner,isolated,source.maskSha))
                    val before=IntArray(isolated.width)
                    val after=IntArray(isolated.width)
                    var retained=0
                    var removed=0
                    for(y in 0 until isolated.height) {
                        source.raw.getPixels(before,0,before.size,0,y,before.size,1)
                        isolated.getPixels(after,0,after.size,0,y,after.size,1)
                        for(x in after.indices) {
                            check(after[x]==before[x] || after[x]==0)
                            if(after[x]<0) retained++
                            if(before[x]<0 && after[x]==0) removed++
                        }
                    }
                    check(removed>0)
                    if(source.support.independent) check(retained>0)
                }
                if (decision.owner.blocked) check(!source.archiveAllowed)
            } else check(motion==null)
            assertEquals("PRIMARY_UNBOUND",NaturalCapture.evaluate(assets,primary,boxes,null,f.binary).owner.detail)
        }
    }
}
