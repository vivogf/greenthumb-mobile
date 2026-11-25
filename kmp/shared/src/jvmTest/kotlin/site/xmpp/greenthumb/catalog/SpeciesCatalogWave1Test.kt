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
            "Zebra haworthia" to "haworthiopsis-attenuata",
            "Zebra plant" to "aphelandra-squarrosa",
            "Plush plant" to "echeveria-pulvinata",
            "Chenille plant" to "acalypha-hispida",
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

    /**
     * Показываемое имя (своё или английское запасное) различает виды: в каждом языке волны 1 его не носит
     * другая запись ни как имя, ни как алиас этого языка. Поиск индексирует и английские имена и алиасы.
     */
    @Test
    fun no_wave1_display_name_is_used_by_two_entries() {
        val collisions = languages.flatMap { language ->
            val owners = mutableMapOf<String, MutableSet<String>>()
            catalog.species.forEach { entry ->
                val terms = listOf(entry.nameFor(language), entry.names.en) +
                    entry.aliases.forLanguage(language) + entry.aliases.en
                terms.forEach { term ->
                    owners.getOrPut(foldForSearch(term)) { mutableSetOf() } += entry.id
                }
            }
            catalog.species.mapNotNull { entry ->
                val name = entry.nameFor(language)
                val others = owners.getValue(foldForSearch(name)) - entry.id
                if (others.isEmpty()) null else "$language: ${entry.id} «$name» also $others"
            }
        }
        assertEquals(emptyList(), collisions)
    }

    /**
     * Имя на языке не может быть родом, общим для нескольких видов каталога, в любом написании:
     * «camedorea» — это Chamaedorea, «anturio» — Anthurium. Род считается и по синонимам.
     */
    @Test
    fun no_wave1_name_is_a_spelling_of_a_shared_genus() {
        val shared = sharedGenusSkeletons()
        val bare = languages.flatMap { language ->
            catalog.species.mapNotNull { entry ->
                val name = entry.names.exactly(language) ?: return@mapNotNull null
                if (genusSkeleton(name) in shared) "${entry.id} names.$language = $name" else null
            }
        }
        assertEquals(emptyList(), bare)
    }

    /** Сопоставление написаний ловит местные формы рода, которые раньше перечислялись вручную. */
    @Test
    fun genus_spelling_match_catches_local_spellings() {
        mapOf(
            "camedorea" to "Chamaedorea", "camedórea" to "Chamaedorea", "anturio" to "Anthurium",
            "aglaoneme" to "Aglaonema", "chefflera" to "Schefflera", "cheflera" to "Schefflera", "coleo" to "Coleus",
            "calanchoe" to "Kalanchoe", "tilandsia" to "Tillandsia", "estreptocarpo" to "Streptocarpus",
            "cisso" to "Cissus", "peperomia" to "Peperomia", "sansevière" to "Sansevieria", "filodendro" to "Philodendron",
        ).forEach { (word, genus) -> assertEquals(genusSkeleton(genus), genusSkeleton(word), "«$word» vs $genus") }
        val shared = sharedGenusSkeletons()
        listOf("camedorea", "anturio", "calanchoe", "sansevière").forEach { word ->
            assertTrue(genusSkeleton(word) in shared, "«$word» is not matched to a shared catalog genus")
        }
        listOf("palmera de salón", "geranio", "Bergpalme", "misère").forEach { word ->
            assertTrue(genusSkeleton(word) !in shared, "«$word» is matched by mistake")
        }
    }

    private fun sharedGenusSkeletons(): Set<String> =
        catalog.species
            .flatMap { entry -> (listOf(entry.scientificName) + entry.synonyms).map { genusSkeleton(it.substringBefore(' ')) }.distinct() }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys

    /**
     * Скелет слова для сравнения с родом: латинские сочетания сведены к местным написаниям (ch, k → c; ph → f;
     * th → t; y → i; ae, oe → e), удвоенные буквы схлопнуты, испанское «es» перед согласной сведено к «s», окончание снято.
     * Имя из нескольких слов родом не считается.
     */
    private fun genusSkeleton(word: String): String {
        val folded = foldForSearch(word)
        if (' ' in folded) return folded
        var s = folded
            .replace("sch", "c").replace("ch", "c").replace("k", "c").replace("ph", "f").replace("th", "t")
            .replace("rh", "r").replace("y", "i").replace("ae", "e").replace("oe", "e")
        s = s.replace(Regex("""(.)\1+"""), "$1")
        s = s.replace(Regex("""^es(?=[^aeiou])"""), "s")
        return s.replace(Regex("""(ium|um|us|ia|io|on|a|o|e|i)$"""), "")
    }
}
