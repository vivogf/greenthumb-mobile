package site.xmpp.greenthumb.core.platform

import platform.UIKit.UIAccessibilityIsVoiceOverRunning

/**
 * iOS-actual: VoiceOver is running. Read on every call, so a change in Settings counts from the
 * next message on (the callers ask right before they start a timer).
 */
public actual object ScreenReader {
    public actual fun isOn(): Boolean = UIAccessibilityIsVoiceOverRunning()
}
