package site.xmpp.greenthumb.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A wrapped button label is centred inside the button, not only the one-line
 * label box (a phone with font scale 1.15, show-key buttons).
 */
@OptIn(ExperimentalTestApi::class)
class ButtonTextAlignTest {

    @Test
    fun sharedButtonLabelsAreCentered() = runDesktopComposeUiTest {
        setContent {
            GreenThumbTheme(darkTheme = false) {
                PrimaryButton(text = "Primary action", onClick = {})
                SecondaryButton(text = "Secondary action", onClick = {})
                DestructiveButton(text = "Destructive action", onClick = {})
            }
        }
        listOf("Primary action", "Secondary action", "Destructive action").forEach { label ->
            assertEquals(TextAlign.Center, textAlignOf(label), label)
        }
    }

    @Test
    fun alertDialogButtonLabelsAreCentered() = runDesktopComposeUiTest {
        setContent {
            GreenThumbTheme(darkTheme = false) {
                GtAlertDialog(
                    title = "Delete the photo?",
                    buttons = listOf(
                        GtAlertButton(text = "Cancel", style = GtAlertButtonStyle.Cancel),
                        GtAlertButton(text = "Delete", style = GtAlertButtonStyle.Destructive),
                    ),
                    onDismissRequest = {},
                )
            }
        }
        listOf("Cancel", "Delete").forEach { label ->
            assertEquals(TextAlign.Center, textAlignOf(label), label)
        }
    }

    /**
     * The export-abort dialog in Turkish («Dışa aktarmaya devam et») wraps to
     * two lines. The footer must grow with it: every line stays inside the
     * measured text height instead of clipping at the old fixed 44 dp.
     */
    @Test
    fun alertDialogWrappedLabelIsNotClipped() = runDesktopComposeUiTest {
        val long = "Dışa aktarmaya devam et"
        setContent {
            GreenThumbTheme(darkTheme = false) {
                GtAlertDialog(
                    title = "Stop the export?",
                    buttons = listOf(
                        GtAlertButton(text = long, style = GtAlertButtonStyle.Cancel),
                        GtAlertButton(text = "Durdur", style = GtAlertButtonStyle.Destructive),
                    ),
                    onDismissRequest = {},
                )
            }
        }
        assertNotClipped(long)
    }

    /**
     * The same dialog at phone density 3 with font scale 1.17, where the
     * intrinsic-measurement weight rounding measured the probe 1 px wider
     * than the real slot and a third line still clipped.
     */
    @Test
    fun alertDialogWrappedLabelIsNotClippedAtLargeFontScale() =
        runDesktopComposeUiTest {
            val long = "Dışa aktarmaya devam et"
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f, 1.17f)) {
                    GreenThumbTheme(darkTheme = false) {
                        GtAlertDialog(
                            title = "Stop the export?",
                            buttons = listOf(
                                GtAlertButton(text = long, style = GtAlertButtonStyle.Cancel),
                                GtAlertButton(text = "Durdur", style = GtAlertButtonStyle.Destructive),
                            ),
                            onDismissRequest = {},
                        )
                    }
                }
            }
            assertNotClipped(long)
        }

    private fun ComposeUiTest.assertNotClipped(label: String) {
        val layout = layoutOf(label)
        check(layout.lineCount >= 2) {
            "the label must wrap for this test to mean anything, got ${layout.lineCount} line(s)"
        }
        val lastLineBottom = layout.getLineBottom(layout.lineCount - 1)
        assertTrue(
            lastLineBottom <= layout.size.height,
            "last line bottom $lastLineBottom exceeds the measured text height ${layout.size.height}: the label is clipped",
        )
    }

    private fun ComposeUiTest.layoutOf(label: String): TextLayoutResult {
        val node = onNode(hasText(label), useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        val action = node.config[SemanticsActions.GetTextLayoutResult].action
        checkNotNull(action) { "no text layout action for $label" }.invoke(layouts)
        return layouts.single()
    }

    private fun ComposeUiTest.textAlignOf(label: String): TextAlign? {
        val node = onNode(hasText(label), useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        val action = node.config[SemanticsActions.GetTextLayoutResult].action
        checkNotNull(action) { "no text layout action for $label" }.invoke(layouts)
        return layouts.single().layoutInput.style.textAlign
    }
}
