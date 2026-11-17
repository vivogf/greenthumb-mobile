package site.xmpp.greenthumb.data.export

import site.xmpp.greenthumb.core.network.GreenThumbApi

/** Зависимости экранов экспорта и импорта: платформенные файлы и обе операции поверх API процесса. */
public class DataTransfer(
    public val files: DataFiles,
    api: GreenThumbApi,
    appVersion: String,
    /** Выбор и чтение файла импорта; null скрывает импорт. */
    public val importFiles: ImportFiles? = null,
) {
    public val exporter: DataExporter = DataExporter(ApiExportSource(api), appVersion)

    public val importer: DataImporter = DataImporter(ApiImportSink(api))

    private var pendingImport: ImportDocument? = null

    /** Документ из диалога выбора ждёт экран импорта: передаётся через граф, не через маршрут. */
    public fun offerImport(document: ImportDocument) {
        pendingImport = document
    }

    /** Забирает выбранный документ один раз; после перезапуска процесса его нет — экран закрывается. */
    public fun takeImport(): ImportDocument? = pendingImport.also { pendingImport = null }
}
