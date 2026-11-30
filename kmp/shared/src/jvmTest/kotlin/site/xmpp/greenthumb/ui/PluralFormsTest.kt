package site.xmpp.greenthumb.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.pluralStringResource
import org.w3c.dom.Element
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.allPluralStringResources
import site.xmpp.greenthumb.ui.res.plantDetails_daysAgo

/**
 * VAL-I18N-023: каждый плюрал при 0, 1, 2, 5, 21 во всех поставляемых языках рендерится формой CLDR.
 *
 * Ожидаемая форма считается здесь своими правилами CLDR (не рантаймом CMP), текст берётся из
 * strings.xml папки языка: fr и pt — 0 и 1 → one; es, de, it, en, tr — только 1 → one;
 * hi — 0 и 1 → one; ru, pl, uk — one/few/many; id, ja, ko, zh-Hans — всегда other.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalResourceApi::class)
class PluralFormsTest {

    private val counts = listOf(0, 1, 2, 5, 12, 21, 22, 100)
    private var originalLocale: Locale? = null

    @AfterTest
    fun restoreLocale() {
        originalLocale?.let { Locale.setDefault(it) }
    }

    private fun cldrCategory(language: AppLanguage, n: Int): String = when (language) {
        AppLanguage.Fr, AppLanguage.PtBr -> if (n == 0 || n == 1) "one" else "other"
        AppLanguage.Ru, AppLanguage.Uk -> when {
            n % 10 == 1 && n % 100 != 11 -> "one"
            n % 10 in 2..4 && n % 100 !in 12..14 -> "few"
            else -> "many"
        }
        AppLanguage.Pl -> when {
            n == 1 -> "one"
            n % 10 in 2..4 && n % 100 !in 12..14 -> "few"
            else -> "many"
        }
        AppLanguage.Ja, AppLanguage.Ko, AppLanguage.ZhHans, AppLanguage.Id -> "other"
        AppLanguage.Hi -> if (n == 0 || n == 1) "one" else "other"
        AppLanguage.Ar -> when (n) {
            0 -> "zero"
            1 -> "one"
            2 -> "two"
            in 3..10 -> "few"
            in 11..99 -> "many"
            else -> "other"
        }
        else -> if (n == 1) "one" else "other"
    }

    private fun pluralItems(language: AppLanguage): Map<String, Map<String, String>> {
        val folder = language.resourceFolders.firstOrNull()?.let { "values-$it" } ?: "values"
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/commonMain/composeResources/$folder/strings.xml"))
        val plurals = doc.getElementsByTagName("plurals")
        return (0 until plurals.length).map { plurals.item(it) as Element }.associate { plural ->
            val items = plural.getElementsByTagName("item")
            plural.getAttribute("name") to (0 until items.length).map { items.item(it) as Element }
                .associate { it.getAttribute("quantity") to it.textContent }
        }
    }

    @Test
    fun every_plural_uses_the_cldr_form_in_every_shipped_language() {
        if (originalLocale == null) originalLocale = Locale.getDefault()
        val resources = Res.allPluralStringResources
        assertEquals(pluralItems(AppLanguage.En).keys, resources.keys, "plural resources in values/strings.xml")
        assertEquals(
            listOf(
                AppLanguage.En, AppLanguage.Ru, AppLanguage.Es, AppLanguage.PtBr, AppLanguage.De, AppLanguage.Fr,
                AppLanguage.It, AppLanguage.Tr, AppLanguage.Pl, AppLanguage.Uk, AppLanguage.Id,
                AppLanguage.Ja, AppLanguage.Ko, AppLanguage.ZhHans, AppLanguage.Hi,
            ),
            AppLanguage.shipped,
        )
        AppLanguage.shipped.forEach { language ->
            val items = pluralItems(language)
            val rendered = mutableMapOf<Pair<String, Int>, String>()
            runDesktopComposeUiTest {
                setContent {
                    AppEnvironment(customAppLocale = language.wire) {
                        resources.forEach { (name, resource) ->
                            counts.forEach { n -> rendered[name to n] = pluralStringResource(resource, n, n) }
                        }
                    }
                }
                waitForIdle()
            }
            resources.keys.forEach { name ->
                counts.forEach { n ->
                    val category = cldrCategory(language, n)
                    val template = items.getValue(name).getValue(category)
                    val expected = String.format(Locale.ROOT, template, n)
                    assertEquals(expected, rendered[name to n], "${language.wire} $name n=$n ($category)")
                }
            }
        }
    }

    @Test
    fun ukrainian_days_ago_uses_the_correct_word_form_for_integer_counts() {
        if (originalLocale == null) originalLocale = Locale.getDefault()
        val rendered = mutableMapOf<Int, String>()
        val countsToCheck = listOf(1, 2, 3, 4, 5, 21, 22)
        runDesktopComposeUiTest {
            setContent {
                AppEnvironment(customAppLocale = AppLanguage.Uk.wire) {
                    countsToCheck.forEach { n ->
                        rendered[n] = pluralStringResource(Res.plurals.plantDetails_daysAgo, n, n)
                    }
                }
            }
            waitForIdle()
        }
        val expected = mapOf(
            1 to "1 день тому",
            2 to "2 дні тому",
            3 to "3 дні тому",
            4 to "4 дні тому",
            5 to "5 днів тому",
            21 to "21 день тому",
            22 to "22 дні тому",
        )
        countsToCheck.forEach { n -> assertEquals(expected.getValue(n), rendered[n], "uk daysAgo n=$n") }
    }
}
