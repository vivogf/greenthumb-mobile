package site.xmpp.greenthumb.ui.screens.smartcam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.CameraShutter
import site.xmpp.greenthumb.core.platform.CameraStatus
import site.xmpp.greenthumb.core.platform.PickResult
import site.xmpp.greenthumb.core.platform.paintedJpeg
import site.xmpp.greenthumb.ui.Recreation
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * Форма видоискателя между привязкой камеры и её готовностью. Камера сообщает форму кадра только вместе с
 * готовностью; до этого экран берёт последнюю сообщённую форму (после поворота окна — повёрнутую), а не форму
 * окна, поэтому рамка не меняется один раз после каждого поворота и после «Переснять».
 */
@OptIn(ExperimentalTestApi::class)
class SmartCameraFrameKeptTest {

    /** Планшет, у которого сенсор стоит как у телефона: в широком окне кадр стоячий, в высоком лежачий. */
    private class World(wide: Boolean) {
        val window = mutableStateOf(if (wide) WIDE else TALL)
        var binds = 0
        val statuses = mutableListOf<CameraStatus>()

        /** Пока задано и не завершено, привязанная камера остаётся в Starting. */
        var hold: CompletableDeferred<Unit>? = null

        /** Ложь — камера не знает форму своего кадра. */
        var knowsShape = true

        val owner = object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }

        private fun sensorShape(): Float = if (window.value.width > window.value.height) 3f / 4f else 4f / 3f

        val camera: @Composable (CameraShutter, (CameraStatus) -> Unit, Modifier) -> Unit = { shutter, onStatus, modifier ->
            LaunchedEffect(shutter) {
                binds++
                onStatus(CameraStatus.Starting)
                statuses += CameraStatus.Starting
                hold?.await()
                shutter.attach { PickResult.Picked(paintedJpeg(300, 400), capturePath = "/shots/1.jpg") }
                val ready = CameraStatus.Ready(hasFlash = false, frameAspect = if (knowsShape) sensorShape() else null)
                onStatus(ready)
                statuses += ready
            }
            Box(modifier.background(Color.DarkGray))
        }
    }

    private fun Recreation.host(world: World) {
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = true) {
                    Box(Modifier.size(world.window.value.width.dp, world.window.value.height.dp)) {
                        SmartCameraScreen(
                            initialMode = SmartCameraMode.Plant,
                            identifier = { _, _ -> emptyList() },
                            diagnoser = null,
                            onClose = {},
                            onAddToMine = {},
                            pick = { PickResult.Cancelled },
                            deleteCapture = {},
                            camera = world.camera,
                            owner = world.owner,
                        )
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.preview(): Rect =
        onNode(hasTestTag("smartcam_preview"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.assertPreview(expected: Float, what: String) {
        waitForIdle()
        val rect = preview()
        val ratio = rect.width / rect.height
        assertTrue(abs(ratio - expected) <= expected * 0.02f, "$what: ${rect.width}×${rect.height} ratio $ratio, want $expected")
    }

    private fun ComposeUiTest.tap(tag: String) {
        waitUntilAtLeastOneExists(hasTestTag(tag), TIMEOUT)
        onNode(hasTestTag(tag), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
    }

    private fun ComposeUiTest.start(world: World): Recreation {
        val recreation = Recreation(this)
        recreation.host(world)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.statuses.lastOrNull() is CameraStatus.Ready }
        return recreation
    }

    @Test
    fun after_a_recreation_in_the_same_window_the_frame_keeps_its_shape_while_the_camera_binds() = runDesktopComposeUiTest(SURFACE, SURFACE) {
        val world = World(wide = true)
        val recreation = start(world)
        assertPreview(3f / 4f, "ready in the wide window")

        world.hold = CompletableDeferred()
        recreation.recreate()

        waitUntil(timeoutMillis = TIMEOUT) { world.binds == 2 }
        assertEquals(CameraStatus.Starting, world.statuses.last())
        assertPreview(3f / 4f, "between bind and Ready")
        world.hold!!.complete(Unit)
        waitUntil(timeoutMillis = TIMEOUT) { world.statuses.last() is CameraStatus.Ready }
        assertPreview(3f / 4f, "ready again")
    }

    @Test
    fun after_a_rotation_the_frame_already_has_its_turned_shape_while_the_camera_binds() = runDesktopComposeUiTest(SURFACE, SURFACE) {
        val world = World(wide = true)
        val recreation = start(world)
        assertPreview(3f / 4f, "ready in the wide window")

        world.hold = CompletableDeferred()
        recreation.recreate(whileGone = { world.window.value = TALL })

        waitUntil(timeoutMillis = TIMEOUT) { world.binds == 2 }
        assertEquals(CameraStatus.Starting, world.statuses.last())
        assertPreview(4f / 3f, "between bind and Ready in the tall window")
        world.hold!!.complete(Unit)
        waitUntil(timeoutMillis = TIMEOUT) { world.statuses.last() is CameraStatus.Ready }
        assertPreview(4f / 3f, "ready in the tall window")

        // And back: the shape the tall window reported is turned for the wide one.
        world.hold = CompletableDeferred()
        recreation.recreate(whileGone = { world.window.value = WIDE })
        waitUntil(timeoutMillis = TIMEOUT) { world.binds == 3 }
        assertPreview(3f / 4f, "between bind and Ready back in the wide window")
        world.hold!!.complete(Unit)
    }

    @Test
    fun back_from_the_after_shot_screen_the_frame_keeps_its_shape_while_the_camera_binds() = runDesktopComposeUiTest(SURFACE, SURFACE) {
        val world = World(wide = true)
        start(world)
        assertPreview(3f / 4f, "ready in the wide window")
        tap("smartcam_shutter")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_reshoot"), TIMEOUT)

        world.hold = CompletableDeferred()
        tap("smartcam_reshoot")

        waitUntilAtLeastOneExists(hasTestTag("smartcam_preview"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.binds == 2 }
        assertEquals(CameraStatus.Starting, world.statuses.last())
        assertPreview(3f / 4f, "between bind and Ready after «Retake»")
        world.hold!!.complete(Unit)
    }

    @Test
    fun a_camera_that_reports_no_shape_leaves_the_shape_to_the_window() = runDesktopComposeUiTest(SURFACE, SURFACE) {
        val world = World(wide = true).apply { knowsShape = false }
        val recreation = start(world)
        assertPreview(4f / 3f, "wide window, no shape from the camera")

        world.hold = CompletableDeferred()
        recreation.recreate(whileGone = { world.window.value = TALL })

        waitUntil(timeoutMillis = TIMEOUT) { world.binds == 2 }
        assertPreview(3f / 4f, "tall window, no shape from the camera")
        world.hold!!.complete(Unit)
    }

    @Test
    fun before_the_first_report_the_window_decides_the_shape() = runDesktopComposeUiTest(SURFACE, SURFACE) {
        val world = World(wide = false).apply { hold = CompletableDeferred() }
        Recreation(this).host(world)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_preview"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.binds == 1 }
        assertPreview(3f / 4f, "tall window before the camera is ready")
        world.hold!!.complete(Unit)
        waitUntil(timeoutMillis = TIMEOUT) { world.statuses.last() is CameraStatus.Ready }
        assertPreview(4f / 3f, "the camera's lying frame")
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val SURFACE = 1300
        val WIDE = IntSize(1200, 800)
        val TALL = IntSize(800, 1200)
    }
}
