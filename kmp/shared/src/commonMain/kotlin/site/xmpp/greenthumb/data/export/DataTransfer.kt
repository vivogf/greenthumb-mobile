package site.xmpp.greenthumb.data.export

import site.xmpp.greenthumb.core.network.GreenThumbApi

/** Зависимости экрана экспорта: платформенные файлы и экспортёр поверх API процесса. */
public class DataTransfer(
    public val files: DataFiles,
    api: GreenThumbApi,
    appVersion: String,
) {
    public val exporter: DataExporter = DataExporter(ApiExportSource(api), appVersion)
}
