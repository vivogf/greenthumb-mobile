package site.xmpp.greenthumb.core.platform

/**
 * The app's Google Play page: the Android and desktop store link of the kill-switch update screen.
 * https (not market://) so a device without the Play Store opens it in a browser.
 */
public const val PLAY_STORE_URL: String = "https://play.google.com/store/apps/details?id=com.greenthumbplantcare"

/**
 * App Store search for the app: the iOS store link until the app has an App Store id. https (not
 * itms-apps://), so the simulator opens it in Safari.
 */
public const val APP_STORE_SEARCH_URL: String = "https://apps.apple.com/us/iphone/search?term=GreenThumb"

/** Store page the kill-switch update button opens: [PLAY_STORE_URL] on Android and desktop, [APP_STORE_SEARCH_URL] on iOS. */
public expect val platformStoreUrl: String
