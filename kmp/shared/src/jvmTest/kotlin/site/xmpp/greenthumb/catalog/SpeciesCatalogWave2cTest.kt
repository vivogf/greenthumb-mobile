package site.xmpp.greenthumb.catalog

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Перевод каталога волны 2c (zh-Hans, hi): подсказка есть у каждой записи и сохраняет все числа
 * английского оригинала; имени на языке может не быть — тогда показывается английское.
 * Китайские имена пишутся без пробелов и находятся подстрокой; в хинди огласовки (матры) — часть слова.
 */
class SpeciesCatalogWave2cTest {

    private val catalog = decodeSpeciesCatalog(
        File("src/commonMain/composeResources/files/species_catalog.json").readText(),
    )
    private val repository = CatalogRepository(catalog.species)
    private val languages = listOf("zh-Hans", "hi")
    private val number = Regex("""\d+(?:[.,]\d+)?""")

    private fun numbers(text: String): List<String> =
        number.findAll(text).map { it.value.replace(',', '.') }.sorted().toList()

    private fun terms(entry: SpeciesEntry, language: String): List<String> =
        listOfNotNull(entry.names.exactly(language)) + entry.aliases.forLanguage(language)

    @Test
    fun every_entry_has_a_translated_tip_in_wave2c_languages() {
        languages.forEach { language ->
            catalog.species.forEach { entry ->
                val tip = entry.tip.exactly(language)
                assertTrue(!tip.isNullOrBlank(), "${entry.id}: no tip.$language")
                assertNotEquals(entry.tip.en, tip, "${entry.id}: tip.$language is the English text")
                assertTrue(tip.length <= SPECIES_TIP_MAX_LENGTH, "${entry.id}: tip.$language is ${tip.length} chars")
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

    /** Одна форма температуры на язык: zh «20摄氏度», hi «20 डिग्री सेल्सियस»; без знаков °C и ℃. */
    @Test
    fun wave2c_tips_write_temperatures_in_one_form_per_language() {
        // В английских подсказках «20 degrees C» или «14-16 C».
        val englishTemperatures = catalog.species.count { Regex("""\d(?:\s+degrees)?\s+C\b""").containsMatchIn(it.tip.en) }
        val bad = catalog.species.flatMap { entry ->
            val zh = entry.tip.forLanguage("zh-Hans")
            val hi = entry.tip.forLanguage("hi")
            listOfNotNull(
                "zh-Hans: ${entry.id} °C or ℃".takeIf { '°' in zh || '℃' in zh },
                "zh-Hans: ${entry.id} 摄氏度 not after a number".takeIf { Regex("""(?<!\d)摄氏度""").containsMatchIn(zh) },
                "hi: ${entry.id} °C or ℃".takeIf { '°' in hi || '℃' in hi },
                "hi: ${entry.id} डिग्री without सेल्सियस".takeIf { Regex("""डिग्री(?! सेल्सियस)""").containsMatchIn(hi) },
            )
        }
        assertEquals(emptyList(), bad)
        assertEquals(englishTemperatures, catalog.species.count { "摄氏度" in it.tip.forLanguage("zh-Hans") })
        assertEquals(englishTemperatures, catalog.species.count { "डिग्री सेल्सियस" in it.tip.forLanguage("hi") })
    }

    /** В китайских и хинди подсказках нет латинских слов (единицы пишутся 厘米 и सेमी). */
    @Test
    fun chinese_and_hindi_tips_have_no_latin_words() {
        val latinWord = Regex("""[A-Za-z]{2,}""")
        val bad = languages.flatMap { language ->
            catalog.species.flatMap { entry ->
                latinWord.findAll(entry.tip.forLanguage(language)).map { "$language: ${entry.id} tip has «${it.value}»" }.toList()
            }
        }
        assertEquals(emptyList(), bad)
    }

    /** Названия освещения в подсказках те же, что на экранах приложения. */
    @Test
    fun wave2c_tips_use_the_app_light_labels() {
        val wrong = mapOf(
            "zh-Hans" to listOf("明亮间接光", "间接光", "明亮的散射光", "直射阳光", "弱光照"),
            "hi" to listOf("अप्रत्यक्ष प्रकाश", "उज्ज्वल अप्रत्यक्ष", "सीधी धूप की", "सीधा सूर्य", "बिखरी रोशनी"),
        )
        val bad = wrong.flatMap { (language, words) ->
            catalog.species.flatMap { entry ->
                words.filter { it in entry.tip.forLanguage(language) }.map { "$language: ${entry.id} «$it»" }
            }
        }
        assertEquals(emptyList(), bad)
    }

    @Test
    fun entry_without_a_local_name_shows_the_english_name() {
        val gloriosum = repository.byId("philodendron-gloriosum")!!
        languages.forEach { language ->
            assertEquals(null, gloriosum.names.exactly(language), "philodendron-gloriosum names.$language")
            assertEquals(gloriosum.names.en, gloriosum.nameFor(language))
        }
        val pachira = repository.byId("pachira-aquatica")!!
        assertEquals("发财树", pachira.nameFor("zh-Hans"))
        assertEquals(pachira.names.en, pachira.nameFor("hi"))
        assertEquals("绿萝", repository.byId("epipremnum-aureum")!!.nameFor("zh-Hans"))
        assertEquals("मनी प्लांट", repository.byId("epipremnum-aureum")!!.nameFor("hi"))
    }

    @Test
    fun search_finds_species_by_wave2c_names_and_aliases() {
        mapOf(
            "绿萝" to "epipremnum-aureum",
            "黄金葛" to "epipremnum-aureum",
            "龟背竹" to "monstera-deliciosa",
            "金钱树" to "zamioculcas-zamiifolia",
            "发财树" to "pachira-aquatica",
            "虎尾兰" to "dracaena-trifasciata",
            "白掌" to "spathiphyllum-wallisii",
            "芦荟" to "aloe-vera",
            "मनी प्लांट" to "epipremnum-aureum",
            "घृतकुमारी" to "aloe-vera",
            "एलोवेरा" to "aloe-vera",
            "ग्वारपाठा" to "aloe-vera",
            "गुड़हल" to "hibiscus-rosa-sinensis",
            "छुईमुई" to "mimosa-pudica",
            "पुदीना" to "mentha-spicata",
            "गुलाब" to "rosa-chinensis",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }

    /** Китайское имя без пробелов находится по части: «皮兰» — 虎皮兰, «鹤望» — 鹤望兰 раньше 大鹤望兰. */
    @Test
    fun chinese_names_are_found_by_a_substring() {
        mapOf(
            "皮兰" to "dracaena-trifasciata",
            "背竹" to "monstera-deliciosa",
            "钱树" to "zamioculcas-zamiifolia",
            "鹤望" to "strelitzia-reginae",
            "叶榕" to "ficus-lyrata",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
        assertTrue(repository.search("鹤望").map { it.id }.containsAll(listOf("strelitzia-reginae", "strelitzia-nicolai")))
    }

    /** Огласовки хинди не сворачиваются: «पदन» (без матр) не находит पुदीना, а слово внутри имени находится. */
    @Test
    fun hindi_search_keeps_vowel_signs() {
        assertEquals(foldForSearch("पुदीना").length, "पुदीना".length)
        assertTrue(repository.search("पदन").none { it.id == "mentha-spicata" })
        assertTrue(repository.search("मना").none { it.id == "epipremnum-aureum" })
        assertEquals("epipremnum-aureum", repository.search("मनी").firstOrNull()?.id)
        assertEquals("ocimum-basilicum", repository.search("तुलसी").firstOrNull()?.id)
    }

    /** Нукту часто не набирают: запрос без неё находит то же, что с ней (составная и разложенная формы тоже). */
    @Test
    fun hindi_search_ignores_nukta() {
        assertEquals(foldForSearch("कॉफ़ी"), foldForSearch("कॉफी"))
        assertEquals(foldForSearch("गु\u095Cहल"), foldForSearch("गुडहल"))
        mapOf(
            "कॉफी" to "coffea-arabica",
            "गुडहल" to "hibiscus-rosa-sinensis",
            "बोस्टन फर्न" to "nephrolepis-exaltata",
            "रोजमेरी" to "salvia-rosmarinus",
            "जेडजेड प्लांट" to "zamioculcas-zamiifolia",
        ).forEach { (query, id) -> assertEquals(id, repository.search(query).firstOrNull()?.id, query) }
        assertEquals("epiphyllum-oxypetalum", repository.search("ब्रह्म कमल").firstOrNull()?.id)
    }

    /**
     * Своё имя zh-Hans/hi различает виды: в этом языке его не носит другая запись ни как показываемое имя,
     * ни как алиас этого языка или английского. (Записи без имени показывают английское — его различимость
     * проверяет английский каталог.)
     */
    @Test
    fun no_wave2c_local_name_is_used_by_two_entries() {
        val collisions = languages.flatMap { language ->
            val owners = mutableMapOf<String, MutableSet<String>>()
            catalog.species.forEach { entry ->
                (listOf(entry.nameFor(language), entry.names.en) + entry.aliases.forLanguage(language) + entry.aliases.en)
                    .forEach { owners.getOrPut(foldForSearch(it)) { mutableSetOf() } += entry.id }
            }
            catalog.species.mapNotNull { entry ->
                val name = entry.names.exactly(language) ?: return@mapNotNull null
                val others = owners.getValue(foldForSearch(name)) - entry.id
                if (others.isEmpty()) null else "$language: ${entry.id} «$name» also $others"
            }
        }
        assertEquals(emptyList(), collisions)
    }

    /** Поиск индексирует все языки, поэтому термин zh-Hans/hi не совпадает с термином другой записи ни на одном языке. */
    @Test
    fun wave2c_terms_belong_to_one_entry_across_all_languages() {
        val owners = mutableMapOf<String, MutableSet<String>>()
        catalog.species.forEach { entry ->
            (entry.names.byLanguage.values + entry.aliases.byLanguage.values.flatten() + entry.scientificName + entry.synonyms)
                .forEach { owners.getOrPut(foldForSearch(it)) { mutableSetOf() } += entry.id }
        }
        val shared = languages.flatMap { language ->
            catalog.species.flatMap { entry ->
                terms(entry, language).mapNotNull { term ->
                    val others = owners.getValue(foldForSearch(term)) - entry.id
                    if (others.isEmpty()) null else "$language: ${entry.id} «$term» also $others"
                }
            }
        }
        assertEquals(emptyList(), shared)
    }

    /** Без лишних пробелов и повторов; в китайских терминах пробелов нет вовсе. */
    @Test
    fun wave2c_names_and_aliases_are_clean() {
        val bad = languages.flatMap { language ->
            catalog.species.flatMap { entry ->
                val list = terms(entry, language)
                val dupes = list.groupBy { foldForSearch(it) }.filterValues { it.size > 1 }.keys
                    .map { "$language: ${entry.id} repeats «$it»" }
                dupes + list.mapNotNull { term ->
                    when {
                        term != term.trim() || "  " in term -> "$language: ${entry.id} «$term» spaces"
                        language == "zh-Hans" && term.any { it.isWhitespace() } -> "$language: ${entry.id} «$term» space"
                        Regex("[A-Za-z]").containsMatchIn(term) -> "$language: ${entry.id} «$term» latin letters"
                        else -> null
                    }
                }
            }
        }
        assertEquals(emptyList(), bad)
    }
}
