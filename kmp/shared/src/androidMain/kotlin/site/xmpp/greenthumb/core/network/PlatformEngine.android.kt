package site.xmpp.greenthumb.core.network

import android.content.pm.ApplicationInfo
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp
import site.xmpp.greenthumb.core.platform.appContextOrNull

/**
 * Android-движок Ktor: okhttp (пин Ktor 3.5.2, architecture.md §5).
 * OkHttp сам владеет соединительным пулом и HTTP/2; таймауты управляются
 * плагином HttpTimeout на уровне Ktor.
 */
internal actual fun platformEngineFactory(): HttpClientEngineFactory<*> = OkHttp

/**
 * Android: прод-URL; debuggable-сборка, собранная с `-PgtBaseUrl`, берёт
 * значение ресурса `gt_base_url_override` (только debug buildType). Решает
 * [resolveBaseUrl]. Геттер, а не значение: до `registerAppContext` контекста
 * нет, и закешированный прод-URL пережил бы регистрацию.
 */
public actual val API_BASE_URL: String
    get() {
        val context = appContextOrNull() ?: return resolveBaseUrl(debuggable = false, override = null)
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        return resolveBaseUrl(debuggable, if (debuggable) baseUrlOverrideResource(context) else null)
    }

private fun baseUrlOverrideResource(context: android.content.Context): String? {
    @Suppress("DiscouragedApi")
    val id = context.resources.getIdentifier("gt_base_url_override", "string", context.packageName)
    return if (id == 0) null else context.getString(id)
}
