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
 * Проверка файла, запуск и итог одного экрана импорта. Они хранятся в ViewModel-store
 * записи навигации, поэтому пересоздание Activity (поворот планшета) собирает новый
 * экран поверх того же состояния: файл открывается один раз и каждый запрос импорта
 * уходит один раз. Запуск кончается в [end]: запись ушла из back stack или её экран
 * покинул композицию по любой причине, кроме пересоздания. В новом процессе нет ни
 * держателя, ни документа.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class DataImportHolder : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var check: Job? = null
    private var run: Job? = null

    @Volatile
    private var opened: ImportFile? = null

    /**
     * Колбэк «растения изменились» последнего экрана; нужен только когда запуск кончается
     * без экрана, которому можно об этом сказать. Тогда он может быть вызван на потоке
     * [Dispatchers.Default] (завершение отменённого scope). Это безопасно для единственного
     * колбэка приложения: он лишь запускает корутину в scope графа.
     */
    @Volatile
    var onDataChanged: (() -> Unit)? = null

    /** Записывала ли эта запись уже запрос на свой документ; пересозданный экран не должен спрашивать снова. */
    var documentTaken: Boolean = false
    var document: ImportDocument? = null

    var phase: ImportPhase by mutableStateOf(ImportPhase.Checking)
        private set
    var askAbort: Boolean by mutableStateOf(false)

    /** Запуск записал на сервер, а растения после этого ещё никто не перечитал; забирается ровно один раз. */
    private val change = AtomicBoolean(false)

    /** Говорит экрану вызвать [takeChange]. */
    var unreportedChange: Boolean by mutableStateOf(false)
        private set
    var ended: Boolean by mutableStateOf(false)
        private set

    /** Открывает и проверяет файл один раз; пересозданный экран зовёт это снова, и ничего не происходит. */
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
            // До итога: экран, который показывает итог, заодно перечитывает растения.
            reportChange()
            phase = ImportPhase.Done(ledger.summary(end))
        }
    }

    private fun reportChange() {
        change.store(true)
        unreportedChange = true
    }

    /** True один раз на завершённый запуск: вызывающий перечитывает растения. */
    fun takeChange(): Boolean = change.compareAndSet(expectedValue = true, newValue = false).also { unreportedChange = false }

    fun stop() {
        askAbort = false
        run?.cancel()
    }

    /** Окончательно отменяет проверку и запуск; экран поверх завершённого держателя закрывается сам. */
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

/** Держатель импорта записи [owner]; правила те же, что у [rememberDataExportHolder]. */
@Composable
internal fun rememberDataImportHolder(owner: ViewModelStoreOwner?, stillOnTop: () -> Boolean): DataImportHolder {
    val holder = remember(owner) {
        if (owner == null) DataImportHolder() else ViewModelProvider.create(owner.viewModelStore, importHolderFactory)[DataImportHolder::class]
    }
    KeepAcrossRecreation(holder, ownedByEntry = owner != null, stillOnTop = stillOnTop, end = holder::end)
    return holder
}

/** Системный файловый диалог «Импорт данных»: его ответ должен дойти до экрана, собранного после поворота. */
internal class ImportPickHolder : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var picking: Job? = null

    /** Выбранный документ, пока экран его не забрал. */
    var picked: ImportDocument? by mutableStateOf(null)

    /** Диалог открыт и ещё не ответил. */
    val open: Boolean get() = picking?.isActive == true

    /** Открывает диалог; нажатие, пока он открыт, не открывает второй. Закрытый диалог оставляет [picked] null. */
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

    /** Забывает открытый диалог и ответ, который никто не забрал; следующее нажатие открывает новый диалог. */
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
 * Действие, которое открывает системный файловый диалог импорта. Диалог принадлежит
 * записи [owner] (экрану со строкой «Импорт данных»), поэтому поворот при открытом
 * диалоге не теряет выбор: [onPicked] срабатывает один раз на экране, собранном к
 * приходу документа. Экран, покинувший композицию по любой другой причине, сбрасывает
 * открытый диалог.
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
