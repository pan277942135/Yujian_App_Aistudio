package com.yujian.ai.ui.recognition.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.yujian.ai.ui.screens.appendResultSpeech
import com.yujian.ai.ui.screens.resultRealmReady
import com.yujian.ai.ui.recognition.v3.ScanOwner
import androidx.compose.ui.text.TextRange
import com.yujian.ai.knowledge.FishGuideItem
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.adaptive.SafeDrawingInsetsDp
import com.yujian.ai.ui.adaptive.resolveAdaptiveLayoutProfile
import com.yujian.ai.ui.recognition.reveal.RecognitionGeometryTrustState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealEligibility
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHandoff
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import com.yujian.ai.ui.screens.shouldHoldSpeciesNameUntilHandoff
import com.yujian.ai.ui.screens.RecognitionResultDisplayMode
import com.yujian.ai.ui.screens.RecognitionSaveDestination
import com.yujian.ai.ui.screens.confirmedResult
import kotlin.math.roundToInt

class RecognitionResultContractsTest {
    @Test fun voiceKeepsExistingNoteAndRespectsCodePointLimit() {
        val note = "鱼".repeat(299)
        assertEquals(note, appendResultSpeech(note, null))
        assertEquals(note, appendResultSpeech(note, "  "))
        assertEquals(note + "🐟", appendResultSpeech(note, "🐟尾"))
    }

    @Test fun lateRealmRequiresBothResourcesAndTheExactAttempt() {
        val key = ScanOwner("session", "attempt", "image", "digest", 9L)
        assertFalse(resultRealmReady(true, true, null, key))
        assertFalse(resultRealmReady(true, false, key, key))
        assertFalse(resultRealmReady(false, true, key, key))
        assertFalse(resultRealmReady(true, true, key.copy(attempt = "old"), key))
        assertFalse(resultRealmReady(true, true, key.copy(version = 8L), key))
        assertTrue(resultRealmReady(true, true, key, key))
    }

    @Test
    fun numericEditorPrefillsExistingValueAndPlacesCaretAtTheEnd() {
        val initial = resultNumericEditorInitialValue("28 cm")

        assertEquals("28", initial.text)
        assertEquals(TextRange(2), initial.selection)
        assertEquals("", resultNumericEditorInitialValue("").text)
    }

    @Test
    fun speciesIdentityStripsLeadingPlaceholderGlyphs() {
        assertEquals("黑鱼", resultSpeciesDisplayName("◧□黑鱼"))
        assertEquals("草鱼", resultSpeciesDisplayName("草鱼"))
    }

    @Test
    fun frozenWidthGeometryMatchesCanonicalTable() {
        val expected = mapOf(320 to (288 to 188), 360 to (322 to 210), 393 to (355 to 232), 411 to (363 to 237))
        expected.forEach { (width, size) ->
            val geometry = RecognitionResultGeometryResolver.resolve(width, 640)
            assertEquals(size.first, geometry.heroWidthDp)
            assertEquals(size.second, geometry.heroHeightDp)
        }
        assertEquals(19, RecognitionResultGeometryResolver.resolve(360, 640).horizontalMarginDp)
        assertEquals(24, RecognitionResultGeometryResolver.resolve(411, 640).horizontalMarginDp)
    }

    @Test
    fun resultStatesUseTheirFrozenHeroAspectFamilies() {
        val expected = mapOf(
            RecognitionResultVisualState.HIGH to 210,
            RecognitionResultVisualState.MEDIUM to 166,
            RecognitionResultVisualState.LOW to 166,
            RecognitionResultVisualState.NO_FISH to 245,
            RecognitionResultVisualState.IMAGE_QUALITY to 199,
            RecognitionResultVisualState.TECHNICAL to 199,
        )
        expected.forEach { (state, height) ->
            val geometry = RecognitionResultGeometryResolver.resolve(360, 640, state)
            assertEquals(322, geometry.heroWidthDp)
            assertEquals(height, geometry.heroHeightDp)
        }
    }

    @Test
    fun resultGeometryUsesSafeViewportProfilesWithoutStretchingHero() {
        val expected = listOf(
            Triple(320f, 640f, 288 to 188),
            Triple(360f, 780f, 322 to 210),
            Triple(393f, 852f, 355 to 232),
            Triple(411f, 891f, 363 to 237),
        )
        expected.forEach { (width, height, hero) ->
            val profile = resolveAdaptiveLayoutProfile(width, height, fontScale = 1f)
            val geometry = RecognitionResultGeometryResolver.resolve(profile)
            assertEquals(hero.first, geometry.heroWidthDp)
            assertEquals(hero.second, geometry.heroHeightDp)
            val actualAspect = geometry.heroWidthDp.toFloat() / geometry.heroHeightDp
            assertTrue(actualAspect > 1.45f)
        }
        val accessible = resolveAdaptiveLayoutProfile(360f, 780f, fontScale = 1.3f)
        assertTrue(accessible.accessibilityFontScale)
        assertTrue(accessible.requiresScrollableContent)
        assertTrue(RecognitionResultGeometryResolver.usesScrollableCandidateRow(accessible.fontScale))

        val cutoutProfile = resolveAdaptiveLayoutProfile(
            windowWidthDp = 393f,
            windowHeightDp = 852f,
            fontScale = 1f,
            safeInsets = SafeDrawingInsetsDp(top = 44.dp, bottom = 24.dp, start = 12.dp, end = 12.dp),
        )
        assertEquals(369f, cutoutProfile.safeWidthDp)
        assertEquals(784f, cutoutProfile.safeHeightDp)
        assertEquals(331, RecognitionResultGeometryResolver.resolve(cutoutProfile).heroWidthDp)
    }

    @Test
    fun shortHeightKeepsHeroAspectAndUsesScrollableResultContent() {
        val normal = RecognitionResultGeometryResolver.resolve(360, 640)
        val compact = RecognitionResultGeometryResolver.resolve(360, 599)
        assertTrue(compact.compactHeightPolicy)
        assertEquals(normal.heroWidthDp, compact.heroWidthDp)
        assertEquals(normal.heroHeightDp, compact.heroHeightDp)
        assertEquals(normal.heroWidthDp.toFloat() / normal.heroHeightDp, compact.heroWidthDp.toFloat() / compact.heroHeightDp, 0f)
        assertTrue(RecognitionResultGeometryResolver.usesScrollableResultPage(compact.compactHeightPolicy, false))
    }

    @Test
    fun wideResultCapsContentWidthAndKeepsTheFrozenHeroRatio() {
        val geometry = RecognitionResultGeometryResolver.resolve(900, 1200)
        assertEquals(RecognitionResultGeometryResolver.MAX_CONTENT_WIDTH_DP - 48, geometry.heroWidthDp)
        assertEquals(24, geometry.horizontalMarginDp)
        assertEquals(512f / 334f, geometry.heroWidthDp.toFloat() / geometry.heroHeightDp, 0.015f)
    }

    @Test
    fun accessibilityFontScaleEnablesScrollableCandidateRowAtLargeTextSizes() {
        assertFalse(RecognitionResultGeometryResolver.usesScrollableCandidateRow(1.2f))
        assertTrue(RecognitionResultGeometryResolver.usesScrollableCandidateRow(1.3f))
        assertTrue(RecognitionResultGeometryResolver.usesScrollableCandidateRow(1.6f))
    }

    @Test
    fun resultPageScrollIsReservedForShortOrAccessibleViewports() {
        assertFalse(RecognitionResultGeometryResolver.usesScrollableResultPage(false, false))
        assertTrue(RecognitionResultGeometryResolver.usesScrollableResultPage(true, false))
        assertTrue(RecognitionResultGeometryResolver.usesScrollableResultPage(false, true))
    }

    @Test
    fun subjectPlannerUsesSafeFitForMissingBoxAndCompensatesSourceClippedBox() {
        val missing = RecognitionHeroMediaPlanner.plan(1600, 900, 320f, 248f, null, false)
        assertEquals(RecognitionHeroMediaMode.SUBJECT_SAFE_FIT, missing.mode)
        val missingConfidence = RecognitionHeroMediaPlanner.plan(
            1600, 900, 320f, 248f, NormalizedSourceRect(.2f, .25f, .45f, .75f), false,
        )
        assertEquals(RecognitionHeroMediaMode.SUBJECT_SAFE_FIT, missingConfidence.mode)
        val clipped = RecognitionHeroMediaPlanner.plan(
            1600, 900, 320f, 248f, NormalizedSourceRect(0f, .25f, .45f, .75f), false, bboxConfidence = 0.9f,
        )
        assertEquals(RecognitionHeroMediaMode.SUBJECT_CROP_FILL, clipped.mode)
        assertTrue(SourceEdge.LEFT in clipped.sourceClippedEdges)
        assertEquals(0f, clipped.sourceRect.left, 0.0001f)
        assertTrue(clipped.sourceRect.right > .45f)
        assertTrue(clipped.sourceRect.left <= 0f && clipped.sourceRect.top <= .25f)
        assertTrue(clipped.sourceRect.right >= .45f && clipped.sourceRect.bottom >= .75f)
    }

    @Test
    fun evidenceAlwaysFitsWholeImageAndCenteredSubjectCanCropSafely() {
        val evidence = RecognitionHeroMediaPlanner.plan(1600, 900, 320f, 248f, NormalizedSourceRect(.2f, .2f, .8f, .8f), true)
        assertEquals(RecognitionHeroMediaMode.EVIDENCE_FIT, evidence.mode)
        assertEquals(NormalizedSourceRect(0f, 0f, 1f, 1f), evidence.sourceRect)
        val subject = RecognitionHeroMediaPlanner.plan(
            1600, 900, 320f, 248f, NormalizedSourceRect(.35f, .3f, .65f, .7f), false, bboxConfidence = 0.9f,
        )
        assertEquals(RecognitionHeroMediaMode.SUBJECT_CROP_FILL, subject.mode)
        assertTrue(subject.sourceRect.left <= .35f)
        assertTrue(subject.sourceRect.right >= .65f)
        assertTrue(subject.sourceRect.top <= .3f)
        assertTrue(subject.sourceRect.bottom >= .7f)
    }

    @Test
    fun metadataValidationHonorsOptionalRangeAndPrecision() {
        assertEquals(null, RecognitionResultInputValidation.length(""))
        assertEquals(null, RecognitionResultInputValidation.length(" 42.6 "))
        assertEquals("请输入 0.1–999.9 cm 的长度", RecognitionResultInputValidation.length("0.09"))
        assertEquals("请输入 0.1–999.9 cm 的长度", RecognitionResultInputValidation.length("1.25"))
        assertEquals(null, RecognitionResultInputValidation.weight("0.01"))
        assertEquals(null, RecognitionResultInputValidation.weight("999.99"))
        assertEquals("请输入 0.01–999.99 kg 的重量", RecognitionResultInputValidation.weight("1000"))
    }

    @Test
    fun metadataLimitsCountUnicodeCodePointsRatherThanUtf16Units() {
        val input = "a😀bc"
        assertEquals("a😀b", RecognitionResultInputValidation.takeUnicodeCodePoints(input, 3))
    }

    @Test
    fun competingSavesConsumeOnlyTheFirstIntent() {
        for (dest in RecognitionSaveDestination.values()) {
            val q = com.yujian.ai.ui.screens.SaveQueue()
            assertTrue(q.offer(dest))
            assertFalse(q.offer(RecognitionSaveDestination.HOME))
            assertFalse(q.offer(RecognitionSaveDestination.MEMORY))
            assertEquals(dest,q.consume())
            assertEquals(null,q.consume())
            q.offer(dest)
            q.state.value = null
            assertEquals(null,q.consume())
        }
    }

    @Test
    fun selectionUnlocksEditingWithoutResumingSave() {
        assertFalse(confirmedResult(""))
        assertTrue(confirmedResult("grass_carp"))
    }

    @Test
    fun speciesSearchMatchesFormalNamePinyinInitialsAndRegisteredAliases() {
        val grassCarp = FishGuideItem("grass_carp", "草鱼", aliases = listOf("鲩鱼", "草鲩"))
        val catalog = listOf(grassCarp, FishGuideItem("crucian_carp", "鲫鱼"))

        assertEquals(listOf(grassCarp), RecognitionSpeciesSearch.search(catalog, "草鱼"))
        assertEquals(listOf(grassCarp), RecognitionSpeciesSearch.search(catalog, "caoyu"))
        assertEquals(listOf(grassCarp), RecognitionSpeciesSearch.search(catalog, "cy"))
        assertEquals(listOf(grassCarp), RecognitionSpeciesSearch.search(catalog, "鲩鱼"))
        assertEquals("C", RecognitionSpeciesSearch.initial(grassCarp))
    }

    @Test
    fun speciesRecentSelectionMovesToFrontDeduplicatesAndKeepsThree() {
        assertEquals(
            listOf("black_carp", "grass_carp", "crucian_carp"),
            updateSpeciesRecents(listOf("grass_carp", "crucian_carp", "black_carp"), "black_carp"),
        )
        assertEquals(
            listOf("yellow_catfish", "grass_carp", "crucian_carp"),
            updateSpeciesRecents(listOf("grass_carp", "crucian_carp", "common_carp"), "yellow_catfish"),
        )
        assertEquals(emptyList<String>(), updateSpeciesRecents(listOf("grass_carp"), "", 0))
    }

    @Test
    fun locationRecentSelectionDeduplicatesNormalizedNamesAndKeepsThree() {
        assertEquals(
            listOf(
                RecognitionPlace("千岛湖", "淳安县"),
                RecognitionPlace("太湖", "江苏省"),
                RecognitionPlace("富春江", "浙江省"),
            ),
            updateRecognitionPlaceRecents(
                listOf(RecognitionPlace("太湖", "江苏省"), RecognitionPlace("千岛湖", "旧地址"), RecognitionPlace("富春江", "浙江省")),
                RecognitionPlace(" 千岛湖 ", "淳安县"),
            ),
        )
        assertEquals(
            listOf(RecognitionPlace("A"), RecognitionPlace("B"), RecognitionPlace("C")),
            updateRecognitionPlaceRecents(listOf(RecognitionPlace("B"), RecognitionPlace("C")), RecognitionPlace("A")),
        )
    }

    @Test
    fun portraitSubjectMayFillOnlyWhenTheFishSafeRectRemainsProtected() {
        val safePortrait = RecognitionHeroMediaPlanner.plan(
            sourceWidth = 1080,
            sourceHeight = 1920,
            viewportWidthDp = 322f,
            viewportHeightDp = 210f,
            bbox = NormalizedSourceRect(.35f, .40f, .65f, .60f),
            evidenceFirst = false,
            bboxConfidence = 0.9f,
        )
        assertEquals(RecognitionHeroMediaMode.SUBJECT_CROP_FILL, safePortrait.mode)
        assertFalse(safePortrait.requiresSourceBackdrop)
        assertTrue(safePortrait.sourceRect.top <= .40f)
        assertTrue(safePortrait.sourceRect.bottom >= .60f)

        val clippedPortrait = RecognitionHeroMediaPlanner.plan(
            sourceWidth = 1080,
            sourceHeight = 1920,
            viewportWidthDp = 322f,
            viewportHeightDp = 210f,
            bbox = NormalizedSourceRect(0f, .34f, .48f, .66f),
            evidenceFirst = false,
            bboxConfidence = 0.9f,
        )
        assertEquals(RecognitionHeroMediaMode.SUBJECT_CROP_FILL, clippedPortrait.mode)
        assertFalse(clippedPortrait.requiresSourceBackdrop)
        assertTrue(clippedPortrait.sourceRect.left <= 0f && clippedPortrait.sourceRect.top <= .34f)
        assertTrue(clippedPortrait.sourceRect.right >= .48f && clippedPortrait.sourceRect.bottom >= .66f)
    }

    @Test
    fun portraitAndExtremePortraitNoFishKeepFullEvidenceOverSourceDerivedBackdrop() {
        val portrait = RecognitionHeroMediaPlanner.plan(
            sourceWidth = 1080,
            sourceHeight = 1920,
            viewportWidthDp = 322f,
            viewportHeightDp = 245f,
            bbox = null,
            evidenceFirst = true,
        )
        val extremePortrait = RecognitionHeroMediaPlanner.plan(
            sourceWidth = 640,
            sourceHeight = 1920,
            viewportWidthDp = 322f,
            viewportHeightDp = 245f,
            bbox = null,
            evidenceFirst = true,
        )

        listOf(portrait, extremePortrait).forEach { plan ->
            assertEquals(RecognitionHeroMediaMode.EVIDENCE_FIT, plan.mode)
            assertEquals(NormalizedSourceRect(0f, 0f, 1f, 1f), plan.sourceRect)
            assertTrue(plan.requiresSourceBackdrop)
        }
    }


    @Test
    fun sourceBackdropOptInIsLimitedToTheHighAndNoFishSurfaces() {
        assertTrue(RecognitionResultVisualState.HIGH.usesSourceDerivedHeroBackdrop())
        assertTrue(RecognitionResultVisualState.NO_FISH.usesSourceDerivedHeroBackdrop())
        assertFalse(RecognitionResultVisualState.MEDIUM.usesSourceDerivedHeroBackdrop())
        assertFalse(RecognitionResultVisualState.LOW.usesSourceDerivedHeroBackdrop())
        assertFalse(RecognitionResultVisualState.IMAGE_QUALITY.usesSourceDerivedHeroBackdrop())
    }

    @Test
    fun staticResultAndMissingHandoffNeverHoldSpeciesNameDrawing() {
        fun sampleHandoff(
            decision: RecognitionRevealDecisionState?,
            eligibility: RecognitionRevealEligibility = RecognitionRevealEligibility.STATIC_RESULT,
        ) = RecognitionRevealHandoff(
            key = RecognitionRevealKey("session-1", "attempt-1"),
            imageId = "img-1",
            photoSourceIdentity = "img-1|fixture|100x100",
            normalizedSourceWidth = 100,
            normalizedSourceHeight = 100,
            sourceOrientationDegreesApplied = 0,
            trustedDetectorBBox = null,
            detectorConfidence = null,
            subjectMaskOrContour = emptyList(),
            subjectRoiInSource = null,
            subjectAnchorNormalizedSource = null,
            contourSourceSpace = "UNAVAILABLE",
            geometryTrustState = RecognitionGeometryTrustState.MISSING,
            processingPhotoViewportBounds = null,
            processingPhotoTransform = null,
            processingSubjectAnchor = null,
            resultIdentity = "grass_carp",
            eligibility = eligibility,
            handoffTimestampUptimeMs = 1_000L,
            revealDecision = decision,
        )

        assertFalse(shouldHoldSpeciesNameUntilHandoff(revealAlreadyPlayed = false, revealHandoff = null))
        assertFalse(
            shouldHoldSpeciesNameUntilHandoff(
                revealAlreadyPlayed = false,
                revealHandoff = sampleHandoff(RecognitionRevealDecisionState.STATIC_RESULT),
            ),
        )
        assertFalse(
            shouldHoldSpeciesNameUntilHandoff(
                revealAlreadyPlayed = false,
                revealHandoff = sampleHandoff(null, RecognitionRevealEligibility.TITLE_FADE_ONLY),
            ),
        )
        assertFalse(
            shouldHoldSpeciesNameUntilHandoff(
                revealAlreadyPlayed = false,
                revealHandoff = sampleHandoff(
                    RecognitionRevealDecisionState.FISH_FOCUS_READY,
                    RecognitionRevealEligibility.FULL_REVEAL,
                ),
            ),
        )
        assertFalse(
            shouldHoldSpeciesNameUntilHandoff(
                revealAlreadyPlayed = false,
                revealHandoff = sampleHandoff(
                    RecognitionRevealDecisionState.ORB_ONLY_READY,
                    RecognitionRevealEligibility.TITLE_FADE_ONLY,
                ),
            ),
        )

        listOf(
            RecognitionRevealDecisionState.WAITING_CLASSIFIER,
            RecognitionRevealDecisionState.WAITING_MAGIC_TOUCH,
            RecognitionRevealDecisionState.WAITING_BOTH,
            RecognitionRevealDecisionState.WAITING_PSTAR_PATH,
        ).forEach { waitingDecision ->
            val waitingHandoff = sampleHandoff(waitingDecision)
            assertTrue(shouldHoldSpeciesNameUntilHandoff(revealAlreadyPlayed = false, revealHandoff = waitingHandoff))
            assertFalse(shouldHoldSpeciesNameUntilHandoff(revealAlreadyPlayed = true, revealHandoff = waitingHandoff))
        }
    }

    @Test
    fun directStaticResultIsAnIndependentDisplayModeNotBusinessStaticResult() {
        val modes = RecognitionResultDisplayMode.entries
        assertEquals(2, modes.size)
        assertTrue(modes.contains(RecognitionResultDisplayMode.DIRECT_STATIC_RESULT))
        assertTrue(modes.contains(RecognitionResultDisplayMode.FULL_REVEAL))
        assertFalse(RecognitionResultDisplayMode.DIRECT_STATIC_RESULT == RecognitionResultDisplayMode.FULL_REVEAL)
        assertFalse(shouldHoldSpeciesNameUntilHandoff(revealAlreadyPlayed = true, revealHandoff = null))
    }
}
