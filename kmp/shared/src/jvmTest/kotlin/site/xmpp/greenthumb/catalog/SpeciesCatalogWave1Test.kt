package site.xmpp.greenthumb.catalog

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Перевод каталога волны 1 (es, pt-BR, de, fr, it): подсказка есть у каждой записи и сохраняет все числа
 * английского оригинала; имени на языке может не быть — тогда показывается английское.
 */
class SpeciesCatalogWave1Test {

    private val catalog = decodeSpeciesCatalog(
        File("src/commonMain/composeResources/files/species_catalog.json").readText(),
    )
    private val repository = CatalogRepository(catalog.species)
    private val languages = listOf("es", "pt-BR", "de", "fr", "it")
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
        listOf("es", "pt-BR", "de", "it").forEach { language ->
            assertEquals(null, adansonii.names.exactly(language), "monstera-adansonii names.$language")
            assertEquals("Swiss cheese vine", adansonii.nameFor(language))
        }
        assertEquals("Köstliches Fensterblatt", repository.byId("monstera-deliciosa")!!.nameFor("de"))
        // Во французском у адансони есть своё имя, поэтому запасной путь проверяется на другом виде.
        val erubescens = repository.byId("philodendron-erubescens")!!
        listOf("fr", "it").forEach { language ->
            assertEquals(null, erubescens.names.exactly(language), "philodendron-erubescens names.$language")
            assertEquals(erubescens.names.en, erubescens.nameFor(language))
        }
        assertEquals("monstera d’Adanson", adansonii.nameFor("fr"))
        assertEquals("tronchetto della felicità", repository.byId("dracaena-fragrans")!!.nameFor("it"))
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
            "fougere de boston" to "nephrolepis-exaltata",
            "figuier pleureur" to "ficus-benjamina",
            "langue de belle mere" to "dracaena-trifasciata",
            "bambu della fortuna" to "dracaena-sanderiana",
            "lingua di suocera" to "dracaena-trifasciata",
            "stella di Natale" to "euphorbia-pulcherrima",
            // Имя pt-BR не должно совпадать с алиасом другого вида: иначе первым найдётся чужой вид.
            "primavera" to "bougainvillea-glabra",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }

    @Test
    fun search_finds_elided_names_with_either_apostrophe_or_none() {
        mapOf(
            "queue d’âne" to "sedum-morganianum",
            "queue d'âne" to "sedum-morganianum",
            "queue dane" to "sedum-morganianum",
            "coda d’asino" to "sedum-morganianum",
            "coda d'asino" to "sedum-morganianum",
            "coda dasino" to "sedum-morganianum",
            "fougere nid doiseau" to "asplenium-nidus",
            "Burro's tail" to "sedum-morganianum",
            "Burros tail" to "sedum-morganianum",
            "Bishops cap" to "astrophytum-myriostigma",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }

    @Test
    fun no_wave1_name_is_a_bare_genus_shared_by_several_species() {
        // Род считается и по синонимам: Sansevieria теперь Dracaena, но это имя по-прежнему у двух видов.
        val genusCount = catalog.species
            .flatMap { entry ->
                (listOf(entry.scientificName) + entry.synonyms).map { foldForSearch(it.substringBefore(' ')) }.distinct()
            }
            .groupingBy { it }
            .eachCount()
        val shared = genusCount.filterValues { it > 1 }.keys
        // Род, записанный по-местному: такое имя тоже не различает виды одного рода.
        val localGenus = setOf(
            "anturio", "aglaoneme", "chefflera", "cheflera", "coleo", "calanchoe", "tilandsia",
            "estreptocarpo", "cisso", "peperomia", "primevere", "primula", "sauge", "salbei",
            "sanseviere", "fensterblatt", "drachenbaum",
        )
        val bare = languages.flatMap { language ->
            catalog.species.mapNotNull { entry ->
                val name = entry.names.exactly(language) ?: return@mapNotNull null
                val key = foldForSearch(name)
                if (key in shared || key in localGenus) "${entry.id} names.$language = $name" else null
            }
        }
        assertEquals(emptyList(), bare)
    }
}
