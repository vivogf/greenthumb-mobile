package site.xmpp.greenthumb.catalog

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Перевод каталога волны 2a (tr, pl, uk): подсказка есть у каждой записи и сохраняет все числа
 * английского оригинала; имени на языке может не быть — тогда показывается английское.
 */
class SpeciesCatalogWave2aTest {

    private val catalog = decodeSpeciesCatalog(
        File("src/commonMain/composeResources/files/species_catalog.json").readText(),
    )
    private val repository = CatalogRepository(catalog.species)
    private val languages = listOf("tr", "pl", "uk")
    private val number = Regex("""\d+(?:[.,]\d+)?""")

    private fun numbers(text: String): List<String> =
        number.findAll(text).map { it.value.replace(',', '.') }.sorted().toList()

    @Test
    fun every_entry_has_a_translated_tip_in_wave2a_languages() {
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
    fun wave2a_tips_write_temperatures_as_number_space_degree_c() {
        val glued = Regex("""\d°C""")
        val noDegreeSign = Regex("""\d\s?[CС](?![\p{L}])""")
        languages.forEach { language ->
            catalog.species.forEach { entry ->
                val tip = entry.tip.forLanguage(language)
                assertTrue(!glued.containsMatchIn(tip), "${entry.id}: tip.$language glues the number to °C")
                assertTrue(!tip.contains("derece"), "${entry.id}: tip.$language spells the degree as a word")
                assertTrue(!noDegreeSign.containsMatchIn(tip), "${entry.id}: tip.$language writes C without °")
                assertTrue(!tip.contains("°С"), "${entry.id}: tip.$language uses a Cyrillic С after °")
            }
        }
    }

    @Test
    fun wave2a_watering_advice_is_not_ambiguous() {
        val positiveAfterHic = Regex("""hiç sula(?!ma)""")
        catalog.species.forEach { entry ->
            val tr = entry.tip.forLanguage("tr")
            assertTrue(!positiveAfterHic.containsMatchIn(tr), "${entry.id}: tip.tr «hiç sula» reads as an order to water")
            assertTrue(!tr.contains("zar zor"), "${entry.id}: tip.tr «zar zor» means «with difficulty»")
            assertTrue(!entry.tip.forLanguage("pl").contains("prawie żadn"), "${entry.id}: tip.pl «prawie żadn…» with a positive verb")
        }
    }

    @Test
    fun wave2a_tip_names_another_species_by_its_catalog_name() {
        val lyrata = repository.byId("ficus-lyrata")!!
        val binnendijkii = repository.byId("ficus-binnendijkii")!!
        languages.forEach { language ->
            val name = lyrata.nameFor(language)
            val stem = name.dropLast(2)
            assertTrue(
                binnendijkii.tip.forLanguage(language).contains(stem),
                "ficus-binnendijkii tip.$language should name the fiddle-leaf fig «$name»",
            )
        }
    }

    @Test
    fun entry_without_a_local_name_shows_the_english_name() {
        val gloriosum = repository.byId("philodendron-gloriosum")!!
        languages.forEach { language ->
            assertEquals(null, gloriosum.names.exactly(language), "philodendron-gloriosum names.$language")
            assertEquals(gloriosum.names.en, gloriosum.nameFor(language))
        }
        val fragrans = repository.byId("dracaena-fragrans")!!
        assertEquals(null, fragrans.names.exactly("tr"))
        assertEquals(fragrans.names.en, fragrans.nameFor("tr"))
        assertEquals("dracena wonna", fragrans.nameFor("pl"))
        assertEquals("жіноче щастя", repository.byId("spathiphyllum-wallisii")!!.nameFor("uk"))
    }

    @Test
    fun search_finds_species_by_wave2a_names_and_aliases() {
        mapOf(
            "deve tabanı" to "monstera-deliciosa",
            "deve tabani" to "monstera-deliciosa",
            "barış çiçeği" to "spathiphyllum-wallisii",
            "salon sarmaşığı" to "epipremnum-aureum",
            "paşa kılıcı" to "dracaena-trifasciata",
            "kaynana dili" to "dracaena-trifasciata",
            "para ağacı" to "pachira-aquatica",
            "monstera dziurawa" to "monstera-deliciosa",
            "jezyk tesciowej" to "dracaena-trifasciata",
            "skrzydłokwiat" to "spathiphyllum-wallisii",
            "skrzydlokwiat" to "spathiphyllum-wallisii",
            "szalwia lekarska" to "salvia-officinalis",
            "gwiazda betlejemska" to "euphorbia-pulcherrima",
            "drzewko szczęścia" to "crassula-ovata",
            "жіноче щастя" to "spathiphyllum-wallisii",
            "спатифілум" to "spathiphyllum-wallisii",
            "тещин язик" to "dracaena-trifasciata",
            "доларове дерево" to "zamioculcas-zamiifolia",
            "грошове дерево" to "crassula-ovata",
            "пуансетія" to "euphorbia-pulcherrima",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }

    /**
     * Показываемое имя (своё или английское запасное) различает виды: в каждом языке волны 2a его не носит
     * другая запись ни как имя, ни как алиас этого языка. Поиск индексирует и английские имена и алиасы.
     */
    @Test
    fun no_wave2a_display_name_is_used_by_two_entries() {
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

    /** Алиас тоже не может принадлежать двум записям одного языка: иначе поиск по нему неоднозначен. */
    @Test
    fun no_wave2a_alias_is_shared_by_two_entries() {
        val shared = languages.flatMap { language ->
            catalog.species
                .flatMap { entry ->
                    (listOfNotNull(entry.names.exactly(language)) + entry.aliases.forLanguage(language))
                        .map { foldForSearch(it) }.distinct().map { it to entry.id }
                }
                .groupBy({ it.first }, { it.second })
                .filterValues { it.size > 1 }
                .map { (term, ids) -> "$language: «$term» $ids" }
        }
        assertEquals(emptyList(), shared)
    }

    /**
     * Поиск индексирует имена и алиасы всех языков каталога, поэтому имя или алиас tr/pl/uk не должен совпадать
     * ни с одним термином другой записи на любом языке: иначе при равном ранге первой окажется чужая запись.
     */
    @Test
    fun wave2a_terms_belong_to_one_entry_across_all_languages() {
        val owners = mutableMapOf<String, MutableSet<String>>()
        catalog.species.forEach { entry ->
            val terms = entry.names.byLanguage.values + entry.aliases.byLanguage.values.flatten() +
                entry.scientificName + entry.synonyms
            terms.forEach { owners.getOrPut(foldForSearch(it)) { mutableSetOf() } += entry.id }
        }
        val shared = languages.flatMap { language ->
            catalog.species.flatMap { entry ->
                (listOfNotNull(entry.names.exactly(language)) + entry.aliases.forLanguage(language)).mapNotNull { term ->
                    val others = owners.getValue(foldForSearch(term)) - entry.id
                    if (others.isEmpty()) null else "$language: ${entry.id} «$term» also $others"
                }
            }
        }
        assertEquals(emptyList(), shared)
    }

    /** Общие имена пишутся со строчной буквы; заглавная допустима только в имени собственном внутри имени. */
    @Test
    fun wave2a_names_and_aliases_start_lower_case_and_have_no_stray_spaces() {
        // Турецкие прилагательные от названий стран пишутся с заглавной: «Çin gülü», «Japon şemsiyesi».
        val properStart = setOf("Çin", "Japon")
        val bad = languages.flatMap { language ->
            catalog.species.flatMap { entry ->
                (listOfNotNull(entry.names.exactly(language)) + entry.aliases.forLanguage(language)).mapNotNull { term ->
                    val first = term.substringBefore(' ')
                    when {
                        term != term.trim() || "  " in term -> "$language: ${entry.id} «$term» spaces"
                        first.first().isUpperCase() && first !in properStart -> "$language: ${entry.id} «$term» upper case"
                        else -> null
                    }
                }
            }
        }
        assertEquals(emptyList(), bad)
    }

    /** Украинский текст: апостроф только ’ (U+2019), в подсказках нет латинских слов (кроме единиц и °C). */
    @Test
    fun ukrainian_texts_use_the_typographic_apostrophe_and_no_latin_words() {
        val latinWord = Regex("""[A-Za-z]{2,}""")
        val units = setOf("cm", "mm", "ml")
        val bad = catalog.species.flatMap { entry ->
            val tip = entry.tip.exactly("uk").orEmpty()
            val terms = listOfNotNull(entry.names.exactly("uk")) + entry.aliases.forLanguage("uk") + tip
            terms.filter { '\'' in it || 'ʼ' in it }.map { "${entry.id} «$it» apostrophe" } +
                latinWord.findAll(tip).map { it.value }.filter { it !in units }.map { "${entry.id} tip has «$it»" }.toList()
        }
        assertEquals(emptyList(), bad)
    }
    /**
     * Имя на языке не может быть родом, общим для нескольких видов каталога, в любом написании
     * (кириллица сначала переводится в латиницу): «драцена» — это Dracaena, «fikus» — Ficus.
     */
    @Test
    fun no_wave2a_name_is_a_spelling_of_a_shared_genus() {
        val shared = sharedGenusSkeletons()
        val bare = languages.flatMap { language ->
            catalog.species.mapNotNull { entry ->
                val name = entry.names.exactly(language) ?: return@mapNotNull null
                if (genusSkeleton(name) in shared) "${entry.id} names.$language = $name" else null
            }
        }
        assertEquals(emptyList(), bare)
    }

    @Test
    fun genus_spelling_match_catches_wave2a_spellings() {
        val shared = sharedGenusSkeletons()
        listOf("драцена", "фікус", "філодендрон", "антуріум", "dracena", "fikus", "filodendron", "kalanşo", "peperomia")
            .forEach { word -> assertTrue(genusSkeleton(word) in shared, "«$word» is not matched to a shared catalog genus") }
        listOf("жіноче щастя", "декабрист", "заміокулькас", "pachira wodna", "potos").forEach { word ->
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

    private val cyrillic = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'ґ' to "g", 'д' to "d", 'е' to "e", 'є' to "e",
        'ж' to "zh", 'з' to "z", 'и' to "i", 'і' to "i", 'ї' to "i", 'й' to "i", 'к' to "k", 'л' to "l",
        'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
        'ф' to "f", 'х' to "ch", 'ц' to "c", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ь' to "",
        'ю' to "iu", 'я' to "ia",
    )

    /**
     * Скелет слова для сравнения с родом (как в волне 1): латинские сочетания сведены к местным написаниям,
     * удвоенные буквы схлопнуты, окончание снято. Турецкие «ş», «ç» читаются как латинское «ch» (kalanşo — Kalanchoe),
     * «ı» → «i»; польское «w» → «v».
     * Имя из нескольких слов родом не считается.
     */
    private fun genusSkeleton(word: String): String {
        val latin = word.lowercase().map { cyrillic[it] ?: it.toString() }.joinToString("")
            .replace("ş", "ch").replace("ç", "ch").replace("ı", "i")
        val folded = foldForSearch(latin)
        if (' ' in folded) return folded
        var s = folded.replace("w", "v")
            .replace("sch", "c").replace("ch", "c").replace("k", "c").replace("ph", "f").replace("th", "t")
            .replace("rh", "r").replace("y", "i").replace("ae", "e").replace("oe", "e")
        s = s.replace(Regex("""(.)\1+"""), "$1")
        return s.replace(Regex("""(ium|um|us|ia|io|on|a|o|e|i)$"""), "")
    }
}
