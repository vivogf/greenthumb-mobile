package site.xmpp.greenthumb.core.network

import kotlin.test.Test
import kotlin.test.assertEquals

/** VAL-STAGE-005: таблица правила базового URL Android. */
class BaseUrlRuleTest {
    private val staging = "http://10.0.2.2:5100"
    private val prod = "https://greenthumb.xmpp.site"

    @Test
    fun releaseIgnoresOverride() {
        assertEquals(prod, resolveBaseUrl(debuggable = false, override = staging))
    }

    @Test
    fun releaseWithEmptyOverrideIsProd() {
        assertEquals(prod, resolveBaseUrl(debuggable = false, override = ""))
    }

    @Test
    fun debugWithEmptyOverrideIsProd() {
        assertEquals(prod, resolveBaseUrl(debuggable = true, override = ""))
    }

    @Test
    fun debugWithBlankOverrideIsProd() {
        assertEquals(prod, resolveBaseUrl(debuggable = true, override = "   "))
        assertEquals(prod, resolveBaseUrl(debuggable = true, override = "\t\n"))
    }

    @Test
    fun debugWithOverrideUsesIt() {
        assertEquals(staging, resolveBaseUrl(debuggable = true, override = staging))
        assertEquals(staging, resolveBaseUrl(debuggable = true, override = " $staging "))
    }

    @Test
    fun debugWithNonUrlOverrideIsProd() {
        // -PgtBaseUrl=@string/in_progress компилируется в ссылку: getString вернёт текст ресурса.
        assertEquals(prod, resolveBaseUrl(debuggable = true, override = "In progress"))
        assertEquals(prod, resolveBaseUrl(debuggable = true, override = "10.0.2.2:5100"))
    }

    @Test
    fun missingResourceOrContextIsProd() {
        assertEquals(prod, resolveBaseUrl(debuggable = true, override = null))
        assertEquals(prod, resolveBaseUrl(debuggable = false, override = null))
    }

    @Test
    fun prodConstantIsTheProductionHost() {
        assertEquals(prod, PROD_BASE_URL)
    }
}
