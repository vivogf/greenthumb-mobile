package site.xmpp.greenthumb.ios

import site.xmpp.greenthumb.KillSwitchGate
import site.xmpp.greenthumb.SessionGraph
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.storage.AppSettings
import site.xmpp.greenthumb.core.storage.LegacyHandoff
import site.xmpp.greenthumb.core.storage.PlantDatabases
import site.xmpp.greenthumb.core.storage.SecureStore
import site.xmpp.greenthumb.data.AccountPlantGate
import site.xmpp.greenthumb.data.AccountWidgetSource
import site.xmpp.greenthumb.data.PlantWidgetSource
import site.xmpp.greenthumb.data.accountGate

/**
 * Process-lifetime objects of the iOS app, mirror of Android `GreenThumbApplication`.
 *
 * Each object is built once per process: a second DataStore on the same file in a live process
 * crashes, and a scene can be disconnected and reconnected (a new [MainViewController]) while
 * the process lives. Unlike Android, [connectivity] lives here too: iOS has no Activity whose
 * lifetime would own the network callback.
 *
 * iOS actuals ignore their context argument, so [NO_CONTEXT] is passed.
 */
public object IosAppGraph {
    private val NO_CONTEXT: Any = Unit

    public val sessionGraph: SessionGraph by lazy {
        SessionGraph.create(
            secure = SecureStore(NO_CONTEXT),
            settings = AppSettings(NO_CONTEXT),
            handoff = LegacyHandoff(NO_CONTEXT),
            deleteUserDatabase = { userId -> plantGate.closeAndDelete(userId) },
        )
    }

    /** Open per-account databases (one opener per database file). */
    public val plantGate: AccountPlantGate by lazy {
        PlantDatabases(NO_CONTEXT).accountGate(sessionGraph.api, sessionGraph.accountSession)
    }

    public val connectivity: Connectivity by lazy { Connectivity(NO_CONTEXT) }

    /**
     * Local notifications only (architecture §8.3): permission, the Profile switch and the test notification.
     * The common [SessionGraph] builds it; the iOS `PushTokens` ignores the network seam it is given (no APNs/FCM
     * token in this version), so nothing is subscribed on the server.
     */
    public val push: PushTokens get() = sessionGraph.push

    /**
     * The process's kill-switch verdict: Remote Config through the Swift Firebase bridge, Debug override file
     * (see the iOS `RemoteKillSwitch`).
     */
    public val killSwitch: KillSwitchGate get() = sessionGraph.killSwitch

    /** Read-only account data of the Home Screen widget (same DataStore and gate as the app). */
    public val widgetSource: PlantWidgetSource by lazy { AccountWidgetSource(sessionGraph.settings, plantGate) }

    /** Writes the widget snapshot into the App Group container; started by [MainViewController]. */
    public val widgetSnapshots: WidgetSnapshotWriter by lazy { WidgetSnapshotWriter.forApp(widgetSource) }
}
