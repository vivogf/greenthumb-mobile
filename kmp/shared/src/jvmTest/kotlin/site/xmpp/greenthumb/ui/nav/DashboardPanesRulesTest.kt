package site.xmpp.greenthumb.ui.nav

import androidx.compose.runtime.saveable.SaverScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** VAL-TAB-008/011/012/014: the rules behind the two-pane dashboard, without a screen. */
class DashboardPanesRulesTest {

    private val dashboard = NavRoutes.TABS_DASHBOARD

    // ── Window class change (VAL-TAB-011) ──

    @Test
    fun wide_window_with_plant_above_dashboard_moves_it_into_the_pane() {
        assertEquals(
            PaneNormalisation.Select("p1"),
            normalisePanes(twoPane = true, topRoute = NavRoutes.PLANT, topPlantId = "p1", previousRoute = dashboard, selection = null),
        )
    }

    @Test
    fun wide_window_replaces_an_older_selection_with_the_open_plant() {
        assertEquals(
            PaneNormalisation.Select("p2"),
            normalisePanes(twoPane = true, topRoute = NavRoutes.PLANT, topPlantId = "p2", previousRoute = dashboard, selection = "p1"),
        )
    }

    @Test
    fun wide_window_keeps_a_plant_opened_above_another_flow() {
        for (previous in listOf(NavRoutes.ADD_PLANT, NavRoutes.SMART_CAMERA, NavRoutes.PLANT, NavRoutes.DATA_IMPORT, null)) {
            assertEquals(
                PaneNormalisation.None,
                normalisePanes(twoPane = true, topRoute = NavRoutes.PLANT, topPlantId = "p1", previousRoute = previous, selection = null),
                "previous route $previous",
            )
        }
    }

    @Test
    fun wide_window_ignores_a_plant_route_without_an_id() {
        for (id in listOf(null, "")) {
            assertEquals(
                PaneNormalisation.None,
                normalisePanes(twoPane = true, topRoute = NavRoutes.PLANT, topPlantId = id, previousRoute = dashboard, selection = null),
            )
        }
    }

    @Test
    fun wide_window_on_the_dashboard_changes_nothing() {
        for (selection in listOf(null, "p1")) {
            assertEquals(
                PaneNormalisation.None,
                normalisePanes(twoPane = true, topRoute = dashboard, topPlantId = null, previousRoute = null, selection = selection),
            )
        }
    }

    @Test
    fun cameras_and_other_full_screen_routes_are_never_normalised() {
        val routes = listOf(
            NavRoutes.PLANT_CAMERA,
            NavRoutes.PLANT_CAMERA_COVER,
            NavRoutes.SMART_CAMERA,
            NavRoutes.ADD_PLANT,
            NavRoutes.ADD_PLANT_DRAFT,
            NavRoutes.TABS_PROFILE,
            NavRoutes.DATA_EXPORT,
            NavRoutes.DATA_IMPORT,
            NavRoutes.LOGIN,
        )
        for (route in routes) for (twoPane in listOf(true, false)) for (selection in listOf(null, "p1")) {
            assertEquals(
                PaneNormalisation.None,
                normalisePanes(twoPane, route, topPlantId = "p1", previousRoute = dashboard, selection = selection),
                "route $route twoPane $twoPane selection $selection",
            )
        }
    }

    @Test
    fun narrow_window_with_a_selection_opens_the_plant_full_screen() {
        assertEquals(
            PaneNormalisation.Open("p1"),
            normalisePanes(twoPane = false, topRoute = dashboard, topPlantId = null, previousRoute = null, selection = "p1"),
        )
    }

    @Test
    fun narrow_window_without_a_selection_changes_nothing() {
        assertEquals(
            PaneNormalisation.None,
            normalisePanes(twoPane = false, topRoute = dashboard, topPlantId = null, previousRoute = null, selection = null),
        )
        assertEquals(
            PaneNormalisation.None,
            normalisePanes(twoPane = false, topRoute = NavRoutes.PLANT, topPlantId = "p1", previousRoute = dashboard, selection = null),
        )
    }

    @Test
    fun the_graph_before_its_first_entry_changes_nothing() {
        for (twoPane in listOf(true, false)) {
            assertEquals(
                PaneNormalisation.None,
                normalisePanes(twoPane, topRoute = null, topPlantId = null, previousRoute = null, selection = "p1"),
            )
        }
    }

    // ── Deep links (VAL-TAB-012) ──

    @Test
    fun deep_link_on_a_wide_dashboard_selects_in_the_pane() {
        assertEquals(DeepLinkTarget.Pane, deepLinkTarget(twoPane = true, topRoute = dashboard, topPlantId = null, plantId = "p1"))
    }

    @Test
    fun deep_link_on_the_wide_profile_tab_switches_to_the_plants_tab() {
        assertEquals(
            DeepLinkTarget.PaneAfterTabSwitch,
            deepLinkTarget(twoPane = true, topRoute = NavRoutes.TABS_PROFILE, topPlantId = null, plantId = "p1"),
        )
    }

    @Test
    fun deep_link_above_another_flow_opens_full_screen_and_keeps_that_flow() {
        for (route in listOf(NavRoutes.ADD_PLANT, NavRoutes.SMART_CAMERA, NavRoutes.PLANT_CAMERA, NavRoutes.DATA_IMPORT)) {
            assertEquals(
                DeepLinkTarget.FullScreen,
                deepLinkTarget(twoPane = true, topRoute = route, topPlantId = null, plantId = "p1"),
                "route $route",
            )
        }
    }

    @Test
    fun deep_link_on_a_narrow_window_opens_full_screen() {
        for (route in listOf(dashboard, NavRoutes.TABS_PROFILE, NavRoutes.ADD_PLANT)) {
            assertEquals(
                DeepLinkTarget.FullScreen,
                deepLinkTarget(twoPane = false, topRoute = route, topPlantId = null, plantId = "p1"),
            )
        }
    }

    @Test
    fun deep_link_to_the_plant_already_on_top_does_not_open_it_twice() {
        for (twoPane in listOf(true, false)) {
            assertEquals(
                DeepLinkTarget.AlreadyOpen,
                deepLinkTarget(twoPane, topRoute = NavRoutes.PLANT, topPlantId = "p1", plantId = "p1"),
            )
        }
        assertEquals(
            DeepLinkTarget.FullScreen,
            deepLinkTarget(twoPane = false, topRoute = NavRoutes.PLANT, topPlantId = "p2", plantId = "p1"),
        )
    }

    // ── Selection owner (VAL-TAB-008, VAL-TAB-014) ──

    @Test
    fun selection_belongs_to_one_account() {
        val selection = PaneSelection(userId = "24", plantId = "p1")
        assertEquals("p1", selection.plantFor("24"))
        assertNull(selection.plantFor("25"))
        assertNull(selection.plantFor(null))
        assertNull((null as PaneSelection?).plantFor("24"))
    }

    @Test
    fun selection_survives_save_and_restore() {
        val scope = SaverScope { true }
        val saved = with(PaneSelectionSaver) { scope.save(PaneSelection("24", "p1")) }
        assertEquals(PaneSelection("24", "p1"), PaneSelectionSaver.restore(checkNotNull(saved)))
    }

    @Test
    fun empty_selection_survives_save_and_restore() {
        val scope = SaverScope { true }
        val saved = with(PaneSelectionSaver) { scope.save(null) }
        assertNull(PaneSelectionSaver.restore(checkNotNull(saved)))
    }

    @Test
    fun restored_selection_of_another_account_is_not_shown() {
        val scope = SaverScope { true }
        val saved = with(PaneSelectionSaver) { scope.save(PaneSelection("24", "p1")) }
        assertNull(PaneSelectionSaver.restore(checkNotNull(saved)).plantFor("25"))
    }

    // ── Plant left the list (VAL-TAB-010) ──

    @Test
    fun selection_is_dropped_only_after_the_plant_was_seen_and_then_left() {
        val tracker = SelectionPresence()
        // A deep link can select a plant before the first sync: an empty list is not "deleted".
        assertEquals(false, tracker.vanished(selected = "p1", ids = null))
        assertEquals(false, tracker.vanished(selected = "p1", ids = emptySet()))
        assertEquals(false, tracker.vanished(selected = "p1", ids = setOf("p1", "p2")))
        assertEquals(true, tracker.vanished(selected = "p1", ids = setOf("p2")))
    }

    @Test
    fun presence_starts_again_for_another_selection() {
        val tracker = SelectionPresence()
        assertEquals(false, tracker.vanished(selected = "p1", ids = setOf("p1")))
        assertEquals(false, tracker.vanished(selected = "p2", ids = setOf("p1")))
        assertEquals(false, tracker.vanished(selected = null, ids = setOf("p1")))
        assertEquals(false, tracker.vanished(selected = "p1", ids = emptySet()))
    }
}
