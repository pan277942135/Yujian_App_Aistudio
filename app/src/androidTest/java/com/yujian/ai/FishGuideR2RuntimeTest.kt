package com.yujian.ai

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.ui.fishguide.FishGuideTransitionCoordinator
import com.yujian.ai.ui.screens.FishGuideHomeScreen
import com.yujian.ai.ui.screens.FishSpeciesDetailScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Offline R2 checks. Repeat ringRotationAndTap under the reduced-motion device profile. */
class FishGuideR2RuntimeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val grass = FishGuideItem("grass_carp", "草鱼", category = "鲤科", discovered = true, catches = 2)
    private val crucian = FishGuideItem("crucian_carp", "鲫鱼", category = "鲤科")
    private val catalog = listOf(grass, crucian, FishGuideItem("common_carp", "鲤鱼", discovered = true, catches = 1))
    private val roles = listOf("HERO", "IDENTIFICATION", "ECO", "GEAR", "SKILL")
    private val captions = listOf("鱼种概览", "辨识特征", "生态习性", "装备建议", "作钓要点")

    private fun settle(ms: Long = 540L) {
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    private fun checkRing(name: String, state: String) {
        val ring = rule.onNodeWithTag("fish_ring").assertIsDisplayed()
        ring.assertContentDescriptionEquals("鱼鉴照片环，当前选中${name}，共3种")
        assertEquals(state, ring.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        rule.onNodeWithTag("fish_ring_focus").assertIsDisplayed()
        rule.onNodeWithTag("fish_species_action").assertTextEquals("查看$name").assertIsEnabled()
    }

    @Test fun ringRotationAndTap() {
        val resolver = rule.activity.contentResolver
        val reduced = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f ||
            Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) <= 0f
        val coordinator = FishGuideTransitionCoordinator()
        val opened = mutableListOf<String>()
        rule.setContent {
            FishGuideHomeScreen(
                species = catalog, loading = false, offlinePreview = false, error = null,
                resolveAssetUrl = { null }, onBack = {}, onRetry = {},
                onSpeciesClick = { opened += it.id }, transitionCoordinator = coordinator,
                onSpeciesClickWithOrigin = { item, origin ->
                    assertEquals(item.id, origin.speciesId)
                    assertFalse(origin.rectInWindow.isEmpty)
                    opened += item.id
                },
            )
        }
        settle(1650L)
        rule.runOnIdle { assertEquals(!reduced, coordinator.hasPlayedUnfoldThisSession) }
        rule.onNodeWithText("已点亮 2 / 3 种").assertIsDisplayed()
        checkRing("草鱼", "2次记录")
        rule.onNodeWithTag("fish_ring_card_grass_carp").assertIsDisplayed()
            .assertContentDescriptionEquals("草鱼，已点亮，2次记录")
        rule.onNodeWithTag("fish_species_action").performClick()
        rule.runOnIdle { assertEquals(listOf(grass.id), opened) }

        // A chord above the center rotates -90 degrees. Even the capped -65 degree
        // projection remains inside the next 120-degree sector for three species.
        rule.onNodeWithTag("fish_ring").performTouchInput {
            swipe(Offset(width * .78f, height * .22f), Offset(width * .22f, height * .22f), 460L)
        }
        settle()
        checkRing("鲫鱼", "未点亮")
        rule.onNodeWithTag("fish_ring_card_crucian_carp").assertIsDisplayed()
            .assertContentDescriptionEquals("鲫鱼，未点亮")
            .performTouchInput { click(center) }
        rule.runOnIdle {
            assertEquals(listOf(grass.id, crucian.id), opened)
            assertEquals(crucian.id, coordinator.savedSelectedSpeciesId)
        }
    }

    private fun record(id: String, speciesId: String) = RemoteCatch(
        id = id, imageUrl = "", speciesId = speciesId, speciesName = "草鱼",
        confidence = .9f, modelVersion = "offline-test",
        capturedAt = "2026-09-25T10:00:00Z", createdAt = "2026-09-25T10:00:00Z",
    )

    private val catches = mutableStateOf(emptyList<RemoteCatch>())
    private val resolved = mutableStateOf(true)
    private val visible = mutableStateOf(true)
    private val coordinator = FishGuideTransitionCoordinator()
    private val actions = mutableListOf<String>()

    private fun showDetail() {
        rule.setContent {
            if (visible.value) {
                FishSpeciesDetailScreen(
                    detail = null, fallback = grass, savedCatches = catches.value,
                    savedCatchesResolved = resolved.value, loading = false, offlinePreview = false,
                    error = null, resolveAssetUrl = { null }, resolveCatchImageUrl = { null },
                    onRetry = {}, onBack = { actions += "back" },
                    onRecordCatch = { actions += "capture" },
                    onOpenCatch = { actions += "record:$it" },
                    onOpenSpeciesCatches = { actions += "filter:$it" },
                    transitionCoordinator = coordinator,
                )
            }
        }
        settle()
    }

    private fun checkPage(index: Int) {
        val role = roles[index]
        val active = rule.onNodeWithTag("fish_detail_$role").assertIsDisplayed()
        active.assertContentDescriptionEquals("${captions[index]}，草鱼")
        assertEquals("第 ${index + 1} 张，共 5 张，当前选中",
            active.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        rule.onNodeWithTag("fish_detail_counter").assertTextEquals("0${index + 1} / 05").assertIsDisplayed()
        rule.onNodeWithTag("fish_detail_caption").assertTextEquals(captions[index]).assertIsDisplayed()
        roles.forEachIndexed { position, type ->
            val thumb = rule.onNodeWithTag("fish_thumb_$type").assertHasClickAction()
            assertEquals(if (position == index) "当前选中" else "未选中",
                thumb.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        }
        rule.runOnIdle { assertEquals(role, coordinator.savedSettledRole(grass.id)) }
    }

    @Test fun fivePostersWrapAndFanStaysInSync() {
        showDetail()
        checkPage(0)
        rule.onNodeWithTag("fish_detail_fan").assertIsDisplayed()
        rule.onNode(hasText("这张知识卡暂不可用") and hasAnyAncestor(hasTestTag("fish_detail_HERO")),
            useUnmergedTree = true).assertIsDisplayed()
        for (index in 1..5) {
            rule.onNodeWithTag("fish_detail_carousel").performTouchInput {
                // A short horizontal drag crosses the release threshold by one page.
                val distance = height * .25f
                swipe(center, center - Offset(distance, 0f), 300L)
            }
            settle()
            checkPage(index % 5)
        }
        rule.onNodeWithTag("fish_thumb_GEAR").assertIsDisplayed().performClick()
        settle()
        checkPage(3)
        rule.onNodeWithTag("fish_detail_fan").performTouchInput {
            swipe(center, center + Offset(height * .45f, 0f), 300L)
        }
        settle()
        checkPage(2)
    }

    @Test fun linkedCatchesUseStableIdAndRestoreSelectedKnowledgeRole() {
        // The third record deliberately shares the display name but has a different stable ID.
        catches.value = listOf(record("one", grass.id), record("two", grass.id), record("other", crucian.id))
        showDetail()
        rule.onNodeWithText("鲤科 · 2次记录").assertIsDisplayed()
        rule.onNodeWithTag("fish_thumb_SKILL").performClick()
        settle()
        checkPage(4)
        rule.onNodeWithTag("fish_detail_cta").assertIsDisplayed().assertTextEquals("我的草鱼").performClick()
        rule.runOnIdle {
            assertEquals(listOf("filter:grass_carp"), actions)
            visible.value = false
        }
        rule.onNodeWithTag("fish_detail_carousel").assertDoesNotExist()
        rule.runOnIdle { visible.value = true }
        settle()
        checkPage(4)
    }

    @Test fun resolvingThenEmptyOffersCaptureWithoutSpeciesFilter() {
        resolved.value = false
        showDetail()
        rule.onNodeWithTag("fish_detail_cta").assertTextEquals("同步记录中…").assertIsNotEnabled()
        rule.runOnIdle {
            assertTrue(actions.isEmpty())
            resolved.value = true
        }
        rule.onNodeWithText("鲤科 · 未点亮").assertIsDisplayed()
        rule.onNodeWithTag("fish_detail_cta").assertIsDisplayed().assertTextEquals("去记录鱼获")
            .assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals(listOf("capture"), actions) }
    }
}
