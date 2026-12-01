package site.xmpp.greenthumb.core.platform

/**
 * Our home-screen widget, as far as the app can see it. Android passes an implementation into `App()`;
 * platforms without one pass null, and the «First steps» card then has no widget step.
 */
public interface HomeWidgets {
    /** At least one of our widgets is on the home screen now. */
    public fun isPlaced(): Boolean

    /**
     * Asks the launcher to place the widget (Android `requestPinAppWidget`). False when the launcher cannot
     * do it; the caller then shows the manual steps.
     */
    public fun requestPin(): Boolean
}
