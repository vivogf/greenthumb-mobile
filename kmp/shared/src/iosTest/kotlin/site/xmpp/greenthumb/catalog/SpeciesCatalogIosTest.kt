package site.xmpp.greenthumb.catalog

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The bundled catalog read through [SpeciesCatalogStore] on iOS (composeResources in the
 * framework bundle), searched with the iOS NFD folding.
 */
class SpeciesCatalogIosTest {

    private suspend fun ids(query: String) = SpeciesCatalogStore.repository().search(query).map { it.id }

    @Test
    fun bundledCatalogLoads(): Unit = runBlocking {
        val catalog = SpeciesCatalogStore.repository()
        assertTrue(catalog.entries.size > 100, "entries: ${catalog.entries.size}")
        val monstera = catalog.byId("monstera-deliciosa")!!
        assertEquals("Swiss cheese plant", monstera.names.en)
        assertEquals("Монстера деликатесная", monstera.names.ru)
        assertEquals(8, monstera.waterIntervalDays)
        assertEquals(SpeciesLight.BrightIndirect, monstera.light)
        assertEquals(SpeciesLight.Low, catalog.byId("dracaena-trifasciata")!!.light)
    }

    @Test
    fun englishNameFindsMonstera(): Unit = runBlocking {
        assertEquals("monstera-deliciosa", ids("Swiss cheese").first())
    }

    @Test
    fun russianAliasWithYeFindsTheYoAlias(): Unit = runBlocking {
        assertTrue("dracaena-trifasciata" in ids("тещин"))
        assertEquals(ids("тещин"), ids("тёщин"))
    }

    @Test
    fun englishAliasFindsSnakePlant(): Unit = runBlocking {
        assertTrue("dracaena-trifasciata" in ids("Snake"))
    }

    @Test
    fun nonsenseQueryFindsNothing(): Unit = runBlocking {
        assertEquals(emptyList(), ids("zzqxv"))
    }
}
