package site.xmpp.greenthumb.ui.screens.data

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModelStoreOwner
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.platform.AppLocalizedContent
import site.xmpp.greenthumb.core.platform.SystemBackHandler
import site.xmpp.greenthumb.data.export.DataExporter
import site.xmpp.greenthumb.data.export.DataFiles
import site.xmpp.greenthumb.data.export.DataTransfer
import site.xmpp.greenthumb.data.export.ExportProgress
import site.xmpp.greenthumb.ui.components.GtAlertButton
import site.xmpp.greenthumb.ui.components.GtAlertButtonStyle
import site.xmpp.greenthumb.ui.components.GtAlertDialog
import site.xmpp.greenthumb.ui.components.GtChevronDirection
import site.xmpp.greenthumb.ui.components.GtChevronMark
import site.xmpp.greenthumb.ui.components.GtCloudOffMark
import site.xmpp.greenthumb.ui.components.PrimaryButton
import site.xmpp.greenthumb.ui.components.SecondaryButton
import site.xmpp.greenthumb.ui.components.gtReadableWidth
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.a11y_back
import site.xmpp.greenthumb.ui.res.data_exportAbortContinue
import site.xmpp.greenthumb.ui.res.data_exportAbortMessage
import site.xmpp.greenthumb.ui.res.data_exportAbortStop
import site.xmpp.greenthumb.ui.res.data_exportAbortTitle
import site.xmpp.greenthumb.ui.res.data_exportCancel
import site.xmpp.greenthumb.ui.res.data_exportFailed
import site.xmpp.greenthumb.ui.res.data_exportOffline
import site.xmpp.greenthumb.ui.res.data_exportReady
import site.xmpp.greenthumb.ui.res.data_exportRetry
import site.xmpp.greenthumb.ui.res.data_exportSave
import site.xmpp.greenthumb.ui.res.data_exportSaveFailed
import site.xmpp.greenthumb.ui.res.data_exportSaved
import site.xmpp.greenthumb.ui.res.data_exportShare
import site.xmpp.greenthumb.ui.res.data_exportShareFailed
import site.xmpp.greenthumb.ui.res.data_exportStepJournal
import site.xmpp.greenthumb.ui.res.data_exportStepPhotos
import site.xmpp.greenthumb.ui.res.data_exportStepPlants
import site.xmpp.greenthumb.ui.res.data_exportStepWriting
import site.xmpp.greenthumb.ui.res.data_exportTitle
import site.xmpp.greenthumb.ui.theme.Spacing

/** Тестовые теги экрана экспорта. */
public object DataExportTags {
    public const val SCREEN: String = "data_export_screen"
    public const val BACK: String = "data_export_back"
    public const val PROGRESS: String = "data_export_progress"
    public const val CANCEL: String = "data_export_cancel"
    public const val READY: String = "data_export_ready"
    public const val SHARE: String = "data_export_share"
    public const val SAVE: String = "data_export_save"
    public const val SAVED: String = "data_export_saved"
    public const val ERROR: String = "data_export_error"
    public const val RETRY: String = "data_export_retry"
}

/**
 * Маршрут экспорта в графе навигации: разрешение на запуск из [transfer] забирает запись стека [owner]
 * один раз, поэтому пересозданный после поворота экран продолжает тот же запуск, а после перезапуска
 * процесса разрешения нет и восстановленная из стека запись закрывается назад в Профиль без нового экспорта.
 */
@Composable
public fun DataExportRoute(
    transfer: DataTransfer?,
    onClose: () -> Unit,
    fileName: () -> String,
    /** Запись стека навигации, которой принадлежит запуск; null — запуск живёт, пока живёт экран. */
    owner: ViewModelStoreOwner? = null,
    /** Запись всё ещё верхняя в стеке; экран, закрытый другим экраном, свой запуск останавливает. */
    stillOnTop: () -> Boolean = { true },
) {
    val holder = rememberDataExportHolder(owner, stillOnTop)
    val started = remember(holder) { holder.started ?: (transfer?.takeExport() == true).also { holder.started = it } }
    AppLocalizedContent {
        if (transfer != null) {
            ExportScreen(
                holder = holder,
                exporter = transfer.exporter,
                files = transfer.files,
                onClose = onClose,
                fileName = fileName,
                started = started,
            )
        }
    }
}

/**
 * Экран экспорта (architecture §5): запуск при открытии из предупреждения, шаг и счётчик, отмена, вопрос
 * при Back во время работы, честные ошибки с повтором, затем «Поделиться» и «Сохранить в файл». Экспорт
 * живёт, пока экран открыт: уход с экрана отменяет его, недописанный архив удаляется. Без живого запуска
 * в текущем процессе (экран восстановлен из стека после смерти процесса) экран сразу закрывается.
 */
@Composable
public fun DataExportScreen(
    exporter: DataExporter,
    files: DataFiles,
    onClose: () -> Unit,
    fileName: () -> String,
    /** Разрешён ли запуск в этом процессе; после перезапуска процесса его нет — экран закрывается. */
    started: Boolean = true,
) {
    ExportScreen(rememberDataExportHolder(owner = null, stillOnTop = { true }), exporter, files, onClose, fileName, started)
}

@Composable
private fun ExportScreen(
    holder: DataExportHolder,
    exporter: DataExporter,
    files: DataFiles,
    onClose: () -> Unit,
    fileName: () -> String,
    started: Boolean,
) {
    if (!started || holder.ended) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(holder) { holder.startOnce(exporter, files, fileName()) }

    val phase = holder.phase
    val busy = holder.busy
    val saveNote = holder.saveNote
    val running = phase is ExportPhase.Running
    val stop = {
        holder.stop()
        onClose()
    }
    val back = { if (running) holder.askAbort = true else onClose() }
    SystemBackHandler(enabled = true) { back() }

    val backLabel = stringResource(Res.string.a11y_back)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .gtReadableWidth()
            .padding(Spacing.xl)
            .testTag(DataExportTags.SCREEN),
    ) {
        Box(
            modifier = Modifier
                .size(Spacing.xxl)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                ) { back() }
                .semantics { contentDescription = backLabel }
                .testTag(DataExportTags.BACK),
            contentAlignment = Alignment.Center,
        ) {
            GtChevronMark(tint = scheme.onSurface, modifier = Modifier.size(Spacing.lg), direction = GtChevronDirection.Left)
        }
        Spacer(modifier = Modifier.height(Spacing.lg))
        Text(
            text = stringResource(Res.string.data_exportTitle),
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onSurface,
        )
        Spacer(modifier = Modifier.height(Spacing.xl))

        when (val current = phase) {
            is ExportPhase.Running -> {
                Row(
                    modifier = Modifier.fillMaxWidth().testTag(DataExportTags.PROGRESS),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(color = scheme.secondary, modifier = Modifier.size(Spacing.xl))
                    Text(
                        text = stepText(current.step),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.height(Spacing.xl))
                SecondaryButton(
                    text = stringResource(Res.string.data_exportCancel),
                    onClick = stop,
                    modifier = Modifier.fillMaxWidth().testTag(DataExportTags.CANCEL),
                )
            }
            is ExportPhase.Ready -> {
                Text(
                    text = stringResource(Res.string.data_exportReady, current.file.fileName),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.testTag(DataExportTags.READY),
                )
                Spacer(modifier = Modifier.height(Spacing.xl))
                PrimaryButton(
                    text = stringResource(Res.string.data_exportShare),
                    enabled = !busy,
                    onClick = { holder.share(files, current.file) },
                    modifier = Modifier.fillMaxWidth().testTag(DataExportTags.SHARE),
                )
                Spacer(modifier = Modifier.height(Spacing.sm))
                SecondaryButton(
                    text = stringResource(Res.string.data_exportSave),
                    enabled = !busy,
                    onClick = { holder.save(files, current.file) },
                    modifier = Modifier.fillMaxWidth().testTag(DataExportTags.SAVE),
                )
                when (saveNote) {
                    SaveNote.None -> Unit
                    SaveNote.Saved, SaveNote.Failed, SaveNote.ShareFailed -> {
                        Spacer(modifier = Modifier.height(Spacing.lg))
                        Text(
                            text = stringResource(
                                when (saveNote) {
                                    SaveNote.Saved -> Res.string.data_exportSaved
                                    SaveNote.ShareFailed -> Res.string.data_exportShareFailed
                                    else -> Res.string.data_exportSaveFailed
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (saveNote == SaveNote.Saved) scheme.secondary else scheme.error,
                            modifier = Modifier.testTag(DataExportTags.SAVED),
                        )
                    }
                }
            }
            ExportPhase.Offline, ExportPhase.Failed -> {
                Row(
                    modifier = Modifier.fillMaxWidth().testTag(DataExportTags.ERROR),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (current == ExportPhase.Offline) {
                        GtCloudOffMark(tint = scheme.onSurfaceVariant, modifier = Modifier.size(Spacing.lg))
                    }
                    Text(
                        text = stringResource(
                            if (current == ExportPhase.Offline) Res.string.data_exportOffline else Res.string.data_exportFailed,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.height(Spacing.xl))
                PrimaryButton(
                    text = stringResource(Res.string.data_exportRetry),
                    onClick = { holder.start(exporter, files, fileName()) },
                    modifier = Modifier.fillMaxWidth().testTag(DataExportTags.RETRY),
                )
            }
        }
    }

    if (holder.askAbort && running) {
        GtAlertDialog(
            title = stringResource(Res.string.data_exportAbortTitle),
            message = stringResource(Res.string.data_exportAbortMessage),
            buttons = listOf(
                GtAlertButton(text = stringResource(Res.string.data_exportAbortContinue), style = GtAlertButtonStyle.Cancel),
                GtAlertButton(
                    text = stringResource(Res.string.data_exportAbortStop),
                    style = GtAlertButtonStyle.Destructive,
                    onClick = stop,
                ),
            ),
            onDismissRequest = { holder.askAbort = false },
        )
    }
}

@Composable
private fun stepText(step: ExportProgress): String = when (step) {
    ExportProgress.Plants -> stringResource(Res.string.data_exportStepPlants)
    is ExportProgress.Journal -> stringResource(Res.string.data_exportStepJournal, step.done, step.total)
    is ExportProgress.Photos -> stringResource(Res.string.data_exportStepPhotos, step.done, step.total)
    ExportProgress.Writing -> stringResource(Res.string.data_exportStepWriting)
}
