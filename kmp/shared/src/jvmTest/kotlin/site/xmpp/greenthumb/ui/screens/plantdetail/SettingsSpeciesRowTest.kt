package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * User report on 0.9.1: in the care sheet a long Latin name («Peperomia magnoliifolia») stood in a column one
 * letter wide, because «Выбрать вид» and «Убрать» shared its row. The name now takes the full width.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsSpeciesRowTest {
    private val form = CareSettingsForm(
        water = 7,
        fertilize = CareSetting(on = true, value = 30),
        repot = CareSetting(on = false, value = 365),
        prune = CareSetting(on = false, value = 90),
        lastWateredDate = null,
        lastFertilizedDate = null,
        lastRepottedDate = null,
        lastPrunedDate = null,
        speciesId = "peperomia-magnoliifolia",
        speciesName = "Peperomia magnoliifolia",
    )

    @Test
    fun longLatinName_keepsTheFullWidth_ru320_font13() = case(widthDp = 320, fontScale = 1.3f)

    @Test
    fun longLatinName_keepsTheFullWidth_ru360_font10() = case(widthDp = 360, fontScale = 1f)

    private fun case(widthDp: Int, fontScale: Float) = runDesktopComposeUiTest {
        setContent {
            AppEnvironment(customAppLocale = "ru") {
                GreenThumbTheme(darkTheme = true) {
                    val base = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                        Box(modifier = Modifier.width(widthDp.dp).testTag("box")) {
                            SettingsSpeciesRow(form = form, catalog = null, locale = "ru", onChoose = {}, onClear = {})
                        }
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("Убрать")).fetchSemanticsNodes().isNotEmpty() }
        val box = onNode(hasTestTag("box")).fetchSemanticsNode().boundsInRoot
        val name = onNode(hasTestTag(SettingsSpeciesTags.NAME), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(
            name.width >= box.width * 0.9f,
            "name width ${name.width} of box ${box.width} at $widthDp dp, font $fontScale",
        )
        // Two lines at most: the old row broke it into one or two letters per line.
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        onNode(hasTestTag(SettingsSpeciesTags.NAME), useUnmergedTree = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val lines = layouts.single().lineCount
        assertTrue(lines <= 2, "name takes $lines lines at $widthDp dp, font $fontScale")
    }

    /*
     * VAL-APP-005: on a narrow sheet (280 dp) at font ×2.0 the old Row squeezed «Убрать» into a narrow column
     * (2 lines in ru with a species chosen, 3 without; up to 7 in fr). Each link must keep one line; the second
     * one moves to the next line whole. fr has the longest «choose» pair of all locales.
     */
    @Test
    fun links_keepOneLine_ru280_font20_speciesChosen() = linksCase(locale = "ru", speciesId = "peperomia-magnoliifolia")

    @Test
    fun links_keepOneLine_ru280_font20_speciesNameOnly() = linksCase(locale = "ru", speciesId = null)

    @Test
    fun links_keepOneLine_fr280_font20_speciesNameOnly() = linksCase(locale = "fr", speciesId = null)

    private fun linksCase(locale: String, speciesId: String?) = runDesktopComposeUiTest {
        val linksForm = form.copy(speciesId = speciesId)
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = true) {
                    val base = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                        Box(modifier = Modifier.width(280.dp).testTag("box")) {
                            SettingsSpeciesRow(form = linksForm, catalog = null, locale = locale, onChoose = {}, onClear = {})
                        }
                    }
                }
            }
        }
        waitForIdle()
        val box = onNode(hasTestTag("box")).fetchSemanticsNode().boundsInRoot
        for (tag in listOf(SettingsSpeciesTags.CHOOSE, SettingsSpeciesTags.CLEAR)) {
            val node = onNode(hasTestTag(tag), useUnmergedTree = true)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.right <= box.right + 0.5f, "$tag ends at ${bounds.right} past box ${box.right} ($locale)")
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val lines = layouts.single().lineCount
            assertTrue(lines == 1, "$tag takes $lines lines at 280 dp, font 2.0 ($locale, speciesId=$speciesId)")
        }
    }
}
