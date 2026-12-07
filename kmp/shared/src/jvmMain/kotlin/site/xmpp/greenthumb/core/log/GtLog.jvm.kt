package site.xmpp.greenthumb.core.log

/** jvmMain: stdout строкой `GreenThumb: …` (как прежние println). */
actual fun platformLogSink(): GtLog.Sink = GtLog.Sink { level, event ->
    val prefix = if (level == GtLog.Level.WARN) "W " else ""
    println("${GtLog.TAG}: $prefix$event")
}
