package com.yujian.ai.ui.recorddetail

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.recognition.v3.RealmSpec
import com.yujian.ai.ui.recognition.v3.ScanOwner
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.catches.BsideStatus
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.theme.YujianTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FishRecordDetailRuntimeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun noUploadedMemoryKeepsThreeActionsAndDoesNotExposeFlipBeforeReady() {
        val calls = mutableListOf<String>()
        val navigationCalls = mutableListOf<String>()
        composeRule.setContent {
            YujianTheme {
                Box(Modifier.size(360.dp, 640.dp)) {
                    FishRecordDetailScreen(
                        ownerScope = "guest:isolated-test",
                        uiState = FishRecordDetailUiState.Success(record("no-memory")),
                        initialSection = "memory",
                        imageUrlFor = { null },
                        bsideUrlFor = { null },
                        accessToken = "",
                        onBack = {},
                        onRetry = {},
                        onOpenFishGuide = { navigationCalls += "guide" },
                        onShare = { navigationCalls += "share" },
                        onEditRecord = {},
                        onAddMedia = { calls += "add" },
                        onContinuePhoto = { calls += "photo" },
                        onRecordVideo = { calls += "video" },
                        onGenerateMemory = null,
                        onRefreshBsideStatus = { true },
                    )
                }
            }
        }

        val memoryTitles = composeRule.onAllNodesWithText("鱼获记忆", substring = false)
        assertTrue(memoryTitles.fetchSemanticsNodes().isNotEmpty())
        memoryTitles[0].assertIsDisplayed()
        // The AC1 empty state is the action row. Verify the visible label and its target.
        composeRule.onNodeWithText("添加影像").performScrollTo().assertIsDisplayed().assertHasClickAction()
        listOf("鱼鉴", "分享").forEach { action ->
            composeRule.onNodeWithTag("detail_more_button").assertIsDisplayed()
                .assertIsEnabled().assertHasClickAction().performClick()
            composeRule.onNodeWithText(action).assertIsDisplayed().performClick()
            composeRule.waitForIdle()
        }
        composeRule.runOnIdle { assertEquals(listOf("guide", "share"), navigationCalls) }
        assertTrue(composeRule.onAllNodesWithContentDescription("切换鱼获记忆").fetchSemanticsNodes().isEmpty())
        // Only the section header is guaranteed above the fold. Exercise physical taps
        // on the actual buttons after scrolling each one into the viewport.
        fun tapAction(tag: String, text: String) {
            composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
                .assertTextEquals(text).assertIsEnabled().assertHasClickAction()
                .performTouchInput { click(center) }
        }
        tapAction("detail_add_media_button", "添加影像")
        tapAction("detail_continue_photo_button", "继续拍照")
        tapAction("detail_record_video_button", "录制视频")
        composeRule.onNodeWithText("为这次相遇生成一份鱼获记忆").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("查看水下鱼境").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf("add", "photo", "video"), calls) }
    }

    @Test
    fun suppliedStoryIsRenderedInAboutCatchSection() {
        composeRule.setContent {
            YujianTheme {
                Box(Modifier.size(360.dp, 640.dp)) {
                    FishRecordDetailScreen(
                        ownerScope = "guest:isolated-test",
                        uiState = FishRecordDetailUiState.Success(record("with-story").copy(story = "第一条黑鱼。")),
                        imageUrlFor = { null },
                        bsideUrlFor = { null },
                        accessToken = "",
                        onBack = {},
                        onRetry = {},
                        onOpenFishGuide = {},
                        onShare = {},
                        onEditRecord = {},
                        onAddMedia = {},
                        onContinuePhoto = {},
                        onRecordVideo = {},
                        onGenerateMemory = null,
                        onRefreshBsideStatus = { true },
                    )
                }
            }
        }

        composeRule.onNodeWithText("第一条黑鱼。").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun readyBsideAutoRevealsOnceAfterRealImageLoadsThenLaterEntryStartsOnA() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "first-reveal-${System.currentTimeMillis()}"
        val original = imageFile(context.cacheDir, "catch-$id.png", 0xFF487A91.toInt())
        val memory = imageFile(context.cacheDir, "memory-$id.png", 0xFF497B83.toInt())
        val record = record(id).copy(
            bsideStatus = BsideStatus.READY, imageUrl = original.path, clientRecordId = id,
        )
        val owner = "guest:isolated-test"
        if (RealmMaster.enabled) {
            val scene = checkNotNull(FishRealmRuntime.catalog(context)).scenes.first()
            fun digest(file: File) = java.security.MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            val source = ScanOwner(id, id, id, digest(original), 1)
            val frame = Rect(0f, 0f, 128f, 128f)
            val spec = RealmSpec(
                source, digest(memory), scene.id, scene.version, scene.sha256,
                128f, 128f, frame, frame, 128, 128, frame, frame, Offset(64f, 64f), 1,
            )
            val archive = RealmMaster.archive(context)
            archive.prepare(owner, id, source, spec, memory.readBytes())
            checkNotNull(archive.resolve(owner, id, id, original.path))
        }
        val preferences = context.getSharedPreferences("fish_record_detail_v1", 0)
        preferences.edit().remove("first_b_reveal_done:$owner:$id").commit()
        val laterEntry = mutableStateOf(false)
        val reopenedPhotoDrawn = java.util.concurrent.atomic.AtomicBoolean(false)

        composeRule.setContent {
            YujianTheme {
                val reopened = laterEntry.value
                key(reopened) {
                    Box(Modifier.size(360.dp, 640.dp)) {
                        FishRecordDetailScreen(
                            ownerScope = "guest:isolated-test",
                            uiState = FishRecordDetailUiState.Success(record),
                            imageUrlFor = { Uri.fromFile(original).toString() },
                            onFirstPhotoDrawn = { drawnId ->
                                if (reopened && drawnId == id) reopenedPhotoDrawn.set(true)
                            },
                            bsideUrlFor = { Uri.fromFile(memory).toString() },
                            accessToken = "",
                            onBack = {},
                            onRetry = {},
                            onOpenFishGuide = {},
                            onShare = {},
                            onEditRecord = {},
                            onAddMedia = {},
                            onContinuePhoto = {},
                            onRecordVideo = {},
                            onGenerateMemory = null,
                            onRefreshBsideStatus = { true },
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(15_000) {
            preferences.getBoolean("first_b_reveal_done:$owner:$id", false)
        }
        composeRule.onNodeWithContentDescription("草鱼 鱼获记忆").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("切回鱼获照片").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("为这次相遇生成一份鱼获记忆").fetchSemanticsNodes().isEmpty())

        composeRule.runOnIdle { laterEntry.value = true }
        composeRule.waitUntil(5_000) {
            reopenedPhotoDrawn.get() && composeRule.onAllNodesWithContentDescription("草鱼 鱼获照片")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("草鱼 鱼获照片").assertIsDisplayed()
        // Wait for the restored B asset too. A transient A while B is loading is not sufficient.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithContentDescription("查看水下鱼境").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("查看水下鱼境").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("草鱼 鱼获照片").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("草鱼 鱼获记忆").assertDoesNotExist()
        RealmMaster.archive(context).remove(owner, id, id)
        preferences.edit().remove("first_b_reveal_done:$owner:$id").commit()
        memory.delete()
        original.delete()
    }

    private fun record(id: String) = RemoteCatch(
        id = id,
        imageUrl = "",
        speciesId = "grass_carp",
        speciesName = "草鱼",
        confidence = .96f,
        modelVersion = "test",
        capturedAt = "2026-09-25T08:30:00Z",
        createdAt = "2026-09-25T08:30:00Z",
        lengthCm = 42.6f,
        weightKg = 1.28f,
        location = "浙江·千岛湖",
    )

    private fun imageFile(directory: File, name: String, color: Int): File =
        File(directory, name).apply {
            val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
}
