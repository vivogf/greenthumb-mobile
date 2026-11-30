package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Clock
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.storage.LayoutMode
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.data.JSON_HEADERS
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.RepoHarness
import site.xmpp.greenthumb.data.USER
import site.xmpp.greenthumb.data.ok
import site.xmpp.greenthumb.data.openHarness
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.data.plantsJson
import site.xmpp.greenthumb.season.MemorySecureStore
import site.xmpp.greenthumb.season.MemorySettings
import site.xmpp.greenthumb.season.NoHandoffSource
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * «Полить все», вариант C «Тихие галочки» (VAL-WALL-001/003/005..010/013..015), часы стоят и идут шагами по 16 мс.
 *
 * Каждый шаг записывает рамки строк (узел «Open plant card …»), верх списка, высоту слота кнопок, подпись
 * чипа «Water (N)» и число «просроченных» статусов. Строки не двигаются ни на одном шаге; чип и статусы
 * меняются вместе в один шаг на 60·(N−1)+400 мс от нажатия (запуск ловит первый кадр после нажатия,
 * поэтому шаг переключения лежит в [конец + 16, конец + 32]); до этого не меняется ничего.
 *
 * Тест сознательно не ссылается на новые символы M5: тот же файл на коде до M5 падает (баннер вставляется
 * над списком и сдвигает строки, строки исчезают на 1150 мс) — это проверка мутацией из VAL-WALL-001.
 */
@OptIn(ExperimentalTestApi::class)
class WaterAllChoreographyTest {

    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.todayIn(zone)

    private fun dueName(n: Int) = "Plant " + n.toString().padStart(2, '0')

    private fun duePlant(n: Int): PlantDto =
        plant("d$n", today.minus(10 + n, DateTimeUnit.DAY).toString(), frequency = 3, name = dueName(n))

    private fun calmPlant(n: Int): PlantDto =
        plant("c$n", today.minus(1, DateTimeUnit.DAY).toString(), frequency = 7, name = "Calm $n")

    private inner class Server(dueCount: Int) {
        @Volatile var offline = false
        @Volatile var status = HttpStatusCode.OK
        /** Пока не null, GET /api/plants ждёт его — refresh держит замок репозитория. */
        @Volatile var holdGet: CompletableDeferred<Unit>? = null
        val gets = AtomicInteger()
        @Volatile var plants: List<PlantDto> = (0 until dueCount).map { duePlant(it) } + listOf(calmPlant(1), calmPlant(2))
        val waterAll = CopyOnWriteArrayList<String>()
        val postponeAll = CopyOnWriteArrayList<String>()

        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> {
                    gets.incrementAndGet()
                    holdGet?.await()
                    ok(plantsJson(plants))
                }
                request.method == HttpMethod.Post && path == "/api/plants/water-all" -> {
                    if (offline) throw IOException("airplane mode")
                    waterAll += path
                    if (status != HttpStatusCode.OK) {
                        respond("""{"error":"water-all refused"}""", status, JSON_HEADERS)
                    } else {
                        val todayText = today.toString()
                        val due = plants.count { it.id.startsWith("d") }
                        plants = plants.map { if (it.id.startsWith("d")) it.copy(lastWateredDate = todayText) else it }
                        ok("""{"success":true,"count":$due}""")
                    }
                }
                request.method == HttpMethod.Post && path == "/api/plants/postpone-all" -> {
                    postponeAll += path
                    ok("""{"success":true,"count":0}""")
                }
                else -> respond("""{"error":"unexpected ${request.method.value} $path"}""", HttpStatusCode.NotFound, JSON_HEADERS)
            }
        }
    }

    private class Screen(
        val box: RepoHarness,
        val connectivity: Connectivity,
        val settings: MemorySettings,
        val shown: androidx.compose.runtime.MutableState<Boolean>,
    )

    private fun open(server: Server): RepoHarness =
        openHarness(nowMillis = { Clock.System.now().toEpochMilliseconds() }, zone = zone, handler = server.handler).also {
            runBlocking { it.repo.refresh() }
        }

    private fun ComposeUiTest.show(
        box: RepoHarness,
        mode: LayoutMode,
        locale: String = "en",
        reduceMotion: Boolean = false,
    ): Screen {
        val settings = MemorySettings()
        runBlocking { settings.setLayoutMode(mode) }
        val connectivity = Connectivity(Any())
        val session = SessionManager(MemorySecureStore(), settings, NoHandoffSource, GreenThumbApi(box.client))
        val shown = mutableStateOf(true)
        mainClock.autoAdvance = false
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = false, reduceMotion = reduceMotion) {
                    if (shown.value) {
                        DashboardScreen(
                            userId = USER,
                            session = session,
                            onlineSession = true,
                            connectivity = connectivity,
                            opener = PlantRepositoryOpener { box.repo },
                            settings = settings,
                            onOpenPlant = {},
                            onAddPlant = {},
                        )
                    }
                }
            }
        }
        return Screen(box, connectivity, settings, shown)
    }

    private fun ComposeUiTest.frame() {
        mainClock.advanceTimeBy(FRAME_MS)
        Thread.sleep(2)
    }

    private fun ComposeUiTest.waitFor(timeout: Long = TIMEOUT, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeout
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition not met in $timeout ms" }
            mainClock.advanceTimeByFrame()
            Thread.sleep(20)
        }
    }

    /** Ждёт фон (Room, MockEngine) по реальным часам, не двигая часы экрана. */
    private fun waitReal(timeout: Long = TIMEOUT, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeout
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "background condition not met in $timeout ms" }
            Thread.sleep(10)
        }
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
        onAllNodes(matcher)[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun ComposeUiTest.tapChip(prefix: String) {
        tap(hasClickAction() and hasText(prefix, substring = true))
    }

    private fun ComposeUiTest.openNeedsWater(due: Int) {
        waitFor { exists(hasText("Water ($due)")) }
        tapChip("Water ($due)")
        waitFor { exists(hasText("Water All")) }
        repeat(10) { frame() }
    }

    /** Один кадр наблюдения. */
    private data class Sample(
        val t: Long,
        val rows: Map<String, Rect>,
        val listTop: Float?,
        val slotHeight: Float?,
        val chipHasCount: Boolean,
        val dueSignals: Int,
        val healthySignals: Int,
        val texts: List<String>,
    )

    private fun ComposeUiTest.allTexts(): List<String> =
        onAllNodes(SemanticsMatcher("any text") { it.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    private fun ComposeUiTest.sample(t: Long, names: List<String>): Sample {
        val rows = LinkedHashMap<String, Rect>()
        for (name in names) {
            val nodes = onAllNodes(hasContentDescription("Open plant card $name")).fetchSemanticsNodes()
            // Пустые рамки — строки, которые ленивый список держит вне экрана (prefetch).
            val bounds = nodes.firstOrNull()?.boundsInRoot
            if (bounds != null && bounds.height > 0f) rows[name] = bounds
        }
        val list = onAllNodes(hasTestTag("dashboard_plants")).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        val slot = onAllNodes(hasTestTag("dashboard_bulkSlot"), useUnmergedTree = true).fetchSemanticsNodes()
            .firstOrNull()?.boundsInRoot?.height
        val texts = allTexts()
        val overdue = texts.count { it.contains("overdue") || it.contains("Просроч") }
        val healthy = texts.count { it.contains("days left") || it.contains("Осталось") || it.contains("day left") }
        val gridDays = onAllNodes(
            SemanticsMatcher("grid days of due plants") { node ->
                node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("dashboard_grid_days_d") == true
            },
            useUnmergedTree = true,
        ).fetchSemanticsNodes().map { node -> node.config[SemanticsProperties.Text].joinToString { it.text } }
        val gridNegative = gridDays.count { it.startsWith("-") }
        val gridHealthy = gridDays.count { !it.startsWith("-") && it != "0" }
        val chip = texts.any { Regex("""^(Water|Полить) \(\d+\)$""").matches(it) }
        return Sample(t, rows, list, slot, chip, overdue + gridNegative, healthy + gridHealthy, texts)
    }

    private fun endMs(n: Int, reduceMotion: Boolean): Long = if (reduceMotion) 200L else 60L * (n - 1) + 400L

    /**
     * Нажимает «Water All» и идёт по 16 мс до [untilMs]; проверяет отсутствие скачков и общий момент
     * переключения. Возвращает записи шагов.
     */
    private fun ComposeUiTest.playAndCheck(
        label: String,
        n: Int,
        names: List<String>,
        reduceMotion: Boolean = false,
        untilMs: Long = endMs(n, reduceMotion) + 300 + 4 * FRAME_MS,
        expectSwitch: Boolean = true,
        midway: (ComposeUiTest.(Long) -> Unit)? = null,
    ): List<Sample> {
        val samples = mutableListOf<Sample>()
        samples += sample(-FRAME_MS, names)
        tap(hasClickAction() and hasText("Water All"))
        var t = 0L
        samples += sample(t, names)
        while (t < untilMs) {
            frame()
            t += FRAME_MS
            midway?.invoke(this, t)
            samples += sample(t, names)
        }
        checkNoJump(label, samples)
        if (expectSwitch) checkJointSwitch(label, samples, endMs(n, reduceMotion))
        return samples
    }

    private fun checkNoJump(label: String, samples: List<Sample>) {
        val firstRows = samples.first().rows.keys.toList()
        assertTrue(firstRows.isNotEmpty(), "$label: rows visible before the tap")
        var maxRowStep = 0f
        var maxTopStep = 0f
        for (i in 1 until samples.size) {
            val a = samples[i - 1]
            val b = samples[i]
            if (a.rows != b.rows || a.slotHeight != b.slotHeight || a.listTop != b.listTop) {
                println("$label: t=${b.t} slot ${a.slotHeight}->${b.slotHeight} top ${a.listTop}->${b.listTop} rows ${a.rows} -> ${b.rows}")
            }
            assertEquals(firstRows, b.rows.keys.toList(), "$label: the visible rows and their order stay at t=${b.t}")
            for ((name, ra) in a.rows) {
                val rb = b.rows[name] ?: continue
                maxRowStep = maxOf(maxRowStep, abs(rb.top - ra.top), abs(rb.bottom - ra.bottom))
            }
            if (a.listTop != null && b.listTop != null) maxTopStep = maxOf(maxTopStep, abs(b.listTop - a.listTop))
            if (a.slotHeight != null || b.slotHeight != null) {
                assertEquals(a.slotHeight, b.slotHeight, "$label: the bulk slot keeps its height at t=${b.t}")
            }
        }
        println("$label: max per-step row move = $maxRowStep px, list top move = $maxTopStep px over ${samples.size} steps")
        assertTrue(maxRowStep <= MAX_STEP_PX, "$label: a row moved $maxRowStep px in one 16 ms step")
        assertTrue(maxTopStep <= MAX_STEP_PX, "$label: the list top moved $maxTopStep px in one 16 ms step")
    }

    private fun checkJointSwitch(label: String, samples: List<Sample>, end: Long) {
        val before = samples.first()
        assertTrue(before.chipHasCount && before.dueSignals > 0, "$label: due before the tap")
        val chipSwitch = samples.first { !it.chipHasCount }.t
        val dueSwitch = samples.first { it.dueSignals == 0 }.t
        println("$label: end=$end ms, chip switched at $chipSwitch ms, statuses at $dueSwitch ms")
        assertEquals(chipSwitch, dueSwitch, "$label: chip and statuses switch in the same step")
        assertTrue(dueSwitch >= end + FRAME_MS && dueSwitch <= end + 2 * FRAME_MS, "$label: switch at $dueSwitch, end $end")
        // Ничего не возвращается после переключения.
        assertTrue(
            samples.filter { it.t >= dueSwitch }.all { !it.chipHasCount && it.dueSignals == 0 && it.healthySignals > 0 },
            "$label: stays switched",
        )
        // До конца — всё как при нажатии: ни одной здоровой строки, чип со счётчиком.
        assertTrue(
            samples.filter { it.t < dueSwitch }.all { it.chipHasCount && it.dueSignals > 0 && it.healthySignals == 0 },
            "$label: nothing switches before the end",
        )
    }

    private fun scenario(mode: LayoutMode, n: Int, reduceMotion: Boolean = false) {
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, mode, reduceMotion = reduceMotion)
                openNeedsWater(n)
                val label = "$mode N=$n${if (reduceMotion) " reduce-motion" else ""}"
                val samples = playAndCheck(label, n, (0 until n).map(::dueName), reduceMotion)
                waitReal { server.waterAll.size == 1 }
                // Строки остаются на «Нужен полив» как здоровые; позже баннер успеха уходит, слот остаётся.
                val afterEnd = samples.last()
                assertTrue(afterEnd.rows.isNotEmpty(), "$label: rows stay after the end")
                assertTrue(afterEnd.texts.none { it == "No plants found" }, "$label: no empty state")
                assertEquals(1, server.waterAll.size, "$label: one request")
            }
        }
    }

    @Test
    fun list_three_and_twelve_never_jump_and_switch_together_at_the_end() {
        scenario(LayoutMode.List, 3)
        scenario(LayoutMode.List, 12)
    }

    @Test
    fun card_three_and_twelve_never_jump_and_switch_together_at_the_end() {
        scenario(LayoutMode.Card, 3)
        scenario(LayoutMode.Card, 12)
    }

    @Test
    fun grid_three_and_twelve_never_jump_and_switch_together_at_the_end() {
        scenario(LayoutMode.Grid, 3)
        scenario(LayoutMode.Grid, 12)
    }

    @Test
    fun one_due_plant_switches_at_400_ms() {
        scenario(LayoutMode.List, 1)
    }

    @Test
    fun reduce_motion_switches_everything_in_one_200_ms_transition() {
        scenario(LayoutMode.List, 12, reduceMotion = true)
    }

    @Test
    fun rows_stay_on_needs_water_until_the_filter_changes_then_the_empty_state_shows() {
        val n = 12
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                val names = (0 until n).map(::dueName)
                playAndCheck("stay", n, names)
                waitReal { server.waterAll.size == 1 && runBlocking { box.repo.pendingJournal() }.isEmpty() }
                // Баннер «N полито» показывается и уходит; строки на месте ещё 5 с после этого.
                var sawSuccess = false
                var t = 0L
                val visibleBefore = sample(0, names).rows.keys
                while (t < 2_400 + 300 + 5_000) {
                    frame()
                    t += FRAME_MS
                    val s = sample(t, names)
                    if (s.texts.any { it == "12 plants watered" }) sawSuccess = true
                    assertEquals(visibleBefore, s.rows.keys, "rows stay on the filter at +$t ms")
                    assertTrue(s.texts.none { it == "No plants found" }, "no empty state at +$t ms")
                }
                assertTrue(sawSuccess, "the success banner showed")
                assertTrue(allTexts().none { it == "12 plants watered" }, "the success banner faded")

                tap(hasClickAction() and hasText("All"))
                repeat(10) { frame() }
                assertTrue(allTexts().none { it.contains("overdue") }, "«All» shows the watered plants healthy")
                tapChip("Water")
                repeat(10) { frame() }
                waitFor { exists(hasText("No plants found")) }
                assertEquals(1, server.waterAll.size)
            }
        }
    }

    /** Refresh держит замок репозитория: запись «Полить все» ждёт его, GET висит до [release]. */
    private fun busyGate(server: Server, box: RepoHarness): () -> Unit {
        val hold = CompletableDeferred<Unit>()
        server.holdGet = hold
        val before = server.gets.get()
        val refresher = thread { runCatching { runBlocking { box.repo.refresh() } } }
        waitReal { server.gets.get() > before }
        return {
            server.holdGet = null
            hold.complete(Unit)
            refresher.join(TIMEOUT)
        }
    }

    @Test
    fun a_busy_repository_delays_the_joint_switch_until_the_write() {
        val n = 3
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                val release = busyGate(server, box)
                val releaseAt = 800L
                val samples = playAndCheck("busy", n, (0 until n).map(::dueName), untilMs = 2_000, expectSwitch = false) { t ->
                    if (t == releaseAt) release()
                    if (t > releaseAt && t < 1_800) Thread.sleep(5)
                }
                assertTrue(
                    samples.filter { it.t <= releaseAt }.all { it.chipHasCount && it.dueSignals > 0 && it.healthySignals == 0 },
                    "nothing switches while the write waits",
                )
                val chipSwitch = samples.first { !it.chipHasCount }.t
                val dueSwitch = samples.first { it.dueSignals == 0 }.t
                println("busy: released at $releaseAt ms, chip switched at $chipSwitch ms, statuses at $dueSwitch ms")
                assertEquals(chipSwitch, dueSwitch, "chip and statuses switch in the same step")
                assertTrue(
                    samples.filter { it.t >= dueSwitch }.all { !it.chipHasCount && it.dueSignals == 0 && it.healthySignals > 0 },
                    "stays switched",
                )
                waitReal { server.waterAll.size == 1 }
                assertEquals(1, server.waterAll.size)
            }
        }
    }

    @Test
    fun leaving_the_filter_while_the_request_waits_does_not_send_a_second_request() {
        val n = 3
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                val release = busyGate(server, box)
                tap(hasClickAction() and hasText("Water All"))
                repeat(10) { frame() }
                tap(hasClickAction() and hasText("All"))
                repeat(10) { frame() }
                tapChip("Water ($n)")
                waitFor { exists(hasText("Water All")) }
                onAllNodes(hasClickAction() and hasText("Water All"))[0].assertIsNotEnabled()
                runCatching { tap(hasClickAction() and hasText("Water All")) }
                repeat(10) { frame() }
                release()
                waitFor { server.waterAll.size >= 1 && runBlocking { box.repo.pendingJournal() }.isEmpty() }
                Thread.sleep(300)
                repeat(30) { frame() }
                assertEquals(1, server.waterAll.size, "one water-all request")
                waitFor { exists(hasText("No plants found")) }
            }
        }
    }

    @Test
    fun pull_to_refresh_releases_the_watered_rows() {
        val n = 3
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                playAndCheck("refresh", n, (0 until n).map(::dueName))
                waitReal { server.waterAll.size == 1 && runBlocking { box.repo.pendingJournal() }.isEmpty() }
                repeat(10) { frame() }
                assertTrue(exists(hasContentDescription("Open plant card Plant 00")), "rows stay before the refresh")
                onAllNodes(hasTestTag("dashboard_plants"))[0].performTouchInput { swipeDown(startY = top + 10f, endY = bottom) }
                waitFor { exists(hasText("No plants found")) }
                assertEquals(1, server.waterAll.size)
            }
        }
    }

    @Test
    fun a_search_hidden_due_plant_does_not_show_up_mid_sequence() {
        val n = 3
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                // Поиск оставляет одну из трёх должных строк; две другие скрыты, но поливаются.
                onAllNodes(hasSetTextAction())[0].performTextReplacement("Plant 01")
                // Строка доезжает на место (animateItem) до нажатия.
                repeat(60) { frame() }
                val samples = playAndCheck("search", n, (0 until n).map(::dueName), expectSwitch = false)
                assertTrue(samples.all { it.rows.keys == setOf("Plant 01") }, "only the searched row shows during the sequence")
            }
        }
    }

    @Test
    fun second_taps_send_one_request() {
        val n = 12
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                playAndCheck("double tap", n, (0 until n).map(::dueName)) { t ->
                    if (t == 160L || t == 480L) {
                        runCatching { tap(hasClickAction() and hasText("Water All")) }
                        runCatching { tap(hasClickAction() and hasTestTag("dashboard_bulkSlot")) }
                    }
                }
                waitReal { server.waterAll.size >= 1 }
                repeat(60) { frame() }
                Thread.sleep(300)
                repeat(10) { frame() }
                assertEquals(1, server.waterAll.size, "one water-all request for several taps")
            }
        }
    }

    @Test
    fun server_error_rolls_back_with_a_message() {
        val n = 3
        val server = Server(n).apply { status = HttpStatusCode.InternalServerError }
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                tap(hasClickAction() and hasText("Water All"))
                var t = 0L
                var sawSuccess = false
                var fewestRows = n
                while (t < 1_500) {
                    frame()
                    // Ответ сервера и откат приходят не в такт кадрам: даём им время между кадрами.
                    Thread.sleep(2)
                    t += FRAME_MS
                    if (allTexts().any { it.endsWith("plants watered") }) sawSuccess = true
                    fewestRows = minOf(fewestRows, rowCount())
                }
                waitFor { exists(hasText("water-all refused", substring = true)) }
                assertTrue(!sawSuccess, "no success state")
                assertEquals(n, fewestRows, "rows never leave the filter between the error and the rollback")
                val texts = allTexts()
                assertEquals(n, texts.count { it.contains("overdue") }, "rows are due again")
                assertTrue(texts.any { it == "Water ($n)" }, "the chip count is back")
                assertTrue(texts.any { it == "Water All" }, "the bulk buttons are back")
                assertTrue(runBlocking { box.repo.pendingJournal() }.isEmpty(), "nothing queued")
                assertEquals(1, server.waterAll.size)
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.rowCount(): Int =
        onAllNodes(hasContentDescription("Open plant card ", substring = true)).fetchSemanticsNodes()
            .count { it.boundsInRoot.height > 0f }

    private fun offlineScenario(
        locale: String,
        message: String,
        mark: String,
        mode: LayoutMode = LayoutMode.List,
        replayRefused: Boolean = false,
    ) {
        val n = 3
        val server = Server(n).apply { offline = true }
        open(server).use { box ->
            runSkikoComposeUiTest {
                val screen = show(box, mode, locale = locale)
                val chip = if (locale == "ru") "Полить ($n)" else "Water ($n)"
                val waterAll = if (locale == "ru") "Полить все" else "Water All"
                waitFor { exists(hasText(chip)) }
                tapChip(chip)
                waitFor { exists(hasText(waterAll)) }
                repeat(10) { frame() }
                screen.connectivity.setOnline(false)
                repeat(5) { frame() }
                val openPrefix = if (locale == "ru") "Открыть карточку растения " else "Open plant card "
                // Карточки ниже экрана не составлены: сравниваются только видимые.
                fun rowBounds(): Map<String, Rect> = (0 until n).mapNotNull { i ->
                    onAllNodes(hasContentDescription(openPrefix + dueName(i))).fetchSemanticsNodes().firstOrNull()
                        ?.let { dueName(i) to it.boundsInRoot }
                }.toMap()
                val before = rowBounds()
                tap(hasClickAction() and hasText(waterAll))
                var t = 0L
                var messageAt: Long? = null
                val end = endMs(n, false)
                while (t < end + 600) {
                    frame()
                    t += FRAME_MS
                    val texts = allTexts()
                    if (messageAt == null && texts.any { it == message }) messageAt = t
                    assertTrue(texts.none { it.contains("plants watered") || it.contains("полито") }, "no success at $t")
                    assertEquals(before, rowBounds(), "rows keep place and height at $t")
                }
                println("offline $locale: message at $messageAt ms")
                assertTrue(messageAt != null && messageAt <= 200, "offline message within 200 ms (at $messageAt)")
                // В конце — «не сохранено» в строке пилюли, высота строк та же.
                val marks = onAllNodes(hasText(mark), useUnmergedTree = true).fetchSemanticsNodes()
                assertEquals(before.size, marks.size, "every visible watered row carries the unsaved mark")
                val pills = onAllNodes(
                    SemanticsMatcher("healthy pill") { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("days left") || it.text.contains("Осталось") } == true
                    },
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
                assertEquals(before.size, pills.size)
                for (m in marks) {
                    val sameLine = pills.any { p -> abs(p.boundsInRoot.center.y - m.boundsInRoot.center.y) < p.boundsInRoot.height }
                    assertTrue(sameLine, "the unsaved mark sits on the pill line")
                }
                assertEquals(0, server.waterAll.size, "nothing reached the server offline")

                // Сеть вернулась: одна досылка, метки уходят.
                server.offline = false
                if (replayRefused) server.status = HttpStatusCode.InternalServerError
                screen.connectivity.setOnline(true)
                waitFor { server.waterAll.size == 1 && !exists(hasText(mark)) }
                repeat(30) { frame() }
                assertEquals(1, server.waterAll.size, "exactly one replay")
                if (replayRefused) {
                    val texts = allTexts()
                    assertTrue(texts.none { it == "Watered!" || it.contains("plants watered") }, "no success after a refused replay: $texts")
                    assertEquals(before.size, texts.count { it.contains("overdue") }, "visible rows are due again")
                    // Обычная кнопка полива (нажимаемая) вместо галочки запуска.
                    val waterButtons = onAllNodes(
                        hasClickAction() and hasContentDescription("Water plant ", substring = true),
                        useUnmergedTree = true,
                    ).fetchSemanticsNodes()
                    assertEquals(before.size, waterButtons.size, "rows offer their own water button again")
                    assertTrue(texts.none { it == message }, "the offline promise is gone after the refusal")
                    assertTrue(texts.any { it == "Water ($n)" }, "the chip count is back")
                }
            }
        }
    }

    @Test
    fun offline_shows_the_honest_message_and_replays_once_en() {
        offlineScenario(
            "en",
            "No connection. The watering is saved on the phone and will be sent when the network is back.",
            "not saved yet",
        )
    }

    @Test
    fun a_refused_replay_after_an_offline_run_claims_no_success() {
        offlineScenario(
            "en",
            "No connection. The watering is saved on the phone and will be sent when the network is back.",
            "not saved yet",
            replayRefused = true,
        )
    }

    @Test
    fun offline_shows_the_honest_message_and_replays_once_ru() {
        offlineScenario(
            "ru",
            "Нет сети. Полив сохранён на телефоне и отправится, когда сеть появится.",
            "не сохранено",
        )
    }

    @Test
    fun leaving_the_dashboard_mid_sequence_leaves_a_clean_state_and_one_request() {
        val n = 12
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                val screen = show(box, LayoutMode.List)
                openNeedsWater(n)
                tap(hasClickAction() and hasText("Water All"))
                repeat(20) { frame() }
                screen.shown.value = false
                repeat(5) { frame() }
                waitReal { server.waterAll.size == 1 && runBlocking { box.repo.pendingJournal() }.isEmpty() }
                screen.shown.value = true
                waitFor { exists(hasText("Plant 00")) }
                repeat(20) { frame() }
                val texts = allTexts()
                assertTrue(texts.none { it.contains("overdue") }, "all plants healthy on return")
                assertTrue(texts.none { it.startsWith("Watering ") || it.endsWith("plants watered") }, "no stuck banner")
                assertTrue(texts.none { it == "not saved yet" }, "nothing left unsaved")
                tapChip("Water")
                waitFor { exists(hasText("No plants found")) }
                assertEquals(1, server.waterAll.size)
            }
        }
    }

    @Test
    fun postpone_all_does_not_start_the_choreography() {
        val n = 3
        val server = Server(n)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, LayoutMode.List)
                openNeedsWater(n)
                tap(hasClickAction() and hasText("Postpone All"))
                waitFor { server.postponeAll.size == 1 }
                repeat(40) { frame() }
                val texts = allTexts()
                assertTrue(texts.none { it.startsWith("Watering ") || it.endsWith("plants watered") }, "no water-all banner")
                assertEquals(0, server.waterAll.size, "postpone sends no water-all")
            }
        }
    }

    private companion object {
        const val TIMEOUT = 15_000L
        const val FRAME_MS = 16L

        /** Шаг больше пикселя — уже видимый скачок; VAL-WALL-001 допускает 4 dp. */
        const val MAX_STEP_PX = 1f

        init {
            if (FRAME_MS <= 0) fail("frame")
        }
    }
}
