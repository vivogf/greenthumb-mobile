package site.xmpp.greenthumb.core.log

import android.util.Log

/** androidMain: logcat с тегом [GtLog.TAG] (`adb logcat -s GreenThumb`). */
actual fun platformLogSink(): GtLog.Sink = GtLog.Sink { level, event ->
    when (level) {
        GtLog.Level.INFO -> Log.i(GtLog.TAG, event)
        GtLog.Level.WARN -> Log.w(GtLog.TAG, event)
    }
}
