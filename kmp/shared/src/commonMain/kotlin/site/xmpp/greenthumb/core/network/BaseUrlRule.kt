package site.xmpp.greenthumb.core.network

/** Прод-сервер: базовый URL любой release-сборки и debug-сборки без override. */
public const val PROD_BASE_URL: String = "https://greenthumb.xmpp.site"

/**
 * Правило базового URL Android (architecture.md §2): override из ресурса
 * `gt_base_url_override` действует только в debuggable-сборке и только с
 * непустым значением. `override == null` — ресурса нет или нет контекста.
 * Release не debuggable, поэтому всегда ходит на прод, даже если ресурс
 * каким-то образом в него попал.
 */
internal fun resolveBaseUrl(debuggable: Boolean, override: String?): String {
    if (!debuggable) return PROD_BASE_URL
    return override?.trim()?.takeIf { it.isNotEmpty() } ?: PROD_BASE_URL
}
