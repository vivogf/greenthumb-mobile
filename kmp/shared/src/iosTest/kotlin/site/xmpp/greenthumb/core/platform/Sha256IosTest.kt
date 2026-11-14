package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals

class Sha256IosTest {
    @Test
    fun abcMatchesFips180Vector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex("abc"))
    }

    @Test
    fun emptyStringMatchesKnownHash() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha256Hex(""))
    }

    @Test
    fun cyrillicIsHashedAsUtf8() {
        // printf 'привет' | shasum -a 256
        assertEquals("e58f1e8c55fa105bdd3f40e5037eb0b039b5998d52c05e6cd98878dd2da5cab2", sha256Hex("привет"))
    }
}
