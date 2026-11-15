package site.xmpp.greenthumb.ui.screens.smartcam

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.network.DiagnosisCauseDto
import site.xmpp.greenthumb.core.network.DiagnosisResponse
import site.xmpp.greenthumb.core.network.SpeciesCandidateDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.PickResult
import site.xmpp.greenthumb.core.platform.PickSource
import site.xmpp.greenthumb.core.platform.paintedJpeg
import site.xmpp.greenthumb.ui.screens.species.SpeciesIdentifier
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * The smart camera of a platform without an in-app camera (iOS, `galleryOnly`): modes, ✕ and one gallery
 * action; no viewfinder, shutter, flash or "camera unavailable" card in either mode; the camera is never
 * composed; a picked photo waits on the after-shot screen until its explicit send; a cancelled pick changes nothing.
 */
@OptIn(ExperimentalTestApi::class)
class SmartCameraGalleryOnlyScreenTest {

    private class Harness(var pickResult: PickResult = PickResult.Picked(paintedJpeg(400, 300))) {
        var sends = 0
        var closed = 0
        var cameraComposed = 0
        val picks = mutableListOf<PickSource>()
        val identifier = SpeciesIdentifier { _, _ ->
            sends++
            listOf(SpeciesCandidateDto("Monstera deliciosa", listOf("Swiss cheese plant"), 0.83))
        }
        val diagnoser = StandaloneDiagnoser { _, _, _ ->
            sends++
            DiagnosisResponse(listOf(DiagnosisCauseDto("Overwatering", "high", "Wet soil.", "Water less.")), "Too much water.")
        }
    }

    private fun ComposeUiTest.show(
        h: Harness,
        locale: String = "en",
        mode: SmartCameraMode = SmartCameraMode.Plant,
        plant: SmartCameraPlant? = null,
        galleryOnly: Boolean = true,
        initialPhoto: (suspend () -> ByteArray)? = null,
    ) {
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = false) {
                    SmartCameraScreen(
                        initialMode = mode,
                        identifier = h.identifier,
                        diagnoser = h.diagnoser,
                        onClose = { h.closed++ },
                        onAddToMine = {},
                        pick = { source -> h.picks += source; h.pickResult },
                        deleteCapture = {},
                        camera = { _, _, modifier -> h.cameraComposed++; Box(modifier) },
                        openSettings = {},
                        plant = plant,
                        galleryOnly = galleryOnly,
                        initialPhoto = initialPhoto,
                    )
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.exists(tag: String) =
        onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.textExists(text: String) =
        onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.textOf(tag: String): String {
        fun read(node: androidx.compose.ui.semantics.SemanticsNode) =
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
        val unmerged = onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode()
        return read(unmerged).ifEmpty { read(onNode(hasTestTag(tag)).fetchSemanticsNode()) }
    }

    private fun ComposeUiTest.descriptionOf(tag: String): String =
        onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()

    private fun ComposeUiTest.tap(tag: String) {
        waitUntilAtLeastOneExists(hasTestTag(tag), TIMEOUT)
        onNode(hasTestTag(tag), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
    }

    private fun ComposeUiTest.assertNoCamera(locale: String) {
        for (tag in CAMERA_TAGS) assertFalse(exists(tag), "$tag is not shown ($locale)")
        val texts = if (locale == "ru") RU_CAMERA_TEXTS else EN_CAMERA_TEXTS
        for (text in texts) assertFalse(textExists(text), "\"$text\" is not shown ($locale)")
    }

    private fun modesAndGallery(locale: String, plant: String, disease: String, gallery: String) = runDesktopComposeUiTest {
        val h = Harness()
        show(h, locale)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_screen"), TIMEOUT)
        for (tag in listOf("smartcam_modes", "smartcam_mode_plant", "smartcam_mode_disease", "smartcam_close", "smartcam_gallery")) {
            assertTrue(exists(tag), "$tag is shown")
        }
        assertEquals(plant, textOf("smartcam_mode_plant"))
        assertEquals(disease, textOf("smartcam_mode_disease"))
        assertEquals(gallery, textOf("smartcam_gallery"))
        assertNoCamera(locale)
        tap("smartcam_mode_disease")
        assertTrue(exists("smartcam_gallery"), "the gallery action stays in the disease mode")
        assertEquals(gallery, textOf("smartcam_gallery"))
        assertNoCamera(locale)
        assertEquals(0, h.cameraComposed, "the camera is never composed")
        assertEquals(0, h.sends)
    }

    @Test
    fun en_modesAndGalleryWithoutCamera() = modesAndGallery("en", "Plant", "Problem", "Choose from gallery")

    @Test
    fun ru_modesAndGalleryWithoutCamera() = modesAndGallery("ru", "Растение", "Болезнь", "Выбрать из галереи")

    @Test
    fun galleryPickWaitsForTheExplicitSendInEachMode() = runDesktopComposeUiTest {
        val h = Harness()
        show(h)
        tap("smartcam_gallery")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_aftershot"), TIMEOUT)
        assertEquals(listOf(PickSource.Gallery), h.picks)
        assertEquals("Identify species", textOf("smartcam_send"))
        assertEquals(0, h.sends, "nothing is sent before the tap")
        tap("smartcam_reshoot")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_gallery"), TIMEOUT)
        tap("smartcam_mode_disease")
        tap("smartcam_gallery")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_aftershot"), TIMEOUT)
        assertEquals("Check the plant", textOf("smartcam_send"))
        assertTrue(exists("smartcam_note"), "the disease mode asks what worries the user")
        assertEquals(0, h.sends)
        tap("smartcam_send")
        waitUntilAtLeastOneExists(hasTestTag("diagnosis_result"), TIMEOUT)
        assertEquals(1, h.sends)
        assertEquals(0, h.cameraComposed)
    }

    @Test
    fun cancelledPickStaysOnTheGalleryScreen() = runDesktopComposeUiTest {
        val h = Harness(pickResult = PickResult.Cancelled)
        show(h)
        tap("smartcam_gallery")
        assertEquals(listOf(PickSource.Gallery), h.picks)
        assertTrue(exists("smartcam_screen") && exists("smartcam_modes"))
        assertFalse(exists("smartcam_aftershot"))
        assertTrue(exists("smartcam_gallery"))
        assertEquals(0, h.sends)
    }

    @Test
    fun plantCheckShowsTheChipInTheDiseaseMode() = runDesktopComposeUiTest {
        val h = Harness()
        show(h, mode = SmartCameraMode.Disease, plant = SmartCameraPlant("p1", "AiFern", ""))
        waitUntilAtLeastOneExists(hasTestTag("smartcam_plantChip"), TIMEOUT)
        assertEquals("AiFern", textOf("smartcam_plantChipName"))
        assertTrue(exists("smartcam_gallery"))
        assertNoCamera("en")
    }

    @Test
    fun closeLeavesTheScreen() = runDesktopComposeUiTest {
        val h = Harness()
        show(h)
        tap("smartcam_close")
        assertEquals(1, h.closed)
    }

    private fun anotherPhotoLabels(galleryOnly: Boolean, locale: String, reshoot: String, retake: String) =
        runDesktopComposeUiTest {
            val h = Harness()
            show(h, locale, galleryOnly = galleryOnly)
            tap("smartcam_gallery")
            waitUntilAtLeastOneExists(hasTestTag("smartcam_reshoot"), TIMEOUT)
            assertEquals(reshoot, textOf("smartcam_reshoot"), "after-shot ($locale, galleryOnly=$galleryOnly)")
            tap("smartcam_send")
            waitUntilAtLeastOneExists(hasTestTag("smartcam_retake"), TIMEOUT)
            assertEquals(retake, textOf("smartcam_retake"), "result ($locale, galleryOnly=$galleryOnly)")
        }

    @Test
    fun en_galleryOnlyAsksForAnotherPhotoInsteadOfARetake() =
        anotherPhotoLabels(true, "en", "Choose another photo", "Choose another photo")

    @Test
    fun ru_galleryOnlyAsksForAnotherPhotoInsteadOfARetake() =
        anotherPhotoLabels(true, "ru", "Выбрать другое фото", "Выбрать другое фото")

    /** Android and desktop keep their camera wording. */
    @Test
    fun en_withACameraTheRetakeLabelsStay() = anotherPhotoLabels(false, "en", "Retake", "Take another")

    @Test
    fun ru_withACameraTheRetakeLabelsStay() = anotherPhotoLabels(false, "ru", "Переснять", "Снять ещё раз")

    private fun closeLabels(galleryOnly: Boolean, locale: String, close: String) = runDesktopComposeUiTest {
        val h = Harness()
        show(h, locale, galleryOnly = galleryOnly)
        waitUntilAtLeastOneExists(hasTestTag("smartcam_close"), TIMEOUT)
        assertEquals(close, descriptionOf("smartcam_close"), "start ✕ ($locale, galleryOnly=$galleryOnly)")
        tap("smartcam_gallery")
        waitUntilAtLeastOneExists(hasTestTag("smartcam_aftershot"), TIMEOUT)
        assertEquals(close, descriptionOf("smartcam_close"), "after-shot ✕ ($locale, galleryOnly=$galleryOnly)")
    }

    @Test
    fun en_galleryOnlyCloseSaysClose() = closeLabels(true, "en", "Close")

    @Test
    fun ru_galleryOnlyCloseSaysClose() = closeLabels(true, "ru", "Закрыть")

    @Test
    fun en_withACameraTheCloseLabelStays() = closeLabels(false, "en", "Close the camera")

    @Test
    fun ru_withACameraTheCloseLabelStays() = closeLabels(false, "ru", "Закрыть камеру")

    private fun coverLoadFailure(galleryOnly: Boolean, locale: String, message: String, absent: String) =
        runDesktopComposeUiTest {
            val h = Harness()
            show(
                h, locale,
                mode = SmartCameraMode.Disease,
                plant = SmartCameraPlant("p1", "AiFern", "https://example.invalid/cover.jpg"),
                galleryOnly = galleryOnly,
                initialPhoto = { throw ApiError.Network },
            )
            waitUntilAtLeastOneExists(hasTestTag("smartcam_photoLoadError"), TIMEOUT)
            assertEquals(message, textOf("smartcam_photoLoadError"), "hint ($locale, galleryOnly=$galleryOnly)")
            assertFalse(textExists(absent), "\"$absent\" is not shown ($locale, galleryOnly=$galleryOnly)")
            assertEquals(0, h.sends)
        }

    @Test
    fun en_galleryOnlyCoverFailureAsksForAnotherPhoto() = coverLoadFailure(
        true, "en", "Could not load the photo. Choose another photo.", absent = "Take a new one",
    )

    @Test
    fun ru_galleryOnlyCoverFailureAsksForAnotherPhoto() = coverLoadFailure(
        true, "ru", "Не удалось загрузить фото. Выберите другое фото.", absent = "Снимите новое",
    )

    @Test
    fun en_withACameraTheCoverFailureHintStays() = coverLoadFailure(
        false, "en", "Could not load the photo. Take a new one.", absent = "Choose another photo",
    )

    @Test
    fun ru_withACameraTheCoverFailureHintStays() = coverLoadFailure(
        false, "ru", "Не удалось загрузить фото. Снимите новое.", absent = "Выберите другое фото",
    )

    private companion object {
        const val TIMEOUT = 10_000L
        val CAMERA_TAGS = listOf(
            "smartcam_shutter", "smartcam_flash", "smartcam_preview", "smartcam_viewfinder", "smartcam_zoomLabel",
            "smartcam_cameraMessage", "smartcam_systemCamera", "smartcam_openSettings", "smartcam_fallbackGallery",
        )
        val EN_CAMERA_TEXTS = listOf("Photograph the plant", "Photograph the sick spot", "The camera did not start", "No access to the camera")
        val RU_CAMERA_TEXTS = listOf("Снять растение", "Снять больное место", "Камера не запустилась", "Нет доступа к камере")
    }
}
