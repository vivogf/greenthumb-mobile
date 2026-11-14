package site.xmpp.greenthumb.core.platform

import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UISelectionFeedbackGenerator

/**
 * iOS-actual: UIKit feedback generators, the native counterparts of the expo-haptics styles
 * (Light/Medium → impact, Selection → selection, Success/Error → notification). iOS itself
 * skips them when "System Haptics" is off or the device has no Taptic Engine (the simulator).
 */
public actual fun platformHapticSink(): HapticSink = IosHapticSink

private object IosHapticSink : HapticSink {
    override fun perform(event: HapticEvent) {
        onMainThread { play(event) }
    }

    private fun play(event: HapticEvent) {
        when (event) {
            HapticEvent.Light -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
            HapticEvent.Medium -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)
            HapticEvent.Selection -> UISelectionFeedbackGenerator().selectionChanged()
            HapticEvent.Success -> notify(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
            HapticEvent.Error -> notify(UINotificationFeedbackType.UINotificationFeedbackTypeError)
        }
    }

    private fun impact(style: UIImpactFeedbackStyle) {
        UIImpactFeedbackGenerator(style = style).impactOccurred()
    }

    private fun notify(type: UINotificationFeedbackType) {
        UINotificationFeedbackGenerator().notificationOccurred(type)
    }
}
