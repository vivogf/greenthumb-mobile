package site.xmpp.greenthumb.data.export

import site.xmpp.greenthumb.core.network.GreenThumbApi

/** Зависимости экранов экспорта и импорта: платформенные файлы и обе операции поверх API процесса. */
public class DataTransfer(
    public val files: DataFiles,
    public val exporter: DataExporter,
    public val importer: DataImporter,
    /** Выбор и чтение файла импорта; null скрывает импорт. */
    public val importFiles: ImportFiles? = null,
) {
    public constructor(
        files: DataFiles,
        api: GreenThumbApi,
        appVersion: String,
        importFiles: ImportFiles? = null,
    ) : this(
        files = files,
        exporter = DataExporter(ApiExportSource(api), appVersion),
        importer = DataImporter(ApiImportSink(api)),
        importFiles = importFiles,
    )

    private var pendingExport: Boolean = false

    private var pendingImport: ImportDocument? = null

    /** Подтверждение в предупреждении Профиля разрешает один запуск экрана экспорта в этом процессе. */
    public fun offerExport() {
        pendingExport = true
    }

    /** Забирает разрешение на запуск экспорта один раз; после перезапуска процесса его нет — экран закрывается. */
    public fun takeExport(): Boolean = pendingExport.also { pendingExport = false }

    /** Документ из диалога выбора ждёт экран импорта: передаётся через граф, не через маршрут. */
    public fun offerImport(document: ImportDocument) {
        pendingImport = document
    }

    /** Забирает выбранный документ один раз; после перезапуска процесса его нет — экран закрывается. */
    public fun takeImport(): ImportDocument? = pendingImport.also { pendingImport = null }
}
