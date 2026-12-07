package site.xmpp.greenthumb.core.log

/** Поддельный приёмник [GtLog] для тестов: копит строки, [restore] возвращает платформенный. */
internal class RecordingLogSink : GtLog.Sink {
    private val lines = java.util.concurrent.CopyOnWriteArrayList<Pair<GtLog.Level, String>>()

    override fun write(level: GtLog.Level, event: String) {
        lines += level to event
    }

    val events: List<String> get() = lines.map { it.second }

    fun warnings(): List<String> = lines.filter { it.first == GtLog.Level.WARN }.map { it.second }

    fun infos(): List<String> = lines.filter { it.first == GtLog.Level.INFO }.map { it.second }

    fun install(): RecordingLogSink = also { GtLog.sink = it }

    fun restore() {
        GtLog.sink = platformLogSink()
    }
}
