package com.yujian.ai.ui.recorddetail

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailViewerSourceTest {
    @Test fun archivedPhotoWinsOverPreviewAndOtherFace() {
        assertEquals(DetailMedia.Url("archive"), detailMedia(false, true, "water", "archive", true))
        assertEquals(DetailMedia.Preview, detailMedia(false, true, "water", " ", true))
        assertEquals(DetailMedia.Missing, detailMedia(false, true, "water", null, false))
    }

    @Test fun backPrefersMasterThenUrlThenOriginal() {
        assertEquals(DetailMedia.Master, detailMedia(true, true, "water", "archive", true))
        assertEquals(DetailMedia.Url("water"), detailMedia(true, false, "water", "archive", true))
        assertEquals(DetailMedia.Url("archive"), detailMedia(true, false, " ", "archive", true))
        assertEquals(DetailMedia.Preview, detailMedia(true, false, null, null, true))
        assertEquals(DetailMedia.Missing, detailMedia(true, false, null, null, false))
    }

    @Test fun failedLoadFallsBackWithinSameRecord() {
        val failures = setOf("water", "archive")
        assertEquals(DetailMedia.Url("archive"), detailMedia(true, false, "water", "archive", true, setOf("water")))
        assertEquals(DetailMedia.Preview, detailMedia(true, false, "water", "archive", true, failures))
        assertEquals(DetailMedia.Missing, detailMedia(true, false, "water", "archive", false, failures))
        assertEquals(DetailMedia.Url("next"), detailMedia(false, false, null, "next", false, failures))
    }
}
