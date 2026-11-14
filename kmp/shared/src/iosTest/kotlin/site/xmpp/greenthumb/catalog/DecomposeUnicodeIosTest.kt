package site.xmpp.greenthumb.catalog

import kotlin.test.Test
import kotlin.test.assertEquals

class DecomposeUnicodeIosTest {
    @Test
    fun shortIDecomposesToIPlusBreve() {
        assertEquals("\u0438\u0306", decomposeUnicode("\u0439"))
    }

    @Test
    fun yoDecomposesToYePlusDiaeresis() {
        assertEquals("\u0435\u0308", decomposeUnicode("\u0451"))
    }

    @Test
    fun plainAsciiIsUnchanged() {
        assertEquals("Monstera deliciosa", decomposeUnicode("Monstera deliciosa"))
    }
}
