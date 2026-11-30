package site.xmpp.greenthumb.ui.screens.data

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CompletableDeferred
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.EndKeptRuns
import site.xmpp.greenthumb.data.export.DataExporter
import site.xmpp.greenthumb.data.export.DataImporter
import site.xmpp.greenthumb.data.export.DataTransfer
import site.xmpp.greenthumb.data.export.FakeExportSource
import site.xmpp.greenthumb.data.export.FakeImportFiles
import site.xmpp.greenthumb.data.export.FakeImportServer
import site.xmpp.greenthumb.data.export.ImportDocument
import site.xmpp.greenthumb.data.export.MemoryDataFiles
import site.xmpp.greenthumb.data.export.MemoryImportFile
import site.xmpp.greenthumb.data.export.SAMPLE_FILES
import site.xmpp.greenthumb.data.export.importFileOf
import site.xmpp.greenthumb.data.export.sampleManifest
import site.xmpp.greenthumb.ui.Recreation
import site.xmpp.greenthumb.ui.nav.NavRoutes
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * VAL-TAB-024 (d): поворот планшета пересоздаёт Activity. Экспорт и импорт продолжают тот же запуск:
 * каждый запрос уходит один раз, а результат приходит на пересозданный экран.
 */
@OptIn(ExperimentalTestApi::class)
class DataTransferRotationTest {

    private val originalLocale: Locale = Locale.getDefault()

    @AfterTest
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private val cover = "http://10.0.2.2:5100/photos/c.jpg"
    private val fileName = "greenthumb-export-2026-11-17.zip"
    private val document = ImportDocument("content://test/export.zip")

    private fun onePlant() = FakeExportSource(
        plantsJson = """[{"id":"p1","name":"Fern","location":"","photo_url":"$cover","water_frequency_days":3,""" +
            """"last_watered_date":"2026-11-01","notes":"","created_at":"2026-01-01T00:00:00.000Z"}]""",
        bytes = mutableMapOf(cover to byteArrayOf(1, 2, 3)),
    )

    private class Calls {
        var closed = 0
        var changed = 0
    }

    /** Контроллер навигации текущей композиции и ViewModel-хранилища записей стека одного процесса. */
    private class Process {
        var nav: NavHostController? = null

        /** Ложь — приложение показывает вход вместо графа вошедшего пользователя. */
        val signedIn = mutableStateOf(true)
        private val stores = mutableMapOf<String, ViewModelStoreOwner>()

        /**
         * Хранилище записи [entry], которое умирает вместе с процессом в [die]. Настоящее хранилище записи
         * в тесте пережило бы и «смерть процесса»: его держит окно теста.
         */
        fun mortalOwner(entry: NavBackStackEntry): ViewModelStoreOwner = stores.getOrPut(entry.id) {
            object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
        }

        /** Хранитель записи стека с маршрутом [route]: тот же объект, что держит экран. */
        inline fun <reified T : ViewModel> holder(route: String): T =
            ViewModelProvider.create(nav!!.getBackStackEntry(route).viewModelStore, NeverCreates)[T::class]

        /** Процесс умер: у нового хранилища пустые, старые запуски остановлены. */
        fun die() {
            val dead = stores.values.toList()
            stores.clear()
            dead.forEach { it.viewModelStore.clear() }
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

    /** Профиль, маршрут под проверкой и ещё один экран поверх — связаны так же, как в графе навигации. */
    private fun Recreation.host(
        route: String,
        process: Process,
        profile: @Composable (nav: NavHostController, entry: NavBackStackEntry) -> Unit,
        screen: @Composable (entry: NavBackStackEntry, stillOnTop: () -> Boolean, close: () -> Unit) -> Unit,
    ) {
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    // Как App(): экран вне графа вошедшего пользователя останавливает то, что осталось от поворота.
                    if (process.signedIn.value) {
                        val nav = rememberNavController()
                        process.nav = nav
                        NavHost(nav, startDestination = NavRoutes.TABS_PROFILE) {
                            composable(NavRoutes.TABS_PROFILE) { entry -> profile(nav, entry) }
                            composable(route) { entry ->
                                screen(entry, { nav.currentBackStackEntry?.id == entry.id }) { nav.popBackStack() }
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

    private fun Recreation.exportHost(transfer: () -> DataTransfer, calls: Calls, process: Process = Process()) =
        host(
            route = NavRoutes.DATA_EXPORT,
            process = process,
            profile = { nav, _ ->
                TextButton(
                    onClick = {
                        transfer().offerExport()
                        nav.navigate(NavRoutes.DATA_EXPORT) { launchSingleTop = true }
                    },
                ) {
                    Text("Open")
                }
            },
        ) { entry, stillOnTop, close ->
            DataExportRoute(
                transfer = transfer(),
                onClose = {
                    calls.closed++
                    close()
                },
                fileName = { fileName },
                owner = entry,
                stillOnTop = stillOnTop,
            )
        }

    private fun Recreation.importHost(
        transfer: () -> DataTransfer,
        calls: Calls,
        process: Process = Process(),
        ownerOf: (NavBackStackEntry) -> ViewModelStoreOwner = { it },
    ) =
        host(
            route = NavRoutes.DATA_IMPORT,
            process = process,
            profile = { nav, entry ->
                val pick = rememberImportPicker(owner = entry, files = transfer().importFiles!!) { picked ->
                    transfer().offerImport(picked)
                    nav.navigate(NavRoutes.DATA_IMPORT)
                }
                TextButton(onClick = pick) { Text("Open") }
            },
        ) { entry, stillOnTop, close ->
            DataImportRoute(
                transfer = transfer(),
                onClose = {
                    calls.closed++
                    close()
                },
                onDataChanged = { calls.changed++ },
                owner = ownerOf(entry),
                stillOnTop = stillOnTop,
            )
        }

    private fun exportTransfer(source: FakeExportSource, files: MemoryDataFiles) = DataTransfer(
        files = files,
        exporter = DataExporter(source.source, appVersion = "test"),
        importer = DataImporter(FakeImportServer().sink),
    )

    private fun importTransfer(server: FakeImportServer, importFiles: FakeImportFiles) = DataTransfer(
        files = MemoryDataFiles(),
        exporter = DataExporter(FakeExportSource().source, appVersion = "test"),
        importer = DataImporter(server.sink),
        importFiles = importFiles,
    )

    private fun sampleFile(): MemoryImportFile = importFileOf(sampleManifest(), SAMPLE_FILES)

    @Test
    fun rotationDuringExportKeepsTheRunAndEveryRequestIsSentOnce() = runSkikoComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val source = onePlant().apply { downloadGate = gate }
        val files = MemoryDataFiles()
        val calls = Calls()
        val recreation = Recreation(this)
        // Как MainActivity: у каждой пересозданной Activity свой DataTransfer.
        recreation.exportHost({ exportTransfer(source, files) }.perRecreation(recreation), calls)
        click("Open")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        waitForIdle()
        assertEquals(0, calls.closed)
        assertEquals(1, source.plantCalls.size)
        assertEquals(1, source.eventCalls.size)
        assertEquals(1, source.downloads.size)
        assertEquals(1, files.archives.size)
        assertFalse(files.archives.single().discarded)

        // Вопрос на Back переживает поворот; «Продолжить» оставляет тот же запуск.
        clickTag(DataExportTags.BACK)
        waitUntilAtLeastOneExists(hasText("Stop the export?"), TIMEOUT)
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("Stop the export?"), TIMEOUT)
        click("Keep exporting")
        waitUntilDoesNotExist(hasText("Stop the export?"), TIMEOUT)
        gate.complete(Unit)
        waitUntilAtLeastOneExists(hasText(fileName, substring = true), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText(fileName, substring = true), TIMEOUT)
        click("Share")
        waitUntil(timeoutMillis = TIMEOUT) { files.shared.size == 1 }
        waitUntilAtLeastOneExists(hasText("Save to file") and hasClickAction(), TIMEOUT)
        click("Save to file")
        waitUntilAtLeastOneExists(hasText("File saved"), TIMEOUT)
        assertEquals(files.shared.single(), files.saved.single())
        assertEquals(fileName, files.saved.single().fileName)
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("File saved"), TIMEOUT)
        assertEquals(1, source.plantCalls.size)
        assertEquals(1, source.eventCalls.size)
        assertEquals(1, source.downloads.size)
        assertEquals(1, files.archives.size)
        assertEquals(0, calls.closed)
    }

    @Test
    fun exportThatFinishesWhileTheScreenIsGoneShowsItsFileAfterwards() = runSkikoComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val source = onePlant().apply { downloadGate = gate }
        val files = MemoryDataFiles()
        val calls = Calls()
        val recreation = Recreation(this)
        recreation.exportHost({ exportTransfer(source, files) }.perRecreation(recreation), calls)
        click("Open")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)

        recreation.recreate(whileGone = {
            gate.complete(Unit)
            waitFor { files.archives.single().manifest != null }
        })

        waitUntilAtLeastOneExists(hasText(fileName, substring = true), TIMEOUT)
        assertEquals(1, source.plantCalls.size)
        assertEquals(1, source.downloads.size)
        assertFalse(files.archives.single().discarded)
        assertEquals(0, calls.closed)
    }

    @Test
    fun saveDialogOpenAcrossRotationDeliversItsAnswerToTheNewScreen() = runSkikoComposeUiTest {
        val dialog = CompletableDeferred<Unit>()
        val source = onePlant()
        val files = object {
            val memory = MemoryDataFiles()
            val asked = CompletableDeferred<Unit>()
            val gated = object : site.xmpp.greenthumb.data.export.DataFiles by memory {
                override suspend fun save(file: site.xmpp.greenthumb.data.export.ExportedFile) =
                    memory.save(file).also {
                        asked.complete(Unit)
                        dialog.await()
                    }
            }
        }
        val calls = Calls()
        val recreation = Recreation(this)
        val transfer = DataTransfer(
            files = files.gated,
            exporter = DataExporter(source.source, appVersion = "test"),
            importer = DataImporter(FakeImportServer().sink),
        )
        recreation.exportHost({ transfer }, calls)
        click("Open")
        click("Save to file")
        waitUntil(timeoutMillis = TIMEOUT) { files.asked.isCompleted }

        recreation.recreate()

        // Диалог ещё открыт: вторую операцию с файлом начать нельзя.
        waitUntilAtLeastOneExists(hasText(fileName, substring = true), TIMEOUT)
        waitForIdle()
        onNode(hasTestTag(DataExportTags.SAVE)).assertIsNotEnabled()
        onNode(hasTestTag(DataExportTags.SHARE)).assertIsNotEnabled()
        assertTrue(onAllNodes(hasText("File saved")).fetchSemanticsNodes().isEmpty())
        dialog.complete(Unit)
        waitUntilAtLeastOneExists(hasText("File saved"), TIMEOUT)
        assertEquals(1, files.memory.saved.size)
        assertEquals(1, source.plantCalls.size)
    }

    @Test
    fun stopAfterRotationCancelsTheExportAndLeaves() = runSkikoComposeUiTest {
        val source = onePlant().apply { downloadGate = CompletableDeferred() }
        val files = MemoryDataFiles()
        val calls = Calls()
        val recreation = Recreation(this)
        val transfer = exportTransfer(source, files)
        recreation.exportHost({ transfer }, calls)
        click("Open")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)
        recreation.recreate()
        clickTag(DataExportTags.BACK)
        click("Stop")
        waitUntil(timeoutMillis = TIMEOUT) { calls.closed == 1 }
        waitUntil(timeoutMillis = TIMEOUT) { files.archives.single().discarded }
        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        assertEquals(1, files.archives.size)
        assertTrue(files.shared.isEmpty() && files.saved.isEmpty())
    }

    @Test
    fun exportCoveredByAnotherScreenStopsAndClosesOnReturn() = runSkikoComposeUiTest {
        val source = onePlant().apply { downloadGate = CompletableDeferred() }
        val files = MemoryDataFiles()
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = exportTransfer(source, files)
        recreation.exportHost({ transfer }, calls, process)
        click("Open")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)

        // Переход по пушу открывает растение поверх экрана экспорта: экран ушёл — экспорт отменён.
        runOnIdle { process.nav!!.navigate(OTHER) }
        waitUntilAtLeastOneExists(hasText("Other screen"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { files.archives.single().discarded }
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("Other screen"), TIMEOUT)

        runOnIdle { process.nav!!.popBackStack() }
        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        waitForIdle()
        assertEquals(1, calls.closed)
        assertEquals(1, source.plantCalls.size)
        assertEquals(1, files.archives.size)
    }

    @Test
    fun exportStopsWhenTheWholeGraphLeavesWithoutARecreation() = runSkikoComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val source = onePlant().apply { downloadGate = gate }
        val files = MemoryDataFiles()
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = exportTransfer(source, files)
        recreation.exportHost({ transfer }, calls, process)
        click("Open")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)

        // Сессия кончилась: граф вошедшего пользователя убран целиком, запись экспорта из стека не снята.
        runOnIdle { process.signedIn.value = false }
        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { files.archives.single().discarded }
        gate.complete(Unit)
        waitForIdle()
        assertEquals(null, files.archives.single().manifest)
        assertEquals(1, source.downloads.size)
        assertEquals(0, calls.closed)
    }

    @Test
    fun importStopsClosesItsFileAndReportsTheChangeWhenTheWholeGraphLeaves() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val file = sampleFile()
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = importTransfer(server, FakeImportFiles(file = file))
        recreation.importHost({ transfer }, calls, process)
        click("Open")
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }

        runOnIdle { process.signedIn.value = false }
        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        // Архив закрывается только после остановки импорта: новых запросов после этого быть не может.
        waitUntil(timeoutMillis = TIMEOUT) { file.closed }
        waitUntil(timeoutMillis = TIMEOUT) { calls.changed == 1 }
        server.photoGate!!.complete(Unit)
        waitForIdle()
        assertEquals(1, server.plantBodies.size)
        assertEquals(1, server.photoBodies.size)
        assertEquals(1, calls.changed)
        assertEquals(0, calls.closed)
    }

    @Test
    fun rotationOnImportPreviewProgressAndSummaryKeepsTheRunAndEveryRequestIsSentOnce() = runSkikoComposeUiTest {
        val server = FakeImportServer()
        val file = sampleFile()
        val importFiles = FakeImportFiles(file = file)
        val calls = Calls()
        val recreation = Recreation(this)
        recreation.importHost({ importTransfer(server, importFiles) }.perRecreation(recreation), calls)
        click("Open")
        val preview = "The file holds 2 plants, 4 journal entries and 2 photos."
        waitUntilAtLeastOneExists(hasText(preview, substring = true), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText(preview, substring = true), TIMEOUT)
        waitForIdle()
        assertEquals(0, calls.closed)
        assertEquals(1, importFiles.opened.size)
        assertTrue(server.plantBodies.isEmpty() && server.photoBodies.isEmpty())

        server.photoGate = CompletableDeferred()
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }

        recreation.recreate()

        waitUntilAtLeastOneExists(hasTestTag(DataImportTags.PROGRESS), TIMEOUT)
        waitForIdle()
        assertEquals(1, server.plantBodies.size)
        assertEquals(1, server.photoBodies.size)
        clickTag(DataImportTags.BACK)
        waitUntilAtLeastOneExists(hasText("Stop the import?"), TIMEOUT)
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("Stop the import?"), TIMEOUT)
        click("Keep importing")
        waitUntilDoesNotExist(hasText("Stop the import?"), TIMEOUT)
        server.photoGate!!.complete(Unit)
        waitUntilAtLeastOneExists(hasText("Import finished"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Plants: added 2, already there 0, failed 0"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { calls.changed == 1 }

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText("Import finished"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Plants: added 2, already there 0, failed 0"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Journal entries: added 4, already there 0, failed 0"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Photos: added 2, already there 0, failed 0"), TIMEOUT)
        waitForIdle()
        assertEquals(1, server.plantBodies.size)
        assertEquals(3, server.photoBodies.size)
        assertEquals(3, server.photoBodies.toSet().size)
        assertEquals(1, importFiles.opened.size)
        assertEquals(1, calls.changed)
        assertFalse(file.closed)
        clickTag(DataImportTags.DONE)
        waitUntil(timeoutMillis = TIMEOUT) { file.closed }
        assertEquals(1, calls.closed)
    }

    @Test
    fun importThatFinishesWhileTheScreenIsGoneShowsItsSummaryAndReportsTheChangeOnce() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val importFiles = FakeImportFiles(file = sampleFile())
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        recreation.importHost({ importTransfer(server, importFiles) }.perRecreation(recreation), calls, process)
        click("Open")
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }
        val holder = process.holder<DataImportHolder>(NavRoutes.DATA_IMPORT)

        recreation.recreate(whileGone = {
            server.photoGate!!.complete(Unit)
            waitFor { holder.phase is ImportPhase.Done }
        })

        waitUntilAtLeastOneExists(hasText("Import finished"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Photos: added 2, already there 0, failed 0"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { calls.changed == 1 }
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("Import finished"), TIMEOUT)
        waitForIdle()
        assertEquals(1, calls.changed)
        assertEquals(1, server.plantBodies.size)
        assertEquals(3, server.photoBodies.size)
        assertEquals(0, calls.closed)
    }

    @Test
    fun stopAfterRotationEndsTheImportWithTheHonestSummary() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val importFiles = FakeImportFiles(file = sampleFile())
        val calls = Calls()
        val recreation = Recreation(this)
        val transfer = importTransfer(server, importFiles)
        recreation.importHost({ transfer }, calls)
        click("Open")
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }
        recreation.recreate()
        clickTag(DataImportTags.BACK)
        click("Stop")
        waitUntilAtLeastOneExists(hasText("Not everything was imported"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Photos: added 0, already there 0, failed 2"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { calls.changed == 1 }
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("Not everything was imported"), TIMEOUT)
        waitForIdle()
        assertEquals(1, calls.changed)
        assertEquals(1, server.plantBodies.size)
        assertEquals(1, server.photoBodies.size)
        assertEquals(0, calls.closed)
    }

    @Test
    fun importCoveredByAnotherScreenStopsReportsTheChangeAndClosesOnReturn() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val file = sampleFile()
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = importTransfer(server, FakeImportFiles(file = file))
        recreation.importHost({ transfer }, calls, process)
        click("Open")
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }

        runOnIdle { process.nav!!.navigate(OTHER) }
        waitUntilAtLeastOneExists(hasText("Other screen"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { file.closed }
        waitUntil(timeoutMillis = TIMEOUT) { calls.changed == 1 }

        runOnIdle { process.nav!!.popBackStack() }
        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        waitForIdle()
        assertEquals(1, calls.closed)
        assertEquals(1, calls.changed)
        assertEquals(1, server.plantBodies.size)
        assertEquals(1, server.photoBodies.size)
    }

    @Test
    fun rotationWhileTheFileDialogIsOpenStillOpensTheImportOnce() = runSkikoComposeUiTest {
        val server = FakeImportServer()
        val importFiles = FakeImportFiles(file = sampleFile()).apply { pickGate = CompletableDeferred() }
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        recreation.importHost({ importTransfer(server, importFiles) }.perRecreation(recreation), calls, process)
        click("Open")
        waitUntil(timeoutMillis = TIMEOUT) { importFiles.picks.size == 1 }
        val picker = process.holder<ImportPickHolder>(NavRoutes.TABS_PROFILE)
        // Второе нажатие при открытом диалоге второго диалога не открывает.
        click("Open")
        waitForIdle()

        recreation.recreate()
        click("Open")
        waitForIdle()
        assertEquals(1, importFiles.picks.size)
        recreation.recreate(whileGone = {
            importFiles.pickGate!!.complete(Unit)
            waitFor { picker.picked != null }
        })

        waitUntilAtLeastOneExists(hasText("The file holds 2 plants, 4 journal entries and 2 photos.", substring = true), TIMEOUT)
        waitForIdle()
        assertEquals(1, importFiles.picks.size)
        assertEquals(1, importFiles.opened.size)
        // Закрытый экран импорта второй раз сам не открывается.
        clickTag(DataImportTags.CANCEL)
        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        recreation.recreate()
        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        waitForIdle()
        assertEquals(1, importFiles.opened.size)
        assertTrue(server.plantBodies.isEmpty())
    }

    @Test
    fun closedFileDialogOpensNothingAndTheNextTapAsksAgain() = runSkikoComposeUiTest {
        val importFiles = FakeImportFiles(file = sampleFile()).apply { pickResult = null }
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = importTransfer(FakeImportServer(), importFiles)
        recreation.importHost({ transfer }, calls, process)
        click("Open")
        waitUntil(timeoutMillis = TIMEOUT) { importFiles.picks.size == 1 }
        // Первый диалог закрыт: его ответ дошёл до хранителя.
        val picker = process.holder<ImportPickHolder>(NavRoutes.TABS_PROFILE)
        waitFor { !picker.open }
        waitForIdle()
        assertTrue(importFiles.opened.isEmpty())
        importFiles.pickResult = document
        click("Open")
        waitUntil(timeoutMillis = TIMEOUT) { importFiles.picks.size == 2 }
        waitUntilAtLeastOneExists(hasTestTag(DataImportTags.PREVIEW), TIMEOUT)
    }

    @Test
    fun processDeathAbandonsTheImportAndTheRestoredScreenCloses() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val file = sampleFile()
        val importFiles = FakeImportFiles(file = file)
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        recreation.importHost({ importTransfer(server, importFiles) }.perRecreation(recreation), calls, process, process::mortalOwner)
        click("Open")
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }

        // Стек навигации восстановлен из сохранённого состояния, а хранилище ViewModel и DataTransfer новые.
        recreation.recreate(whileGone = { process.die() })

        waitUntilAtLeastOneExists(hasText("Open"), TIMEOUT)
        waitForIdle()
        assertEquals(1, calls.closed)
        assertEquals(1, importFiles.opened.size)
        assertEquals(1, server.plantBodies.size)
        assertEquals(1, server.photoBodies.size)
        assertTrue(onAllNodes(hasTestTag(DataImportTags.SCREEN)).fetchSemanticsNodes().isEmpty())
    }

    /** Новый объект на каждую пересозданную композицию, один и тот же внутри неё. */
    private fun <T> (() -> T).perRecreation(recreation: Recreation): () -> T {
        var made = -1
        var value: T? = null
        return {
            if (made != recreation.recreations) {
                made = recreation.recreations
                value = this()
            }
            @Suppress("UNCHECKED_CAST")
            value as T
        }
    }

    @Test
    fun fileDialogLeftOpenWhenTheGraphLeavesDeliversNothingLater() = runSkikoComposeUiTest {
        val importFiles = FakeImportFiles(file = sampleFile()).apply { pickGate = CompletableDeferred() }
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = importTransfer(FakeImportServer(), importFiles)
        recreation.importHost({ transfer }, calls, process)
        click("Open")
        waitUntil(timeoutMillis = TIMEOUT) { importFiles.picks.size == 1 }
        val picker = process.holder<ImportPickHolder>(NavRoutes.TABS_PROFILE)

        runOnIdle { process.signedIn.value = false }
        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitFor { !picker.open }
        importFiles.pickGate!!.complete(Unit)
        waitForIdle()
        assertEquals(null, picker.picked)
        assertTrue(importFiles.opened.isEmpty())
    }

    @Test
    fun exportKeptForARotationStopsWhenTheNewActivityShowsNoGraph() = runSkikoComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val source = onePlant().apply { downloadGate = gate }
        val files = MemoryDataFiles()
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = exportTransfer(source, files)
        recreation.exportHost({ transfer }, calls, process)
        click("Open")
        waitUntilAtLeastOneExists(hasText("Downloading photos: 0 of 1"), TIMEOUT)

        // Сессия кончилась, пока Activity пересоздавалась: новая Activity граф не показывает.
        recreation.recreate(whileGone = { process.signedIn.value = false })

        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { files.archives.single().discarded }
        gate.complete(Unit)
        waitForIdle()
        assertEquals(null, files.archives.single().manifest)
        assertEquals(1, source.downloads.size)
        assertEquals(0, calls.closed)
    }

    @Test
    fun importKeptForARotationStopsAndClosesItsFileWhenTheNewActivityShowsNoGraph() = runSkikoComposeUiTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val file = sampleFile()
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = importTransfer(server, FakeImportFiles(file = file))
        recreation.importHost({ transfer }, calls, process)
        click("Open")
        clickTag(DataImportTags.CONFIRM)
        waitUntil(timeoutMillis = TIMEOUT) { server.photoStarted.isCompleted }

        recreation.recreate(whileGone = { process.signedIn.value = false })

        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { file.closed }
        waitUntil(timeoutMillis = TIMEOUT) { calls.changed == 1 }
        server.photoGate!!.complete(Unit)
        waitForIdle()
        assertEquals(1, server.plantBodies.size)
        assertEquals(1, server.photoBodies.size)
        assertEquals(1, calls.changed)
        assertEquals(0, calls.closed)
    }

    @Test
    fun fileDialogKeptForARotationIsDroppedWhenTheNewActivityShowsNoGraph() = runSkikoComposeUiTest {
        val importFiles = FakeImportFiles(file = sampleFile()).apply { pickGate = CompletableDeferred() }
        val calls = Calls()
        val process = Process()
        val recreation = Recreation(this)
        val transfer = importTransfer(FakeImportServer(), importFiles)
        recreation.importHost({ transfer }, calls, process)
        click("Open")
        waitUntil(timeoutMillis = TIMEOUT) { importFiles.picks.size == 1 }
        val picker = process.holder<ImportPickHolder>(NavRoutes.TABS_PROFILE)

        recreation.recreate(whileGone = { process.signedIn.value = false })

        waitUntilAtLeastOneExists(hasText("Signed out"), TIMEOUT)
        waitFor { !picker.open }
        importFiles.pickGate!!.complete(Unit)
        waitForIdle()
        assertEquals(null, picker.picked)
        assertTrue(importFiles.opened.isEmpty())
    }
    private object NeverCreates : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
            error("no holder of ${modelClass.simpleName} in this entry")
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition not met in $TIMEOUT ms" }
            Thread.sleep(10)
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val OTHER = "other"
    }
}
