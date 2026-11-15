package site.xmpp.greenthumb.ios

import kotlinx.cinterop.BetaInteropApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSLocale
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.preferredLanguages
import platform.Foundation.writeToFile
import site.xmpp.greenthumb.core.platform.AppForeground
import site.xmpp.greenthumb.data.PlantClocks
import site.xmpp.greenthumb.data.PlantWidgetSource
import site.xmpp.greenthumb.data.WidgetSnapshot
import site.xmpp.greenthumb.season.TzLatitudes
import site.xmpp.greenthumb.season.TzLatitudesStore

/**
 * Keeps `widget-snapshot.json` in the App Group container current for the Home Screen widget
 * (architecture §7) and asks WidgetKit to reload after each write.
 *
 * It writes the snapshot of [source] (account, language and plants; no account = signed out, which
 * also covers sign-out, account deletion and the time before the first sign-in) on every change and
 * again on every return to the foreground, so the 8 days start at the current date. One collector does
 * all writes, so two writes never overlap.
 */
public class WidgetSnapshotWriter internal constructor(
    private val source: PlantWidgetSource,
    private val foregroundReturns: Flow<Unit>,
    /** Writes the JSON; false when it could not be written. */
    private val store: (String) -> Boolean,
    private val reload: suspend () -> Unit,
    private val clocks: () -> PlantClocks,
    private val deviceLanguage: () -> String,
    private val latitudes: suspend () -> TzLatitudes,
) {
    private var job: Job? = null

    /** Starts writing for the process lifetime; later calls do nothing. Call on the main thread. */
    public fun start() {
        if (job != null) return
        job = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { run() }
    }

    internal suspend fun run() {
        val snapshots = source.observe().retryWhen { cause, _ ->
            if (cause is CancellationException) return@retryWhen false
            IosBridges.firebase.crashlyticsLog("widget source failed: ${cause::class.simpleName}")
            delay(WIDGET_SOURCE_RETRY_MS)
            true
        }
        combine(snapshots, foregroundReturns.onStart { emit(Unit) }) { snapshot, _ -> snapshot }
            .collect { write(it) }
    }

    private suspend fun write(snapshot: WidgetSnapshot) {
        // One bad value (e.g. a lastWateredDate the common date parse rejects) must not end the only
        // collector: an uncaught exception here would stop all later writes, sign-out included, and
        // Kotlin/Native terminates the process on an unhandled coroutine exception.
        try {
            val json = buildWidgetSnapshotFile(snapshot, clocks(), latitudes(), deviceLanguage()).toJson()
            if (store(json)) {
                reload()
            } else {
                IosBridges.firebase.crashlyticsLog("widget snapshot not written")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            IosBridges.firebase.crashlyticsLog("widget snapshot failed: ${e::class.simpleName}")
        }
    }

    internal companion object {
        /** The app's writer: App Group from Info.plist `GTAppGroup`, reload through [IosBridges.widgets]. */
        fun forApp(source: PlantWidgetSource): WidgetSnapshotWriter = WidgetSnapshotWriter(
            source = source,
            foregroundReturns = AppForeground().isResumed.drop(1).filter { it }.map { },
            store = { json -> writeToAppGroup(appGroupId(), json) },
            reload = { withContext(Dispatchers.Main) { IosBridges.widgets.reload() } },
            clocks = { PlantClocks() },
            deviceLanguage = { NSLocale.preferredLanguages.firstOrNull() as? String ?: "en" },
            latitudes = { TzLatitudesStore.loadOrEmpty() },
        )
    }
}

internal const val WIDGET_SOURCE_RETRY_MS = 5_000L

internal const val WIDGET_SNAPSHOT_FILE = "widget-snapshot.json"

/** Info.plist `GTAppGroup` (`$(GT_APP_GROUP)`: the Debug or Release App Group). */
private fun appGroupId(): String? =
    (NSBundle.mainBundle.objectForInfoDictionaryKey("GTAppGroup") as? String)?.takeIf { it.isNotBlank() }

/** `atomically = true` writes a temporary file and renames it, so the widget never reads half a file. */
@OptIn(BetaInteropApi::class)
private fun writeToAppGroup(groupId: String?, json: String): Boolean {
    val id = groupId ?: return false
    val dir = NSFileManager.defaultManager.containerURLForSecurityApplicationGroupIdentifier(id)?.path ?: return false
    val data = NSString.create(string = json).dataUsingEncoding(NSUTF8StringEncoding) ?: return false
    return data.writeToFile("$dir/$WIDGET_SNAPSHOT_FILE", atomically = true)
}
