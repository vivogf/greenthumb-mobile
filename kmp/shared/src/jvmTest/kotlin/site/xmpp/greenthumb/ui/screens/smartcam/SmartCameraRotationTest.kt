package site.xmpp.greenthumb.ui.screens.smartcam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import site.xmpp.greenthumb.core.network.DiagnosisCauseDto
import site.xmpp.greenthumb.core.network.DiagnosisResponse
import site.xmpp.greenthumb.core.network.SpeciesCandidateDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.CameraShutter
import site.xmpp.greenthumb.core.platform.CameraStatus
import site.xmpp.greenthumb.core.platform.EndKeptRuns
import site.xmpp.greenthumb.core.platform.PickResult
import site.xmpp.greenthumb.core.platform.PickSource
import site.xmpp.greenthumb.core.platform.paintedJpeg
import site.xmpp.greenthumb.core.platform.photoDataUri
import site.xmpp.greenthumb.ui.Recreation
import site.xmpp.greenthumb.ui.screens.species.SpeciesIdentifier
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * VAL-TAB-018 / VAL-TAB-019: поворот планшета пересоздаёт Activity. Снимок на экране «после кадра» и запрос
 * определения или диагностики, который ещё идёт, остаются: состояние камеры живёт в хранителе записи
 * навигации, запрос уходит один раз, ответ приходит на пересозданный экран.
 */
@OptIn(ExperimentalTestApi::class)
class SmartCameraRotationTest {

    /** Что видит сервер и файловая система за всю жизнь процесса. */
    private class World {
        val identified = mutableListOf<String>()
        var identifyCancelled = 0
        val diagnosed = mutableListOf<String?>()
        val deleted = mutableListOf<String>()
        var shots = 0
        var gate: CompletableDeferred<Unit>? = null

        /** Системная галерея: сколько раз её открыли и что она ответит; без ответа пикер остаётся открытым. */
        val picks = mutableListOf<PickSource>()
        var pickCancelled = 0
        var pickAnswer: CompletableDeferred<PickResult>? = null
        val pick: suspend (PickSource) -> PickResult = { source ->
            picks += source
            try {
                pickAnswer?.await() ?: PickResult.Cancelled
            } catch (cancellation: CancellationException) {
                pickCancelled++
                throw cancellation
            }
        }
        var nav: NavHostController? = null

        /** Ложь — приложение показывает вход вместо графа вошедшего пользователя. */
        val signedIn = mutableStateOf(true)

        /** Как MainActivity: у каждой пересозданной Activity свои объекты запросов. */
        fun identifier() = SpeciesIdentifier { dataUri, _ ->
            identified += dataUri
            try {
                gate?.await()
            } catch (cancellation: CancellationException) {
                identifyCancelled++
                throw cancellation
            }
            listOf(SpeciesCandidateDto("Monstera deliciosa", listOf("Swiss cheese plant"), 0.83))
        }

        fun diagnoser() = StandaloneDiagnoser { _, note, _ ->
            diagnosed += note
            gate?.await()
            DiagnosisResponse(listOf(DiagnosisCauseDto("Overwatering", "high", "Wet soil.", "Water less.")), "Too much water.")
        }

        val camera: @Composable (CameraShutter, (CameraStatus) -> Unit, Modifier) -> Unit = { shutter, onStatus, modifier ->
            LaunchedEffect(shutter) {
                shutter.attach {
                    shots++
                    PickResult.Picked(paintedJpeg(300, 400), capturePath = "/shots/$shots.jpg")
                }
                onStatus(CameraStatus.Ready(hasFlash = true))
            }
            Box(modifier.background(Color.DarkGray))
        }

        fun holder(): SmartCameraHolder =
            ViewModelProvider.create(nav!!.getBackStackEntry(CAMERA).viewModelStore, NeverCreates)[SmartCameraHolder::class]
    }

    private fun Recreation.host(world: World, mode: SmartCameraMode = SmartCameraMode.Plant, galleryOnly: Boolean = false) {
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    if (world.signedIn.value) {
                        val nav = rememberNavController()
                        world.nav = nav
                        NavHost(nav, startDestination = HOME) {
                            composable(HOME) { TextButton(onClick = { nav.navigate(CAMERA) }) { Text("Open") } }
                            composable(CAMERA) { entry ->
                                val identifier = remember { world.identifier() }
                                val diagnoser = remember { world.diagnoser() }
                                SmartCameraScreen(
                                    initialMode = mode,
                                    identifier = identifier,
                                    diagnoser = diagnoser,
                                    onClose = { nav.popBackStack() },
                                    onAddToMine = {},
                                    pick = world.pick,
                                    deleteCapture = { world.deleted += it },
                                    camera = world.camera,
                                    galleryOnly = galleryOnly,
                                    owner = entry,
                                    stillOnTop = { nav.currentBackStackEntry?.id == entry.id },
                                )
                            }
                            composable(OTHER) { Text("Other screen") }
                        }
                    } else {
                        EndKeptRuns()
                        Text("Signed out")
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.open() {
        waitUntilAtLeastOneExists(hasText("Open") and hasClickAction(), TIMEOUT)
        onNode(hasText("Open") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
    }

    private fun ComposeUiTest.tap(tag: String) {
        waitUntilAtLeastOneExists(hasTestTag(tag), TIMEOUT)
        onNode(hasTestTag(tag), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
    }

    private fun ComposeUiTest.shoot() {
        tap("smartcam_shutter")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_photo"), TIMEOUT)
    }

    private fun ComposeUiTest.exists(tag: String) =
        onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun capturedShotSurvivesRecreationAndIsTheOneSent() = runSkikoComposeUiTest {
        val world = World()
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        shoot()
        val controller = world.holder().controller!!
        val photo = controller.photo!!

        recreation.recreate()

        waitUntilAtLeastOneExists(hasTestTag("smartcam_photo"), TIMEOUT)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_send"), TIMEOUT)
        assertSame(controller, world.holder().controller, "the recreated screen shows the same camera state")
        assertSame(photo, world.holder().controller!!.photo)
        assertEquals(1, world.shots)
        assertTrue(world.deleted.isEmpty(), "the kept shot file is not deleted: ${world.deleted}")
        assertTrue(world.identified.isEmpty(), "nothing is sent before the tap")

        tap("smartcam_send")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_candidate_0"), TIMEOUT)
        assertEquals(listOf(photoDataUri(photo)), world.identified)
    }

    @Test
    fun identifyInFlightAcrossRecreationIsSentOnceAndItsResultIsShown() = runSkikoComposeUiTest {
        val world = World().apply { gate = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        shoot()
        tap("smartcam_send")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_loading"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.identified.size == 1 }

        recreation.recreate()

        waitUntilAtLeastOneExists(hasTestTag("smartcam_loading"), TIMEOUT)
        assertEquals(1, world.identified.size)
        assertEquals(0, world.identifyCancelled)
        world.gate!!.complete(Unit)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_candidate_0"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Monstera deliciosa", substring = true), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasTestTag("smartcam_candidate_0"), TIMEOUT)
        waitForIdle()
        assertEquals(1, world.identified.size, "one identify request for the shot")
        assertTrue(world.deleted.isEmpty())
    }

    @Test
    fun identifyThatAnswersWhileTheScreenIsGoneShowsItsResultAfterwards() = runSkikoComposeUiTest {
        val world = World().apply { gate = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        shoot()
        tap("smartcam_send")
        waitUntil(timeoutMillis = TIMEOUT) { world.identified.size == 1 }
        val controller = world.holder().controller!!

        recreation.recreate(whileGone = {
            world.gate!!.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { controller.phase is SmartCameraPhase.PlantResult }
        })

        waitUntilAtLeastOneExists(hasTestTag("smartcam_candidate_0"), TIMEOUT)
        assertEquals(1, world.identified.size)
    }

    @Test
    fun diagnosisInFlightAcrossRecreationKeepsModeAndNoteAndIsSentOnce() = runSkikoComposeUiTest {
        val world = World().apply { gate = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        tap("smartcam_mode_disease")
        shoot()
        onNode(hasTestTag("smartcam_note")).performTextInput("yellow leaves")
        waitForIdle()

        recreation.recreate()

        waitUntilAtLeastOneExists(hasTestTag("smartcam_note"), TIMEOUT)
        onNode(hasTestTag("smartcam_note")).assertTextContains("yellow leaves")
        tap("smartcam_send")
        waitUntil(timeoutMillis = TIMEOUT) { world.diagnosed.size == 1 }

        recreation.recreate()

        waitUntilAtLeastOneExists(hasTestTag("smartcam_loading"), TIMEOUT)
        world.gate!!.complete(Unit)
        waitUntilAtLeastOneExists(hasText("Overwatering", substring = true), TIMEOUT)
        assertEquals(listOf<String?>("yellow leaves"), world.diagnosed)
        assertTrue(world.identified.isEmpty())
    }

    @Test
    fun inFlightIdentifyStopsAndTheShotIsDeletedWhenTheGraphLeaves() = runSkikoComposeUiTest {
        val world = World().apply { gate = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        shoot()
        tap("smartcam_send")
        waitUntil(timeoutMillis = TIMEOUT) { world.identified.size == 1 }

        runOnIdle { world.signedIn.value = false }

        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.identifyCancelled == 1 }
        assertEquals(listOf("/shots/1.jpg"), world.deleted)
    }

    @Test
    fun cameraKeptForARotationEndsWhenTheNewActivityShowsNoGraph() = runSkikoComposeUiTest {
        val world = World().apply { gate = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        shoot()
        tap("smartcam_send")
        waitUntil(timeoutMillis = TIMEOUT) { world.identified.size == 1 }

        recreation.recreate(whileGone = { world.signedIn.value = false })

        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.identifyCancelled == 1 }
        assertEquals(listOf("/shots/1.jpg"), world.deleted)
    }

    @Test
    fun cameraCoveredByAnotherScreenDropsItsShotAndStartsOnTheViewfinderOnReturn() = runSkikoComposeUiTest {
        val world = World()
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        shoot()

        runOnIdle { world.nav!!.navigate(OTHER) }
        waitUntilAtLeastOneExists(hasText("Other screen"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.deleted == listOf("/shots/1.jpg") }
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("Other screen"), TIMEOUT)

        runOnIdle { world.nav!!.popBackStack() }
        waitUntilAtLeastOneExists(hasTestTag("smartcam_shutter"), TIMEOUT)
        assertTrue(!exists("smartcam_photo"))
        shoot()
        assertEquals(2, world.shots)
    }

    @Test
    fun closingTheCameraAfterARotationDeletesTheShot() = runSkikoComposeUiTest {
        val world = World()
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        shoot()
        recreation.recreate()

        tap("smartcam_close")

        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.deleted == listOf("/shots/1.jpg") }
    }

    private fun ComposeUiTest.openGallery(world: World) {
        tap("smartcam_gallery")
        waitUntil(timeoutMillis = TIMEOUT) { world.picks.size == 1 }
    }

    @Test
    fun galleryPickAnsweredAfterRecreationShowsThePhotoAndThePickerOpensOnce() = runSkikoComposeUiTest {
        val world = World().apply { pickAnswer = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        openGallery(world)
        val controller = world.holder().controller!!

        // The tablet turns while the system picker is open.
        recreation.recreate()

        waitUntilAtLeastOneExists(hasTestTag("smartcam_viewfinder"), TIMEOUT)
        assertSame(controller, world.holder().controller)
        assertEquals(0, world.pickCancelled, "the open picker is still awaited")
        assertTrue(controller.picking)
        // The recreated screen cannot open a second picker over the first.
        runOnIdle { controller.chooseFromGallery(world.holder().requestScope()) }
        assertEquals(listOf(PickSource.Gallery), world.picks)

        world.pickAnswer!!.complete(PickResult.Picked(paintedJpeg(300, 400)))

        waitUntilAtLeastOneExists(hasTestTag("smartcam_photo"), TIMEOUT)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_send"), TIMEOUT)
        assertEquals(SmartCameraPhase.Captured, controller.phase)
        assertEquals(listOf(PickSource.Gallery), world.picks, "the picker was opened once")
        assertEquals(0, world.shots)

        tap("smartcam_send")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_candidate_0"), TIMEOUT)
        assertEquals(listOf(photoDataUri(controller.photo!!)), world.identified)
    }

    @Test
    fun galleryPickAnsweredWhileTheScreenIsGoneShowsThePhotoAfterwards() = runSkikoComposeUiTest {
        val world = World().apply { pickAnswer = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        openGallery(world)
        val controller = world.holder().controller!!

        recreation.recreate(whileGone = {
            world.pickAnswer!!.complete(PickResult.Picked(paintedJpeg(300, 400)))
            waitUntil(timeoutMillis = TIMEOUT) { controller.phase == SmartCameraPhase.Captured }
        })

        waitUntilAtLeastOneExists(hasTestTag("smartcam_photo"), TIMEOUT)
        assertEquals(listOf(PickSource.Gallery), world.picks)
    }

    @Test
    fun galleryPickAcrossTwoRecreationsIsStillOnePick() = runSkikoComposeUiTest {
        val world = World().apply { pickAnswer = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        openGallery(world)

        recreation.recreate()
        recreation.recreate()
        world.pickAnswer!!.complete(PickResult.Picked(paintedJpeg(300, 400)))

        waitUntilAtLeastOneExists(hasTestTag("smartcam_photo"), TIMEOUT)
        assertEquals(listOf(PickSource.Gallery), world.picks)
        assertEquals(0, world.pickCancelled)
    }

    @Test
    fun galleryPickClosedWithoutAPhotoAfterRecreationLeavesAWorkingViewfinder() = runSkikoComposeUiTest {
        val world = World().apply { pickAnswer = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        openGallery(world)

        recreation.recreate()
        world.pickAnswer!!.complete(PickResult.Cancelled)

        waitUntil(timeoutMillis = TIMEOUT) { !world.holder().controller!!.picking }
        assertTrue(!exists("smartcam_photo"))
        shoot()
        assertEquals(1, world.shots)
    }

    @Test
    fun galleryPickOfTheGalleryOnlyStartSurvivesRecreation() = runSkikoComposeUiTest {
        val world = World().apply { pickAnswer = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world, galleryOnly = true)
        waitUntilAtLeastOneExists(hasText("Open") and hasClickAction(), TIMEOUT)
        onNode(hasText("Open") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        openGallery(world)

        recreation.recreate()
        world.pickAnswer!!.complete(PickResult.Picked(paintedJpeg(300, 400)))

        waitUntilAtLeastOneExists(hasTestTag("smartcam_photo"), TIMEOUT)
        assertEquals(listOf(PickSource.Gallery), world.picks)
    }

    @Test
    fun openGalleryPickStopsWhenTheCameraIsClosed() = runSkikoComposeUiTest {
        val world = World().apply { pickAnswer = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        openGallery(world)
        recreation.recreate()

        tap("smartcam_close")

        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.pickCancelled == 1 }
    }

    @Test
    fun galleryPickKeptForARotationStopsWhenTheNewActivityShowsNoGraph() = runSkikoComposeUiTest {
        val world = World().apply { pickAnswer = CompletableDeferred() }
        val recreation = Recreation(this)
        recreation.host(world)
        open()
        openGallery(world)

        recreation.recreate(whileGone = { world.signedIn.value = false })

        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { world.pickCancelled == 1 }
        // A photo that still arrives is not shown and not kept.
        world.pickAnswer!!.complete(PickResult.Picked(paintedJpeg(300, 400), capturePath = "/shots/late.jpg"))
        waitForIdle()
        assertEquals(listOf(PickSource.Gallery), world.picks)
    }

    private object NeverCreates : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
            error("no holder of ${modelClass.simpleName} in this entry")
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val HOME = "home"
        const val CAMERA = "camera"
        const val OTHER = "other"
    }
}
