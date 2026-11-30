package site.xmpp.greenthumb.core.network

/** Прод-сервер: базовый URL любой release-сборки и debug-сборки без override. */
public const val PROD_BASE_URL: String = "https://greenthumb.xmpp.site"

/**
 * Правило базового URL Android (architecture.md §2): override из ресурса
 * `gt_base_url_override` действует только в debuggable-сборке и только с
 * непустым значением, похожим на http(s)-URL. `override == null` — ресурса
 * нет или нет контекста. Значение без схемы (например, `-PgtBaseUrl=@string/x`,
 * которое aapt2 компилирует в ссылку на другой ресурс) тоже даёт прод.
 * Release не debuggable, поэтому всегда ходит на прод, даже если ресурс
 * каким-то образом в него попал.
 */
internal fun resolveBaseUrl(debuggable: Boolean, override: String?): String {
    if (!debuggable) return PROD_BASE_URL
    val value = override?.trim().orEmpty()
    val isHttpUrl = value.startsWith("http://") || value.startsWith("https://")
    return if (isHttpUrl) value else PROD_BASE_URL
}
