package site.xmpp.greenthumb.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.ui.screens.dashboard.DashboardFilter
import site.xmpp.greenthumb.ui.screens.dashboard.filterAndSortPlants

/** VAL-I18N-027: один ключ поиска для каталога и дашборда, правила свёртки для 16 языков. */
class FoldForSearchTest {

    private fun same(a: String, b: String) = assertEquals(foldForSearch(a), foldForSearch(b), "$a ≡ $b")

    @Test
    fun latinRules() {
        same("Straße", "strasse")
        same("STRASSE", "straße")
        same("ı", "i")
        same("İ", "i")
        assertEquals(foldForSearch("istanbul"), foldForSearch("İstanbul"))
        assertEquals("istanbul".length, foldForSearch("İstanbul").length)
        same("é", "e")
        same("Ölbaum", "olbaum")
        same("ＡＢＣ１２", "abc12")
        same("Łzawiec skrzydłokwiat", "lzawiec skrzydlokwiat")
    }

    @Test
    fun cyrillicKeepsTheOldBehaviour() {
        same("ё", "е")
        same("Ёлка", "елка")
        same("Монстера деликатесная", "монстера   деликатесная")
    }

    @Test
    fun kanaFoldsButVoicingMarksStay() {
        same("サボテン", "さぼてん")
        same("ｻﾎﾞﾃﾝ", "さぼてん")
        assertNotEquals(foldForSearch("が"), foldForSearch("か"))
        assertTrue(foldForSearch("アロエベラ").contains(foldForSearch("ロエ")))
    }

    @Test
    fun hindiMarksStay() {
        val tulsi = foldForSearch("तुलसी")
        assertNotEquals("तलस", tulsi)
        assertEquals("तुलसी".length, tulsi.length)
        assertTrue(foldForSearch("पवित्र तुलसी").contains(foldForSearch("तुलसी")))
        assertNotEquals(foldForSearch("तल"), foldForSearch("तुल"))
    }

    @Test
    fun arabicRules() {
        same("صبـار", "صبار")
        same("مستشفى", "مستشفي")
        same("زهرة", "زهره")
        same("صَبَّار", "صبار")
    }

    @Test
    fun substringsWorkWithoutSpaces() {
        assertTrue(foldForSearch("芦荟").contains(foldForSearch("芦")))
        assertTrue(foldForSearch("ベンジャミン").contains(foldForSearch("ジャミ")))
    }

    @Test
    fun apostrophesDoNotSplitWords() {
        same("queue d’âne", "queue dane")
        same("queue d'âne", "queue dane")
        same("coda d’asino", "coda dasino")
        same("coda d'asino", "coda dasino")
        same("Burro's tail", "burros tail")
        same("Burro’s tail", "burros tail")
    }

    @Test
    fun catalogSearchFindsElidedNamesWithAndWithoutApostrophe() {
        val repo = CatalogRepository(
            listOf(
                entry("sedum", mapOf("en" to "Burro's tail", "fr" to "queue d’âne", "it" to "coda d’asino")),
                entry("aloe", mapOf("en" to "Aloe", "fr" to "aloès")),
            ),
        )
        listOf(
            "queue d’âne", "queue d'âne", "queue dane", "queue d ane",
            "coda d’asino", "coda d'asino", "coda dasino",
            "Burro's tail", "Burro’s tail", "burros tail",
        ).forEach { query ->
            assertEquals(listOf("sedum"), repo.search(query).map { it.id }, "search '$query'")
        }
    }

    private fun entry(id: String, names: Map<String, String>) = SpeciesEntry(
        id = id,
        scientificName = "Genus $id",
        names = SpeciesText(names),
        waterIntervalDays = 7,
        light = SpeciesLight.Medium,
        tip = SpeciesText(ru = "Совет", en = "Tip"),
    )

    @Test
    fun catalogSearchFindsNamesInEveryCatalogLanguage() {
        val repo = CatalogRepository(
            listOf(
                entry("aloe", mapOf("en" to "Aloe", "zh-Hans" to "芦荟", "ja" to "アロエ")),
                entry("tulsi", mapOf("en" to "Holy basil", "hi" to "तुलसी")),
                entry("cactus", mapOf("en" to "Cactus", "ar" to "صبار", "de" to "Kaktus")),
            ),
        )
        assertEquals(listOf("aloe"), repo.search("芦").map { it.id })
        assertEquals(listOf("aloe"), repo.search("あろえ").map { it.id })
        assertEquals(listOf("tulsi"), repo.search("तुलसी").map { it.id })
        assertEquals(listOf("cactus"), repo.search("صبـار").map { it.id })
        assertEquals(listOf("cactus"), repo.search("kaktus").map { it.id })
    }

    @Test
    fun dashboardUsesTheSameFold() {
        fun plant(id: String, name: String, location: String = "") = PlantDto(
            id = id,
            userId = "1",
            name = name,
            location = location,
            photoUrl = "",
            waterFrequencyDays = 7,
            lastWateredDate = "2026-09-20",
            createdAt = "2026-09-01T10:00:00.000Z",
        )
        val plants = listOf(
            plant("a", "Straße-Kaktus"),
            plant("b", "Ölbaum"),
            plant("c", "サボテン", "Küche"),
            plant("d", "🌵 Кактус"),
        )
        val today = LocalDate.parse("2026-09-27")
        fun find(query: String) = filterAndSortPlants(plants, query, DashboardFilter.All, today).map { it.id }
        assertEquals(listOf("a"), find("strasse"))
        assertEquals(listOf("b"), find("olbaum"))
        assertEquals(listOf("c"), find("さぼ"))
        assertEquals(listOf("c"), find("kuche"))
        // Запрос из одних эмодзи или знаков свёртка обнуляет: он ищется без свёртки, а не показывает всё.
        assertEquals(listOf("d"), find("🌵"))
        assertEquals(listOf("a"), find("-"))
        assertEquals(4, find("  ").size)
    }

    @Test
    fun dashboardFindsElidedNamesWithAndWithoutApostrophe() {
        fun plant(id: String, name: String) = PlantDto(
            id = id,
            userId = "1",
            name = name,
            location = "",
            photoUrl = "",
            waterFrequencyDays = 7,
            lastWateredDate = "2026-09-20",
            createdAt = "2026-09-01T10:00:00.000Z",
        )
        val plants = listOf(plant("fr", "Queue d’âne"), plant("it", "Coda d'asino"), plant("en", "Burro's tail"))
        val today = LocalDate.parse("2026-09-27")
        fun find(query: String) = filterAndSortPlants(plants, query, DashboardFilter.All, today).map { it.id }
        listOf("queue d’âne", "queue d'âne", "queue dane").forEach { assertEquals(listOf("fr"), find(it), it) }
        listOf("coda d’asino", "coda d'asino", "coda dasino").forEach { assertEquals(listOf("it"), find(it), it) }
        listOf("burro's", "burro’s", "burros tail").forEach { assertEquals(listOf("en"), find(it), it) }
        // Запрос из одного апострофа идёт мимо свёртки, но любой вид апострофа находит одни и те же растения.
        listOf("'", "’", "‘", "ʼ").forEach { assertEquals(listOf("fr", "it", "en"), find(it), "apostrophe-only $it") }
    }

    /** Японское и корейское название находится и без «・» и пробела; латинское не получает ключа без пробелов. */
    @Test
    fun cjkNamesAreFoundWithoutSeparators() {
        assertTrue(foldForSearch("モンステラデリシオーサ") in searchKeys("モンステラ・デリシオーサ"))
        assertTrue(foldForSearch("몬스테라델리시오사") in searchKeys("몬스테라 델리시오사"))
        assertEquals(listOf("monstera deliciosa"), searchKeys("Monstera deliciosa"))
        val plant = PlantDto(
            id = "ko",
            userId = "1",
            name = "벤자민 고무나무",
            location = "",
            photoUrl = "",
            waterFrequencyDays = 7,
            lastWateredDate = "2026-09-20",
            createdAt = "2026-09-01T10:00:00.000Z",
        )
        val found = filterAndSortPlants(listOf(plant), "벤자민고무나무", DashboardFilter.All, LocalDate.parse("2026-09-27"))
        assertEquals(listOf("ko"), found.map { it.id })
    }
}
