package site.xmpp.greenthumb.catalog

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Перевод каталога волны 2b (id, ja, ko): подсказка есть у каждой записи и сохраняет все числа
 * английского оригинала; имени на языке может не быть — тогда показывается английское.
 * Японский поиск сворачивает катакану в хирагану: запрос любой азбукой находит имя, написанное другой.
 */
class SpeciesCatalogWave2bTest {

    private val catalog = decodeSpeciesCatalog(
        File("src/commonMain/composeResources/files/species_catalog.json").readText(),
    )
    private val repository = CatalogRepository(catalog.species)
    private val languages = listOf("id", "ja", "ko")
    private val number = Regex("""\d+(?:[.,]\d+)?""")

    private fun numbers(text: String): List<String> =
        number.findAll(text).map { it.value.replace(',', '.') }.sorted().toList()

    private fun terms(entry: SpeciesEntry, language: String): List<String> =
        listOfNotNull(entry.names.exactly(language)) + entry.aliases.forLanguage(language)

    @Test
    fun every_entry_has_a_translated_tip_in_wave2b_languages() {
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

    /** Одна форма температуры на язык: id «15 °C», ja «15℃», ko «15°C»; без слов вместо знака градуса. */
    @Test
    fun wave2b_tips_write_temperatures_in_one_form_per_language() {
        val bad = catalog.species.flatMap { entry ->
            val id = entry.tip.forLanguage("id")
            val ja = entry.tip.forLanguage("ja")
            val ko = entry.tip.forLanguage("ko")
            listOfNotNull(
                "id: ${entry.id} glued °C".takeIf { Regex("""\d°""").containsMatchIn(id) },
                "id: ${entry.id} derajat".takeIf { "derajat" in id },
                "id: ${entry.id} ℃".takeIf { '℃' in id },
                "ja: ${entry.id} °C instead of ℃".takeIf { "°C" in ja || Regex("""\d\s+℃""").containsMatchIn(ja) },
                "ko: ${entry.id} ℃ or spaced °C".takeIf { '℃' in ko || Regex("""\d\s+°C""").containsMatchIn(ko) },
                "ko: ${entry.id} 섭씨".takeIf { "섭씨" in ko },
            )
        }
        assertEquals(emptyList(), bad)
    }

    /** В японских и корейских подсказках нет латинских слов, кроме единиц измерения. */
    @Test
    fun japanese_and_korean_tips_have_no_latin_words() {
        val latinWord = Regex("""[A-Za-z]{2,}""")
        val units = setOf("cm", "mm", "ml")
        val bad = listOf("ja", "ko").flatMap { language ->
            catalog.species.flatMap { entry ->
                latinWord.findAll(entry.tip.forLanguage(language)).map { it.value }.filter { it !in units }
                    .map { "$language: ${entry.id} tip has «$it»" }.toList()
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
        val angolensis = repository.byId("dracaena-angolensis")!!
        assertEquals(angolensis.names.en, angolensis.nameFor("id"))
        assertEquals(angolensis.names.en, angolensis.nameFor("ja"))
        assertEquals("스투키", angolensis.nameFor("ko"))
        assertEquals("sirih gading", repository.byId("epipremnum-aureum")!!.nameFor("id"))
        assertEquals("ポトス", repository.byId("epipremnum-aureum")!!.nameFor("ja"))
    }

    @Test
    fun search_finds_species_by_wave2b_names_and_aliases() {
        mapOf(
            "sirih gading" to "epipremnum-aureum",
            "lidah mertua" to "dracaena-trifasciata",
            "janda bolong" to "monstera-adansonii",
            "sri rejeki" to "aglaonema-commutatum",
            "jawer kotok" to "coleus-scutellarioides",
            "simbar menjangan" to "platycerium-bifurcatum",
            "ポトス" to "epipremnum-aureum",
            "ガジュマル" to "ficus-microcarpa",
            "インドゴムノキ" to "ficus-elastica",
            "マドカズラ" to "monstera-adansonii",
            "オーガスタ" to "strelitzia-nicolai",
            "月下美人" to "epiphyllum-oxypetalum",
            "포토스" to "epipremnum-aureum",
            "스투키" to "dracaena-angolensis",
            "금전수" to "zamioculcas-zamiifolia",
            "떡갈고무나무" to "ficus-lyrata",
            "세인트폴리아" to "streptocarpus-ionanthus",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }

    /** Катакана и хирагана — одна буква для поиска: хираганой находится имя в катакане и наоборот. */
    @Test
    fun japanese_search_matches_katakana_and_hiragana_both_ways() {
        mapOf(
            // хираганой — имя, записанное катаканой
            "ぽとす" to "epipremnum-aureum",
            "がじゅまる" to "ficus-microcarpa",
            "げっけいじゅ" to "laurus-nobilis",
            // катаканой — имя, записанное хираганой (玉つづり, 星の王子, 笹の雪)
            "ツヅリ" to "sedum-morganianum",
            "ノ王子" to "crassula-perforata",
            "笹ノ雪" to "agave-victoriae-reginae",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }

    /** Имя с «・» или пробелом находится и запросом без разделителя. */
    @Test
    fun japanese_and_korean_names_are_found_without_separators() {
        mapOf(
            "モンステラデリシオーサ" to "monstera-deliciosa",
            "カラテアマコヤナ" to "goeppertia-makoyana",
            "ホヤカーリー" to "hoya-kerrii",
            "몬스테라델리시오사" to "monstera-deliciosa",
            "골든포토스" to "epipremnum-aureum",
            "벤자민고무나무" to "ficus-benjamina",
            "하트호야" to "hoya-kerrii",
        ).forEach { (query, id) ->
            assertEquals(id, repository.search(query).firstOrNull()?.id, "search '$query'")
        }
    }

    /**
     * Показываемое имя (своё или английское запасное) различает виды: в каждом языке волны 2b его не носит
     * другая запись ни как имя, ни как алиас этого языка или английского.
     */
    @Test
    fun no_wave2b_display_name_is_used_by_two_entries() {
        val collisions = languages.flatMap { language ->
            val owners = mutableMapOf<String, MutableSet<String>>()
            catalog.species.forEach { entry ->
                (listOf(entry.nameFor(language), entry.names.en) + entry.aliases.forLanguage(language) + entry.aliases.en)
                    .forEach { owners.getOrPut(foldForSearch(it)) { mutableSetOf() } += entry.id }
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
     * Поиск индексирует имена и алиасы всех языков, поэтому термин id/ja/ko не совпадает ни с одним термином
     * другой записи на любом языке (после свёртки катаканы в хирагану).
     */
    @Test
    fun wave2b_terms_belong_to_one_entry_across_all_languages() {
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

    /** Индонезийские общие имена пишутся со строчной буквы; во всех трёх языках нет лишних пробелов и повторов. */
    @Test
    fun wave2b_names_and_aliases_are_clean() {
        val bad = languages.flatMap { language ->
            catalog.species.flatMap { entry ->
                val list = terms(entry, language)
                val dupes = list.groupBy { foldForSearch(it) }.filterValues { it.size > 1 }.keys
                    .map { "$language: ${entry.id} repeats «$it»" }
                dupes + list.mapNotNull { term ->
                    when {
                        term != term.trim() || "  " in term -> "$language: ${entry.id} «$term» spaces"
                        language == "id" && term.first().isUpperCase() -> "$language: ${entry.id} «$term» upper case"
                        else -> null
                    }
                }
            }
        }
        assertEquals(emptyList(), bad)
    }

    /** Индонезийское имя не может быть латинским родом, общим для нескольких видов каталога. */
    @Test
    fun no_indonesian_name_is_a_shared_genus() {
        val shared = catalog.species
            .flatMap { entry -> (listOf(entry.scientificName) + entry.synonyms).map { foldForSearch(it.substringBefore(' ')) }.distinct() }
            .groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        val bare = catalog.species.mapNotNull { entry ->
            val name = entry.names.exactly("id") ?: return@mapNotNull null
            if (foldForSearch(name) in shared) "${entry.id} names.id = $name" else null
        }
        assertEquals(emptyList(), bare)
    }

    /**
     * Японское и корейское имя или алиас не может быть родом, общим для нескольких видов каталога
     * (катакана и хангыль не сравниваются с латынью, поэтому роды перечислены явно; сюда же входят прежний
     * род Sansevieria и эпитет zebrina, общий для трёх видов).
     */
    @Test
    fun no_japanese_or_korean_term_is_a_shared_genus() {
        val sharedGenus = mapOf(
            "ja" to listOf(
                "モンステラ", "アンスリウム", "インパチェンス", "ポリシャス", "フィロデンドロン", "ペペロミア", "アロカシア",
                "アグラオネマ", "ベゴニア", "カラテア", "ホヤ", "ドラセナ", "ユーフォルビア", "フィカス", "カランコエ",
                "エケベリア", "クラッスラ", "ピレア", "セダム", "アガベ", "ティランジア", "トラデスカンチア", "シェフレラ",
                "コリウス", "ストレリチア", "サンセベリア", "サンスベリア", "ゼブリナ", "スキンダプサス", "エピプレムナム",
                "アロエ", "ハオルチア", "ハオルシア", "ペラルゴニウム", "サルビア", "ミント", "ゴエペルティア", "シトラス", "タウマトフィルム", "ヘプタプレウルム",
                "シッサス", "アスパラガス", "マミラリア", "ネフロレピス", "プリムラ", "セネシオ", "クリオ", "ストレプトカーパス",
                "シュルンベルゲラ", "セレニケレウス", "カマエドレア", "プレクトランサス", "ブリオフィルム", "アストロフィツム",
            ),
            "ko" to listOf(
                "몬스테라", "안스리움", "임파첸스", "폴리셔스", "필로덴드론", "페페로미아", "알로카시아", "아글라오네마",
                "베고니아", "칼라데아", "호야", "드라세나", "유포르비아", "피쿠스", "칼랑코에", "에케베리아", "크라슐라",
                "필레아", "세덤", "아가베", "틸란드시아", "트라데스칸티아", "쉐플레라", "콜레우스", "스트렐리치아",
                "산세베리아", "스킨답서스", "에피프레넘", "알로에", "하월시아", "하워르티아", "펠라르고늄", "살비아", "민트",
                "고에페르티아", "시서스", "아스파라거스", "맘밀라리아", "네프롤레피스", "프리뮬러", "세네시오", "큐리오",
                "스트렙토카르푸스", "슐룸베르게라", "셀레니세레우스", "브리오필룸", "시트러스", "타우마토필룸", "헵타플레우룸", "카마에도레아", "플렉트란투스", "아스트로피툼",
            ),
        )
        val bare = sharedGenus.flatMap { (language, genera) ->
            val folded = genera.map { foldForSearch(it) }.toSet()
            catalog.species.flatMap { entry ->
                terms(entry, language).filter { foldForSearch(it) in folded }.map { "$language: ${entry.id} «$it»" }
            }
        }
        assertEquals(emptyList(), bare)
    }
}
