package site.xmpp.greenthumb.ios

/**
 * Firebase work that only the Swift SDK can do (architecture §4.1). Swift implements it and
 * installs it with [IosBridges.install] before the UI starts.
 */
public interface IosFirebaseBridge {
    /** Remote Config `min_supported_build`; `null` value with an error text when the fetch failed. */
    public fun fetchMinSupportedBuild(callback: (Long?, String?) -> Unit)

    /**
     * The last activated Remote Config `min_supported_build` (default 0), read without a fetch.
     * The kill-switch uses it when no fresh value arrives, like Android.
     */
    public fun lastActivatedMinSupportedBuild(): Long

    /** Records a fatal Kotlin exception in Crashlytics. Never pass the recovery key. */
    public fun recordFatal(message: String, stack: String)

    /** Crashlytics breadcrumb log line. Never pass the recovery key. */
    public fun crashlyticsLog(text: String)
}

/** Asks WidgetKit to reload the Home Screen widget timelines. */
public interface IosWidgetReloader {
    public fun reload()
}

/**
 * Swift → Kotlin bridges. Until Swift installs real ones, the defaults are safe: the kill-switch
 * fetch fails open (no value), crash records, logs and widget reloads do nothing.
 */
public object IosBridges {
    public var firebase: IosFirebaseBridge = MissingFirebaseBridge
        private set

    public var widgets: IosWidgetReloader = MissingWidgetReloader
        private set

    /** Called once from `AppDelegate.didFinishLaunching`, before the scene creates the UI. */
    public fun install(firebase: IosFirebaseBridge, widgets: IosWidgetReloader) {
        this.firebase = firebase
        this.widgets = widgets
    }

    internal fun resetForTest() {
        firebase = MissingFirebaseBridge
        widgets = MissingWidgetReloader
    }
}

private object MissingFirebaseBridge : IosFirebaseBridge {
    override fun fetchMinSupportedBuild(callback: (Long?, String?) -> Unit) =
        callback(null, "Firebase bridge is not installed")

    override fun lastActivatedMinSupportedBuild(): Long = 0L

    override fun recordFatal(message: String, stack: String) = Unit

    override fun crashlyticsLog(text: String) = Unit
}

private object MissingWidgetReloader : IosWidgetReloader {
    override fun reload() = Unit
}
