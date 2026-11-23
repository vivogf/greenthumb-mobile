package site.xmpp.greenthumb.ui.screens.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.platform.LocalHostRecreating
import site.xmpp.greenthumb.data.export.DataExporter
import site.xmpp.greenthumb.data.export.DataFiles
import site.xmpp.greenthumb.data.export.ExportProgress
import site.xmpp.greenthumb.data.export.ExportedFile
import site.xmpp.greenthumb.data.export.SaveOutcome

internal sealed interface ExportPhase {
    data class Running(val step: ExportProgress) : ExportPhase
    data class Ready(val file: ExportedFile) : ExportPhase
    data object Offline : ExportPhase
    data object Failed : ExportPhase
}

internal enum class SaveNote { None, Saved, Failed, ShareFailed }

/**
 * The run of one export screen. It is kept in the ViewModel store of the navigation entry, so an Activity
 * recreation (tablet rotation) composes a new screen over the same run: no request is sent twice, and
 * the archive and the answer of an open «Сохранить в файл» dialog reach the new screen. The run ends
 * with [end]: the entry left the back stack, or its screen left the composition for any reason other
 * than a recreation. A new process has no holder, so it has no run.
 */
internal class DataExportHolder : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var run: Job? = null

    /** Whether this entry took the permission to export; null until the entry is shown for the first time. */
    var started: Boolean? = null

    var phase: ExportPhase by mutableStateOf(ExportPhase.Running(ExportProgress.Plants))
        private set
    var askAbort: Boolean by mutableStateOf(false)
    var busy: Boolean by mutableStateOf(false)
        private set
    var saveNote: SaveNote by mutableStateOf(SaveNote.None)
        private set
    var ended: Boolean by mutableStateOf(false)
        private set

    /** Starts the first run of this holder; a recreated screen calls it again and nothing happens. */
    fun startOnce(exporter: DataExporter, files: DataFiles, fileName: String) {
        if (run == null) start(exporter, files, fileName)
    }

    fun start(exporter: DataExporter, files: DataFiles, fileName: String) {
        if (ended || run?.isActive == true) return
        phase = ExportPhase.Running(ExportProgress.Plants)
        saveNote = SaveNote.None
        run = scope.launch {
            var made: ExportedFile? = null
            phase = try {
                val file = withContext(Dispatchers.Default) {
                    exporter.export(files.newArchive(fileName)) { step -> phase = ExportPhase.Running(step) }
                        .also { made = it }
                }
                ExportPhase.Ready(file)
            } catch (cancellation: CancellationException) {
                // Отмена пришла, когда архив уже дописан: файл никому не предложен — удаляем.
                made?.let(files::delete)
                // Отмена пользователем или конец запуска — тишина. Отменённый сменой аккаунта запрос при живом
                // запуске — это сбой, а не отмена: иначе экран навсегда остался бы в прогрессе.
                if (!currentCoroutineContext().isActive) throw cancellation
                ExportPhase.Failed
            } catch (error: ApiError.Network) {
                ExportPhase.Offline
            } catch (error: Throwable) {
                // ApiError — Throwable, не Exception.
                ExportPhase.Failed
            } finally {
                // Вопрос «Прервать?» относится только к этому запуску: после его конца он не должен всплыть снова.
                askAbort = false
            }
        }
    }

    fun stop() {
        askAbort = false
        run?.cancel()
    }

    fun share(files: DataFiles, file: ExportedFile) {
        if (busy) return
        busy = true
        saveNote = SaveNote.None
        scope.launch {
            try {
                files.share(file)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                saveNote = SaveNote.ShareFailed
            } finally {
                busy = false
            }
        }
    }

    fun save(files: DataFiles, file: ExportedFile) {
        if (busy) return
        busy = true
        saveNote = SaveNote.None
        scope.launch {
            try {
                saveNote = when (files.save(file)) {
                    SaveOutcome.Saved -> SaveNote.Saved
                    SaveOutcome.Failed -> SaveNote.Failed
                    SaveOutcome.Cancelled -> SaveNote.None
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                saveNote = SaveNote.Failed
            } finally {
                busy = false
            }
        }
    }

    /** Cancels the run for good; a screen composed over an ended holder closes itself. */
    fun end() {
        ended = true
        askAbort = false
        scope.cancel()
    }

    override fun onCleared() {
        end()
    }
}

private val exportHolderFactory = viewModelFactory { initializer { DataExportHolder() } }

/**
 * The export holder of the entry [owner]; without an owner it lives as long as the composition.
 * The run goes on only when the screen leaves the composition for a host recreation
 * ([LocalHostRecreating]) with its entry still on top ([stillOnTop]). In every other case it ends, as it
 * did before the holder: another screen covers it, or the whole signed-in graph is removed (sign-out,
 * lost session) while the entry stays in the back stack of a navigation controller nobody shows.
 */
@Composable
internal fun rememberDataExportHolder(owner: ViewModelStoreOwner?, stillOnTop: () -> Boolean): DataExportHolder {
    val holder = remember(owner) {
        if (owner == null) DataExportHolder() else ViewModelProvider.create(owner.viewModelStore, exportHolderFactory)[DataExportHolder::class]
    }
    val onTop by rememberUpdatedState(stillOnTop)
    val recreating = LocalHostRecreating.current
    DisposableEffect(holder) {
        onDispose { if (owner == null || !onTop() || !recreating()) holder.end() }
    }
    return holder
}
