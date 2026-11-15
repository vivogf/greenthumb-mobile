package site.xmpp.greenthumb.data

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import org.w3c.dom.Element
import site.xmpp.greenthumb.core.storage.AppLanguage

/**
 * The widget text table equals the `widget_*` strings of composeResources and of the Android widget
 * (androidApp res), in both languages, so iOS and Android widgets say the same thing.
 */
class WidgetStringsTest {

    private val keys = listOf(
        "widget_title",
        "widget_all_watered",
        "widget_no_plants",
        "widget_signed_out",
        "widget_due_today",
        "widget_overdue",
        "widget_more",
    )

    private fun WidgetStrings.byKey(): Map<String, String> = mapOf(
        "widget_title" to title,
        "widget_all_watered" to allWatered,
        "widget_no_plants" to noPlants,
        "widget_signed_out" to signedOut,
        "widget_due_today" to dueToday,
        "widget_overdue" to overdueTemplate,
        "widget_more" to moreTemplate,
    )

    private fun strings(path: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length)
            .map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent }
            .filterKeys { it in keys }
    }

    @Test
    fun englishTableEqualsComposeResourcesAndAndroidWidget() {
        val table = widgetStrings(AppLanguage.En).byKey()
        assertEquals(table, strings("src/commonMain/composeResources/values/strings.xml"))
        assertEquals(table, strings("../androidApp/src/main/res/values/strings.xml"))
    }

    @Test
    fun russianTableEqualsComposeResourcesAndAndroidWidget() {
        val table = widgetStrings(AppLanguage.Ru).byKey()
        assertEquals(table, strings("src/commonMain/composeResources/values-ru/strings.xml"))
        assertEquals(table, strings("../androidApp/src/main/res/values-ru/strings.xml"))
    }

    @Test
    fun countsFillThePlaceholder() {
        assertEquals("3 d overdue", widgetStrings(AppLanguage.En).overdue(3))
        assertEquals("+2 more", widgetStrings(AppLanguage.En).more(2))
        assertEquals("Просрочено: 3 дн.", widgetStrings(AppLanguage.Ru).overdue(3))
        assertEquals("ещё 2", widgetStrings(AppLanguage.Ru).more(2))
    }
}
