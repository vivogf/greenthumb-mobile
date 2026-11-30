package site.xmpp.greenthumb.catalog

/**
 * Offline search over the bundled catalog (architecture §5.4).
 *
 * Every name, alias, scientific name and synonym is folded with
 * [foldForSearch]: case, diacritics (ё = е, é = e, composed or decomposed)
 * and punctuation do not matter. Results are ranked: exact term, term
 * prefix, word prefix, then substring; ties keep catalog order.
 */
public class CatalogRepository(public val entries: List<SpeciesEntry>) {

    private class Indexed(val entry: SpeciesEntry, val terms: List<String>)

    private val index: List<Indexed> = entries.map { entry ->
        val raw = buildList {
            // Все языки каталога: вид находится по имени на любом языке, не только на языке UI.
            addAll(entry.names.byLanguage.values)
            entry.aliases.byLanguage.values.forEach(::addAll)
            add(entry.scientificName)
            addAll(entry.synonyms)
        }
        Indexed(entry, raw.flatMap(::searchKeys).filter { it.isNotEmpty() }.distinct())
    }

    private val byIdMap: Map<String, SpeciesEntry> = entries.associateBy { it.id }

    private val byScientific: Map<String, SpeciesEntry> = buildMap {
        this@CatalogRepository.entries.forEach { entry ->
            (listOf(entry.scientificName) + entry.synonyms).forEach { name ->
                val key = foldForSearch(name)
                if (key !in this) put(key, entry)
            }
        }
    }

    public fun byId(id: String?): SpeciesEntry? = id?.let(byIdMap::get)

    /**
     * Lookup by scientific name or synonym. A trailing author citation
     * ("Ficus lyrata Warb.") is ignored by falling back to the first two words.
     */
    public fun byScientificName(name: String): SpeciesEntry? {
        val folded = foldForSearch(name)
        byScientific[folded]?.let { return it }
        val words = folded.split(' ')
        if (words.size > 2) byScientific[words.take(2).joinToString(" ")]?.let { return it }
        return null
    }

    public fun search(query: String, limit: Int = 50): List<SpeciesEntry> {
        val folded = foldForSearch(query)
        if (folded.isEmpty()) return emptyList()
        return index.withIndex()
            .mapNotNull { (position, item) ->
                val rank = item.terms.minOfOrNull { rank(it, folded) } ?: NO_MATCH
                if (rank == NO_MATCH) null else Triple(rank, position, item.entry)
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .take(limit)
            .map { it.third }
    }

    /** All entries ordered by their name in [language], for browsing an empty query. */
    public fun sortedByName(language: String): List<SpeciesEntry> =
        entries.sortedBy { foldForSearch(it.nameFor(language)) }

    private fun rank(term: String, query: String): Int = when {
        term == query -> 0
        term.startsWith(query) -> 1
        term.contains(" $query") -> 2
        term.contains(query) -> 3
        else -> NO_MATCH
    }

    private companion object {
        const val NO_MATCH = Int.MAX_VALUE
    }
}

/**
 * Search key, the same for the catalog and the dashboard search (architecture §7, library/i18n.md):
 * - Unicode compatibility decomposition (NFKD): full-width Latin and half-width kana become plain forms;
 * - combining accents of Latin, Cyrillic and Greek are dropped (é = e, ё = е), and so are Arabic harakat;
 *   the Indic nukta (U+093C, U+09BC, U+0A3C) is dropped too (कॉफी = कॉफ़ी);
 *   other marks stay part of the word: Devanagari vowel signs and virama, the kana voicing marks (が ≠ か);
 * - targeted maps: ß → ss, dotless ı → i, Polish ł → l (NFKD does not split it), katakana → hiragana, Arabic tatweel removed, ى → ي, ة → ه;
 * - apostrophes (' ’ ‘ ʼ) are dropped without a space: «queue d’âne», «queue d'âne» and «queue dane» give one key;
 * - lower case; every run of other characters becomes one space.
 * Substring matching then also works for scripts without spaces (zh, ja).
 */
public fun foldForSearch(text: String): String = fold(text, apostropheAsSpace = false)

/**
 * Ключи, по которым ищется название (каталог и дашборд): [foldForSearch] и вариант, где апостроф
 * стал пробелом. Второй ключ сохраняет прежний поиск «queue d ane» с пробелом вместо апострофа.
 * Если в названии есть кана, иероглифы или хангыль, добавляется ключ без пробелов: японцы и корейцы
 * часто пишут «モンステラデリシオーサ» и «몬스테라델리시오사» без «・» и пробела.
 */
internal fun searchKeys(text: String): List<String> {
    val joined = foldForSearch(text)
    val spaced = fold(text, apostropheAsSpace = true)
    val keys = linkedSetOf(joined, spaced)
    if (' ' in joined && joined.any(::isCjk)) keys += joined.replace(" ", "")
    return keys.toList()
}

private fun isCjk(char: Char): Boolean = char.code.let { code ->
    code in 0x3040..0x30FF || code in 0x3400..0x4DBF || code in 0x4E00..0x9FFF ||
        code in 0x1100..0x11FF || code in 0x3130..0x318F || code in 0xAC00..0xD7AF
}

private fun fold(text: String, apostropheAsSpace: Boolean): String {
    val decomposed = decomposeUnicode(text)
    val builder = StringBuilder(decomposed.length)
    var pendingSpace = false
    for (char in decomposed) {
        val code = char.code
        if (isDroppedMark(code) || code == ARABIC_TATWEEL) continue
        if (code in APOSTROPHES) {
            if (apostropheAsSpace) pendingSpace = true
            continue
        }
        val mark = char.category == CharCategory.NON_SPACING_MARK ||
            char.category == CharCategory.COMBINING_SPACING_MARK ||
            char.category == CharCategory.ENCLOSING_MARK
        if (char.isLetterOrDigit() || (mark && builder.isNotEmpty() && !pendingSpace)) {
            if (pendingSpace && builder.isNotEmpty()) builder.append(' ')
            pendingSpace = false
            when {
                code == SHARP_S || code == CAPITAL_SHARP_S -> builder.append("ss")
                code == DOTLESS_I -> builder.append('i')
                code == L_STROKE || code == CAPITAL_L_STROKE -> builder.append('l')
                code == ALEF_MAKSURA -> builder.append(ARABIC_YEH.toChar())
                code == TEH_MARBUTA -> builder.append(ARABIC_HEH.toChar())
                code in KATAKANA_FOLDED -> builder.append((code - KATAKANA_TO_HIRAGANA).toChar())
                else -> builder.append(char.lowercaseChar())
            }
        } else if (!mark) {
            pendingSpace = true
        }
    }
    return builder.toString()
}

// Нукта (деванагари, бенгали, гурмукхи) часто не набирают: «कॉफी» должно найти «कॉफ़ी». Матры и вирама
// остаются в ключе, они меняют слово.
private fun isDroppedMark(code: Int): Boolean =
    code in 0x0300..0x036F || code in 0x1AB0..0x1AFF || code in 0x1DC0..0x1DFF || code in 0x20D0..0x20FF ||
        code in 0xFE20..0xFE2F || code in 0x064B..0x065F || code == 0x0670 ||
        code == 0x093C || code == 0x09BC || code == 0x0A3C

// ' ‘ ’ ʼ; полноширинный ＇ после NFKD уже обычный '.
private val APOSTROPHES = setOf(0x0027, 0x2018, 0x2019, 0x02BC)

private const val SHARP_S = 0x00DF
private const val CAPITAL_SHARP_S = 0x1E9E
private const val DOTLESS_I = 0x0131
private const val L_STROKE = 0x0142
private const val CAPITAL_L_STROKE = 0x0141
private const val ARABIC_TATWEEL = 0x0640
private const val ALEF_MAKSURA = 0x0649
private const val ARABIC_YEH = 0x064A
private const val TEH_MARBUTA = 0x0629
private const val ARABIC_HEH = 0x0647

// ァ..ヶ and ヽヾ have hiragana twins 0x60 lower (ぁ..ゖ, ゝゞ); ヷ..ヺ and ー have none.
private val KATAKANA_FOLDED = (0x30A1..0x30F6) + (0x30FD..0x30FE)
private const val KATAKANA_TO_HIRAGANA = 0x60

/** Unicode NFKD. */
internal expect fun decomposeUnicode(text: String): String
