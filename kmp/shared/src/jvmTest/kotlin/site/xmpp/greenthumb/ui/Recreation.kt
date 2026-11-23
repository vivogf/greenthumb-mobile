package site.xmpp.greenthumb.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import site.xmpp.greenthumb.core.platform.LocalHostRecreating
import site.xmpp.greenthumb.core.platform.LocalRecreationKeep
import site.xmpp.greenthumb.core.platform.RecreationKeep

/**
 * Activity recreation on the desktop: [androidx.compose.ui.test.StateRestorationTester] is a TODO on
 * skiko (platformEncodeDecode), so this host does the same by hand. The content is disposed and
 * composed again with the saved-state map of its SaveableStateRegistry (the Android Bundle), while the
 * window's ViewModelStoreOwner above it stays, as the Activity ViewModelStore does across a config change.
 */
@OptIn(ExperimentalTestApi::class)
internal class Recreation(private val test: ComposeUiTest) {
    private val shown = mutableStateOf(true)
    private var registry: SaveableStateRegistry? = null
    private var recreating = false

    /** Lives as long as the Activity ViewModel store: across every recreation of this host. */
    val keep = RecreationKeep()

    /** What the last [recreate] put into the saved state; `null` before the first one. */
    var saved: Map<String, List<Any?>>? = null
        private set
    var recreations = 0
        private set

    fun setContent(content: @Composable () -> Unit) {
        test.setContent {
            if (shown.value) {
                val current = remember { SaveableStateRegistry(saved) { true } }
                registry = current
                CompositionLocalProvider(
                    LocalSaveableStateRegistry provides current,
                    LocalHostRecreating provides { recreating },
                    LocalRecreationKeep provides keep,
                ) { content() }
            }
        }
    }

    /** [whileGone] runs after the old content is disposed and before the new one is composed. */
    fun recreate(whileGone: () -> Unit = {}) {
        test.runOnIdle {
            saved = registry!!.performSave()
            recreating = true
            shown.value = false
        }
        test.waitForIdle()
        recreating = false
        whileGone()
        test.runOnIdle {
            recreations++
            shown.value = true
        }
        test.waitForIdle()
    }
}
