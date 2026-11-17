package site.xmpp.greenthumb.ui.screens.data

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.data.export.DataImporter
import site.xmpp.greenthumb.data.export.FakeImportFiles
import site.xmpp.greenthumb.data.export.FakeImportServer
import site.xmpp.greenthumb.data.export.ImportDocument
import site.xmpp.greenthumb.data.export.ImportFileProblem
import site.xmpp.greenthumb.data.export.SAMPLE_FILES
import site.xmpp.greenthumb.data.export.importFileOf
import site.xmpp.greenthumb.data.export.sampleManifest
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Экран импорта: ошибки до запросов, предпросмотр, одно подтверждение, вопрос на Back, итог. */
@OptIn(ExperimentalTestApi::class)
class DataImportScreenTest {

    private val originalLocale: Locale = Locale.getDefault()

    @AfterTest
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private class Calls {
        var closed = 0
        var changed = 0
    }

    private val document = ImportDocument("content://test/export.zip")

    private fun ComposeUiTest.show(
        files: FakeImportFiles,
        server: FakeImportServer,
        calls: Calls,
        locale: String = "en",
        doc: ImportDocument? = document,
    ) {
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = false) {
                    DataImportScreen(
                        document = doc,
                        files = files,
                        importer = DataImporter(server.sink),
                        onClose = { calls.closed++ },
                        onDataChanged = { calls.changed++ },
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.clickTag(tag: String) {
        waitUntilAtLeastOneExists(hasTestTag(tag), TIMEOUT)
        onNode(hasTestTag(tag)).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun ComposeUiTest.click(text: String) {
        waitUntilAtLeastOneExists(hasText(text) and hasClickAction(), TIMEOUT)
        onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun sampleFiles() = FakeImportFiles(file = importFileOf(sampleManifest(), SAMPLE_FILES))

    @Test
    fun previewCountsThenImportOnceAndSummary() = runSkikoComposeUiTest {
        val server = FakeImportServer()
        val calls = Calls()
        show(sampleFiles(), server, calls)
        waitUntilAtLeastOneExists(hasText("The file holds 2 plants, 4 journal entries and 2 photos.", substring = true), TIMEOUT)
        assertTrue(server.plantBodies.isEmpty())
        // Двойное нажатие: второго запуска нет.
        val confirm = onNode(hasTestTag(DataImportTags.CONFIRM)).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        runOnIdle {
            confirm()
            confirm()
        }
        waitUntilAtLeastOneExists(hasText("Import finished"), TIMEOUT)
        assertEquals(1, server.plantBodies.size)
        assertEquals(3, server.photoBodies.size)
        waitUntilAtLeastOneExists(hasText("Plants: added 2, already there 0, failed 0"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Journal entries: added 4, already there 0, failed 0"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Photos: added 2, already there 0, failed 0"), TIMEOUT)
        assertEquals(1, calls.changed)
        clickTag(DataImportTags.DONE)
        assertEquals(1, calls.closed)
    }

    @Test
    fun russianPreviewAndRepeatSummary() = runSkikoComposeUiTest {
        val server = FakeImportServer()
        val first = sampleFiles()
        kotlinx.coroutines.runBlocking {
            val plan = site.xmpp.greenthumb.data.export.samplePlan()
            DataImporter(server.sink).run(plan, first.file!!, site.xmpp.greenthumb.data.export.ImportLedger(plan))
        }
        show(sampleFiles(), server, Calls(), locale = "ru")
        waitUntilAtLeastOneExists(hasText("В файле 2 растения, 4 записи, 2 фото.", substring = true), TIMEOUT)
        click("Импортировать")
        waitUntilAtLeastOneExists(hasText("Импорт завершён"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Растения: добавлено 0, уже были 2, не удалось 0"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Записи журнала: добавлено 0, уже были 4, не удалось 0"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Фото: добавлено 0, уже были 2, не удалось 0"), TIMEOUT)
    }

    @Test
    fun everyProblemHasAClearMessageAndNothingIsSent() = runSkikoComposeUiTest {
        val expected = mapOf(
            ImportFileProblem.NotZip to "it is not a zip archive",
            ImportFileProblem.NoManifest to "it has no manifest.json",
            ImportFileProblem.Damaged to "The export file is damaged",
            ImportFileProblem.NotExport to "This file is not a GreenThumb export.",
            ImportFileProblem.NewerVersion to "newer version of GreenThumb",
            ImportFileProblem.MissingPhoto to "a photo it lists is missing",
            ImportFileProblem.Unreadable to "Could not read the file",
        )
        val server = FakeImportServer()
        val files = FakeImportFiles()
        var problem by androidx.compose.runtime.mutableStateOf(ImportFileProblem.NotZip)
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    androidx.compose.runtime.key(problem) {
                        files.problem = problem
                        DataImportScreen(document, files, DataImporter(server.sink), onClose = {}, onDataChanged = {})
                    }
                }
            }
        }
        for ((p, text) in expected) {
            problem = p
            waitUntilAtLeastOneExists(hasText(text, substring = true), TIMEOUT)
            waitUntilAtLeastOneExists(hasText("Nothing was imported.", substring = true), TIMEOUT)
        }
        assertTrue(server.plantBodies.isEmpty())
        assertTrue(server.photoBodies.isEmpty())
    }

    @Test
    fun cancelOnPreviewClosesWithoutRequests() = runSkikoComposeUiTest {
        val server = FakeImportServer()
        val calls = Calls()
        show(sampleFiles(), server, calls)
        clickTag(DataImportTags.CANCEL)
        assertEquals(1, calls.closed)
        assertTrue(server.plantBodies.isEmpty())
    }

    @Test
    fun backDuringRunAsksAndContinueKeepsGoing() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val calls = Calls()
        show(sampleFiles(), server, calls)
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }
        clickTag(DataImportTags.BACK)
        waitUntilAtLeastOneExists(hasText("Stop the import?"), TIMEOUT)
        click("Keep importing")
        waitUntilDoesNotExist(hasText("Stop the import?"), TIMEOUT)
        assertEquals(0, calls.closed)
        server.photoGate!!.complete(Unit)
        waitUntilAtLeastOneExists(hasText("Import finished"), TIMEOUT)
    }

    @Test
    fun backThenStopShowsHonestPartialSummary() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val calls = Calls()
        show(sampleFiles(), server, calls)
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }
        clickTag(DataImportTags.BACK)
        click("Stop")
        waitUntilAtLeastOneExists(hasText("Not everything was imported"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Plants: added 1, already there 0, failed 1"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Photos: added 0, already there 0, failed 2"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("The import was stopped", substring = true), TIMEOUT)
        assertEquals(1, calls.changed)
    }

    @Test
    fun withoutDocumentScreenCloses() = runSkikoComposeUiTest {
        val calls = Calls()
        show(sampleFiles(), FakeImportServer(), calls, doc = null)
        waitUntil(timeoutMillis = TIMEOUT) { calls.closed == 1 }
    }

    @Test
    fun leavingClosesTheFile() = runSkikoComposeUiTest {
        val file = importFileOf(sampleManifest(), SAMPLE_FILES)
        var shown by androidx.compose.runtime.mutableStateOf(true)
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    if (shown) {
                        DataImportScreen(document, FakeImportFiles(file = file), DataImporter(FakeImportServer().sink), {}, {})
                    }
                }
            }
        }
        waitUntilAtLeastOneExists(hasTestTag(DataImportTags.PREVIEW), TIMEOUT)
        shown = false
        waitUntil(timeoutMillis = TIMEOUT) { file.closed }
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
