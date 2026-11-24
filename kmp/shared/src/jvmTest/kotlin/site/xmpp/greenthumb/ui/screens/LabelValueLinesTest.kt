package site.xmpp.greenthumb.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.diagnosis_journalCaption
import site.xmpp.greenthumb.ui.res.species_lightLine
import site.xmpp.greenthumb.ui.screens.diagnosis.DiagnosisCause
import site.xmpp.greenthumb.ui.screens.diagnosis.DiagnosisJournal
import site.xmpp.greenthumb.ui.screens.diagnosis.Likelihood

/**
 * «Label: value» lines come whole from a resource per language, so French gets its space before
 * the colon («Lumière : …») and the other languages keep the text they had with the old «: » join.
 */
@OptIn(ExperimentalTestApi::class)
class LabelValueLinesTest {

    private class Lines(val light: String, val caption: String)

    private fun linesFor(language: AppLanguage): Lines {
        val original = Locale.getDefault()
        try {
            var lines: Lines? = null
            runDesktopComposeUiTest {
                var current by mutableStateOf(language.wire)
                setContent {
                    AppEnvironment(customAppLocale = current) {
                        val light = stringResource(Res.string.species_lightLine, "LIGHT")
                        val template = stringResource(Res.string.diagnosis_journalCaption)
                        lines = Lines(
                            light,
                            DiagnosisJournal.caption(template, listOf(DiagnosisCause("CAUSE", Likelihood.High, "why", "what"))) { "WORD" },
                        )
                    }
                }
                waitForIdle()
            }
            return lines!!
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun french_puts_a_space_before_the_colon() {
        val fr = linesFor(AppLanguage.Fr)
        assertEquals("Lumière : LIGHT", fr.light)
        assertEquals("Vérification de la plante : CAUSE (WORD)", fr.caption)
    }

    @Test
    fun other_languages_keep_the_old_text() {
        val expected = mapOf(
            AppLanguage.En to ("Light: LIGHT" to "Plant check: CAUSE (WORD)"),
            AppLanguage.Ru to ("Освещение: LIGHT" to "Что с растением?: CAUSE (WORD)"),
            AppLanguage.Es to ("Luz: LIGHT" to "Revisión de la planta: CAUSE (WORD)"),
            AppLanguage.PtBr to ("Luz: LIGHT" to "Verificação da planta: CAUSE (WORD)"),
            AppLanguage.De to ("Licht: LIGHT" to "Pflanzenprüfung: CAUSE (WORD)"),
            AppLanguage.It to ("Luce: LIGHT" to "Controllo della pianta: CAUSE (WORD)"),
        )
        for ((language, pair) in expected) {
            val lines = linesFor(language)
            assertEquals(pair.first, lines.light, "${language.wire} light line")
            assertEquals(pair.second, lines.caption, "${language.wire} diagnosis caption")
        }
    }
}
