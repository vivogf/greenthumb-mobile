package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSBundle

/**
 * `CFBundleShortVersionString` / `CFBundleVersion` of the app bundle (Xcode MARKETING_VERSION /
 * CURRENT_PROJECT_VERSION, kept equal to Android versionName / versionCode). Outside an app
 * bundle (the unit-test runner) the values fall back to "0.0.0" / 0, which never blocks the
 * kill-switch.
 */
public actual object AppVersion {
    public actual val name: String = infoString("CFBundleShortVersionString") ?: "0.0.0"

    public actual val code: Long = infoString("CFBundleVersion")?.toLongOrNull() ?: 0L
}

private fun infoString(key: String): String? =
    (NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
