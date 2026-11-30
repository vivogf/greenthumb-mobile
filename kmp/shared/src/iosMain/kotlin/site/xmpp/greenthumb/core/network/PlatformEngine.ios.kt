package site.xmpp.greenthumb.core.network

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.darwin.Darwin
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import platform.Foundation.NSUserDefaults

/** iOS Ktor engine: Darwin (NSURLSession) at the Ktor pin. */
internal actual fun platformEngineFactory(): HttpClientEngineFactory<*> = Darwin

/**
 * Production server. A Debug framework binary also reads NSUserDefaults `GTBaseURL`
 * (launch argument `-GTBaseURL http://127.0.0.1:9` simulates offline); a Release binary
 * ignores it.
 */
public actual val API_BASE_URL: String = debugBaseUrlOverride() ?: "https://greenthumb.xmpp.site"

@OptIn(ExperimentalNativeApi::class)
private fun debugBaseUrlOverride(): String? {
    if (!Platform.isDebugBinary) return null
    return NSUserDefaults.standardUserDefaults.stringForKey("GTBaseURL")?.trim()?.takeIf { it.isNotEmpty() }
}
