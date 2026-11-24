package site.xmpp.greenthumb.catalog

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Перевод каталога волны 1 (es, pt-BR, de): подсказка есть у каждой записи и сохраняет все числа
 * английского оригинала; имени на языке может не быть — тогда показывается английское.
 */
class SpeciesCatalogWave1Test {

    private val catalog = decodeSpeciesCatalog(
        File("src/commonMain/composeResources/files/species_catalog.json").readText(),
    )
    private val repository = CatalogRepository(catalog.species)
    private val languages = listOf("es", "pt-BR", "de")
    private val number = Regex("""\d+(?:[.,]\d+)?""")

    private fun numbers(text: String): List<String> =
        number.findAll(text).map { it.value.replace(',', '.') }.sorted().toList()

    @Test
    fun every_entry_has_a_translated_tip_in_wave1_languages() {
        languages.forEach { language ->
            catalog.species.forEach { entry ->
                val tip = entry.tip.exactly(language)
                assertTrue(!tip.isNullOrBlank(), "${entry.id}: no tip.$language")
                assertNotEquals(entry.tip.en, tip, "${entry.id}: tip.$language is the English text")
            }
        }
    }

    @Test
    fun translated_tips_keep_every_number_of_the_english_tip() {
        languages.forEach { language ->
            catalog.species.forEach { entry ->
                assertEquals(
                    numbers(entry.tip.en),
                    numbers(entry.tip.forLanguage(language)),
                    "${entry.id}: numbers in tip.$language",
                )
            }
        }
    }

    @Test
    fun entry_without_a_local_name_shows_the_english_name() {
        val adansonii = repository.byId("monstera-adansonii")!!
        languages.forEach { language ->
            assertEquals(null, adansonii.names.exactly(language), "monstera-adansonii names.$language")
            assertEquals("Swiss cheese vine", adansonii.nameFor(language))
        }
        assertEquals("Fensterblatt", repository.byId("monstera-deliciosa")!!.nameFor("de"))
    }

    @Test
    fun search_finds_species_by_wave1_names_and_aliases() {
        mapOf(
            "Fensterblatt" to "monstera-deliciosa",
            "costela de adao" to "monstera-deliciosa",
            "costilla de Adán" to "monstera-deliciosa",
            "Efeutute" to "epipremnum-aureum",
            "jiboia" to "epipremnum-aureum",
            "lengua de suegra" to "dracaena-trifasciata",
            "Schwiegermutterzunge" to "dracaena-trifasciata",
            "Weihnachtsstern" to "euphorbia-pulcherrima",
            // Имя pt-BR не должно совпадать с алиасом другого вида: иначе первым найдётся чужой вид.
            "primavera" to "bougainvillea-glabra",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }
}
