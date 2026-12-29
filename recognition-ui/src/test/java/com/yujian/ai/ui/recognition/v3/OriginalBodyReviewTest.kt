package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class OriginalBodyReviewTest {
    private val width = 320
    private val height = 100
    private val gap = BodyProfile.Gap(1,149,166,4,true)
    private fun gray(value: Int) = 0xff000000.toInt() or (value * 0x010101)
    private val mask = IntArray(width * height) { i ->
        val end = if (i % width in 150..165) 85 else 89
        if (i / width in 10..end) gray(152) else 0
    }
    private val photo = IntArray(mask.size) { if (mask[it] < 0) mask[it] else gray(30) }
    private val region = BodyRepair.Region(gap,0,BodyRepair.Action.UNCERTAIN,0,0,0)
    private val changes = BodyRepair.Changes(0,0,0,0,listOf(region),emptyList())

    private fun review(output: IntArray = mask.copyOf(), contact: Int = 0): String {
        val profile = BodyProfile(width,height,mask,robust=true)
        val report = RepairReview.check(profile,mask,photo,output,changes,review=true)
        assertFalse(report.safe)
        return OriginalBodyReview.reject(profile,mask,photo,output,changes,report,contact)
    }

    @Test fun productionInspectionKeepsUneditedNotchWithoutChangingItsRepairVerdict() {
        val p=BodyProfile(width,height,mask,robust=true)
        val out=mask.copyOf()
        val contact=Contact.inspect(p,photo,emptyList()) { _,_ -> true }
        val edits=BodyRepair.correct(p,photo,out,true,contact)
        val report=RepairReview.check(p,mask,photo,out,edits,review=true)
        assertEquals(BodyRepair.Action.UNCERTAIN,edits.regions.single().action)
        assertEquals(1,report.remaining)
        assertEquals(0,report.structuralFailures)
        assertEquals("NONE",OriginalBodyReview.reject(p,mask,photo,out,edits,report,contact.residual(mask,out)))
        assertArrayEquals(mask,out)
        assertFalse(report.safe)
    }

    @Test fun farTextureDoesNotChangeLocalSupportOrGrantEditPermission() {
        val keep = mask.copyOf()
        val p = BodyProfile(width,height,mask,robust=true)
        for (color in listOf(gray(43),gray(44),0xffc67f60.toInt())) {
            photo[99*width+157] = color
            var failure: String? = null
            assertEquals(color == gray(43),TrunkEvidence.natural(p,mask,photo,listOf(gap)) { failure=it })
            if (color==gray(44)) assertEquals("OUTER_RGB@157/14/42>40",failure)
            assertEquals("NONE",review())
        }
        assertArrayEquals(keep,mask)
        assertEquals("CONTACT",review(contact=1))
        assertEquals("MODIFIED",review(mask.copyOf().apply { this[50*width+157] = gray(151) }))
    }

    @Test fun connectedBandOrMissingFlankCannotMasqueradeAsBackground() {
        for (color in listOf(0xffc67f60.toInt(),gray(230),gray(152))) {
            for (x in 155..158) for (y in 86..99) photo[y*width+x] = color
            assertNotEquals("NONE",review())
        }
    }

    @Test fun isolatedExteriorNoiseDoesNotHideAConnectedBand() {
        photo[88*width+157]=0xffc67f60.toInt()
        assertEquals("NONE",review())
        photo[89*width+158]=0xffc67f60.toInt()
        assertNotEquals("NONE",review())
    }

    @Test fun aDiscardedSourceEditMayUseOnlyTheUnchangedOriginal() {
        val p=BodyProfile(width,height,mask,robust=true)
        val edit=changes.copy(source=1,regions=listOf(region.copy(action=BodyRepair.Action.SOURCE)))
        val report=RepairReview.Report(listOf(RepairReview.Block("1/149/166","INCOMPLETE",0,1)),
            0,0,1,p.area,0,null,p)
        val out=mask.copyOf()
        assertEquals("NONE",OriginalBodyReview.reject(p,mask,photo,out,edit,report,0))
        assertEquals("CONTACT",OriginalBodyReview.reject(p,mask,photo,out,edit,report,1))
        val dirty=edit.copy(regions=listOf(region.copy(action=BodyRepair.Action.OCCLUSION)))
        assertEquals("FOREIGN",OriginalBodyReview.reject(p,mask,photo,out,dirty,report,0))
        out[87*width+155]=gray(154)
        assertEquals("MODIFIED",OriginalBodyReview.reject(p,mask,photo,out,edit,report,0))
    }

    @Test fun gapAndSeparateDamageCannotCancelOneAnother() {
        mask[2*width+80] = gray(152)
        assertNotEquals("NONE",review())
        mask[2*width+80] = 0
        for (y in 10..89) if (y != 50) mask[y*width+210] = 0
        assertEquals("STRUCTURE",review())
        mask[50*width+210] = 0
        assertEquals("STRUCTURE",review())
    }
}
