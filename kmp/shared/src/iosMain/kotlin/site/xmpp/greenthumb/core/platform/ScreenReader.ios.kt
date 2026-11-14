package site.xmpp.greenthumb.core.platform

/** iOS placeholder until m1-platform-actuals-offline: VoiceOver is reported as off. */
public actual object ScreenReader {
    public actual fun isOn(): Boolean = false
}
