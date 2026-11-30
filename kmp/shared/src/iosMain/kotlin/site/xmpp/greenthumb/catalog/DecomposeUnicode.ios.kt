package site.xmpp.greenthumb.catalog

import kotlinx.cinterop.BetaInteropApi
import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCompatibilityMapping

@OptIn(BetaInteropApi::class)
@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun decomposeUnicode(text: String): String =
    (text as NSString).decomposedStringWithCompatibilityMapping
