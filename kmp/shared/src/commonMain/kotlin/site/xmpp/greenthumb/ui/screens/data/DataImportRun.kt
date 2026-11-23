package site.xmpp.greenthumb.ui.screens.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.xmpp.greenthumb.core.platform.KeepAcrossRecreation
import site.xmpp.greenthumb.core.platform.LocalHostRecreating
import site.xmpp.greenthumb.core.platform.LocalRecreationKeep
import site.xmpp.greenthumb.data.export.DataImporter
import site.xmpp.greenthumb.data.export.ImportDocument
import site.xmpp.greenthumb.data.export.ImportEnd
import site.xmpp.greenthumb.data.export.ImportFile
import site.xmpp.greenthumb.data.export.ImportFileException
import site.xmpp.greenthumb.data.export.ImportFileProblem
import site.xmpp.greenthumb.data.export.ImportFiles
import site.xmpp.greenthumb.data.export.ImportLedger
import site.xmpp.greenthumb.data.export.ImportManifest
import site.xmpp.greenthumb.data.export.ImportPlan
import site.xmpp.greenthumb.data.export.ImportProgress
import site.xmpp.greenthumb.data.export.ImportSummary

internal sealed interface ImportPhase {
    data object Checking : ImportPhase
    data class Problem(val problem: ImportFileProblem) : ImportPhase
    data class Preview(val plan: ImportPlan) : ImportPhase
    data class Running(val step: ImportProgress?) : ImportPhase
    data class Done(val summary: ImportSummary) : ImportPhase
}

/**
 * The file check, the run and the summary of one import screen. It is kept in the ViewModel store of the
 * navigation entry, so an Activity recreation (tablet rotation) composes a new screen over the same
 * state: the file is opened once and every import request is sent once. The run ends with [end]: the
 * entry left the back stack, or its screen left the composition for any reason other than a recreation.
 * A new process has no holder and no document.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class DataImportHolder : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var check: Job? = null
    private var run: Job? = null

    @Volatile
    private var opened: ImportFile? = null

    /**
     * The last screen's "plants changed" callback; used only when the run ends with no screen to tell.
     * It may then be called on a [Dispatchers.Default] thread (the completion of the cancelled scope).
     * That is safe for the one callback the app passes: it only launches a coroutine in the graph scope.
     */
    @Volatile
    var onDataChanged: (() -> Unit)? = null

    /** Whether this entry already asked for its document; a recreated screen must not ask again. */
    var documentTaken: Boolean = false
    var document: ImportDocument? = null

    var phase: ImportPhase by mutableStateOf(ImportPhase.Checking)
        private set
    var askAbort: Boolean by mutableStateOf(false)

    /** The run wrote to the server and nobody has reloaded the plants for it yet; taken exactly once. */
    private val change = AtomicBoolean(false)

    /** Tells the screen to call [takeChange]. */
    var unreportedChange: Boolean by mutableStateOf(false)
        private set
    var ended: Boolean by mutableStateOf(false)
        private set

    /** Opens and checks the file once; a recreated screen calls it again and nothing happens. */
    fun checkOnce(files: ImportFiles, document: ImportDocument) {
        if (check != null || ended) return
        check = scope.launch {
            var file: ImportFile? = null
            phase = try {
                withContext(Dispatchers.Default) {
                    val openedFile = files.open(document)
                    file = openedFile
                    ImportPhase.Preview(ImportManifest.read(openedFile))
                }.also { opened = file }
            } catch (cancellation: CancellationException) {
                // Запуск кончился, пока файл проверялся: копию архива больше никто не закроет.
                file?.close()
                throw cancellation
            } catch (problem: ImportFileException) {
                file?.close()
                ImportPhase.Problem(problem.problem)
            } catch (failure: Throwable) {
                file?.close()
                ImportPhase.Problem(ImportFileProblem.Unreadable)
            }
        }
    }

    fun start(importer: DataImporter, plan: ImportPlan) {
        val file = opened ?: return
        // Второе нажатие «Импортировать» второго запуска не начинает.
        if (run != null || ended) return
        val ledger = ImportLedger(plan)
        phase = ImportPhase.Running(null)
        run = scope.launch {
            val end = try {
                withContext(Dispatchers.Default) {
                    importer.run(plan, file, ledger) { step -> phase = ImportPhase.Running(step) }
                }
            } catch (cancellation: CancellationException) {
                // Остановка пользователем или конец запуска: итог честно говорит, что импорт не доделан.
                if (!currentCoroutineContext().isActive) {
                    phase = ImportPhase.Done(ledger.summary(ImportEnd.Stopped))
                    askAbort = false
                    reportChange()
                    throw cancellation
                }
                // Отмена запроса не нами (смена аккаунта) при живом запуске — сбой.
                ImportEnd.Failed
            } catch (failure: Throwable) {
                ImportEnd.Failed
            }
            askAbort = false
            // Before the summary: the screen that shows the summary also reloads the plants.
            reportChange()
            phase = ImportPhase.Done(ledger.summary(end))
        }
    }

    private fun reportChange() {
        change.store(true)
        unreportedChange = true
    }

    /** True once per finished run: the caller reloads the plants. */
    fun takeChange(): Boolean = change.compareAndSet(expectedValue = true, newValue = false).also { unreportedChange = false }

    fun stop() {
        askAbort = false
        run?.cancel()
    }

    /** Cancels the check and the run for good; a screen composed over an ended holder closes itself. */
    fun end() {
        if (ended) return
        ended = true
        askAbort = false
        scope.cancel()
        // Только после остановки импорта: его последний отчёт об изменении уже записан, и архив не
        // закроется посреди чтения фото.
        scope.coroutineContext.job.invokeOnCompletion {
            if (takeChange()) onDataChanged?.invoke()
            opened?.close()
            onDataChanged = null
        }
    }

    override fun onCleared() {
        end()
    }
}

private val importHolderFactory = viewModelFactory { initializer { DataImportHolder() } }

/** The import holder of the entry [owner]; the rules are those of [rememberDataExportHolder]. */
@Composable
internal fun rememberDataImportHolder(owner: ViewModelStoreOwner?, stillOnTop: () -> Boolean): DataImportHolder {
    val holder = remember(owner) {
        if (owner == null) DataImportHolder() else ViewModelProvider.create(owner.viewModelStore, importHolderFactory)[DataImportHolder::class]
    }
    KeepAcrossRecreation(holder, ownedByEntry = owner != null, stillOnTop = stillOnTop, end = holder::end)
    return holder
}

/** The system file dialog of «Импорт данных»: its answer must reach the screen composed after a rotation. */
internal class ImportPickHolder : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var picking: Job? = null

    /** The chosen document until the screen takes it. */
    var picked: ImportDocument? by mutableStateOf(null)

    /** The dialog is open and has not answered yet. */
    val open: Boolean get() = picking?.isActive == true

    /** Opens the dialog; a tap while it is open opens no second one. A closed dialog leaves [picked] null. */
    fun pick(files: ImportFiles) {
        if (open) return
        picking = scope.launch {
            picked = try {
                files.pick()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                null
            }
        }
    }

    /** Forgets the open dialog and an answer nobody took; the next tap opens a new dialog. */
    fun drop() {
        picking?.cancel()
        picked = null
    }

    fun end() {
        scope.cancel()
    }

    override fun onCleared() {
        end()
    }
}

private val pickHolderFactory = viewModelFactory { initializer { ImportPickHolder() } }

/**
 * The action that opens the system file dialog for an import. The dialog belongs to the entry [owner]
 * (the screen with the «Импорт данных» row), so a rotation while it is open does not lose the choice:
 * [onPicked] runs once on the screen that is composed when the document arrives. A screen that leaves
 * the composition for any other reason drops the open dialog.
 */
@Composable
public fun rememberImportPicker(
    owner: ViewModelStoreOwner?,
    files: ImportFiles,
    onPicked: (ImportDocument) -> Unit,
): () -> Unit {
    val holder = remember(owner) {
        if (owner == null) ImportPickHolder() else ViewModelProvider.create(owner.viewModelStore, pickHolderFactory)[ImportPickHolder::class]
    }
    val recreating = LocalHostRecreating.current
    val keep = LocalRecreationKeep.current
    DisposableEffect(holder) {
        keep?.claim(holder)
        onDispose {
            when {
                owner == null -> holder.end()
                recreating() -> keep?.keep(holder, holder::drop)
                else -> holder.drop()
            }
        }
    }
    val deliver by rememberUpdatedState(onPicked)
    val document = holder.picked
    if (document != null) {
        LaunchedEffect(document) {
            holder.picked = null
            deliver(document)
        }
    }
    return remember(holder, files) { { holder.pick(files) } }
}
