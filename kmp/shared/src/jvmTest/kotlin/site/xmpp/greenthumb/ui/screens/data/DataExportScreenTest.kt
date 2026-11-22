package site.xmpp.greenthumb.ui.screens.data

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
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
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CompletableDeferred
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.data.export.DataExporter
import site.xmpp.greenthumb.data.export.DataImporter
import site.xmpp.greenthumb.data.export.DataTransfer
import site.xmpp.greenthumb.data.export.FakeExportSource
import site.xmpp.greenthumb.data.export.FakeImportServer
import site.xmpp.greenthumb.data.export.MemoryDataFiles
import site.xmpp.greenthumb.data.export.SaveOutcome
import site.xmpp.greenthumb.ui.nav.NavRoutes
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Экран экспорта: прогресс, отмена, вопрос на Back, честные ошибки, «Поделиться» и сохранение. */
@OptIn(ExperimentalTestApi::class)
class DataExportScreenTest {

    private val originalLocale: Locale = Locale.getDefault()

    @AfterTest
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private val cover = "http://10.0.2.2:5100/photos/c.jpg"

    private fun onePlant() = FakeExportSource(
        plantsJson = """[{"id":"p1","name":"Fern","location":"","photo_url":"$cover","water_frequency_days":3,""" +
            """"last_watered_date":"2026-11-01","notes":"","created_at":"2026-01-01T00:00:00.000Z"}]""",
        bytes = mutableMapOf(cover to byteArrayOf(1, 2, 3)),
    )

    private class Closed {
        var count = 0
    }

    private fun ComposeUiTest.show(
        source: FakeExportSource,
        files: MemoryDataFiles,
        closed: Closed,
        locale: String = "en",
        started: Boolean = true,
    ) {
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = false) {
                    DataExportScreen(
                        exporter = DataExporter(source.source, appVersion = "test"),
                        files = files,
                        onClose = { closed.count++ },
                        fileName = { "greenthumb-export-2026-11-17.zip" },
                        started = started,
                    )
                }
            }
        }
    }

    private fun newTransfer(source: FakeExportSource, files: MemoryDataFiles): DataTransfer = DataTransfer(
        files = files,
        exporter = DataExporter(source.source, appVersion = "test"),
        importer = DataImporter(FakeImportServer().sink),
    )

    /** Сохранение и восстановление SaveableStateRegistry, как Android сохраняет Bundle стека навигации. */
    private class Recreation(private val test: ComposeUiTest) {
        private val shown = mutableStateOf(true)
        private var saved: Map<String, List<Any?>>? = null
        private var registry: SaveableStateRegistry? = null

        fun setContent(content: @Composable () -> Unit) {
            test.setContent {
                if (shown.value) {
                    val current = remember { SaveableStateRegistry(saved) { true } }
                    registry = current
                    CompositionLocalProvider(LocalSaveableStateRegistry provides current) { content() }
                }
            }
        }

        fun recreate() {
            test.runOnIdle {
                saved = registry!!.performSave()
                shown.value = false
            }
            test.waitForIdle()
            test.runOnIdle {
                shown.value = true
            }
            test.waitForIdle()
        }
    }

    private fun ComposeUiTest.click(text: String) {
        waitUntilAtLeastOneExists(hasText(text) and hasClickAction(), TIMEOUT)
        onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun ComposeUiTest.clickTag(tag: String) {
        waitUntilAtLeastOneExists(hasTestTag(tag), TIMEOUT)
        onNode(hasTestTag(tag)).performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun finishedExportOffersShareAndSaveAndRunsOnce() = runSkikoComposeUiTest {
        val source = onePlant()
        val files = MemoryDataFiles()
        show(source, files, Closed())
        waitUntilAtLeastOneExists(hasText("greenthumb-export-2026-11-17.zip", substring = true), TIMEOUT)
        click("Share")
        waitUntil(timeoutMillis = TIMEOUT) { files.shared.size == 1 }
        click("Save to file")
        waitUntilAtLeastOneExists(hasText("File saved"), TIMEOUT)
        assertEquals(1, files.saved.size)
        assertEquals(1, source.plantCalls.size)
        assertEquals(1, files.archives.size)
        assertFalse(files.archives.single().discarded)
    }

    @Test
    fun failedShareSaysSoAndKeepsTheFile() = runSkikoComposeUiTest {
        val files = MemoryDataFiles().apply { shareFailure = IllegalStateException("no share target") }
        show(onePlant(), files, Closed())
        click("Share")
        waitUntilAtLeastOneExists(hasText("Could not open sharing", substring = true), TIMEOUT)
        assertTrue(files.deleted.isEmpty())
        click("Save to file")
        waitUntilAtLeastOneExists(hasText("File saved"), TIMEOUT)
    }

    @Test
    fun cancelledSaveDialogIsSilent() = runSkikoComposeUiTest {
        val files = MemoryDataFiles(saveOutcome = SaveOutcome.Cancelled)
        show(onePlant(), files, Closed())
        click("Save to file")
        waitUntil(timeoutMillis = TIMEOUT) { files.saved.size == 1 }
        waitForIdle()
        assertTrue(onAllNodes(hasText("File saved")).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasText("Could not save", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun progressNamesTheStepAndCancelLeavesWithoutFileOrMessage() = runSkikoComposeUiTest {
        val source = onePlant().apply { downloadGate = CompletableDeferred() }
        val files = MemoryDataFiles()
        val closed = Closed()
        show(source, files, closed)
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        click("Cancel export")
        waitUntil(timeoutMillis = TIMEOUT) { closed.count == 1 }
        waitUntil(timeoutMillis = TIMEOUT) { files.archives.single().discarded }
        assertTrue(files.shared.isEmpty() && files.saved.isEmpty())
        assertTrue(onAllNodes(hasText("Export failed", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun backDuringARunAsksAndKeepExportingContinues() = runSkikoComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val source = onePlant().apply { downloadGate = gate }
        val files = MemoryDataFiles()
        val closed = Closed()
        show(source, files, closed)
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        clickTag(DataExportTags.BACK)
        waitUntilAtLeastOneExists(hasText("Stop the export?"), TIMEOUT)
        click("Keep exporting")
        waitUntilDoesNotExist(hasText("Stop the export?"), TIMEOUT)
        assertEquals(0, closed.count)
        gate.complete(Unit)
        waitUntilAtLeastOneExists(hasText("greenthumb-export-2026-11-17.zip", substring = true), TIMEOUT)
        assertFalse(files.archives.single().discarded)
    }

    @Test
    fun stopQuestionEndsWithItsRunAndDoesNotReturnOnRetry() = runSkikoComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val source = onePlant().apply {
            downloadGate = gate
            failDownload = cover to ApiError.Server(502, "")
        }
        val closed = Closed()
        show(source, MemoryDataFiles(), closed)
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        clickTag(DataExportTags.BACK)
        waitUntilAtLeastOneExists(hasText("Stop the export?"), TIMEOUT)
        gate.complete(Unit)
        waitUntilAtLeastOneExists(hasText("Export failed", substring = true), TIMEOUT)
        waitUntilDoesNotExist(hasText("Stop the export?"), TIMEOUT)

        source.failDownload = null
        source.downloadGate = CompletableDeferred()
        click("Try again")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        waitForIdle()
        assertTrue(onAllNodes(hasText("Stop the export?")).fetchSemanticsNodes().isEmpty())
        assertEquals(0, closed.count)
    }

    @Test
    fun backDuringARunThenStopEndsLikeCancel() = runSkikoComposeUiTest {
        val source = onePlant().apply { downloadGate = CompletableDeferred() }
        val files = MemoryDataFiles()
        val closed = Closed()
        show(source, files, closed)
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        clickTag(DataExportTags.BACK)
        click("Stop")
        waitUntil(timeoutMillis = TIMEOUT) { closed.count == 1 }
        waitUntil(timeoutMillis = TIMEOUT) { files.archives.single().discarded }
        assertTrue(files.shared.isEmpty())
    }

    @Test
    fun noConnectionSaysSoAndRetryWorks() = runSkikoComposeUiTest {
        val source = onePlant().apply { failPlants = ApiError.Network }
        val files = MemoryDataFiles()
        show(source, files, Closed())
        waitUntilAtLeastOneExists(hasText("Export needs an internet connection", substring = true), TIMEOUT)
        assertTrue(files.shared.isEmpty() && files.saved.isEmpty())
        source.failPlants = null
        click("Try again")
        waitUntilAtLeastOneExists(hasText("greenthumb-export-2026-11-17.zip", substring = true), TIMEOUT)
        assertEquals(2, source.plantCalls.size)
    }

    @Test
    fun serverFailureMidRunSaysNoFileWasMade() = runSkikoComposeUiTest {
        val source = onePlant().apply { failDownload = cover to ApiError.Server(502, "") }
        val files = MemoryDataFiles()
        show(source, files, Closed())
        waitUntilAtLeastOneExists(hasText("Export failed", substring = true), TIMEOUT)
        assertTrue(files.archives.single().discarded)
        assertTrue(onAllNodes(hasText("Share")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun russianProgressAndBackConfirmation() = runSkikoComposeUiTest {
        val source = onePlant().apply { downloadGate = CompletableDeferred() }
        show(source, MemoryDataFiles(), Closed(), locale = "ru")
        waitUntilAtLeastOneExists(hasText("Загружаем фото: 0 из 1"), TIMEOUT)
        clickTag(DataExportTags.BACK)
        waitUntilAtLeastOneExists(hasText("Прервать экспорт?"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Продолжить экспорт"), TIMEOUT)
    }

    @Test
    fun withoutStartedRunScreenClosesWithoutExporting() = runSkikoComposeUiTest {
        val source = onePlant()
        val files = MemoryDataFiles()
        val closed = Closed()
        show(source, files, closed, started = false)
        waitUntil(timeoutMillis = TIMEOUT) { closed.count == 1 }
        assertTrue(source.plantCalls.isEmpty())
        assertTrue(files.archives.isEmpty())
        assertTrue(onAllNodes(hasTestTag(DataExportTags.PROGRESS)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun recreatedFromSavedStateWithoutALiveRunClosesWithoutExportingAndFreshContinueStillExports() = runSkikoComposeUiTest {
        val source = onePlant().apply { downloadGate = CompletableDeferred() }
        val files = MemoryDataFiles()
        var transfer = newTransfer(source, files)
        val restoration = Recreation(this)
        restoration.setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    val nav = rememberNavController()
                    NavHost(nav, startDestination = NavRoutes.TABS_PROFILE) {
                        composable(NavRoutes.TABS_PROFILE) {
                            TextButton(
                                onClick = {
                                    if (nav.currentDestination?.route != NavRoutes.DATA_EXPORT) {
                                        transfer.offerExport()
                                        nav.navigate(NavRoutes.DATA_EXPORT) { launchSingleTop = true }
                                    }
                                },
                            ) {
                                Text("Continue")
                            }
                        }
                        composable(NavRoutes.DATA_EXPORT) {
                            DataExportRoute(
                                transfer = transfer,
                                onClose = { nav.popBackStack() },
                                fileName = { "greenthumb-export-2026-11-17.zip" },
                            )
                        }
                    }
                }
            }
        }

        click("Continue")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        assertEquals(1, source.plantCalls.size)
        assertEquals(1, files.archives.size)

        // Смерть процесса посреди экспорта: в новом процессе свежий DataTransfer без живого запуска,
        // а стек навигации восстановлен из сохранённого состояния на маршрут экспорта.
        transfer = newTransfer(source, files)
        restoration.recreate()

        waitUntilAtLeastOneExists(hasText("Continue"), TIMEOUT)
        waitForIdle()
        assertEquals(1, source.plantCalls.size)
        assertEquals(1, files.archives.size)
        assertTrue(files.archives.single().discarded)
        assertTrue(onAllNodes(hasTestTag(DataExportTags.PROGRESS)).fetchSemanticsNodes().isEmpty())

        // Следующий осознанный запуск через «Продолжить» в Профиле снова стартует сразу и доходит до файла.
        source.downloadGate = null
        click("Continue")
        waitUntilAtLeastOneExists(hasText("greenthumb-export-2026-11-17.zip", substring = true), TIMEOUT)
        assertEquals(2, source.plantCalls.size)
        assertEquals(2, files.archives.size)
        assertFalse(files.archives.last().discarded)
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
