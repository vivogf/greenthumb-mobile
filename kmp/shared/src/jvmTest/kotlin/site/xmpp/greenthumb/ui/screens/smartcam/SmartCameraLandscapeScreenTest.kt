package site.xmpp.greenthumb.ui.screens.smartcam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import site.xmpp.greenthumb.core.network.SpeciesCandidateDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.CameraShutter
import site.xmpp.greenthumb.core.platform.CameraStatus
import site.xmpp.greenthumb.core.platform.PickResult
import site.xmpp.greenthumb.core.platform.paintedJpeg
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * VAL-TAB-018 (layout): the camera frame follows the window. A window wider than tall shows a 4:3 preview with
 * ✕ and the flash at its left and the modes, the shutter and the gallery at its right; a tall window keeps the
 * 3:4 preview between the top bar and the rows under it.
 */
@OptIn(ExperimentalTestApi::class)
class SmartCameraLandscapeScreenTest {

    private fun camera(status: CameraStatus): @Composable (CameraShutter, (CameraStatus) -> Unit, Modifier) -> Unit =
        { shutter, onStatus, modifier ->
            LaunchedEffect(shutter) {
                shutter.attach { PickResult.Cancelled }
                onStatus(status)
            }
            Box(modifier.background(Color.DarkGray).testTag("fake_camera"))
        }

    private fun ComposeUiTest.show(locale: String, status: CameraStatus = CameraStatus.Ready(hasFlash = true)) {
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = true) {
                    SmartCameraScreen(
                        initialMode = SmartCameraMode.Disease,
                        identifier = { _, _ -> emptyList() },
                        diagnoser = null,
                        onClose = {},
                        onAddToMine = {},
                        pick = { PickResult.Cancelled },
                        deleteCapture = {},
                        camera = camera(status),
                        plant = SmartCameraPlant("p1", "Monstera in the living room", ""),
                    )
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.bounds(tag: String): Rect =
        onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun assertRatio(what: String, rect: Rect, expected: Float) {
        val ratio = rect.width / rect.height
        assertTrue(abs(ratio - expected) <= expected * 0.02f, "$what: ${rect.width}×${rect.height} ratio $ratio, want $expected")
    }

    private fun Rect.containsRect(other: Rect) =
        other.left >= left - 1f && other.top >= top - 1f && other.right <= right + 1f && other.bottom <= bottom + 1f

    private fun landscapeCase(locale: String, width: Int, height: Int) = runDesktopComposeUiTest(width = width, height = height) {
        show(locale)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
        val where = "[$locale ${width}x$height]"
        val root = bounds("smartcam_viewfinder")
        val preview = bounds("smartcam_preview")
        assertRatio("$where preview box", preview, 4f / 3f)
        assertTrue(root.containsRect(preview), "$where preview inside the window: $preview / $root")
        val cam = bounds("fake_camera")
        assertTrue(abs(cam.width - preview.width) < 1f && abs(cam.height - preview.height) < 1f, "$where camera fills the 4:3 box: $cam vs $preview")
        assertTrue(preview.containsRect(bounds("smartcam_frame")), "$where the aiming frame is inside the preview")
        for (left in listOf("smartcam_close", "smartcam_flash")) {
            val b = bounds(left)
            assertTrue(b.right <= preview.left + 1f && root.containsRect(b), "$where $left is left of the preview: $b / $preview")
        }
        for (right in listOf("smartcam_modes", "smartcam_shutter", "smartcam_gallery")) {
            val b = bounds(right)
            assertTrue(b.left >= preview.right - 1f && root.containsRect(b), "$where $right is right of the preview: $b / $preview")
        }
        assertTrue(root.containsRect(bounds("smartcam_plantChip")), "$where the plant chip is on screen")
        assertTrue(bounds("smartcam_plantChipClear").width >= 47f, "$where chip ✕ keeps its touch size")
    }

    @Test
    fun tablet_landscape_en() = landscapeCase("en", 1280, 800)

    @Test
    fun tablet_landscape_ru() = landscapeCase("ru", 1280, 800)

    @Test
    fun small_landscape_window_ru() = landscapeCase("ru", 960, 600)

    @Test
    fun tablet_portrait_keeps_the_3_to_4_frame_with_controls_under_it() = runDesktopComposeUiTest(width = 800, height = 1280) {
        show("en")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
        val preview = bounds("smartcam_preview")
        assertRatio("preview box", preview, 0.75f)
        assertTrue(bounds("smartcam_close").bottom <= preview.top + 1f)
        for (bottom in listOf("smartcam_modes", "smartcam_shutter", "smartcam_gallery")) {
            assertTrue(bounds(bottom).top >= preview.bottom - 1f, "$bottom is under the preview")
        }
    }

    @Test
    fun blocked_camera_in_landscape_keeps_the_fallback_and_the_modes() = runDesktopComposeUiTest(width = 1280, height = 800) {
        show("en", CameraStatus.Denied(permanent = true))
        waitUntilAtLeastOneExists(hasTestTag("smartcam_fallbackGallery"), TIMEOUT)
        val root = bounds("smartcam_viewfinder")
        for (tag in listOf("smartcam_cameraMessage", "smartcam_fallbackGallery", "smartcam_openSettings", "smartcam_modes", "smartcam_close")) {
            assertTrue(root.containsRect(bounds(tag)), "$tag is on screen: ${bounds(tag)} / $root")
        }
        val card = bounds("smartcam_fallbackGallery")
        assertTrue(bounds("smartcam_modes").left >= card.right - 1f, "the modes stay at the side")
    }

    @Test
    fun a_tall_camera_frame_in_a_wide_window_gets_a_3_to_4_preview_with_the_controls_at_its_side() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            // A landscape-natural device whose sensor is mounted like a phone's (the tablet emulator).
            show("en", CameraStatus.Ready(hasFlash = true, frameAspect = 3f / 4f))
            waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
            val root = bounds("smartcam_viewfinder")
            val preview = bounds("smartcam_preview")
            assertRatio("preview box", preview, 3f / 4f)
            assertTrue(root.containsRect(preview), "preview inside the window: $preview / $root")
            val frame = bounds("smartcam_frame")
            assertTrue(preview.containsRect(frame), "the aiming frame is inside the preview: $frame / $preview")
            // The same share as in a tall window (the close-up square of «Problem» is half of the short side).
            assertTrue(abs(frame.width - preview.width * 0.5f) < 2f, "the aiming frame is a share of the short side: $frame / $preview")
            assertTrue(bounds("smartcam_close").right <= preview.left + 1f)
            for (right in listOf("smartcam_modes", "smartcam_shutter", "smartcam_gallery")) {
                assertTrue(bounds(right).left >= preview.right - 1f && root.containsRect(bounds(right)), "$right is right of the preview")
            }
        }

    @Test
    fun a_lying_camera_frame_in_a_tall_window_gets_a_4_to_3_preview_with_the_controls_under_it() =
        runDesktopComposeUiTest(width = 800, height = 1280) {
            show("en", CameraStatus.Ready(hasFlash = true, frameAspect = 4f / 3f))
            waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
            val preview = bounds("smartcam_preview")
            assertRatio("preview box", preview, 4f / 3f)
            assertTrue(preview.containsRect(bounds("smartcam_frame")), "the aiming frame is inside the preview")
            for (bottom in listOf("smartcam_modes", "smartcam_shutter", "smartcam_gallery")) {
                assertTrue(bounds(bottom).top >= preview.bottom - 1f, "$bottom is under the preview")
            }
        }

    private fun shotInAWideWindow(
        photoWidth: Int,
        photoHeight: Int,
        windowWidth: Int = 1280,
        windowHeight: Int = 800,
        after: ComposeUiTest.() -> Unit = {},
    ) = runDesktopComposeUiTest(width = windowWidth, height = windowHeight) {
        val answer = CompletableDeferred<List<SpeciesCandidateDto>>()
        setContent {
            AppEnvironment(customAppLocale = "ru") {
                GreenThumbTheme(darkTheme = false) {
                    SmartCameraScreen(
                        initialMode = SmartCameraMode.Plant,
                        identifier = { _, _ -> answer.await() },
                        diagnoser = null,
                        onClose = {},
                        onAddToMine = {},
                        pick = { PickResult.Cancelled },
                        deleteCapture = {},
                        camera = { shutter, onStatus, modifier ->
                            LaunchedEffect(shutter) {
                                shutter.attach { PickResult.Picked(paintedJpeg(photoWidth, photoHeight)) }
                                onStatus(CameraStatus.Ready(hasFlash = false))
                            }
                            Box(modifier)
                        },
                    )
                }
            }
        }
        waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
        onNode(hasTestTag("smartcam_shutter"), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_send"), TIMEOUT)
        val window = Rect(0f, 0f, windowWidth.toFloat(), windowHeight.toFloat())
        val where = "[${photoWidth}x$photoHeight in ${windowWidth}x$windowHeight]"
        after()
        assertRatio("$where photo", bounds("smartcam_photo"), photoWidth.toFloat() / photoHeight)
        for (tag in listOf("smartcam_photo", "smartcam_send", "smartcam_reshoot")) {
            assertTrue(window.containsRect(bounds(tag)), "$where $tag is on screen without a scroll: ${bounds(tag)}")
        }
        onNode(hasTestTag("smartcam_send"), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_loading"), TIMEOUT)
        for (tag in listOf("smartcam_photo", "smartcam_loading", "smartcam_cancel")) {
            assertTrue(window.containsRect(bounds(tag)), "$where $tag is on screen while the call runs: ${bounds(tag)}")
        }
        answer.complete(emptyList())
    }

    @Test
    fun a_tall_shot_in_a_wide_window_leaves_the_buttons_on_screen() = shotInAWideWindow(300, 400)

    @Test
    fun a_lying_shot_in_a_wide_window_leaves_the_buttons_on_screen() = shotInAWideWindow(400, 300)

    /** As wide as a tablet page the 3:4 shot would be 1024 dp tall and leave «Retake» under the system bars. */
    @Test
    fun a_tall_shot_in_a_tablet_portrait_window_leaves_the_buttons_on_screen() = shotInAWideWindow(300, 400, 800, 1280) {
        val photo = bounds("smartcam_photo")
        assertTrue(photo.height <= 641f, "the photo takes at most half of the window height: $photo")
        assertTrue(bounds("smartcam_reshoot").bottom < 1280f - 200f, "room is left under «Retake»: ${bounds("smartcam_reshoot")}")
    }

    @Test
    fun a_shot_on_a_phone_is_still_as_wide_as_the_page() = shotInAWideWindow(300, 400, 384, 800) {
        val photo = bounds("smartcam_photo")
        assertTrue(photo.width > 384f * 0.8f && photo.height > 400f, "the phone photo is not capped: $photo")
    }

    @Test
    fun a_shot_in_a_phone_window_still_fills_the_width() = runDesktopComposeUiTest(width = 384, height = 800) {
        show("en")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
        val root = bounds("smartcam_viewfinder")
        assertRatio("preview box", bounds("smartcam_preview"), 0.75f)
        assertTrue(abs(bounds("smartcam_preview").width - root.width) < 1f, "the preview is as wide as the window")
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
