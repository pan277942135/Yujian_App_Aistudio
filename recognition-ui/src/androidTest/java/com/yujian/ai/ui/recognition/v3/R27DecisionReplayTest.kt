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
                if (source.foreign) check(!source.support.independent)
                if (decision.owner.blocked) check(!source.archiveAllowed)
            } else check(motion==null)
            assertEquals("PRIMARY_UNBOUND",NaturalCapture.evaluate(assets,primary,boxes,null,f.binary).owner.detail)
        }
    }
}
