package site.xmpp.greenthumb.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.data.PlantRepository
import site.xmpp.greenthumb.ui.components.GtLeafMark
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.dashboard_selectPlant
import site.xmpp.greenthumb.ui.theme.Sizes
import site.xmpp.greenthumb.ui.theme.Spacing
import site.xmpp.greenthumb.ui.theme.greenThumbExtendedColors

/** The plant open in the detail pane, with the account it belongs to. */
internal data class PaneSelection(val userId: String, val plantId: String)

/** The selected plant, or null when the selection belongs to another account. */
internal fun PaneSelection?.plantFor(userId: String?): String? =
    this?.plantId?.takeIf { userId != null && this.userId == userId }

/** Keeps the selection through rotation and process death. An empty list stands for "nothing selected". */
internal val PaneSelectionSaver: Saver<PaneSelection?, Any> = Saver(
    save = { selection -> if (selection == null) arrayListOf() else arrayListOf(selection.userId, selection.plantId) },
    restore = { saved ->
        val fields = (saved as? List<*>)?.filterIsInstance<String>().orEmpty()
        if (fields.size == 2) PaneSelection(fields[0], fields[1]) else null
    },
)

/** What a change of the window width asks the navigation to do. */
internal sealed interface PaneNormalisation {
    data object None : PaneNormalisation

    /** The window became wide with a plant screen above the dashboard: close that screen and select the plant. */
    data class Select(val plantId: String) : PaneNormalisation

    /** The window became narrow with a plant selected: open that plant as a screen and drop the selection. */
    data class Open(val plantId: String) : PaneNormalisation
}

/**
 * Keeps one plant in one place when the window changes between one pane and two. Only a plant screen that
 * sits directly above the dashboard moves into the pane: a plant opened above another flow (Add Plant, a
 * camera) stays a screen, so Back still returns to that flow. Cameras and all other routes are left alone.
 */
internal fun normalisePanes(
    twoPane: Boolean,
    topRoute: String?,
    topPlantId: String?,
    previousRoute: String?,
    selection: String?,
): PaneNormalisation = when {
    twoPane && topRoute == NavRoutes.PLANT && previousRoute == NavRoutes.TABS_DASHBOARD && !topPlantId.isNullOrEmpty() ->
        PaneNormalisation.Select(topPlantId)
    !twoPane && topRoute == NavRoutes.TABS_DASHBOARD && selection != null -> PaneNormalisation.Open(selection)
    else -> PaneNormalisation.None
}

/** Where a push or widget deep link shows its plant. */
internal enum class DeepLinkTarget {
    /** The plant screen is already on top. */
    AlreadyOpen,

    /** The detail pane of the dashboard that is on screen. */
    Pane,

    /** The detail pane, after a switch from the Profile tab to the Plants tab. */
    PaneAfterTabSwitch,

    /** A plant screen above whatever is open; Back returns there. */
    FullScreen,
}

internal fun deepLinkTarget(twoPane: Boolean, topRoute: String?, topPlantId: String?, plantId: String): DeepLinkTarget = when {
    topRoute == NavRoutes.PLANT && topPlantId == plantId -> DeepLinkTarget.AlreadyOpen
    twoPane && topRoute == NavRoutes.TABS_DASHBOARD -> DeepLinkTarget.Pane
    twoPane && topRoute == NavRoutes.TABS_PROFILE -> DeepLinkTarget.PaneAfterTabSwitch
    else -> DeepLinkTarget.FullScreen
}

/**
 * Tells when the selected plant left the plant list (deleted here or on another device). A plant that was
 * never in the list is not "gone": a deep link can select it before the first sync has filled the list.
 */
internal class SelectionPresence {
    private var seen: String? = null

    fun vanished(selected: String?, ids: Set<String>?): Boolean {
        if (selected == null) {
            seen = null
            return false
        }
        if (ids == null) return false
        if (selected in ids) {
            seen = selected
            return false
        }
        return seen == selected
    }
}

/**
 * The id the selected plant has in the list now (a plant added offline gets its server id later), and a
 * call to [onVanished] when the plant leaves the list.
 */
@Composable
internal fun livePaneSelection(repo: PlantRepository, selected: String?, onVanished: () -> Unit): String? {
    val renames by repo.renamedPlantIds.collectAsState()
    val ids by remember(repo) {
        repo.observePlants()
            .map<_, Set<String>?> { plants -> plants.mapTo(HashSet()) { it.id } }
            .catch { emit(null) }
    }.collectAsState(initial = null)
    val presence = remember(repo) { SelectionPresence() }
    val vanished by rememberUpdatedState(onVanished)
    LaunchedEffect(selected, ids, renames) {
        // The id is read from the repository here, not from the collected map: the list can arrive first.
        if (presence.vanished(selected?.let(repo::liveId), ids)) vanished()
    }
    return selected?.let { repo.liveId(renames, it) }
}

internal const val LIST_PANE_TAG: String = "dashboard_list_pane"
internal const val DETAIL_PANE_TAG: String = "dashboard_detail_pane"
internal const val PANE_DIVIDER_TAG: String = "dashboard_pane_divider"
internal const val DETAIL_PLACEHOLDER_TAG: String = "dashboard_detail_placeholder"

/**
 * The dashboard tab. Compact: [list] alone. Medium and Expanded: [list] in a fixed-width pane, a divider,
 * and [detail] of the selected plant or a placeholder. [list] keeps its place in the composition in both
 * layouts, so search text, filter and scroll position survive a change of the window width.
 */
@Composable
internal fun DashboardPanes(
    widthClass: GtWidthClass,
    selectedPlantId: String?,
    list: @Composable () -> Unit,
    detail: @Composable (plantId: String) -> Unit,
) {
    val twoPane = widthClass.twoPane
    Row(modifier = Modifier.fillMaxSize()) {
        val listWidth = if (widthClass == GtWidthClass.Expanded) Sizes.listPaneExpanded else Sizes.listPaneMedium
        Box(
            modifier = (if (twoPane) Modifier.width(listWidth) else Modifier.weight(1f))
                .fillMaxHeight()
                .testTag(LIST_PANE_TAG),
        ) {
            list()
        }
        if (twoPane) {
            Box(
                modifier = Modifier
                    .width(Sizes.paneDivider)
                    .fillMaxHeight()
                    .background(greenThumbExtendedColors().cardBorder)
                    .testTag(PANE_DIVIDER_TAG),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // The tab bar sits under the pane, so the detail must not pad for the system bar again.
                    .consumeWindowInsets(WindowInsets.navigationBars)
                    .testTag(DETAIL_PANE_TAG),
            ) {
                if (selectedPlantId != null) {
                    key(selectedPlantId) { detail(selectedPlantId) }
                } else {
                    DetailPlaceholder()
                }
            }
        }
    }
}

@Composable
private fun DetailPlaceholder() {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(Spacing.xxl)
            .testTag(DETAIL_PLACEHOLDER_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            GtLeafMark(tint = scheme.onSurfaceVariant, modifier = Modifier.size(Sizes.touch))
            Text(
                text = stringResource(Res.string.dashboard_selectPlant),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
