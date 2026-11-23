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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.platform.SystemBackHandler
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
import site.xmpp.greenthumb.ui.res.common_cancel
import site.xmpp.greenthumb.ui.res.data_importAbortContinue
import site.xmpp.greenthumb.ui.res.data_importAbortMessage
import site.xmpp.greenthumb.ui.res.data_importAbortStop
import site.xmpp.greenthumb.ui.res.data_importAbortTitle
import site.xmpp.greenthumb.ui.res.data_importChecking
import site.xmpp.greenthumb.ui.res.data_importClose
import site.xmpp.greenthumb.ui.res.data_importConfirm
import site.xmpp.greenthumb.ui.res.data_importDone
import site.xmpp.greenthumb.ui.res.data_importDoneTitle
import site.xmpp.greenthumb.ui.res.data_importEntries
import site.xmpp.greenthumb.ui.res.data_importErrorDamaged
import site.xmpp.greenthumb.ui.res.data_importErrorMissingPhoto
import site.xmpp.greenthumb.ui.res.data_importErrorNewer
import site.xmpp.greenthumb.ui.res.data_importErrorNoManifest
import site.xmpp.greenthumb.ui.res.data_importErrorNotExport
import site.xmpp.greenthumb.ui.res.data_importErrorNotZip
import site.xmpp.greenthumb.ui.res.data_importErrorUnreadable
import site.xmpp.greenthumb.ui.res.data_importFailedNote
import site.xmpp.greenthumb.ui.res.data_importOfflineNote
import site.xmpp.greenthumb.ui.res.data_importPartialTitle
import site.xmpp.greenthumb.ui.res.data_importPhotos
import site.xmpp.greenthumb.ui.res.data_importPlants
import site.xmpp.greenthumb.ui.res.data_importPreview
import site.xmpp.greenthumb.ui.res.data_importPreviewNote
import site.xmpp.greenthumb.ui.res.data_importStepEntries
import site.xmpp.greenthumb.ui.res.data_importStepPhotos
import site.xmpp.greenthumb.ui.res.data_importStop
import site.xmpp.greenthumb.ui.res.data_importStoppedNote
import site.xmpp.greenthumb.ui.res.data_importSummaryEntries
import site.xmpp.greenthumb.ui.res.data_importSummaryPhotos
import site.xmpp.greenthumb.ui.res.data_importSummaryPlants
import site.xmpp.greenthumb.ui.res.data_importTitle
import site.xmpp.greenthumb.ui.theme.Spacing

/** Тестовые теги экрана импорта. */
public object DataImportTags {
    public const val SCREEN: String = "data_import_screen"
    public const val BACK: String = "data_import_back"
    public const val CHECKING: String = "data_import_checking"
    public const val PROBLEM: String = "data_import_problem"
    public const val PREVIEW: String = "data_import_preview"
    public const val CONFIRM: String = "data_import_confirm"
    public const val CANCEL: String = "data_import_cancel"
    public const val PROGRESS: String = "data_import_progress"
    public const val STOP: String = "data_import_stop"
    public const val SUMMARY: String = "data_import_summary"
    public const val DONE: String = "data_import_done"
}

private sealed interface ImportPhase {
    data object Checking : ImportPhase
    data class Problem(val problem: ImportFileProblem) : ImportPhase
    data class Preview(val plan: ImportPlan) : ImportPhase
    data class Running(val step: ImportProgress?) : ImportPhase
    data class Done(val summary: ImportSummary) : ImportPhase
}

/**
 * Экран импорта (architecture §5, §9 Q6): проверка файла до любого запроса, предпросмотр со счётчиками,
 * подтверждение, прогресс с остановкой и вопросом на Back, итог «добавлено / уже было / не удалось».
 * Импорт живёт, пока живёт экран; уход с экрана останавливает его, а повтор того же файла доделывает
 * остальное без дублей. Без документа (процесс перезапущен) экран сразу закрывается.
 */
@Composable
public fun DataImportScreen(
    document: ImportDocument?,
    files: ImportFiles,
    importer: DataImporter,
    onClose: () -> Unit,
    /** Импорт что-то записал на сервер: приложение перечитывает растения. */
    onDataChanged: () -> Unit,
) {
    if (document == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<ImportPhase>(ImportPhase.Checking) }
    var opened by remember { mutableStateOf<ImportFile?>(null) }
    var run by remember { mutableStateOf<Job?>(null) }
    var askAbort by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            // Закрываем архив только после остановки импорта: иначе он закроется посреди чтения фото.
            val file = opened
            val job = run
            if (job == null) file?.close() else job.invokeOnCompletion { file?.close() }
        }
    }
    LaunchedEffect(document) {
        var file: ImportFile? = null
        phase = try {
            withContext(Dispatchers.Default) {
                val openedFile = files.open(document)
                file = openedFile
                ImportPhase.Preview(ImportManifest.read(openedFile))
            }.also { opened = file }
        } catch (cancellation: CancellationException) {
            // Экран ушёл, пока файл проверялся: копию архива больше никто не закроет.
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

    fun start(plan: ImportPlan) {
        val file = opened ?: return
        // Второе нажатие «Импортировать» второго запуска не начинает.
        if (run != null) return
        val ledger = ImportLedger(plan)
        phase = ImportPhase.Running(null)
        run = scope.launch {
            val end = try {
                withContext(Dispatchers.Default) {
                    importer.run(plan, file, ledger) { step -> phase = ImportPhase.Running(step) }
                }
            } catch (cancellation: CancellationException) {
                // Остановка пользователем или уход с экрана: итог честно говорит, что импорт не доделан.
                if (!currentCoroutineContext().isActive) {
                    phase = ImportPhase.Done(ledger.summary(ImportEnd.Stopped))
                    askAbort = false
                    onDataChanged()
                    throw cancellation
                }
                // Отмена запроса не нами (смена аккаунта) при живом экране — сбой.
                ImportEnd.Failed
            } catch (failure: Throwable) {
                ImportEnd.Failed
            }
            askAbort = false
            phase = ImportPhase.Done(ledger.summary(end))
            onDataChanged()
        }
    }

    val running = phase is ImportPhase.Running
    val stop = {
        askAbort = false
        run?.cancel()
        Unit
    }
    val back = { if (running) askAbort = true else onClose() }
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
            .testTag(DataImportTags.SCREEN),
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
                .testTag(DataImportTags.BACK),
            contentAlignment = Alignment.Center,
        ) {
            GtChevronMark(tint = scheme.onSurface, modifier = Modifier.size(Spacing.lg), direction = GtChevronDirection.Left)
        }
        Spacer(modifier = Modifier.height(Spacing.lg))
        Text(
            text = stringResource(Res.string.data_importTitle),
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onSurface,
        )
        Spacer(modifier = Modifier.height(Spacing.xl))

        when (val current = phase) {
            ImportPhase.Checking -> Spinner(stringResource(Res.string.data_importChecking), DataImportTags.CHECKING)
            is ImportPhase.Problem -> {
                Text(
                    text = stringResource(problemText(current.problem)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.testTag(DataImportTags.PROBLEM),
                )
                Spacer(modifier = Modifier.height(Spacing.xl))
                PrimaryButton(
                    text = stringResource(Res.string.data_importClose),
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth().testTag(DataImportTags.DONE),
                )
            }
            is ImportPhase.Preview -> {
                val plan = current.plan
                Text(
                    text = stringResource(
                        Res.string.data_importPreview,
                        pluralStringResource(Res.plurals.data_importPlants, plan.plantCount, plan.plantCount),
                        pluralStringResource(Res.plurals.data_importEntries, plan.entryCount, plan.entryCount),
                        pluralStringResource(Res.plurals.data_importPhotos, plan.photoCount, plan.photoCount),
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.testTag(DataImportTags.PREVIEW),
                )
                Spacer(modifier = Modifier.height(Spacing.sm))
                Text(
                    text = stringResource(Res.string.data_importPreviewNote),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(Spacing.xl))
                PrimaryButton(
                    text = stringResource(Res.string.data_importConfirm),
                    onClick = { start(plan) },
                    modifier = Modifier.fillMaxWidth().testTag(DataImportTags.CONFIRM),
                )
                Spacer(modifier = Modifier.height(Spacing.sm))
                SecondaryButton(
                    text = stringResource(Res.string.common_cancel),
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth().testTag(DataImportTags.CANCEL),
                )
            }
            is ImportPhase.Running -> {
                Spinner(stepText(current.step), DataImportTags.PROGRESS)
                Spacer(modifier = Modifier.height(Spacing.xl))
                SecondaryButton(
                    text = stringResource(Res.string.data_importStop),
                    onClick = stop,
                    modifier = Modifier.fillMaxWidth().testTag(DataImportTags.STOP),
                )
            }
            is ImportPhase.Done -> Summary(current.summary, onClose)
        }
    }

    if (askAbort && running) {
        GtAlertDialog(
            title = stringResource(Res.string.data_importAbortTitle),
            message = stringResource(Res.string.data_importAbortMessage),
            buttons = listOf(
                GtAlertButton(text = stringResource(Res.string.data_importAbortContinue), style = GtAlertButtonStyle.Cancel),
                GtAlertButton(
                    text = stringResource(Res.string.data_importAbortStop),
                    style = GtAlertButtonStyle.Destructive,
                    onClick = stop,
                ),
            ),
            onDismissRequest = { askAbort = false },
        )
    }
}

@Composable
private fun Spinner(text: String, tag: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(color = scheme.secondary, modifier = Modifier.size(Spacing.xl))
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
    }
}

@Composable
private fun Summary(summary: ImportSummary, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth().testTag(DataImportTags.SUMMARY)) {
        Text(
            text = stringResource(if (summary.complete) Res.string.data_importDoneTitle else Res.string.data_importPartialTitle),
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
        )
        Spacer(modifier = Modifier.height(Spacing.md))
        for ((label, tally) in listOf(
            Res.string.data_importSummaryPlants to summary.plants,
            Res.string.data_importSummaryEntries to summary.entries,
            Res.string.data_importSummaryPhotos to summary.photos,
        )) {
            Text(
                text = stringResource(label, tally.added, tally.present, tally.failed),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
                modifier = Modifier.padding(bottom = Spacing.xs),
            )
        }
        if (!summary.complete) {
            Spacer(modifier = Modifier.height(Spacing.sm))
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (summary.end == ImportEnd.Offline) {
                    GtCloudOffMark(tint = scheme.onSurfaceVariant, modifier = Modifier.size(Spacing.lg))
                }
                Text(
                    text = stringResource(
                        when (summary.end) {
                            ImportEnd.Stopped -> Res.string.data_importStoppedNote
                            ImportEnd.Offline -> Res.string.data_importOfflineNote
                            ImportEnd.Completed, ImportEnd.Failed -> Res.string.data_importFailedNote
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.error,
                )
            }
        }
        Spacer(modifier = Modifier.height(Spacing.xl))
        PrimaryButton(
            text = stringResource(Res.string.data_importDone),
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().testTag(DataImportTags.DONE),
        )
    }
}

private fun problemText(problem: ImportFileProblem) = when (problem) {
    ImportFileProblem.NotZip -> Res.string.data_importErrorNotZip
    ImportFileProblem.NoManifest -> Res.string.data_importErrorNoManifest
    ImportFileProblem.Damaged -> Res.string.data_importErrorDamaged
    ImportFileProblem.NotExport -> Res.string.data_importErrorNotExport
    ImportFileProblem.NewerVersion -> Res.string.data_importErrorNewer
    ImportFileProblem.MissingPhoto -> Res.string.data_importErrorMissingPhoto
    ImportFileProblem.Unreadable -> Res.string.data_importErrorUnreadable
}

@Composable
private fun stepText(step: ImportProgress?): String = when (step) {
    null -> stringResource(Res.string.data_importStepEntries, 0, 1)
    is ImportProgress.Entries -> stringResource(Res.string.data_importStepEntries, step.done, step.total)
    is ImportProgress.Photos -> stringResource(Res.string.data_importStepPhotos, step.done, step.total)
}
